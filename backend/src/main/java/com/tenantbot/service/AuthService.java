package com.tenantbot.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
public class AuthService {
    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final SecureRandom random = new SecureRandom();
    private final int lifetimeDays;

    public AuthService(JdbcTemplate jdbc, @Value("${app.session.lifetime-days:7}") int lifetimeDays) {
        this.jdbc = jdbc; this.lifetimeDays = lifetimeDays;
    }

    public record Account(UUID tenantId, String tenantName, String email, String sessionToken, String widgetApiKey) {}
    public record Profile(UUID tenantId, String tenantName, String email) {}

    @Transactional
    public Account register(String workspaceName, String email, String password) {
        String normalizedEmail = email.trim().toLowerCase();
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM tenant_users WHERE LOWER(email)=?", Integer.class, normalizedEmail);
        if (exists != null && exists > 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists");

        UUID tenantId = UUID.randomUUID();
        String widgetKey = randomToken("tb_live_");
        jdbc.update("INSERT INTO tenants(id,name,email,api_key_hash) VALUES (?,?,?,?)",
            tenantId, workspaceName.trim(), normalizedEmail, sha256(widgetKey));
        UUID userId = UUID.randomUUID();
        jdbc.update("INSERT INTO tenant_users(id,tenant_id,email,password_hash,role) VALUES (?,?,?,?, 'OWNER')",
            userId, tenantId, normalizedEmail, passwords.encode(password));
        String session = createSession(userId);
        return new Account(tenantId, workspaceName.trim(), normalizedEmail, session, widgetKey);
    }

    public Account login(String email, String password) {
        String normalizedEmail = email.trim().toLowerCase();
        record UserRow(UUID userId, UUID tenantId, String tenantName, String email, String passwordHash) {}
        List<UserRow> rows = jdbc.query("""
            SELECT u.id AS user_id, t.id AS tenant_id, t.name AS tenant_name, u.email, u.password_hash
            FROM tenant_users u JOIN tenants t ON t.id=u.tenant_id
            WHERE LOWER(u.email)=? AND t.active=TRUE
            """, (rs, n) -> new UserRow(rs.getObject("user_id", UUID.class),
                rs.getObject("tenant_id", UUID.class), rs.getString("tenant_name"),
                rs.getString("email"), rs.getString("password_hash")), normalizedEmail);
        if (rows.isEmpty() || !passwords.matches(password, rows.get(0).passwordHash()))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        UserRow user = rows.get(0);
        return new Account(user.tenantId(), user.tenantName(), user.email(), createSession(user.userId()), null);
    }

    public Profile findProfile(String token) {
        if (token == null || token.isBlank()) return null;
        List<Profile> rows = jdbc.query("""
            SELECT t.id AS tenant_id, t.name AS tenant_name, u.email
            FROM dashboard_sessions s JOIN tenant_users u ON u.id=s.user_id
            JOIN tenants t ON t.id=u.tenant_id
            WHERE s.token_hash=? AND s.expires_at>NOW() AND t.active=TRUE
            """, (rs, n) -> new Profile(rs.getObject("tenant_id", UUID.class),
                rs.getString("tenant_name"), rs.getString("email")), sha256(token));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public UUID findTenantId(String token) {
        Profile p = findProfile(token); return p == null ? null : p.tenantId();
    }

    /** Rotates the public widget credential. The previous key stops working immediately. */
    @Transactional
    public String rotateWidgetApiKey(UUID tenantId) {
        String widgetKey = randomToken("tb_live_");
        int updated = jdbc.update("UPDATE tenants SET api_key_hash=? WHERE id=? AND active=TRUE", sha256(widgetKey), tenantId);
        if (updated != 1) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Workspace not found");
        return widgetKey;
    }

    public void logout(String token) {
        if (token != null && !token.isBlank()) jdbc.update("DELETE FROM dashboard_sessions WHERE token_hash=?", sha256(token));
    }

    private String createSession(UUID userId) {
        jdbc.update("DELETE FROM dashboard_sessions WHERE expires_at<=NOW()");
        String token = randomToken("tb_sess_");
        jdbc.update("INSERT INTO dashboard_sessions(id,user_id,token_hash,expires_at) VALUES (?,?,?,?)",
            UUID.randomUUID(), userId, sha256(token), OffsetDateTime.now().plusDays(lifetimeDays));
        return token;
    }

    private String randomToken(String prefix) {
        byte[] bytes = new byte[32]; random.nextBytes(bytes);
        return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    private String sha256(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
}
