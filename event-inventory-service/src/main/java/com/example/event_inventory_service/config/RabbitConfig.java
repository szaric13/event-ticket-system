package com.example.event_inventory_service.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.ContainerCustomizer;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Each consumer owns its queue, so consumers of the same event never compete for one copy. */
@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "booking.events";
    public static final String DEAD_LETTER_EXCHANGE = "booking.events.dlx";
    public static final String RELEASE_QUEUE = "inventory.release-tickets";
    public static final String RELEASE_DEAD_LETTER_QUEUE = RELEASE_QUEUE + ".dlq";

    @Bean
    Declarables bookingEventTopology() {
        TopicExchange exchange = new TopicExchange(EXCHANGE);
        DirectExchange deadLetters = new DirectExchange(DEAD_LETTER_EXCHANGE);
        Queue queue = QueueBuilder.durable(RELEASE_QUEUE)
                .quorum()
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(RELEASE_DEAD_LETTER_QUEUE)
                .build();
        Queue deadLetterQueue = QueueBuilder.durable(RELEASE_DEAD_LETTER_QUEUE).quorum().build();
        Binding expired = BindingBuilder.bind(queue).to(exchange).with("booking.expired");
        Binding failed = BindingBuilder.bind(queue).to(exchange).with("booking.failed");
        Binding cancelled = BindingBuilder.bind(queue).to(exchange).with("booking.cancelled");
        Binding dead = BindingBuilder.bind(deadLetterQueue).to(deadLetters).with(RELEASE_DEAD_LETTER_QUEUE);
        return new Declarables(exchange, deadLetters, queue, deadLetterQueue, expired, failed, cancelled,
                dead);
    }

    @Bean
    JacksonJsonMessageConverter messageConverter() {
        return new JacksonJsonMessageConverter();
    }

    /** Rejected credentials are retried like any other broker outage. By default they stop the whole service. */
    @Bean
    ContainerCustomizer<SimpleMessageListenerContainer> keepRunningWithoutBroker() {
        return container -> container.setPossibleAuthenticationFailureFatal(false);
    }
}
