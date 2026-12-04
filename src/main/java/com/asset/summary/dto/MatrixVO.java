package com.asset.summary.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 科目 × 月份 明细矩阵。
 */
public record MatrixVO(List<String> months, List<Row> rows) {

    public record Row(
            Long accountId,
            String name,
            String category,
            String categoryLabel,
            String nature,
            String natureLabel,
            int sortNo,
            Map<String, BigDecimal> values,
            BigDecimal latest,
            BigDecimal delta,
            BigDecimal max,
            BigDecimal min) {
    }
}
