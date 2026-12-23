package com.example.event_inventory_service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/** Starts one set of real dependencies and one application context for all integration tests. */
@SpringBootTest(properties = {
        "ticketvault.internal-token=" + IntegrationTest.INTERNAL_TOKEN,
        "ticketvault.jwt-hmac-secret=test-secret-test-secret-test-secret",
        "spring.rabbitmq.listener.simple.retry.initial-interval=20ms"
})
@AutoConfigureMockMvc
abstract class IntegrationTest {

    static final String INTERNAL_TOKEN = "test-internal-token-0123456789-0123456789";

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = new GenericContainer<>("valkey/valkey:8-alpine").withExposedPorts(6379);

    @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.2-management-alpine");

    static {
        // Never stopped here: Testcontainers' reaper removes them when the JVM exits.
        POSTGRES.start();
        REDIS.start();
        RABBIT.start();
    }

    @Autowired
    JdbcClient jdbc;

    Long createEvent(int capacity) {
        return jdbc.sql("INSERT INTO events (name, capacity) VALUES ('Concert', :capacity) RETURNING id")
                .param("capacity", capacity).query(Long.class).single();
    }

    int reserved(Long eventId) {
        return jdbc.sql("SELECT reserved FROM events WHERE id = :id").param("id", eventId)
                .query(Integer.class).single();
    }

    int heldTickets(Long eventId) {
        return jdbc.sql("SELECT coalesce(sum(quantity), 0) FROM reservations WHERE event_id = :id AND status = 'HELD'")
                .param("id", eventId).query(Integer.class).single();
    }
}
