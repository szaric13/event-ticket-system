package com.example.booking_service.config;

import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

@Configuration
@SecurityScheme(name = "bearer", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
public class SecurityConfig {

    @Bean
    SecurityFilterChain publicApi(HttpSecurity http) {
        return stateless(http)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/bookings", "/bookings/**").authenticated()
                        .requestMatchers("/ping").permitAll()
                        .requestMatchers("/", "/index.html", "/demo/**").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/api-docs", "/api-docs/**").permitAll()
                        // Reachable inside the network only; the load balancer does not route /actuator.
                        .requestMatchers("/actuator/**").permitAll()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                .build();
    }

    /**
     * Local development only. Elsewhere set spring.security.oauth2.resourceserver.jwt.issuer-uri; with
     * neither, there is no JwtDecoder and the service refuses to start.
     */
    @Bean
    @ConditionalOnProperty("ticketvault.jwt-hmac-secret")
    JwtDecoder hmacJwtDecoder(@Value("${ticketvault.jwt-hmac-secret}") String secret) {
        return NimbusJwtDecoder
                .withSecretKey(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .build();
    }

    private static HttpSecurity stateless(HttpSecurity http) {
        // CSRF protects cookie sessions; every credential here is an explicit header.
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
    }
}
