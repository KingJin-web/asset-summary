package com.asset.summary.service;

import com.asset.summary.common.BizException;
import com.asset.summary.common.Csv;
import com.asset.summary.domain.Account;
import com.asset.summary.domain.Category;
import com.asset.summary.domain.MonthSummary;
import com.asset.summary.domain.Nature;
import com.asset.summary.domain.RecordItem;
import com.asset.summary.dto.BackupBundle;
import com.asset.summary.dto.ImportPreviewVO;
import com.asset.summary.dto.MatrixVO;
import com.asset.summary.repository.AccountRepository;
import com.asset.summary.repository.MonthRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 数据导入导出：JSON 全量备份、Excel 三表、CSV 明细矩阵。
 *
 * <p>导入统一走「预检 → 执行」两步：预检只统计不落库，执行在同一事务内完成。
 * 语义上 JSON 是备份恢复（可还原科目属性），表格是余额补录（只写记录，不改动已有科目）。</p>
 */
@Service
public class DataTransferService {

    public static final String MODE_MERGE = "MERGE";
    public static final String MODE_REPLACE = "REPLACE";

    private static final Pattern MONTH = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");
    private static final Pattern MONTH_HEADER = Pattern.compile("^(\\d{4})[-/.年](\\d{1,2})月?$");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final Set<String> SUMMARY_WORDS = Set.of("合计", "小计", "总计", "净资产", "资产合计", "负债合计");
    private static final int MAX_ROWS = 20000;
    private static final int MAX_ACCOUNTS = 500;
    private static final int NAME_MAX = 40;
    private static final BigDecimal AMOUNT_LIMIT = new BigDecimal("1000000000000");

    private final AccountRepository accountRepository;
    private final MonthRepository monthRepository;
    private final MonthService monthService;
    private final ReportService reportService;
    private final ObjectMapper objectMapper;

    public DataTransferService(AccountRepository accountRepository, MonthRepository monthRepository,
                               MonthService monthService, ReportService reportService,
                               ObjectMapper objectMapper) {
        this.accountRepository = accountRepository;
        this.monthRepository = monthRepository;
        this.monthService = monthService;
        this.reportService = reportService;
        this.objectMapper = objectMapper;
    }

    // ==================== 导出 ====================

    public String fileName(String ext) {
        return "资产数据备份-" + LocalDateTime.now().format(STAMP) + "." + ext;
    }

