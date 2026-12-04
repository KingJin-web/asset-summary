package com.asset.summary.service;

import com.asset.summary.common.Csv;
import com.asset.summary.domain.Account;
import com.asset.summary.domain.MonthSummary;
import com.asset.summary.domain.Money;
import com.asset.summary.dto.MatrixVO;
import com.asset.summary.repository.AccountRepository;
import com.asset.summary.repository.MonthRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ReportService {

    private final AccountRepository accountRepository;
    private final MonthRepository monthRepository;
    private final MonthService monthService;

    public ReportService(AccountRepository accountRepository, MonthRepository monthRepository,
                         MonthService monthService) {
        this.accountRepository = accountRepository;
        this.monthRepository = monthRepository;
        this.monthService = monthService;
    }

    public MatrixVO matrix() {
        List<String> months = monthService.list().stream().map(MonthSummary::monthKey).toList();
        Map<Long, Map<String, BigDecimal>> cells = new LinkedHashMap<>();
        for (MonthRepository.Cell cell : monthRepository.findCells()) {
            cells.computeIfAbsent(cell.accountId(), k -> new LinkedHashMap<>())
                    .put(cell.monthKey(), cell.amount());
        }

        List<MatrixVO.Row> rows = new ArrayList<>();
        for (Account account : accountRepository.findAll()) {
            Map<String, BigDecimal> values = cells.getOrDefault(account.id(), Map.of());
            if (values.isEmpty()) {
                continue;
            }
            BigDecimal latest = null;
            int latestIndex = -1;
            for (int i = months.size() - 1; i >= 0; i--) {
                BigDecimal v = values.get(months.get(i));
                if (v != null) {
                    latest = v;
                    latestIndex = i;
                    break;
                }
            }
            BigDecimal previous = null;
            for (int i = latestIndex - 1; i >= 0; i--) {
                BigDecimal v = values.get(months.get(i));
                if (v != null) {
                    previous = v;
                    break;
                }
            }
            BigDecimal delta = latest == null || previous == null ? null : latest.subtract(previous);
            BigDecimal max = values.values().stream().max(Comparator.naturalOrder()).orElse(Money.ZERO);
            BigDecimal min = values.values().stream().min(Comparator.naturalOrder()).orElse(Money.ZERO);
            rows.add(new MatrixVO.Row(account.id(), account.name(), account.category(),
                    account.categoryLabel(), account.nature(), account.natureLabel(),
                    account.sortNo(), values, latest, delta, max, min));
        }
        return new MatrixVO(months, rows);
    }

    /**
     * 导出月度汇总 CSV（带 BOM，Excel 直接双击不乱码）。
     */
    public String exportSummaryCsv() {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("月份,盘点日期,实际财产,负债合计,净资产,虚拟资产,环比变动,环比增幅(%),记录数,备注\n");
        for (MonthSummary m : monthService.list()) {
            sb.append(m.monthKey()).append(',')
                    .append(m.snapshotDate()).append(',')
                    .append(m.totalAsset()).append(',')
                    .append(m.totalLiability()).append(',')
                    .append(m.netAsset()).append(',')
                    .append(m.totalVirtual()).append(',')
                    .append(m.momDelta() == null ? "" : m.momDelta()).append(',')
                    .append(m.momRate() == null ? "" : m.momRate()).append(',')
                    .append(m.recordCount()).append(',')
                    .append(Csv.cell(m.remark())).append('\n');
        }
        return sb.toString();
    }

    /**
     * 导出「科目 × 月份」明细 CSV。
     */
    public String exportMatrixCsv() {
        MatrixVO matrix = matrix();
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("科目,分类,性质");
        for (String month : matrix.months()) {
            sb.append(',').append(month);
        }
        sb.append(",最新,较上次变动\n");
        for (MatrixVO.Row row : matrix.rows()) {
            sb.append(Csv.cell(row.name())).append(',')
                    .append(Csv.cell(row.categoryLabel())).append(',')
                    .append(Csv.cell(row.natureLabel()));
            for (String month : matrix.months()) {
                sb.append(',').append(row.values().getOrDefault(month, Money.ZERO));
            }
            sb.append(',').append(row.latest() == null ? "" : row.latest())
                    .append(',').append(row.delta() == null ? "" : row.delta())
                    .append('\n');
        }
        return sb.toString();
    }
}
