package com.asset.summary.service;

import com.asset.summary.domain.Category;
import com.asset.summary.domain.MonthDetail;
import com.asset.summary.domain.MonthSummary;
import com.asset.summary.domain.Money;
import com.asset.summary.domain.Nature;
import com.asset.summary.domain.RecordItem;
import com.asset.summary.dto.DashboardVO;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Service
public class DashboardService {

    private final MonthService monthService;

    public DashboardService(MonthService monthService) {
        this.monthService = monthService;
    }

    public DashboardVO build() {
        List<MonthSummary> months = monthService.list();
        if (months.isEmpty()) {
            return DashboardVO.empty();
        }

        MonthSummary latest = months.get(months.size() - 1);
        MonthSummary previous = months.size() > 1 ? months.get(months.size() - 2) : null;
        MonthDetail latestDetail = monthService.detail(latest.monthKey());
        MonthDetail previousDetail = previous == null ? null : monthService.detail(previous.monthKey());

        BigDecimal netWithVirtual = latest.netAsset().add(latest.totalVirtual());

        List<DashboardVO.TrendPoint> trend = months.stream()
                .map(m -> new DashboardVO.TrendPoint(m.monthKey(), m.netAsset(), m.totalAsset(),
                        m.totalLiability(), m.totalVirtual()))
                .toList();

        List<DashboardVO.CompositionItem> composition = composition(latestDetail.records(),
                Nature.ASSET, latest.totalAsset());
        List<DashboardVO.CompositionItem> liabilityComposition = liabilityComposition(
                latestDetail.records(), latest.totalLiability());

        return new DashboardVO(latest, previous, latest.netAsset(), latest.totalAsset(),
                latest.totalLiability(), latest.totalVirtual(), netWithVirtual,
                latest.momDelta(), latest.momRate(), trend, composition, liabilityComposition,
                movers(latestDetail, previousDetail), months.stream().map(MonthSummary::monthKey).toList(),
                missingMonths(months));
    }

    private List<DashboardVO.CompositionItem> composition(List<RecordItem> records, Nature nature,
                                                          BigDecimal total) {
        Map<Category, BigDecimal> grouped = new LinkedHashMap<>();
        for (RecordItem item : records) {
            if (Nature.of(item.nature()) != nature) {
                continue;
            }
            grouped.merge(Category.of(item.category()), Money.nz(item.amount()), BigDecimal::add);
        }
        List<DashboardVO.CompositionItem> list = new ArrayList<>();
        grouped.forEach((category, amount) -> {
            BigDecimal percent = total == null || total.signum() == 0
                    ? Money.ZERO
                    : amount.multiply(BigDecimal.valueOf(100)).divide(total, 2, RoundingMode.HALF_UP);
            list.add(new DashboardVO.CompositionItem(category.name(), category.label(), amount, percent));
        });
        list.sort(Comparator.comparing(DashboardVO.CompositionItem::amount).reversed());
        return list;
    }

    /**
     * 负债按科目逐项列出，便于看是哪张卡欠得多。
     */
    private List<DashboardVO.CompositionItem> liabilityComposition(List<RecordItem> records,
                                                                  BigDecimal total) {
        List<DashboardVO.CompositionItem> list = new ArrayList<>();
        for (RecordItem item : records) {
            if (Nature.of(item.nature()) != Nature.LIABILITY) {
                continue;
            }
            BigDecimal amount = Money.nz(item.amount());
            if (amount.signum() == 0) {
                continue;
            }
            BigDecimal percent = total == null || total.signum() == 0
                    ? Money.ZERO
                    : amount.multiply(BigDecimal.valueOf(100)).divide(total, 2, RoundingMode.HALF_UP);
            list.add(new DashboardVO.CompositionItem(item.accountName(), item.accountName(),
                    amount, percent));
        }
        list.sort(Comparator.comparing(DashboardVO.CompositionItem::amount).reversed());
        return list;
    }

    private List<DashboardVO.Mover> movers(MonthDetail current, MonthDetail previous) {
        Map<Long, RecordItem> prevMap = new HashMap<>();
        if (previous != null) {
            for (RecordItem item : previous.records()) {
                prevMap.put(item.accountId(), item);
            }
        }
        List<DashboardVO.Mover> movers = new ArrayList<>();
        for (RecordItem item : current.records()) {
            BigDecimal cur = Money.nz(item.amount());
            BigDecimal prev = prevMap.containsKey(item.accountId())
                    ? Money.nz(prevMap.get(item.accountId()).amount()) : Money.ZERO;
            BigDecimal delta = cur.subtract(prev);
            if (delta.signum() == 0 && cur.signum() == 0) {
                continue;
            }
            movers.add(new DashboardVO.Mover(item.accountId(), item.accountName(),
                    item.categoryLabel(), item.natureLabel(), cur, prev, delta));
        }
        // 上月有、本月没有的科目（被停用 / 漏录）：余额视为降为 0，同样纳入变动榜，
        // 避免净资产突然变化却在 TOP 8 里找不到原因。
        if (previous != null) {
            Set<Long> currentIds = current.records().stream()
                    .map(RecordItem::accountId).collect(Collectors.toSet());
            for (RecordItem item : previous.records()) {
                if (currentIds.contains(item.accountId())) {
                    continue;
                }
                BigDecimal prev = Money.nz(item.amount());
                if (prev.signum() == 0) {
                    continue;
                }
                movers.add(new DashboardVO.Mover(item.accountId(), item.accountName(),
                        item.categoryLabel(), item.natureLabel(), Money.ZERO, prev, prev.negate()));
            }
        }
        movers.sort(Comparator.comparing(m -> m.delta().abs(), Comparator.reverseOrder()));
        return movers.size() > 8 ? movers.subList(0, 8) : movers;
    }

    /**
     * 首尾月份之间缺失的月份，方便趋势图提示数据断档。
     */
    private List<String> missingMonths(List<MonthSummary> months) {
        if (months.size() < 2) {
            return List.of();
        }
        TreeSet<String> existing = new TreeSet<>(months.stream().map(MonthSummary::monthKey).toList());
        YearMonth start = YearMonth.parse(months.get(0).monthKey());
        YearMonth end = YearMonth.parse(months.get(months.size() - 1).monthKey());
        List<String> missing = new ArrayList<>();
        for (YearMonth cursor = start; !cursor.isAfter(end); cursor = cursor.plusMonths(1)) {
            String key = cursor.toString();
            if (!existing.contains(key)) {
                missing.add(key);
            }
        }
        return missing;
    }
}
