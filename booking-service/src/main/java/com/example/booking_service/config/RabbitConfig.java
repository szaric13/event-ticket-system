package com.example.booking_service.config;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The publisher owns the exchange only. Consumers declare their own queues, so it need not know them. */
@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "booking.events";

    @Bean
    TopicExchange bookingEvents() {
        return new TopicExchange(EXCHANGE);
    }
}
