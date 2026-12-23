package com.example.event_inventory_service;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class BrokerRejectionIT extends IntegrationTest {

    /** Hosted brokers revoke credentials when an idle instance is deleted. Selling must go on. */
    @Test
    void startsAndServesRequestsWhenTheBrokerRejectsItsCredentials() {
        try (var context = new SpringApplicationBuilder(EventInventoryServiceApplication.class).run(
                "--server.port=0",
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--spring.rabbitmq.host=" + RABBIT.getHost(),
                "--spring.rabbitmq.port=" + RABBIT.getAmqpPort(),
                "--spring.rabbitmq.password=revoked",
                "--ticketvault.internal-token=0123456789012345678901234567890123456789",
                "--ticketvault.jwt-hmac-secret=0123456789012345678901234567890123456789")) {
            var api = RestClient.create("http://localhost:" + context.getEnvironment().getProperty("local.server.port"));

            assertThat(api.get().uri("/events").retrieve().toBodilessEntity().getStatusCode().value()).isEqualTo(200);
            assertThat(api.get().uri("/actuator/health/readiness").retrieve().toBodilessEntity()
                    .getStatusCode().value()).isEqualTo(200);
        }
    }
}
