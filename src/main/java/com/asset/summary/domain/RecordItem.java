package com.asset.summary.domain;

import java.math.BigDecimal;

/**
 * 某个月份里单个科目的余额。
 */
public record RecordItem(
        Long accountId,
        String accountName,
        String category,
        String categoryLabel,
        String nature,
        String natureLabel,
        int sortNo,
        BigDecimal amount,
        String remark) {
}
