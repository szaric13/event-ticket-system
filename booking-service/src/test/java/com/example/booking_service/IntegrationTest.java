package com.example.booking_service;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Starts one set of real dependencies and one application context for all integration tests. */
@SpringBootTest(properties = {
        "ticketvault.internal-token=test-internal-token-0123456789-0123456789",
        "ticketvault.jwt-hmac-secret=test-secret-test-secret-test-secret",
        "ticketvault.demo.enabled=true",
        "ticketvault.booking.sweep-interval=100ms",
        "ticketvault.outbox.interval=100ms",
        "ticketvault.outbox.confirm-timeout=1s",
        "spring.http.clients.read-timeout=300ms"
})
@AutoConfigureMockMvc
@Import(IntegrationTest.EventCollector.class)
abstract class IntegrationTest {

    static final InventoryStub INVENTORY = new InventoryStub();

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.2-management-alpine");

    static {
        // Never stopped here: Testcontainers' reaper removes them when the JVM exits.
        POSTGRES.start();
        RABBIT.start();
    }

    @DynamicPropertySource
    static void inventoryUrl(DynamicPropertyRegistry registry) {
        registry.add("ticketvault.inventory.url", INVENTORY::url);
    }

    @Autowired
    JdbcClient jdbc;
    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    EventCollector published;

    @BeforeEach
    void resetInventory() {
        INVENTORY.willReply();
    }

    ResultActions create(String user, String key, long eventId, int count) throws Exception {
        return mvc.perform(post("/bookings").with(jwt().jwt(j -> j.subject(user)))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventId\":%d,\"ticketCount\":%d}".formatted(eventId, count)));
    }

    ResultActions confirm(String user, long id) throws Exception {
        return mvc.perform(post("/bookings/" + id + "/confirm").with(jwt().jwt(j -> j.subject(user))));
    }

    ResultActions cancel(String user, long id) throws Exception {
        return mvc.perform(post("/bookings/" + id + "/cancel").with(jwt().jwt(j -> j.subject(user))));
    }

    long createPending(String user) throws Exception {
        return idOf(create(user, newKey(), 1, 2).andReturn());
    }

    long idOf(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    String statusOf(long id) {
        return jdbc.sql("SELECT status FROM bookings WHERE id = :id").param("id", id).query(String.class).single();
    }

    void makeOverdue(long id) {
        jdbc.sql("UPDATE bookings SET expires_at = now() - interval '1 second' WHERE id = :id").param("id", id).update();
    }

    /** Event types recorded for a booking, whether or not they were published yet. */
    List<String> recordedEvents(long id) {
        return jdbc.sql("SELECT routing_key FROM outbox_events WHERE (payload::json ->> 'bookingId')::bigint = :id")
                .param("id", id).query(String.class).list();
    }

    static String newKey() {
        return UUID.randomUUID().toString();
    }

    record Received(String type, long bookingId, String reservationId, String correlationId) {
    }

    /** Subscribes to every booking event, as a consumer would. */
    @TestConfiguration
    static class EventCollector {

        private final List<Received> events = new CopyOnWriteArrayList<>();
        private final JsonMapper json = new JsonMapper();

        @Bean
        Queue testQueue() {
            return new Queue("test.booking-events");
        }

        @Bean
        Binding testBinding(Queue testQueue, TopicExchange bookingEvents) {
            return BindingBuilder.bind(testQueue).to(bookingEvents).with("booking.#");
        }

        @RabbitListener(queues = "test.booking-events")
        void collect(Message message) {
            JsonNode body = json.readTree(message.getBody());
            events.add(new Received(body.get("type").asString(), body.get("bookingId").asLong(),
                    body.get("reservationId").asString(),
                    message.getMessageProperties().getHeader("X-Correlation-Id")));
        }

        List<Received> of(long bookingId) {
            return events.stream().filter(e -> e.bookingId() == bookingId).toList();
        }
    }
}
