package com.asset.summary.domain;

/**
 * 科目分类。
 */
public enum Category {

    BANK("银行卡"),
    PAY("第三方支付"),
    INVEST("投资理财"),
    RECEIVABLE("应收待收"),
    OTHER("其他资产"),
    LIABILITY("负债"),
    VIRTUAL("虚拟资产");

    private final String label;

    Category(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static Category of(String code) {
        Category found = find(code);
        return found == null ? OTHER : found;
    }

    /** 严格匹配，找不到返回 null；写路径用它 + 显式报错，读路径用 {@link #of} 兜底 */
    public static Category find(String code) {
        if (code == null) {
            return null;
        }
        for (Category c : values()) {
            if (c.name().equalsIgnoreCase(code)) {
                return c;
            }
        }
        return null;
    }

    /** 导入场景：既接受代码（BANK）也接受中文标签（银行卡） */
    public static Category parse(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        Category byCode = find(trimmed);
        if (byCode != null) {
            return byCode;
        }
        for (Category c : values()) {
            if (c.label.equals(trimmed)) {
                return c;
            }
        }
        return null;
    }

    public static String labelOf(String code) {
        return of(code).label();
    }
}
