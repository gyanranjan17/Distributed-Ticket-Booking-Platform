package com.flashseat.payment.config;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;

public final class Identity {
    private Identity() {
    }

    public static JwtAuthenticationToken token() {
        var a = SecurityContextHolder.getContext().getAuthentication();
        return a instanceof JwtAuthenticationToken j ? j : null;
    }

    public static void requireOwner(Long owner) {
        var j = token();
        if (j != null && !Long.valueOf(j.getName()).equals(owner))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your resource");
    }
}
