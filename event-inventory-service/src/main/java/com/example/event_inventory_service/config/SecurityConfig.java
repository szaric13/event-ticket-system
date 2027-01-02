package com.example.event_inventory_service.config;

import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.util.Assert;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

@Configuration
@SecurityScheme(name = "bearer", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
public class SecurityConfig {

    @Bean
    @Order(1)
    SecurityFilterChain internalApi(HttpSecurity http, @Value("${ticketvault.internal-token}") String token) {
        Assert.isTrue(token.length() >= 32, "ticketvault.internal-token must be at least 32 characters");
        return stateless(http)
                .securityMatcher("/internal/**")
                .addFilterBefore(new InternalTokenFilter(token), UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth.anyRequest().hasRole("INTERNAL"))
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain publicApi(HttpSecurity http) {
        return stateless(http)
                .cors(cors -> cors.configurationSource(anyoneMayReadEvents()))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/events", "/events/*").permitAll()
                        // Any method: uptime monitors usually send HEAD.
                        .requestMatchers("/ping").permitAll()
                        .requestMatchers(HttpMethod.POST, "/events").hasAuthority("SCOPE_events:write")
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

    /** Events are public, so pages on any site may read them. Writing from another site stays blocked. */
    private static CorsConfigurationSource anyoneMayReadEvents() {
        CorsConfiguration readOnly = new CorsConfiguration();
        readOnly.addAllowedOrigin(CorsConfiguration.ALL);
        readOnly.addAllowedMethod(HttpMethod.GET);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/events/**", readOnly);
        return source;
    }

    private static HttpSecurity stateless(HttpSecurity http) {
        // CSRF protects cookie sessions; every credential here is an explicit header.
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
    }
}
