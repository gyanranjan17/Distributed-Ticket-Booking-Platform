
package com.flashseat.gateway.config;

import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.*;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain security(
            HttpSecurity http,
            @Value("${flashseat.security.enabled:true}") boolean enabled,
            @Value("${FLASHSEAT_METRICS_PASSWORD:}") String metricsPassword
    ) throws Exception {

        http.cors(c -> c.configurationSource(request -> {
            var config = new org.springframework.web.cors.CorsConfiguration();
            config.setAllowedOrigins(java.util.List.of(
                    "http://localhost:3000",
                    "http://192.168.31.244:3000"
            ));
            config.setAllowedMethods(java.util.List.of("GET", "POST", "PATCH", "OPTIONS"));
            config.setAllowedHeaders(java.util.List.of(
                    "Authorization",
                    "Content-Type",
                    "X-Admission-Token",
                    "X-Flashseat-Session"
            ));
            config.setAllowCredentials(true);
            return config;
        }));

        http.csrf(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        if (!enabled) {
            return http.authorizeHttpRequests(a -> a.anyRequest().permitAll()).build();
        }

        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("role");
        roles.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);

        return http.authorizeHttpRequests(a -> a
                // Docker health checks can access this endpoint without credentials.
                .requestMatchers("/actuator/health").permitAll()

                // Prometheus metrics remain protected by Basic authentication.
                .requestMatchers("/actuator/prometheus").access((authentication, context) -> {
                    String expected = "Basic " + Base64.getEncoder().encodeToString(
                            ("metrics:" + metricsPassword).getBytes(java.nio.charset.StandardCharsets.UTF_8));

                    String actual = context.getRequest().getHeader("Authorization");

                    return new org.springframework.security.authorization.AuthorizationDecision(
                            !metricsPassword.isBlank()
                                    && actual != null
                                    && java.security.MessageDigest.isEqual(
                                    expected.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                                    actual.getBytes(java.nio.charset.StandardCharsets.UTF_8)
                            )
                    );
                })

                // Preserve the original API authorization rules.
                .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .requestMatchers(
                        org.springframework.http.HttpMethod.POST,
                        "/api/auth/register",
                        "/api/auth/login",
                        "/api/auth/refresh",
                        "/api/auth/browser/**"
                ).permitAll()
                .requestMatchers(
                        org.springframework.http.HttpMethod.GET,
                        "/api/events/**",
                        "/api/shows/*/seats"
                ).permitAll()
                .requestMatchers("/api/payments/callback").denyAll()
                .requestMatchers("/api/**").authenticated()
                .anyRequest().denyAll()
        ).oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(converter))).build();
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
            name = "flashseat.security.enabled",
            havingValue = "true",
            matchIfMissing = true
    )
    JwtDecoder decoder(@Value("${FLASHSEAT_PUBLIC_KEY}") String key) throws Exception {

        RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(key)));

        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(publicKey).build();

        decoder.setJwtValidator(
                new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer("flashseat"),
                        new JwtClaimValidator<java.util.List<String>>(
                                "aud", a -> a != null && a.contains("flashseat-api")
                        ),
                        new JwtClaimValidator<String>(
                                "sub", s -> s != null && s.matches("[1-9][0-9]{0,17}")
                        )
                )
        );

        return decoder;
    }
}
