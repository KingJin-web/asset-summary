package com.asset.summary.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 导入预检 / 执行结果的统一返回。
 * 预检只统计不落库，执行后返回同样的结构，便于前端对比"计划"与"实际"。
 */
public record ImportPreviewVO(
        String fileName,
        String format,
        String mode,
        int accountMatched,
        int accountCreated,
        int monthExisting,
        int monthCreated,
        int recordInsert,
        int recordUpdate,
        int recordUnchanged,
        int recordSkipped,
        BigDecimal totalAsset,
        BigDecimal totalLiability,
        BigDecimal netAsset,
        List<String> warnings,
        List<String> errors) {

    public boolean hasError() {
        return errors != null && !errors.isEmpty();
    }
}
