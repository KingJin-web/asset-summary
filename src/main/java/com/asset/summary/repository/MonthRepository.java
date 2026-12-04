package com.asset.summary.repository;

import com.asset.summary.domain.Category;
import com.asset.summary.domain.Money;
import com.asset.summary.domain.Nature;
import com.asset.summary.domain.RecordItem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
public class MonthRepository {

    /** 月度列表：总额按科目性质实时汇总，避免冗余字段不一致 */
    private static final String SUMMARY_SELECT = """
            SELECT m.id, m.month_key, m.snapshot_date, m.remark,
                   COALESCE(SUM(CASE WHEN a.nature = 'ASSET'     THEN r.amount ELSE 0 END), 0) AS total_asset,
                   COALESCE(SUM(CASE WHEN a.nature = 'LIABILITY' THEN r.amount ELSE 0 END), 0) AS total_liability,
                   COALESCE(SUM(CASE WHEN a.nature = 'VIRTUAL'   THEN r.amount ELSE 0 END), 0) AS total_virtual,
                   COUNT(r.id) AS record_count
            FROM asset_month m
            LEFT JOIN asset_record r ON r.month_id = m.id
            LEFT JOIN asset_account a ON a.id = r.account_id
            """;

    private static final String SUMMARY_SQL = SUMMARY_SELECT + """
            GROUP BY m.id, m.month_key, m.snapshot_date, m.remark
            ORDER BY m.month_key
            """;

    private static final RowMapper<RawMonth> SUMMARY_MAPPER = (rs, i) -> new RawMonth(
            rs.getLong("id"),
            rs.getString("month_key"),
            rs.getString("snapshot_date"),
            rs.getString("remark"),
            Money.nz(rs.getBigDecimal("total_asset")),
            Money.nz(rs.getBigDecimal("total_liability")),
            Money.nz(rs.getBigDecimal("total_virtual")),
            rs.getInt("record_count"));

    private static final RowMapper<RecordItem> RECORD_MAPPER = (rs, i) -> new RecordItem(
            rs.getLong("account_id"),
            rs.getString("name"),
            rs.getString("category"),
            Category.labelOf(rs.getString("category")),
            rs.getString("nature"),
            Nature.of(rs.getString("nature")).label(),
            rs.getInt("sort_no"),
            Money.nz(rs.getBigDecimal("amount")),
            rs.getString("remark"));

    private final JdbcTemplate jdbc;

    public MonthRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<RawMonth> findSummaries() {
        return jdbc.query(SUMMARY_SQL, SUMMARY_MAPPER);
    }

    /** 单月汇总：只查一个月，避免 detail() 每次做全表聚合 */
    public Optional<RawMonth> findSummary(String monthKey) {
        return jdbc.query(SUMMARY_SELECT + """
                        WHERE m.month_key = ?
                        GROUP BY m.id, m.month_key, m.snapshot_date, m.remark
                        """, SUMMARY_MAPPER, monthKey).stream().findFirst();
    }

    public boolean existsMonth(String monthKey) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM asset_month WHERE month_key = ?", Integer.class, monthKey);
        return count != null && count > 0;
    }

    public List<RecordItem> findRecords(long monthId) {
        return jdbc.query("""
                SELECT r.account_id, a.name, a.category, a.nature, a.sort_no, r.amount, r.remark
                  FROM asset_record r
                  JOIN asset_account a ON a.id = r.account_id
                 WHERE r.month_id = ?
                 ORDER BY a.sort_no, a.id
                """, RECORD_MAPPER, monthId);
    }

    public long insertMonth(String monthKey, String snapshotDate, String remark) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO asset_month(month_key, snapshot_date, remark, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, monthKey);
            ps.setString(2, snapshotDate);
            ps.setString(3, remark);
            ps.setString(4, LocalDateTime.now().toString());
            ps.setString(5, LocalDateTime.now().toString());
            return ps;
        }, keyHolder);
        Number key = keyHolder.getKey();
        return key == null ? 0L : key.longValue();
    }

    public void updateMonth(long id, String snapshotDate, String remark) {
        jdbc.update("UPDATE asset_month SET snapshot_date = ?, remark = ?, updated_at = ? WHERE id = ?",
                snapshotDate, remark, LocalDateTime.now().toString(), id);
    }

    public void deleteMonth(long id) {
        jdbc.update("DELETE FROM asset_record WHERE month_id = ?", id);
        jdbc.update("DELETE FROM asset_month WHERE id = ?", id);
    }

    public void replaceRecords(long monthId, List<RecordRow> rows) {
        jdbc.update("DELETE FROM asset_record WHERE month_id = ?", monthId);
        if (rows.isEmpty()) {
            return;
        }
        List<Object[]> batch = new ArrayList<>(rows.size());
        for (RecordRow row : rows) {
            batch.add(new Object[]{monthId, row.accountId(), row.amount(), row.remark()});
        }
        jdbc.batchUpdate("""
                INSERT INTO asset_record(month_id, account_id, amount, remark) VALUES (?, ?, ?, ?)
                """, batch);
    }

    /**
     * 导入用：按「月份 + 科目」写入，已存在则更新金额。
     * 不用 ON CONFLICT / ON DUPLICATE KEY，保持 SQLite 与 MySQL 通用。
     *
     * @return 1 表示新增，2 表示覆盖已有，0 表示值未变化
     */
    public int upsertRecord(long monthId, long accountId, BigDecimal amount, String remark) {
        List<BigDecimal> existing = jdbc.queryForList(
                "SELECT amount FROM asset_record WHERE month_id = ? AND account_id = ?",
                BigDecimal.class, monthId, accountId);
        if (existing.isEmpty()) {
            jdbc.update("INSERT INTO asset_record(month_id, account_id, amount, remark) VALUES (?, ?, ?, ?)",
                    monthId, accountId, amount, remark);
            return 1;
        }
        if (existing.get(0).compareTo(amount) == 0) {
            return 0;
        }
        jdbc.update("UPDATE asset_record SET amount = ?, remark = ? WHERE month_id = ? AND account_id = ?",
                amount, remark, monthId, accountId);
        return 2;
    }

    /** 全量恢复用：按外键顺序清空明细、月份、科目 */
    public void clearAllData() {
        jdbc.update("DELETE FROM asset_record");
        jdbc.update("DELETE FROM asset_month");
        jdbc.update("DELETE FROM asset_account");
    }

    /** 全部「科目 × 月份」单元格，用于生成明细矩阵 */
    public List<Cell> findCells() {
        return jdbc.query("""
                SELECT r.account_id, m.month_key, r.amount
                  FROM asset_record r
                  JOIN asset_month m ON m.id = r.month_id
                """, (rs, i) -> new Cell(rs.getLong("account_id"), rs.getString("month_key"),
                Money.nz(rs.getBigDecimal("amount"))));
    }

    public record Cell(long accountId, String monthKey, BigDecimal amount) {
    }

    /** 原始月度汇总行 */
    public record RawMonth(long id, String monthKey, String snapshotDate, String remark,
                           BigDecimal totalAsset, BigDecimal totalLiability,
                           BigDecimal totalVirtual, int recordCount) {
    }

    /** 待写入的明细行 */
    public record RecordRow(long accountId, BigDecimal amount, String remark) {
    }
}
