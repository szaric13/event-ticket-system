package com.example.booking_service.controller;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Lets visitors of the demo page book without an account. Each call creates a new guest who can manage
 * only their own bookings: the token has no scopes. Off unless {@code ticketvault.demo.enabled} is set.
 */
@Hidden
@RestController
@ConditionalOnProperty("ticketvault.demo.enabled")
public class DemoController {

    private static final Duration SESSION = Duration.ofHours(1);

    /** @param inventoryUrl where the visitor's browser, not this service, reaches Inventory */
    public record Session(String token, Instant expiresAt, String inventoryUrl) {
    }

    private final JwtEncoder tokens;
    private final String inventoryUrl;

    public DemoController(@Value("${ticketvault.jwt-hmac-secret}") String secret,
                          @Value("${ticketvault.demo.inventory-url}") String inventoryUrl) {
        this.tokens = NimbusJwtEncoder
                .withSecretKey(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")).build();
        this.inventoryUrl = inventoryUrl;
    }

    @PostMapping("/demo/session")
    public Session start() {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(SESSION);
        JwtClaimsSet guest = JwtClaimsSet.builder()
                .subject("guest-" + UUID.randomUUID()).issuedAt(now).expiresAt(expiresAt).build();
        String token = tokens.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), guest)).getTokenValue();
        return new Session(token, expiresAt, inventoryUrl);
    }
}
