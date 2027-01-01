package com.aurora.auth.repository;

import com.aurora.auth.social.SocialUserInfo;
import java.sql.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {
    private static final int EMAIL_TYPE = 1;
    private final JdbcTemplate db;

    public AccountRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Account(long id, boolean disabled) {}
    public record Credentials(Account account, String passwordHash) {}

    public Optional<Credentials> passwordAccount(String username) {
        return db.query("""
                SELECT a.id, a.password, i.is_disable FROM t_user_auth a
                JOIN t_user_info i ON i.id = a.user_info_id
                WHERE a.login_type = ? AND a.username = ?
                """, (rs, row) -> new Credentials(account(rs), rs.getString("password")), EMAIL_TYPE, username)
                .stream().findFirst();
    }

    public Optional<String> activePassword(long authId) {
        return db.query("""
                SELECT a.password FROM t_user_auth a JOIN t_user_info i ON i.id = a.user_info_id
                WHERE a.id = ? AND a.login_type = ? AND i.is_disable = 0
                """, (rs, row) -> rs.getString(1), authId, EMAIL_TYPE).stream().findFirst();
    }

    public Optional<Account> findSocial(SocialUserInfo identity) {
        return db.query("""
                SELECT a.id, i.is_disable FROM t_user_social s
                JOIN t_user_auth a ON a.id = s.auth_id
                JOIN t_user_info i ON i.id = a.user_info_id
                WHERE s.provider = ? AND s.subject_id = ?
                """, (rs, row) -> account(rs), identity.provider(), identity.subject()).stream().findFirst();
    }

    private static Account account(ResultSet row) throws SQLException {
        return new Account(row.getLong("id"), row.getBoolean("is_disable"));
    }

    public List<String> providers(long authId) {
        return db.queryForList("SELECT provider FROM t_user_social WHERE auth_id = ?", String.class, authId);
    }

    public long createUser(String nickname, String username, int loginType) {
        long info = insert("INSERT INTO t_user_info(nickname, create_time) VALUES (?, NOW())", nickname);
        long auth = insert("""
                INSERT INTO t_user_auth(user_info_id, username, password, login_type, create_time)
                VALUES (?, ?, '!', ?, NOW())
                """, info, username, loginType);
        int roles = db.update("""
                INSERT INTO t_user_role(user_id, role_id)
                SELECT ?, id FROM t_role WHERE role_name = 'user' AND is_disable = 0
                """, info);
        if (roles != 1) throw new IllegalStateException("Expected exactly one active user role");
        return auth;
    }

    private long insert(String sql, Object... values) {
        var keys = new GeneratedKeyHolder();
        db.update(connection -> {
            var statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            return statement;
        }, keys);
        return Objects.requireNonNull(keys.getKey()).longValue();
    }

    public void bind(long authId, SocialUserInfo identity) {
        db.update("INSERT INTO t_user_social(provider, subject_id, auth_id) VALUES (?, ?, ?)",
                identity.provider(), identity.subject(), authId);
    }

    public void unbind(long authId, String provider) {
        db.update("DELETE FROM t_user_social WHERE auth_id = ? AND provider = ?", authId, provider);
    }

    public void recordLogin(long authId, java.time.Instant time, String ip) {
        db.update("UPDATE t_user_auth SET last_login_time = ?, ip_address = ? WHERE id = ?",
                Timestamp.from(time), ip, authId);
    }
}
