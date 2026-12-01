package com.flashseat.gateway;

import jakarta.servlet.http.HttpServletRequest;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.net.http.HttpRequest;

import org.springframework.http.HttpHeaders;

@RestController
public class ProxyController {
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    @Value("${AUTH_SERVICE_URL:http://localhost:8083}")
    String auth;
    @Value("${BOOKING_SERVICE_URL:http://localhost:8082}")
    String booking;
    @Value("${PAYMENT_SERVICE_URL:http://localhost:8081}")
    String payment;

    @RequestMapping({"/api/admin/**", "/api/auth/**", "/api/events/**", "/api/shows/**", "/api/seats", "/api/bookings/**", "/api/payments/**"})
    public ResponseEntity<byte[]> proxy(HttpServletRequest req, @RequestBody(required = false) byte[] body) {
        String path = req.getRequestURI();
        String base = path.startsWith("/api/auth/") ? auth : path.startsWith("/api/payments") ? payment : booking;
        if (path.contains("%") || path.contains("..") || path.contains(";") || path.contains("//"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        try {
            var builder = HttpRequest.newBuilder(URI.create(base + path + (req.getQueryString() == null ? "" : "?" + req.getQueryString()))).timeout(Duration.ofSeconds(15));
            for (String name : new String[]{"Authorization", "Content-Type", "Accept", "X-Admission-Token", "Cookie", "X-Flashseat-Session"}) {
                if (name.equals("Cookie") && !path.startsWith("/api/auth/browser/")) continue;
                String v = req.getHeader(name);
                if (v != null) builder.header(name, v);
            }
            var response = client.send(builder.method(req.getMethod(), body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.ofByteArray());
            HttpHeaders headers = new HttpHeaders();
            response.headers().firstValue("Content-Type").ifPresent(v -> headers.set("Content-Type", v));
            response.headers().firstValue("WWW-Authenticate").ifPresent(v -> headers.set("WWW-Authenticate", v));
            response.headers().allValues("Set-Cookie").forEach(v -> headers.add("Set-Cookie", v));
            return ResponseEntity.status(response.statusCode()).headers(headers).body(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        } catch (java.io.IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
    }
}

