package com.asset.summary.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 完整数据备份文件（JSON 导出 / 导入共用）。
 * 兼容早期 seed.json 结构：缺少 format / version 字段也能解析。
 */
public record BackupBundle(
        String format,
        Integer version,
        String exportedAt,
        List<AccountRow> accounts,
        List<MonthRow> months) {

    public static final String FORMAT = "asset-summary-backup";
    public static final int VERSION = 1;

    public List<AccountRow> accountsSafe() {
        return accounts == null ? List.of() : accounts;
    }

    public List<MonthRow> monthsSafe() {
        return months == null ? List.of() : months;
    }

    public record AccountRow(
            String name,
            String category,
            String nature,
            Integer sortNo,
            Boolean enabled,
            String remark) {
    }

    public record MonthRow(
            String monthKey,
            String snapshotDate,
            String remark,
            List<RecordRow> records) {

        public List<RecordRow> recordsSafe() {
            return records == null ? List.of() : records;
        }
    }

    public record RecordRow(String account, BigDecimal amount, String remark) {
    }
}
