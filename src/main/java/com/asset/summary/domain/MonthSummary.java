package com.asset.summary.domain;

import java.math.BigDecimal;

/**
 * 月度快照汇总视图。
 */
public record MonthSummary(
        Long id,
        String monthKey,
        String snapshotDate,
        String remark,
        BigDecimal totalAsset,
        BigDecimal totalLiability,
        BigDecimal totalVirtual,
        BigDecimal netAsset,
        int recordCount,
        BigDecimal momDelta,
        BigDecimal momRate) {
}
