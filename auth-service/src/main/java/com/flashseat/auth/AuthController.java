package com.flashseat.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.security.*;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.*;
import java.nio.charset.StandardCharsets;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final JdbcTemplate db;
    private final RSAPrivateKey key;
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(12);
    private final SecureRandom random = new SecureRandom();
    private final String dummy = bcrypt.encode("unused-dummy-password");

    public AuthController(JdbcTemplate db, @Value("${FLASHSEAT_PRIVATE_KEY}") String encoded) throws Exception {
        this.db = db;
        key = (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(encoded)));
    }

    public record Credentials(@NotBlank @Email @Size(max = 254) String email,
                              @NotBlank @Size(min = 8, max = 72) String password) {
    }

    public record Refresh(@NotBlank @Size(max = 128) String refreshToken) {
    }

    public record Tokens(long userId, String accessToken, String refreshToken, long expiresIn) {
    }

    private record User(long id, String hash, String role) {
    }

    private User user(String email) {
        return db.query("SELECT id,password_hash,role FROM auth_users WHERE email=?", (r, n) -> new User(r.getLong(1), r.getString(2), r.getString(3)), email).stream().findFirst().orElse(null);
    }

    private String email(Credentials c) {
        return c.email().strip().toLowerCase(Locale.ROOT);
    }

    private void checkPassword(Credentials c) {
        if (c.password().getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password exceeds 72 UTF-8 bytes");
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Tokens register(@Valid @RequestBody Credentials c) {
        checkPassword(c);
        try {
            db.update("INSERT INTO auth_users(email,password_hash,role) VALUES (?,?,'USER')", email(c), bcrypt.encode(c.password()));
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        return issue(user(email(c)));
    }

    @PostMapping("/login")
    @Transactional
    public Tokens login(@Valid @RequestBody Credentials c) {
        checkPassword(c);
        User u = user(email(c));
        boolean match = bcrypt.matches(c.password(), u == null ? dummy : u.hash());
        if (u == null || !match) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        return issue(u);
    }

    @PostMapping("/refresh")
    @Transactional
    public Tokens refresh(@Valid @RequestBody Refresh request) {
        var ids = db.query("DELETE FROM refresh_tokens WHERE token_hash=? AND expires_at>now() RETURNING user_id", (r, n) -> r.getLong(1), hash(request.refreshToken()));
        if (ids.isEmpty()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid refresh token");
        User u = db.queryForObject("SELECT id,password_hash,role FROM auth_users WHERE id=?", (r, n) -> new User(r.getLong(1), r.getString(2), r.getString(3)), ids.getFirst());
        return issue(u);
    }

    public record BrowserTokens(long userId, String accessToken, long expiresIn) {}

    private BrowserTokens browser(Tokens tokens, jakarta.servlet.http.HttpServletResponse response) {
        cookie(response, tokens.refreshToken(), 604800);
        return new BrowserTokens(tokens.userId(), tokens.accessToken(), tokens.expiresIn());
    }

    @Value("${flashseat.cookie.secure:true}")
    private boolean secureCookie;

    private void cookie(jakarta.servlet.http.HttpServletResponse response, String value, long age) {
        response.addHeader("Set-Cookie", org.springframework.http.ResponseCookie.from("flashseat_refresh", value)
                .httpOnly(true).secure(secureCookie).sameSite("Strict").path("/api/auth/browser").maxAge(age).build().toString());
    }

    private void browserGuard(String marker) {
        if (!"1".equals(marker)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @PostMapping("/browser/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public BrowserTokens browserRegister(@Valid @RequestBody Credentials c, @RequestHeader("X-Flashseat-Session") String marker, jakarta.servlet.http.HttpServletResponse response) {
        browserGuard(marker);
        return browser(register(c), response);
    }

    @PostMapping("/browser/login")
    @Transactional
    public BrowserTokens browserLogin(@Valid @RequestBody Credentials c, @RequestHeader("X-Flashseat-Session") String marker, jakarta.servlet.http.HttpServletResponse response) {
        browserGuard(marker);
        return browser(login(c), response);
    }

    @PostMapping("/browser/refresh")
    @Transactional
    public BrowserTokens browserRefresh(@CookieValue(name="flashseat_refresh", required=false) String token, @RequestHeader("X-Flashseat-Session") String marker, jakarta.servlet.http.HttpServletResponse response) {
        browserGuard(marker);
        if (token == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return browser(refresh(new Refresh(token)), response);
    }

    @PostMapping("/browser/logout")
    @Transactional
    public void browserLogout(@CookieValue(name="flashseat_refresh", required=false) String token, @RequestHeader("X-Flashseat-Session") String marker, jakarta.servlet.http.HttpServletResponse response) {
        browserGuard(marker);
        if (token != null) db.update("DELETE FROM refresh_tokens WHERE token_hash=?", hash(token));
        cookie(response, "", 0);
    }

    private Tokens issue(User u) {
        Instant now = Instant.now();
        try {
            var claims = new JWTClaimsSet.Builder().issuer("flashseat").audience("flashseat-api").subject(Long.toString(u.id())).claim("role", List.of(u.role())).issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(900))).jwtID(UUID.randomUUID().toString()).build();
            var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
            jwt.sign(new RSASSASigner(key));
            byte[] bytes = new byte[32];
            random.nextBytes(bytes);
            String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            db.update("INSERT INTO refresh_tokens(token_hash,user_id,expires_at) VALUES (?,?,now()+interval '7 days')", hash(refresh), u.id());
            return new Tokens(u.id(), jwt.serialize(), refresh, 900);
        } catch (JOSEException e) {
            throw new IllegalStateException("Token signing failed", e);
        }
    }

    private String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
