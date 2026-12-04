package com.asset.summary.dto;

/**
 * 新增 / 修改科目的请求体。
 */
public record AccountRequest(
        String name,
        String category,
        String nature,
        Integer sortNo,
        Boolean enabled,
        String remark) {
}
