package com.example.event_inventory_service;

import com.example.event_inventory_service.config.RabbitConfig;
import com.example.event_inventory_service.service.ReservationService;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class MessagingIT extends IntegrationTest {

    @Autowired
    RabbitTemplate rabbit;
    @Autowired
    ReservationService reservations;

    @Test
    void duplicateExpiryEventsReturnTicketsOnce() {
        Long event = createEvent(10);
        UUID other = UUID.randomUUID();
        UUID expired = UUID.randomUUID();
        reservations.reserve(other, event, 3);
        reservations.reserve(expired, event, 2);

        String body = "{\"reservationId\":\"%s\",\"eventId\":%d,\"addedLater\":true}".formatted(expired, event);
        publish("booking.expired", body);
        publish("booking.expired", body);
        publish("booking.failed", body);

        await().atMost(Duration.ofSeconds(10)).until(() -> reserved(event) == 3);
        await().during(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5)).until(() -> reserved(event) == 3);
    }

    @Test
    void cancelledBookingsReturnTheirTickets() {
        Long event = createEvent(10);
        UUID id = UUID.randomUUID();
        reservations.reserve(id, event, 4);

        publish("booking.cancelled", "{\"reservationId\":\"%s\",\"eventId\":%d}".formatted(id, event));

        await().atMost(Duration.ofSeconds(10)).until(() -> reserved(event) == 0);
    }

    @Test
    void unprocessableMessagesAreDeadLetteredAndDoNotBlockTheQueue() {
        Long event = createEvent(10);
        UUID id = UUID.randomUUID();
        reservations.reserve(id, event, 2);

        publish("booking.expired", "{\"eventId\":1}");
        publish("booking.expired", "{\"reservationId\":\"%s\",\"eventId\":%d}".formatted(id, event));

        Message dead = rabbit.receive(RabbitConfig.RELEASE_DEAD_LETTER_QUEUE, 10_000);
        assertThat(dead).isNotNull();
        assertThat(new String(dead.getBody(), StandardCharsets.UTF_8)).isEqualTo("{\"eventId\":1}");
        await().atMost(Duration.ofSeconds(10)).until(() -> reserved(event) == 0);
    }

    private void publish(String routingKey, String json) {
        rabbit.send(RabbitConfig.EXCHANGE, routingKey, MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).build());
    }
}
