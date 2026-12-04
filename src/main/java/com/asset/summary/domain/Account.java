package com.asset.summary.domain;

/**
 * 资产科目。
 *
 * @param category     分类代码，见 {@link Category}
 * @param nature       性质代码，见 {@link Nature}
 * @param usedMonths   该科目被多少个月份记录引用
 */
public record Account(
        Long id,
        String name,
        String category,
        String categoryLabel,
        String nature,
        String natureLabel,
        int sortNo,
        boolean enabled,
        String remark,
        int usedMonths) {
}
