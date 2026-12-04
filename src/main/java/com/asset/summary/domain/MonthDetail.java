package com.asset.summary.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * 月度明细：某个盘点月份的全部科目余额。
 */
public record MonthDetail(
        String monthKey,
        String snapshotDate,
        String remark,
        BigDecimal totalAsset,
        BigDecimal totalLiability,
        BigDecimal totalVirtual,
        BigDecimal netAsset,
        List<RecordItem> records) {

    public static MonthDetail of(String monthKey, String snapshotDate, String remark, List<RecordItem> records) {
        BigDecimal asset = Money.ZERO;
        BigDecimal liability = Money.ZERO;
        BigDecimal virtual = Money.ZERO;
        for (RecordItem item : records) {
            BigDecimal amount = Money.nz(item.amount());
            switch (Nature.of(item.nature())) {
                case LIABILITY -> liability = liability.add(amount);
                case VIRTUAL -> virtual = virtual.add(amount);
                default -> asset = asset.add(amount);
            }
        }
        return new MonthDetail(monthKey, snapshotDate, remark, asset, liability, virtual,
                asset.subtract(liability), records);
    }
}
