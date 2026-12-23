package com.example.booking_service.outbox;

import com.example.booking_service.config.CorrelationIdFilter;
import com.example.booking_service.config.RabbitConfig;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Moves recorded events to RabbitMQ, at least once.
 *
 * <p>An event is marked published only after the broker confirms it. A crash between the two publishes it
 * again, which is why every consumer is idempotent.
 */
@Component
class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int BATCH = 50;

    private final OutboxRepository events;
    private final RabbitTemplate rabbit;
    private final TransactionTemplate transaction;
    private final Duration confirmTimeout;
    private final Duration retention;

    OutboxRelay(OutboxRepository events, RabbitTemplate rabbit, TransactionTemplate transaction, MeterRegistry metrics,
                @Value("${ticketvault.outbox.confirm-timeout}") Duration confirmTimeout,
                @Value("${ticketvault.outbox.retention}") Duration retention) {
        this.events = events;
        this.rabbit = rabbit;
        this.transaction = transaction;
        this.confirmTimeout = confirmTimeout;
        this.retention = retention;
        Gauge.builder("outbox.pending", events, OutboxRepository::countByPublishedAtIsNull)
                .description("Events recorded but not yet confirmed by RabbitMQ")
                .register(metrics);
    }

    @Scheduled(fixedDelayString = "${ticketvault.outbox.interval}")
    void relay() {
        boolean more = true;
        while (more) {
            more = Boolean.TRUE.equals(transaction.execute(tx -> relayBatch()));
        }
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    void purge() {
        transaction.executeWithoutResult(tx -> events.deletePublishedBefore(Instant.now().minus(retention)));
    }

    /** @return whether a full batch went through, so another may be waiting */
    private boolean relayBatch() {
        List<OutboxEvent> batch = events.lockUnpublished(BATCH);
        // Send everything first and wait afterwards: one round trip per batch instead of one per event.
        Map<OutboxEvent, CorrelationData> sent = new LinkedHashMap<>();
        try {
            for (OutboxEvent event : batch) {
                CorrelationData correlation = new CorrelationData(event.getId().toString());
                rabbit.send(RabbitConfig.EXCHANGE, event.getRoutingKey(), toMessage(event), correlation);
                sent.put(event, correlation);
            }
        } catch (AmqpException e) {
            log.warn("Outbox relay could not reach RabbitMQ, will retry: {}", e.getMessage());
        }

        Instant deadline = Instant.now().plus(confirmTimeout);
        int published = 0;
        for (Map.Entry<OutboxEvent, CorrelationData> entry : sent.entrySet()) {
            if (isConfirmed(entry.getValue(), deadline)) {
                entry.getKey().markPublished(Instant.now());
                published++;
            } else {
                log.warn("Outbox event {} ({}) was not confirmed, will retry",
                        entry.getKey().getId(), entry.getKey().getRoutingKey());
            }
        }
        return published == BATCH;
    }

    private static boolean isConfirmed(CorrelationData correlation, Instant deadline) {
        try {
            long wait = Math.max(0, Duration.between(Instant.now(), deadline).toMillis());
            // The broker also confirms messages that matched no queue, but returns those first.
            return correlation.getFuture().get(wait, TimeUnit.MILLISECONDS).ack() && correlation.getReturned() == null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | TimeoutException e) {
            return false;
        }
    }

    private static Message toMessage(OutboxEvent event) {
        return MessageBuilder.withBody(event.getPayload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(event.getId().toString())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setHeader(CorrelationIdFilter.HEADER, event.getCorrelationId())
                .build();
    }
}
