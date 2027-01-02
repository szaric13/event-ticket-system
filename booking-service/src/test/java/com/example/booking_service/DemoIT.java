package com.example.booking_service;

import com.example.booking_service.controller.DemoController;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DemoIT extends IntegrationTest {

    @Autowired
    JwtDecoder decoder;

    @Test
    void aGuestCanBookAndSeesOnlyTheirOwnBookings() throws Exception {
        String guest = startSession();
        String other = startSession();

        mvc.perform(post("/bookings").header("Authorization", "Bearer " + guest).header("Idempotency-Key", newKey())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"eventId\":1,\"ticketCount\":2}"))
                .andExpect(status().isOk());

        mvc.perform(get("/bookings").header("Authorization", "Bearer " + guest))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/bookings").header("Authorization", "Bearer " + other))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void guestTokensCarryNoPermissions() throws Exception {
        var token = decoder.decode(startSession());

        assertThat(token.getSubject()).startsWith("guest-");
        assertThat(token.getClaims()).containsOnlyKeys("sub", "iat", "exp");
    }

    @Test
    void sessionsAreOffByDefault() {
        new ApplicationContextRunner().withUserConfiguration(DemoController.class)
                .withPropertyValues("ticketvault.jwt-hmac-secret=x", "ticketvault.demo.inventory-url=x")
                .run(context -> assertThat(context).doesNotHaveBean(DemoController.class));
    }

    @Test
    void thePageIsPublic() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(get("/index.html")).andExpect(status().isOk());
    }

    private String startSession() throws Exception {
        String body = mvc.perform(post("/demo/session")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asString();
    }
}
