package com.asset.summary.repository;

import com.asset.summary.domain.UserAccount;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 登录账号读写。
 */
@Repository
public class UserRepository {

    private static final String COLUMNS = """
            SELECT id, username, password_hash, display_name, enabled,
                   must_change_password, last_login_at
              FROM app_user
            """;

    private static final RowMapper<UserAccount> MAPPER = (rs, i) -> new UserAccount(
            rs.getLong("id"),
            rs.getString("username"),
            rs.getString("password_hash"),
            rs.getString("display_name"),
            rs.getInt("enabled") == 1,
            rs.getInt("must_change_password") == 1,
            rs.getString("last_login_at"));

    private final JdbcTemplate jdbc;

    public UserRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UserAccount> findByUsername(String username) {
        List<UserAccount> list = jdbc.query(COLUMNS + " WHERE username = ?", MAPPER, username);
        return list.stream().findFirst();
    }

    public boolean existsAny() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM app_user", Integer.class);
        return count != null && count > 0;
    }

    public void insert(String username, String passwordHash, String displayName,
                       boolean mustChangePassword, String now) {
        jdbc.update("""
                INSERT INTO app_user (username, password_hash, display_name, enabled,
                                      must_change_password, created_at, updated_at)
                VALUES (?, ?, ?, 1, ?, ?, ?)
                """, username, passwordHash, displayName, mustChangePassword ? 1 : 0, now, now);
    }

    public void updatePassword(long id, String passwordHash, String now) {
        jdbc.update("""
                UPDATE app_user
                   SET password_hash = ?, must_change_password = 0, updated_at = ?
                 WHERE id = ?
                """, passwordHash, now, id);
    }

    public void markLogin(long id, String ip, String now) {
        jdbc.update("UPDATE app_user SET last_login_at = ?, last_login_ip = ? WHERE id = ?",
                now, ip, id);
    }

    /** 兜底：仅在用 --app.security.reset-password=xxx 启动时调用 */
    public int resetPassword(String username, String passwordHash, String now) {
        return jdbc.update("""
                UPDATE app_user SET password_hash = ?, must_change_password = 0, updated_at = ?
                 WHERE username = ?
                """, passwordHash, now, username);
    }
}
