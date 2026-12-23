package com.example.booking_service.inventory;

import com.example.booking_service.config.CorrelationIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Map;
import java.util.UUID;

@Component
public class InventoryClient {

    /** Inventory gave a definite no. */
    public static class RefusedException extends RuntimeException {

        private final String code;

        public RefusedException(String code) {
            super(code);
            this.code = code;
        }

        public String getCode() {
            return code;
        }
    }

    /** The outcome is unknown: the tickets may or may not be held. */
    public static class UnavailableException extends RuntimeException {

        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(InventoryClient.class);
    private static final int ATTEMPTS = 2;

    private final RestClient http;

    public InventoryClient(RestClient.Builder builder,
                           @Value("${ticketvault.inventory.url}") String url,
                           @Value("${ticketvault.internal-token}") String token) {
        this.http = builder.baseUrl(url).defaultHeader("X-Internal-Token", token).build();
    }

    /** Holds tickets under {@code reservationId}. Retrying is safe because Inventory recognises the id. */
    public void reserve(UUID reservationId, Long eventId, int quantity) {
        for (int attempt = 1; ; attempt++) {
            try {
                http.put().uri("/internal/reservations/{id}", reservationId)
                        .headers(h -> h.set(CorrelationIdFilter.HEADER, MDC.get(CorrelationIdFilter.MDC_KEY)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("eventId", eventId, "quantity", quantity))
                        .retrieve()
                        .toBodilessEntity();
                return;
            } catch (HttpClientErrorException.Conflict | HttpClientErrorException.NotFound e) {
                String code = codeOf(e);
                if (code == null) {
                    // Not Inventory's answer, for example a proxy's 404. It proves nothing about the tickets.
                    throw new UnavailableException(e);
                }
                throw new RefusedException(code);
            } catch (RestClientException e) {
                log.warn("Inventory call {}/{} failed: {}", attempt, ATTEMPTS, e.getMessage());
                if (attempt == ATTEMPTS) {
                    throw new UnavailableException(e);
                }
            }
        }
    }

    private static String codeOf(HttpClientErrorException e) {
        try {
            ProblemDetail problem = e.getResponseBodyAs(ProblemDetail.class);
            Object code = problem == null || problem.getProperties() == null ? null : problem.getProperties().get("code");
            return code == null ? null : code.toString();
        } catch (RuntimeException unreadable) {
            return null;
        }
    }
}
