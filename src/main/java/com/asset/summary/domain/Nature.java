package com.asset.summary.domain;

/**
 * 科目性质：资产计入总额、负债冲减净额、虚拟资产单独统计（与原表格口径一致）。
 */
public enum Nature {

    ASSET("资产"),
    LIABILITY("负债"),
    VIRTUAL("虚拟资产");

    private final String label;

    Nature(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static Nature of(String code) {
        Nature found = find(code);
        return found == null ? ASSET : found;
    }

    /** 严格匹配，找不到返回 null；写路径用它 + 显式报错，读路径用 {@link #of} 兜底 */
    public static Nature find(String code) {
        if (code == null) {
            return null;
        }
        for (Nature n : values()) {
            if (n.name().equalsIgnoreCase(code)) {
                return n;
            }
        }
        return null;
    }

    /** 导入场景：既接受代码（LIABILITY）也接受中文标签（负债） */
    public static Nature parse(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        Nature byCode = find(trimmed);
        if (byCode != null) {
            return byCode;
        }
        for (Nature n : values()) {
            if (n.label.equals(trimmed)) {
                return n;
            }
        }
        return null;
    }
}
