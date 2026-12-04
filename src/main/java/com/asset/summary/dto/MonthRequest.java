package com.asset.summary.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 保存月度快照的请求体。
 */
public record MonthRequest(
        String monthKey,
        String snapshotDate,
        String remark,
        List<Item> records) {

    public record Item(Long accountId, BigDecimal amount, String remark) {
    }
}
