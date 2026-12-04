package com.asset.summary.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 表格编解码：XLSX 读写走 Apache POI，CSV 走自带的最小 RFC4180 解析。
 * 只服务导入导出，不含业务口径。
 */
public final class SheetCodec {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final Charset GBK = Charset.forName("GBK");

    private SheetCodec() {
    }

    /** 一张表：rows.get(0) 为表头 */
    public record Grid(String name, List<List<String>> rows) {

        public List<String> header() {
            return rows.isEmpty() ? List.of() : rows.get(0);
        }

        public List<List<String>> body() {
            return rows.size() <= 1 ? List.of() : rows.subList(1, rows.size());
        }
    }

    public record SheetSpec(String name, List<String> headers, List<List<String>> rows, List<Integer> widths) {
    }

    // ---------------- 写 ----------------

    public static byte[] writeXlsx(List<SheetSpec> sheets) {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (SheetSpec spec : sheets) {
                Sheet sheet = workbook.createSheet(spec.name());
                org.apache.poi.ss.usermodel.CellStyle head = workbook.createCellStyle();
                org.apache.poi.ss.usermodel.Font bold = workbook.createFont();
                bold.setBold(true);
                head.setFont(bold);

                Row headerRow = sheet.createRow(0);
                List<String> headers = spec.headers();
                for (int i = 0; i < headers.size(); i++) {
                    Cell cell = headerRow.createCell(i);
                    cell.setCellValue(headers.get(i));
                    cell.setCellStyle(head);
                }
                List<List<String>> rows = spec.rows();
                for (int r = 0; r < rows.size(); r++) {
                    Row row = sheet.createRow(r + 1);
                    List<String> values = rows.get(r);
                    for (int c = 0; c < values.size(); c++) {
                        String value = values.get(c);
                        if (value == null || value.isEmpty()) {
                            continue;
                        }
                        Cell cell = row.createCell(c);
                        if (isPlainNumber(value)) {
                            cell.setCellValue(Double.parseDouble(value));
                        } else {
                            cell.setCellValue(value);
                        }
                    }
                }
                sheet.createFreezePane(0, 1);
                List<Integer> widths = spec.widths();
                for (int i = 0; i < widths.size(); i++) {
                    sheet.setColumnWidth(i, widths.get(i) * 256);
                }
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("生成 Excel 失败", e);
        }
    }

    // ---------------- 读 ----------------

    public static boolean looksLikeXlsx(byte[] bytes) {
        return bytes.length > 3 && bytes[0] == 'P' && bytes[1] == 'K' && bytes[2] == 3 && bytes[3] == 4;
    }

    public static List<Grid> readXlsx(byte[] bytes) {
        List<Grid> grids = new ArrayList<>();
        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
                Sheet sheet = workbook.getSheetAt(s);
                List<List<String>> rows = new ArrayList<>();
                int lastCell = 0;
                for (Row row : sheet) {
                    if (row == null) {
                        continue;
                    }
                    lastCell = Math.max(lastCell, row.getLastCellNum());
                    List<String> values = new ArrayList<>();
                    for (int c = 0; c < row.getLastCellNum(); c++) {
                        values.add(cellText(row.getCell(c)));
                    }
                    while (!values.isEmpty() && values.get(values.size() - 1).isEmpty()) {
                        values.remove(values.size() - 1);
                    }
                    if (!values.isEmpty()) {
                        rows.add(values);
                    }
                }
                grids.add(new Grid(sheet.getSheetName(), rows));
            }
            return grids;
        } catch (IOException e) {
            throw new IllegalArgumentException("Excel 文件无法解析，请确认是 .xlsx 格式（不支持旧版 .xls）");
        }
    }

    public static Grid readCsv(byte[] bytes, String name) {
        String text = decode(bytes);
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        List<List<String>> rows = new ArrayList<>();
        for (List<String> row : parseCsv(text)) {
            List<String> values = new ArrayList<>(row);
            while (!values.isEmpty() && values.get(values.size() - 1).isBlank()) {
                values.remove(values.size() - 1);
            }
            if (!values.isEmpty()) {
                rows.add(values);
            }
        }
        return new Grid(name, rows);
    }

    /** Excel 另存 CSV 默认是 GBK，浏览器/程序导出一般是 UTF-8：先严格解 UTF-8，失败再退回 GBK */
    private static String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, GBK);
        }
    }

    /** 最小 RFC4180 解析：支持引号包裹、引号转义 ""、字段内换行 */
    static List<List<String>> parseCsv(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(ch);
                }
                continue;
            }
            switch (ch) {
                case '"' -> quoted = true;
                case ',' -> {
                    row.add(field.toString().trim());
                    field.setLength(0);
                }
                case '\r' -> {
                    // 忽略，等待 \n
                }
                case '\n' -> {
                    row.add(field.toString().trim());
                    field.setLength(0);
                    rows.add(row);
                    row = new ArrayList<>();
                }
                default -> field.append(ch);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString().trim());
            rows.add(row);
        }
        return rows;
    }

    private static String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA
                ? cell.getCachedFormulaResultType()
                : cell.getCellType();
        return switch (type) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    LocalDate date = cell.getLocalDateTimeCellValue().toLocalDate();
                    yield date.format(DATE);
                }
                yield BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> "";
        };
    }

    private static final java.util.regex.Pattern NUMBER =
            java.util.regex.Pattern.compile("^-?\\d{1,15}(\\.\\d{1,6})?$");

    private static boolean isPlainNumber(String value) {
        return value.length() <= 18 && NUMBER.matcher(value).matches();
    }
}
