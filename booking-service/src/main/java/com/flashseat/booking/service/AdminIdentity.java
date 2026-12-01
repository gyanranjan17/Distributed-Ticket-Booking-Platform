package com.flashseat.booking.service;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

public final class AdminIdentity {
    private AdminIdentity() {}
    public static Long current() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth instanceof JwtAuthenticationToken jwt ? Long.valueOf(jwt.getName()) : null;
    }
    public static void requireOwner(Long owner) {
        Long id = current();
        if (id != null && !id.equals(owner)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your event or show");
        }
    }
}
