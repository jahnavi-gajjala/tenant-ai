package com.tenantbot.service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
@Service
public class TenantService {
 private final JdbcTemplate jdbc;
 private final SecureRandom random = new SecureRandom();
 public TenantService(JdbcTemplate jdbc) { this.jdbc = jdbc; }
 public record Created(UUID id, String name, String email, String apiKey) {}
 public Created create(String name, String email) {
  byte[] b = new byte[32]; random.nextBytes(b);
  String key = "tb_live_" + Base64.getUrlEncoder().withoutPadding().encodeToString(b);
  UUID id = UUID.randomUUID();
  jdbc.update("INSERT INTO tenants(id,name,email,api_key_hash) VALUES (?,?,?,?)", id, name, email, hash(key));
  return new Created(id, name, email, key);
 }
 public UUID findActiveTenantIdByApiKey(String key) {
  if (key == null || key.isBlank()) return null;
  List<UUID> ids = jdbc.query("SELECT id FROM tenants WHERE api_key_hash=? AND active=TRUE",
   (rs,n) -> rs.getObject("id", UUID.class), hash(key));
  return ids.isEmpty() ? null : ids.get(0);
 }
 private String hash(String s) {
  try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
  catch (Exception e) { throw new IllegalStateException(e); }
 }
}
