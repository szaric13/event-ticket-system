package com.example.event_inventory_service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ApiIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void creatingAnEventIgnoresAClientSuppliedId() throws Exception {
        Long existing = createEvent(10);

        mvc.perform(createEventRequest("{\"id\":%d,\"name\":\"Hijack\",\"capacity\":99}".formatted(existing)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.availableTickets").value(99));

        mvc.perform(get("/events/" + existing))
                .andExpect(jsonPath("$.name").value("Concert"))
                .andExpect(jsonPath("$.capacity").value(10));
    }

    @Test
    void creatingAnEventNeedsTheRightScope() throws Exception {
        String body = "{\"name\":\"A\",\"capacity\":1}";
        mvc.perform(post("/events").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/events").with(jwt()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidInputIsExplained() throws Exception {
        mvc.perform(createEventRequest("{\"name\":\" \",\"capacity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.name").exists())
                .andExpect(jsonPath("$.fields.capacity").exists());
        mvc.perform(get("/events?size=100000")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.size").exists());
        mvc.perform(get("/events/9999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EVENT_NOT_FOUND"));
    }

    @Test
    void negativeQuantitiesCannotCreateTickets() throws Exception {
        Long event = createEvent(10);
        mvc.perform(reserveRequest(event, -50, INTERNAL_TOKEN)).andExpect(status().isBadRequest());
        assertThat(reserved(event)).isZero();
    }

    @Test
    void reservingIsForInternalCallersOnly() throws Exception {
        Long event = createEvent(10);
        mvc.perform(reserveRequest(event, 1, "wrong")).andExpect(status().isUnauthorized());
        mvc.perform(reserveRequest(event, 1, "wrong").with(jwt())).andExpect(status().isForbidden());
        mvc.perform(reserveRequest(event, 1, INTERNAL_TOKEN)).andExpect(status().isNoContent());
        mvc.perform(reserveRequest(event, 10, INTERNAL_TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SOLD_OUT"));
        mvc.perform(reserveRequest(9_999_999L, 1, INTERNAL_TOKEN)).andExpect(status().isNotFound());
    }

    @Test
    void echoesSafeCorrelationIdsAndReplacesUnsafeOnes() throws Exception {
        mvc.perform(get("/ping").header("X-Correlation-Id", "abc-123"))
                .andExpect(header().string("X-Correlation-Id", "abc-123"));
        String replaced = mvc.perform(get("/ping").header("X-Correlation-Id", "bad\nvalue"))
                .andReturn().getResponse().getHeader("X-Correlation-Id");
        assertThat(UUID.fromString(replaced)).isNotNull();
    }

    @Test
    void otherSitesMayReadEventsButNotCreateThem() throws Exception {
        mvc.perform(get("/events").header("Origin", "https://demo.example")).andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "*"));
        mvc.perform(createEventRequest("{\"name\":\"Gig\",\"capacity\":1}").header("Origin", "https://demo.example"))
                .andExpect(status().isForbidden());
    }

    @Test
    void operationalEndpointsWork() throws Exception {
        mvc.perform(head("/ping")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/env")).andExpect(status().isNotFound());
        mvc.perform(get("/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/events']").exists());
    }

    private static MockHttpServletRequestBuilder createEventRequest(String body) {
        return post("/events").contentType(MediaType.APPLICATION_JSON).content(body)
                .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_events:write")));
    }

    private static MockHttpServletRequestBuilder reserveRequest(Long event, int quantity, String token) {
        return put("/internal/reservations/" + UUID.randomUUID())
                .header("X-Internal-Token", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventId\":%d,\"quantity\":%d}".formatted(event, quantity));
    }
}
