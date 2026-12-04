package com.asset.summary.dto;

import com.asset.summary.domain.MonthSummary;
import com.asset.summary.domain.Money;

import java.math.BigDecimal;
import java.util.List;

/**
 * 首页看板数据。
 */
public record DashboardVO(
        MonthSummary latest,
        MonthSummary previous,
        BigDecimal netAsset,
        BigDecimal totalAsset,
        BigDecimal totalLiability,
        BigDecimal totalVirtual,
        BigDecimal netWithVirtual,
        BigDecimal momDelta,
        BigDecimal momRate,
        List<TrendPoint> trend,
        List<CompositionItem> composition,
        List<CompositionItem> liabilityComposition,
        List<Mover> movers,
        List<String> months,
        List<String> missingMonths) {

    /** 无任何盘点数据时的空看板，避免 15 个位置参数手工排列出错 */
    public static DashboardVO empty() {
        return new DashboardVO(null, null, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO,
                Money.ZERO, null, null, List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of());
    }

    public record TrendPoint(String month, BigDecimal netAsset, BigDecimal totalAsset,
                             BigDecimal totalLiability, BigDecimal totalVirtual) {
    }

    public record CompositionItem(String key, String label, BigDecimal amount, BigDecimal percent) {
    }

    public record Mover(Long accountId, String name, String categoryLabel, String natureLabel,
                        BigDecimal current, BigDecimal previous, BigDecimal delta) {
    }
}
