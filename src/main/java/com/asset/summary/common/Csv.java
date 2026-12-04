package com.asset.summary.common;

/**
 * CSV 单元格转义：统一处理引号 / 逗号 / 换行，并阻断 Excel 公式注入。
 *
 * <p>Excel 会把以 {@code = + - @} 开头（以及 Tab、CR 开头）的单元格当公式执行。
 * 凡是用户可编辑的文本（科目名、备注、分类名）导出前都要过一遍 {@link #cell(String)}，
 * 在首位补一个单引号，让 Excel 按纯文本处理而不是求值。</p>
 *
 * <p>此前 {@code ReportService} 与 {@code DataTransferService} 各有一份实现，
 * 后者漏了公式防护——统一到这里，避免再次分叉。</p>
 */
public final class Csv {

    /** 触发 Excel 公式解析的首字符集合 */
    private static final String DANGEROUS_PREFIX = "=+-@\t\r";

    private Csv() {
    }

    /** 转义为 CSV 单元格（含公式注入防护） */
    public static String cell(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String safe = DANGEROUS_PREFIX.indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
        if (safe.indexOf(',') >= 0 || safe.indexOf('"') >= 0
                || safe.indexOf('\n') >= 0 || safe.indexOf('\r') >= 0) {
            return '"' + safe.replace("\"", "\"\"") + '"';
        }
        return safe;
    }

    /**
     * 撤销 {@link #cell(String)} 添加的防护前缀，供「导出 → 手工编辑 → 再导入」回环使用。
     *
     * <p>只在表格导入路径调用：JSON 备份不经过 CSV 转义，不需要还原。</p>
     *
     * <p>边界说明：若科目名本身就以 <code>'=</code> 这类组合开头（引号紧跟公式符），
     * 还原后会丢掉这个引号。这种命名在 Excel 里本身就显示异常，属于可接受的取舍。</p>
     */
    public static String unguard(String value) {
        if (value != null && value.length() > 1 && value.charAt(0) == '\''
                && DANGEROUS_PREFIX.indexOf(value.charAt(1)) >= 0) {
            return value.substring(1);
        }
        return value;
    }
}
