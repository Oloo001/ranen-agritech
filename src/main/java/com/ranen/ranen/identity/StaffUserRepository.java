package com.ranen.ranen.identity;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class StaffUserRepository {

    public record Login(String username, String passwordHash, String role, boolean enabled) {
    }

    private final JdbcClient jdbc;

    public StaffUserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Login> findLogin(String username) {
        return jdbc.sql("SELECT username, password_hash, role, enabled FROM staff_users WHERE username = :u")
                .param("u", username)
                .query((rs, n) -> new Login(rs.getString("username"), rs.getString("password_hash"),
                        rs.getString("role"), rs.getBoolean("enabled")))
                .optional();
    }

    public List<StaffUser> list() {
        return jdbc.sql("""
                SELECT username, role, enabled,
                       to_char(created_at AT TIME ZONE 'Africa/Nairobi', 'YYYY-MM-DD HH24:MI') AS created
                FROM staff_users ORDER BY username
                """)
                .query((rs, n) -> new StaffUser(rs.getString("username"), rs.getString("role"),
                        rs.getBoolean("enabled"), rs.getString("created")))
                .list();
    }

    public int count() {
        return jdbc.sql("SELECT COUNT(*) FROM staff_users").query(Integer.class).single();
    }

    public boolean create(String username, String passwordHash, String role) {
        try {
            return jdbc.sql("INSERT INTO staff_users (username, password_hash, role) VALUES (:u, :h, :r)")
                    .param("u", username)
                    .param("h", passwordHash)
                    .param("r", role)
                    .update() == 1;
        } catch (DataIntegrityViolationException e) {
            return false;   // duplicate or invalid
        }
    }

    // Never leaves the system without an enabled admin.
    public boolean setEnabled(String username, boolean enabled) {
        return jdbc.sql("""
                UPDATE staff_users SET enabled = :enabled
                WHERE username = :u
                  AND (:enabled
                       OR role <> 'ADMIN'
                       OR EXISTS (SELECT 1 FROM staff_users o
                                  WHERE o.role = 'ADMIN' AND o.enabled AND o.username <> :u))
                """)
                .param("enabled", enabled)
                .param("u", username)
                .update() == 1;
    }

    public boolean setPassword(String username, String passwordHash) {
        return jdbc.sql("UPDATE staff_users SET password_hash = :h WHERE username = :u")
                .param("h", passwordHash)
                .param("u", username)
                .update() == 1;
    }
}
