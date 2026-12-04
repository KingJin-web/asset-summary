package com.asset.summary.repository;

import com.asset.summary.domain.Account;
import com.asset.summary.domain.Category;
import com.asset.summary.domain.Nature;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public class AccountRepository {

    private static final String BASE_COLUMNS = """
            SELECT a.id, a.name, a.category, a.nature, a.sort_no, a.enabled, a.remark,
                   (SELECT COUNT(*) FROM asset_record r WHERE r.account_id = a.id) AS used_months
            FROM asset_account a
            """;

    private static final RowMapper<Account> MAPPER = (rs, i) -> new Account(
            rs.getLong("id"),
            rs.getString("name"),
            rs.getString("category"),
            Category.labelOf(rs.getString("category")),
            rs.getString("nature"),
            Nature.of(rs.getString("nature")).label(),
            rs.getInt("sort_no"),
            rs.getInt("enabled") == 1,
            rs.getString("remark"),
            rs.getInt("used_months"));

    private final JdbcTemplate jdbc;

    public AccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Account> findAll() {
        return jdbc.query(BASE_COLUMNS + " ORDER BY a.sort_no, a.id", MAPPER);
    }

    public Optional<Account> findById(Long id) {
        List<Account> list = jdbc.query(BASE_COLUMNS + " WHERE a.id = ?", MAPPER, id);
        return list.stream().findFirst();
    }

    public boolean existsName(String name, Long excludeId) {
        String sql = "SELECT COUNT(*) FROM asset_account WHERE name = ?" + (excludeId == null ? "" : " AND id <> ?");
        Integer count = excludeId == null
                ? jdbc.queryForObject(sql, Integer.class, name)
                : jdbc.queryForObject(sql, Integer.class, name, excludeId);
        return count != null && count > 0;
    }

    public long insert(String name, String category, String nature, int sortNo, boolean enabled, String remark) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO asset_account(name, category, nature, sort_no, enabled, remark, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, name);
            ps.setString(2, category);
            ps.setString(3, nature);
            ps.setInt(4, sortNo);
            ps.setInt(5, enabled ? 1 : 0);
            ps.setString(6, remark);
            ps.setString(7, LocalDateTime.now().toString());
            ps.setString(8, LocalDateTime.now().toString());
            return ps;
        }, keyHolder);
        Number key = keyHolder.getKey();
        return key == null ? 0L : key.longValue();
    }

    public void update(Long id, String name, String category, String nature, int sortNo,
                       boolean enabled, String remark) {
        jdbc.update("""
                UPDATE asset_account
                   SET name = ?, category = ?, nature = ?, sort_no = ?, enabled = ?, remark = ?, updated_at = ?
                 WHERE id = ?
                """, name, category, nature, sortNo, enabled ? 1 : 0, remark,
                LocalDateTime.now().toString(), id);
    }

    public void delete(Long id) {
        jdbc.update("DELETE FROM asset_account WHERE id = ?", id);
    }

    public int countRecords(Long accountId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM asset_record WHERE account_id = ?", Integer.class, accountId);
        return count == null ? 0 : count;
    }

    public int countAll() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM asset_account", Integer.class);
        return count == null ? 0 : count;
    }
}