    public byte[] exportJson() {
        List<BackupBundle.AccountRow> accounts = new ArrayList<>();
        for (Account a : accountRepository.findAll()) {
            accounts.add(new BackupBundle.AccountRow(a.name(), a.category(), a.nature(),
                    a.sortNo(), a.enabled(), a.remark()));
        }

        List<BackupBundle.MonthRow> months = new ArrayList<>();
        for (MonthSummary summary : monthService.list()) {
            List<BackupBundle.RecordRow> records = new ArrayList<>();
            for (RecordItem item : monthRepository.findRecords(summary.id())) {
                records.add(new BackupBundle.RecordRow(item.accountName(), item.amount(), item.remark()));
            }
            months.add(new BackupBundle.MonthRow(summary.monthKey(), summary.snapshotDate(),
                    summary.remark(), records));
        }

        BackupBundle bundle = new BackupBundle(BackupBundle.FORMAT, BackupBundle.VERSION,
                LocalDateTime.now().toString(), accounts, months);
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(bundle);
        } catch (IOException e) {
            throw new BizException("生成备份文件失败：" + e.getMessage());
        }
    }

    public byte[] exportXlsx() {
        return SheetCodec.writeXlsx(List.of(accountsSheet(), summarySheet(), detailSheet()));
    }

    public byte[] templateXlsx() {
        List<String> notes = List.of(
                "1. 在「明细」表按行填写余额，不要改动表头；新增科目直接加行即可。",
                "2. 「科目」列必须填写，且不能重名；月份列格式为 yyyy-MM，可自行增删列。",
                "3. 「分类」「性质」可填中文（银行卡/负债）或代码（BANK/LIABILITY），新增科目时生效。",
                "4. 单元格留空表示该月不写入，不会把已有余额清成 0；要清零请显式填 0。",
                "5. 「月度汇总」仅为参考信息，导入时只读「明细」表。");
        List<List<String>> noteRows = new ArrayList<>();
        notes.forEach(n -> noteRows.add(List.of(n)));
        return SheetCodec.writeXlsx(List.of(
                new SheetCodec.SheetSpec("说明", List.of("导入前请先阅读"), noteRows, List.of(110)),
                detailSheet()));
    }

    /** 明细矩阵 CSV（带 BOM，Excel 双击不乱码） */
    public String exportCsv() {
        MatrixVO matrix = reportService.matrix();
        List<String> months = matrix.months();
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("科目,分类,性质");
        for (String month : months) {
            sb.append(',').append(month);
        }
        sb.append('\n');
        for (MatrixVO.Row row : matrix.rows()) {
            sb.append(Csv.cell(row.name())).append(',')
                    .append(Csv.cell(row.categoryLabel())).append(',')
                    .append(Csv.cell(row.natureLabel()));
            for (String month : months) {
                BigDecimal value = row.values().get(month);
                sb.append(',').append(value == null ? "" : value.toPlainString());
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private SheetCodec.SheetSpec accountsSheet() {
        List<List<String>> rows = new ArrayList<>();
        for (Account a : accountRepository.findAll()) {
            rows.add(List.of(a.name(), a.category(), a.nature(), a.enabled() ? "是" : "否",
                    String.valueOf(a.sortNo()), nullToEmpty(a.remark())));
        }
        return new SheetCodec.SheetSpec("科目",
                List.of("科目名称", "分类", "性质", "启用", "排序", "备注"),
                rows, List.of(22, 14, 12, 8, 8, 30));
    }

    private SheetCodec.SheetSpec summarySheet() {
        List<List<String>> rows = new ArrayList<>();
        for (MonthSummary m : monthService.list()) {
            rows.add(List.of(m.monthKey(), m.snapshotDate(),
                    m.totalAsset().toPlainString(), m.totalLiability().toPlainString(),
                    m.totalVirtual().toPlainString(), m.netAsset().toPlainString(),
                    String.valueOf(m.recordCount()), nullToEmpty(m.remark())));
        }
        return new SheetCodec.SheetSpec("月度汇总",
                List.of("月份", "盘点日期", "资产合计", "负债合计", "虚拟资产", "净资产", "记录数", "备注"),
                rows, List.of(11, 12, 14, 14, 14, 14, 9, 30));
    }

    private SheetCodec.SheetSpec detailSheet() {
        MatrixVO matrix = reportService.matrix();
        List<String> months = matrix.months().isEmpty()
                ? List.of(YearMonth.now().toString())
                : matrix.months();
        List<String> headers = new ArrayList<>(List.of("科目", "分类", "性质"));
        headers.addAll(months);

        List<List<String>> rows = new ArrayList<>();
        for (MatrixVO.Row row : matrix.rows()) {
            List<String> line = new ArrayList<>(3 + months.size());
            line.add(row.name());
            line.add(row.categoryLabel());
            line.add(row.natureLabel());
            for (String month : months) {
                BigDecimal value = row.values().get(month);
                line.add(value == null ? "" : value.toPlainString());
            }
            rows.add(line);
        }
        List<Integer> widths = new ArrayList<>(List.of(22, 14, 12));
        months.forEach(m -> widths.add(12));
        return new SheetCodec.SheetSpec("明细", headers, rows, widths);
    }

    // ==================== 导入 ====================

    public ImportPreviewVO preview(byte[] bytes, String fileName) {
        return run(bytes, fileName, MODE_MERGE, false);
    }

    @Transactional
    public ImportPreviewVO doImport(byte[] bytes, String fileName, String mode) {
        return run(bytes, fileName, normalizeMode(mode), true);
    }

    private String normalizeMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return MODE_MERGE;
        }
        String upper = mode.trim().toUpperCase();
        if (!MODE_MERGE.equals(upper) && !MODE_REPLACE.equals(upper)) {
            throw new BizException("导入模式只能是 MERGE 或 REPLACE");
        }
        return upper;
    }

    private ImportPreviewVO run(byte[] bytes, String fileName, String mode, boolean apply) {
        if (bytes == null || bytes.length == 0) {
            throw new BizException("文件内容为空");
        }
        String format = detectFormat(bytes, fileName);
        Plan plan = switch (format) {
            case "json" -> parseJson(bytes);
            case "xlsx" -> parseGrid(SheetCodec.readXlsx(bytes));
            default -> parseGrid(List.of(SheetCodec.readCsv(bytes, fileName)));
        };
        if (MODE_REPLACE.equals(mode) && !"json".equals(format)) {
            throw new BizException("覆盖恢复只支持 JSON 备份文件；表格导入请用合并模式");
        }
        if (!plan.errors.isEmpty()) {
            return emptyResult(fileName, format, mode, plan);
        }
        if (plan.cells.isEmpty() && plan.accounts.isEmpty()) {
            throw new BizException("没有解析到任何可导入的数据，请检查表头是否为「科目 / 分类 / 性质 / yyyy-MM」");
        }
        return apply ? applyPlan(plan, fileName, format, mode) : diffPlan(plan, fileName, format, mode);
    }

    private ImportPreviewVO emptyResult(String fileName, String format, String mode, Plan plan) {
        return new ImportPreviewVO(fileName, format, mode, 0, 0, 0, 0, 0, 0, 0, 0,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, plan.warnings, plan.errors);
    }

    private String detectFormat(byte[] bytes, String fileName) {
        if (SheetCodec.looksLikeXlsx(bytes)) {
            return "xlsx";
        }
        String lower = fileName == null ? "" : fileName.toLowerCase();
        if (lower.endsWith(".json")) {
            return "json";
        }
        if (lower.endsWith(".csv") || lower.endsWith(".txt")) {
            return "csv";
        }
        // 没有扩展名时按内容猜：以 { 开头当 JSON，其余当 CSV
        for (byte b : bytes) {
            if (b == ' ' || b == '\r' || b == '\n' || b == '\t') {
                continue;
            }
            return b == '{' ? "json" : "csv";
        }
        return "csv";
    }

    // -------- 解析：JSON --------

    private Plan parseJson(byte[] bytes) {
        Plan plan = new Plan();
        BackupBundle bundle;
        try {
            bundle = objectMapper.readValue(bytes, BackupBundle.class);
        } catch (IOException e) {
            throw new BizException("JSON 解析失败，请确认是本系统导出的备份文件");
        }
        if (bundle == null) {
            throw new BizException("JSON 内容为空，不是有效的备份文件");
        }
        // 只认本系统导出（或早期 seed.json：没有 format 字段）。
        // 版本高于当前支持值时直接拒绝，避免新格式被旧代码静默截断字段。
        String format = trim(bundle.format());
        if (format != null && !BackupBundle.FORMAT.equals(format)) {
            throw new BizException("这不是本系统导出的备份文件（format=" + format + "）");
        }
        Integer version = bundle.version();
        if (version != null && version > BackupBundle.VERSION) {
            throw new BizException("备份文件版本 " + version + " 高于当前系统支持的 "
                    + BackupBundle.VERSION + "，请先升级系统再导入");
        }
        if (bundle.accountsSafe().isEmpty() && bundle.monthsSafe().isEmpty()) {
            throw new BizException("备份文件里没有 accounts / months 数据");
        }
        if (bundle.accountsSafe().size() > MAX_ACCOUNTS) {
            throw new BizException("科目数量超过上限 " + MAX_ACCOUNTS);
        }

        for (BackupBundle.AccountRow row : bundle.accountsSafe()) {
            String name = trim(row.name());
            if (name == null) {
                plan.warnings.add("跳过一条科目名称为空的记录");
                continue;
            }
            if (name.length() > NAME_MAX) {
                plan.errors.add("科目名称过长（> " + NAME_MAX + " 字）：" + name);
                continue;
            }
            Category category = Category.parse(row.category());
            Nature nature = Nature.parse(row.nature());
            if (category == null) {
                plan.warnings.add("科目「" + name + "」分类无法识别，按「其他资产」处理");
                category = Category.OTHER;
            }
            if (nature == null) {
                plan.warnings.add("科目「" + name + "」性质无法识别，按「资产」处理");
                nature = Nature.ASSET;
            }
            plan.accounts.add(new AccountSpec(name, category, nature,
                    row.sortNo() == null ? 900 : row.sortNo(),
                    row.enabled() == null || row.enabled(), trim(row.remark())));
        }

        for (BackupBundle.MonthRow month : bundle.monthsSafe()) {
            String monthKey = trim(month.monthKey());
            if (monthKey == null || !MONTH.matcher(monthKey).matches()) {
                plan.errors.add("月份格式不正确（应为 yyyy-MM）：" + month.monthKey());
                continue;
            }
            plan.months.add(new MonthSpec(monthKey, defaultDate(monthKey, month.snapshotDate()),
                    trim(month.remark())));
            for (BackupBundle.RecordRow record : month.recordsSafe()) {
                String name = trim(record.account());
                if (name == null) {
                    plan.warnings.add(monthKey + "：跳过一条科目为空的记录");
                    continue;
                }
                addCell(plan, monthKey, name, record.amount(), trim(record.remark()));
            }
        }
        plan.sortAccounts();
        return plan;
    }

    // -------- 解析：表格（xlsx / csv）--------

    private Plan parseGrid(List<SheetCodec.Grid> grids) {
        Plan plan = new Plan();
        SheetCodec.Grid grid = pickDetailSheet(grids);
        if (grid == null || grid.rows().size() < 2) {
            throw new BizException("表格里没有数据行，请从第 2 行开始填写余额");
        }
        List<String> header = grid.header();
        int nameCol = indexOf(header, "科目", "科目名称", "账户", "名称");
        if (nameCol < 0) {
            throw new BizException("未找到「科目」列，请使用本系统导出的模板或明细表");
        }
        int categoryCol = indexOf(header, "分类", "类别");
        int natureCol = indexOf(header, "性质");

        List<Integer> monthCols = new ArrayList<>();
        List<String> monthKeys = new ArrayList<>();
        List<String> badHeaders = new ArrayList<>();
        for (int i = 0; i < header.size(); i++) {
            String text = header.get(i);
            if (i == nameCol || i == categoryCol || i == natureCol || text == null || text.isBlank()) {
                continue;
            }
            String monthKey = toMonthKey(text);
            if (monthKey == null) {
                badHeaders.add(text);
                continue;
            }
            monthCols.add(i);
            monthKeys.add(monthKey);
        }
        if (monthCols.isEmpty()) {
            throw new BizException("未找到月份列（表头需为 yyyy-MM，如 2026-11）");
        }
        if (!badHeaders.isEmpty()) {
            plan.warnings.add("忽略无法识别的列：" + String.join("、", badHeaders));
        }
        for (String monthKey : new LinkedHashSet<>(monthKeys)) {
            plan.months.add(new MonthSpec(monthKey, defaultDate(monthKey, null), null));
        }

        Set<String> seen = new LinkedHashSet<>();
        int rowNo = 1;
        for (List<String> row : grid.body()) {
            rowNo++;
            if (rowNo > MAX_ROWS) {
                plan.warnings.add("表格行数超过上限 " + MAX_ROWS + "，多余行已忽略");
                break;
            }
            // 导出时为防 Excel 公式注入会在首位补单引号，这里成对还原，
            // 保证「导出 → 编辑 → 再导入」不会把科目名改掉
            String name = nameCol < row.size() ? trim(Csv.unguard(row.get(nameCol))) : null;
            if (name == null || SUMMARY_WORDS.contains(name)) {
                continue;
            }
            if (name.length() > NAME_MAX) {
                plan.errors.add("第 " + rowNo + " 行科目名称过长（> " + NAME_MAX + " 字）");
                continue;
            }
            if (!seen.add(name)) {
                plan.warnings.add("科目「" + name + "」在表中出现多次，靠后的行会覆盖靠前的值");
            }

            // 先解析金额：整行没有有效金额就不建科目，避免留下空壳账户
            List<CellEntry> parsed = new ArrayList<>();
            for (int i = 0; i < monthCols.size(); i++) {
                int col = monthCols.get(i);
                String raw = col < row.size() ? row.get(col) : null;
                BigDecimal amount = parseAmount(raw);
                if (raw != null && !raw.isBlank() && amount == null) {
                    plan.warnings.add("第 " + rowNo + " 行「" + name + "」" + monthKeys.get(i)
                            + " 金额无法识别，已跳过：" + raw);
                    continue;
                }
                if (amount == null) {
                    continue;
                }
                if (amount.abs().compareTo(AMOUNT_LIMIT) > 0) {
                    plan.errors.add("第 " + rowNo + " 行「" + name + "」" + monthKeys.get(i)
                            + " 金额超出合理范围（|金额| ≤ 1 万亿）");
                    continue;
                }
                parsed.add(new CellEntry(monthKeys.get(i), name,
                        amount.setScale(2, RoundingMode.HALF_UP), null));
            }
            if (parsed.isEmpty()) {
                continue;
            }

            if (plan.accounts.stream().noneMatch(a -> a.name().equals(name))) {
                Category category = categoryCol >= 0 && categoryCol < row.size()
                        ? Category.parse(row.get(categoryCol)) : null;
                Nature nature = natureCol >= 0 && natureCol < row.size()
                        ? Nature.parse(row.get(natureCol)) : null;
                if (category == null) {
                    category = Category.OTHER;
                }
                if (nature == null) {
                    nature = Nature.ASSET;
                }
                plan.accounts.add(new AccountSpec(name, category, nature, 900, true, null));
            }
            for (CellEntry cell : parsed) {
                if (plan.cells.size() >= MAX_ROWS) {
                    if (!plan.warnings.contains("记录数超过上限 " + MAX_ROWS + "，多余部分已忽略")) {
                        plan.warnings.add("记录数超过上限 " + MAX_ROWS + "，多余部分已忽略");
                    }
                    break;
                }
                plan.cells.add(cell);
            }
        }
        plan.sortAccounts();
        return plan;
    }

    private SheetCodec.Grid pickDetailSheet(List<SheetCodec.Grid> grids) {
        SheetCodec.Grid fallback = null;
        for (SheetCodec.Grid grid : grids) {
            if (indexOf(grid.header(), "科目", "科目名称", "账户", "名称") >= 0) {
                if ("明细".equals(grid.name())) {
                    return grid;
                }
                if (fallback == null) {
                    fallback = grid;
                }
            }
        }
        return fallback;
    }

    private void addCell(Plan plan, String monthKey, String accountName, BigDecimal amount, String remark) {
        if (plan.cells.size() >= MAX_ROWS) {
            if (!plan.warnings.contains("记录数超过上限 " + MAX_ROWS + "，多余部分已忽略")) {
                plan.warnings.add("记录数超过上限 " + MAX_ROWS + "，多余部分已忽略");
            }
            return;
        }
        if (amount == null) {
            plan.warnings.add(monthKey + " " + accountName + "：金额为空，按 0 处理");
            amount = BigDecimal.ZERO;
        }
        if (amount.abs().compareTo(AMOUNT_LIMIT) > 0) {
            plan.errors.add(monthKey + " " + accountName + "：金额超出合理范围（|金额| ≤ 1 万亿）");
            return;
        }
        plan.cells.add(new CellEntry(monthKey, accountName,
                amount.setScale(2, RoundingMode.HALF_UP), remark));
    }

    // ==================== 预检（只读对比）====================

    private ImportPreviewVO diffPlan(Plan plan, String fileName, String format, String mode) {
        Snapshot snapshot = snapshot();
        int[] counts = count(plan, snapshot, MODE_REPLACE.equals(mode));
        Totals totals = totals(plan, snapshot);
        return new ImportPreviewVO(fileName, format, mode,
                counts[0], counts[1], counts[2], counts[3], counts[4], counts[5], counts[6], counts[7],
                totals.asset(), totals.liability(), totals.asset().subtract(totals.liability()),
                plan.warnings, plan.errors);
    }

    private int[] count(Plan plan, Snapshot snapshot, boolean replacing) {
        int matched = 0;
        int created = 0;
        Set<String> names = new LinkedHashSet<>();
        for (AccountSpec spec : plan.accounts) {
            names.add(spec.name());
            if (!replacing && snapshot.accounts.containsKey(spec.name())) {
                matched++;
            } else {
                created++;
            }
        }
        int monthExisting = 0;
        int monthCreated = 0;
        for (MonthSpec spec : plan.months) {
            if (!replacing && snapshot.monthIds.containsKey(spec.monthKey())) {
                monthExisting++;
            } else {
                monthCreated++;
            }
        }
        int insert = 0;
        int update = 0;
        int unchanged = 0;
        for (CellEntry cell : plan.cells) {
            if (replacing || !snapshot.monthIds.containsKey(cell.monthKey())) {
                insert++;
                continue;
            }
            BigDecimal current = snapshot.cells.get(cell.monthKey() + "|" + cell.accountName());
            if (current == null) {
                insert++;
            } else if (current.compareTo(cell.amount()) == 0) {
                unchanged++;
            } else {
                update++;
            }
        }
        return new int[]{matched, created, monthExisting, monthCreated, insert, update, unchanged, 0};
    }

    /** 文件内最新一期的资产 / 负债合计，用于预览时给用户一个量级对照 */
    private Totals totals(Plan plan, Snapshot snapshot) {
        if (plan.cells.isEmpty()) {
            return new Totals(BigDecimal.ZERO, BigDecimal.ZERO);
        }
        String latest = plan.cells.stream().map(CellEntry::monthKey).max(Comparator.naturalOrder()).orElse("");
        Map<String, Nature> natures = new HashMap<>();
        for (AccountSpec spec : plan.accounts) {
            natures.put(spec.name(), spec.nature());
        }
        BigDecimal asset = BigDecimal.ZERO;
        BigDecimal liability = BigDecimal.ZERO;
        for (CellEntry cell : plan.cells) {
            if (!cell.monthKey().equals(latest)) {
                continue;
            }
            Nature nature = natures.get(cell.accountName());
            if (nature == null) {
                Account existing = snapshot.accounts.get(cell.accountName());
                nature = existing == null ? Nature.ASSET : Nature.of(existing.nature());
            }
            if (nature == Nature.LIABILITY) {
                liability = liability.add(cell.amount());
            } else if (nature == Nature.ASSET) {
                asset = asset.add(cell.amount());
            }
        }
        return new Totals(asset, liability);
    }

    // ==================== 执行导入 ====================

    private ImportPreviewVO applyPlan(Plan plan, String fileName, String format, String mode) {
        boolean replacing = MODE_REPLACE.equals(mode);
        if (replacing) {
            monthRepository.clearAllData();
        }
        Snapshot snapshot = replacing ? new Snapshot(new LinkedHashMap<>(), new LinkedHashMap<>(), new HashMap<>())
                : snapshot();

        int matched = 0;
        int created = 0;
        boolean restoreAttributes = "json".equals(format);

        for (AccountSpec spec : plan.accounts) {
            Account existing = snapshot.accounts.get(spec.name());
            if (existing == null) {
                long id = accountRepository.insert(spec.name(), spec.category().name(), spec.nature().name(),
                        spec.sortNo(), spec.enabled(), spec.remark());
                snapshot.accounts.put(spec.name(), new Account(id, spec.name(), spec.category().name(),
                        spec.category().label(), spec.nature().name(), spec.nature().label(),
                        spec.sortNo(), spec.enabled(), spec.remark(), 0));
                created++;
            } else {
                matched++;
                if (restoreAttributes && attributesDiffer(existing, spec)) {
                    accountRepository.update(existing.id(), spec.name(), spec.category().name(),
                            spec.nature().name(), spec.sortNo(), spec.enabled(), spec.remark());
                    snapshot.accounts.put(spec.name(), new Account(existing.id(), spec.name(),
                            spec.category().name(), spec.category().label(), spec.nature().name(),
                            spec.nature().label(), spec.sortNo(), spec.enabled(), spec.remark(),
                            existing.usedMonths()));
                }
            }
        }

        int monthExisting = 0;
        int monthCreated = 0;
        for (MonthSpec spec : plan.months) {
            Long id = snapshot.monthIds.get(spec.monthKey());
            if (id == null) {
                long newId = monthRepository.insertMonth(spec.monthKey(), spec.snapshotDate(), spec.remark());
                snapshot.monthIds.put(spec.monthKey(), newId);
                monthCreated++;
            } else {
                monthExisting++;
            }
        }

        int insert = 0;
        int update = 0;
        int unchanged = 0;
        for (CellEntry cell : plan.cells) {
            Long monthId = snapshot.monthIds.get(cell.monthKey());
            Account account = snapshot.accounts.get(cell.accountName());
            if (monthId == null || account == null) {
                continue;
            }
            int result = monthRepository.upsertRecord(monthId, account.id(), cell.amount(), cell.remark());
            switch (result) {
                case 1 -> insert++;
                case 2 -> update++;
                default -> unchanged++;
            }
        }

        Totals totals = totals(plan, snapshot);
        List<String> warnings = new ArrayList<>(plan.warnings);
        if ("json".equals(format) && matched > 0) {
            warnings.add("已存在科目的分类 / 性质 / 排序按备份文件还原");
        }
        return new ImportPreviewVO(fileName, format, mode, matched, created, monthExisting, monthCreated,
                insert, update, unchanged, 0,
                totals.asset(), totals.liability(), totals.asset().subtract(totals.liability()),
                warnings, plan.errors);
    }

    private boolean attributesDiffer(Account existing, AccountSpec spec) {
        return !existing.category().equalsIgnoreCase(spec.category().name())
                || !existing.nature().equalsIgnoreCase(spec.nature().name())
                || existing.sortNo() != spec.sortNo()
                || existing.enabled() != spec.enabled()
                || !nullToEmpty(existing.remark()).equals(nullToEmpty(spec.remark()));
    }

    // ==================== 内部工具 ====================

    private Snapshot snapshot() {
        Map<String, Account> accounts = new LinkedHashMap<>();
        for (Account a : accountRepository.findAll()) {
            accounts.put(a.name(), a);
        }
        Map<String, Long> monthIds = new LinkedHashMap<>();
        for (MonthSummary m : monthService.list()) {
            monthIds.put(m.monthKey(), m.id());
        }
        Map<Long, String> idToName = new HashMap<>();
        accounts.values().forEach(a -> idToName.put(a.id(), a.name()));
        Map<String, BigDecimal> cells = new HashMap<>();
        for (MonthRepository.Cell cell : monthRepository.findCells()) {
            String name = idToName.get(cell.accountId());
            if (name != null) {
                cells.put(cell.monthKey() + "|" + name, cell.amount());
            }
        }
        return new Snapshot(accounts, monthIds, cells);
    }

    static BigDecimal parseAmount(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim()
                .replace(",", "")
                .replace("，", "")
                .replace("￥", "")
                .replace("¥", "")
                .replace("元", "")
                .replace(" ", "");
        if (text.isEmpty() || "-".equals(text) || "—".equals(text) || "/".equals(text)) {
            return null;
        }
        boolean negative = text.startsWith("(") && text.endsWith(")");
        if (negative) {
            text = text.substring(1, text.length() - 1);
        }
        try {
            BigDecimal value = new BigDecimal(text);
            return negative ? value.negate() : value;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String toMonthKey(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (MONTH.matcher(trimmed).matches()) {
            return trimmed;
        }
        var matcher = MONTH_HEADER.matcher(trimmed);
        if (matcher.matches()) {
            int month = Integer.parseInt(matcher.group(2));
            if (month >= 1 && month <= 12) {
                return matcher.group(1) + "-" + String.format("%02d", month);
            }
        }
        return null;
    }

    private static String defaultDate(String monthKey, String given) {
        String trimmed = given == null ? null : given.trim();
        if (trimmed != null && trimmed.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            return trimmed;
        }
        return monthKey + "-01";
    }

    private static int indexOf(List<String> header, String... candidates) {
        for (int i = 0; i < header.size(); i++) {
            String value = header.get(i);
            if (value == null) {
                continue;
            }
            String trimmed = value.trim();
            for (String candidate : candidates) {
                if (trimmed.equalsIgnoreCase(candidate)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    // ==================== 内部类型 ====================

    private record AccountSpec(String name, Category category, Nature nature, int sortNo,
                               boolean enabled, String remark) {
    }

    private record MonthSpec(String monthKey, String snapshotDate, String remark) {
    }

    private record CellEntry(String monthKey, String accountName, BigDecimal amount, String remark) {
    }

    private record Totals(BigDecimal asset, BigDecimal liability) {
    }

    private record Snapshot(Map<String, Account> accounts, Map<String, Long> monthIds,
                            Map<String, BigDecimal> cells) {
    }

    private static final class Plan {
        private final List<AccountSpec> accounts = new ArrayList<>();
        private final List<MonthSpec> months = new ArrayList<>();
        private final List<CellEntry> cells = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();
        private final List<String> errors = new ArrayList<>();

        void sortAccounts() {
            accounts.sort(Comparator.comparing(AccountSpec::sortNo).thenComparing(AccountSpec::name));
        }
    }
}
