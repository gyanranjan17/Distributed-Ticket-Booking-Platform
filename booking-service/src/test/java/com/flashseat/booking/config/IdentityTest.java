package com.flashseat.booking.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class IdentityTest {
    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsDifferentOwner() {
        var jwt = Jwt.withTokenValue("test").header("alg", "RS256").subject("123").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        assertDoesNotThrow(() -> Identity.requireOwner(123L));
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> Identity.requireOwner(124L)).getStatusCode().value());
    }
}
