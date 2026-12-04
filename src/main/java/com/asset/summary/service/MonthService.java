package com.asset.summary.service;

import com.asset.summary.common.BizException;
import com.asset.summary.domain.Account;
import com.asset.summary.domain.MonthDetail;
import com.asset.summary.domain.MonthSummary;
import com.asset.summary.domain.Money;
import com.asset.summary.domain.Nature;
import com.asset.summary.domain.RecordItem;
import com.asset.summary.dto.MonthRequest;
import com.asset.summary.repository.AccountRepository;
import com.asset.summary.repository.MonthRepository;
import com.asset.summary.repository.MonthRepository.RawMonth;
import com.asset.summary.repository.MonthRepository.RecordRow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public class MonthService {

    private static final Pattern MONTH = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private final MonthRepository monthRepository;
    private final AccountRepository accountRepository;

    public MonthService(MonthRepository monthRepository, AccountRepository accountRepository) {
        this.monthRepository = monthRepository;
        this.accountRepository = accountRepository;
    }

    public List<MonthSummary> list() {
        List<RawMonth> raw = monthRepository.findSummaries();
        List<MonthSummary> result = new ArrayList<>(raw.size());
        for (int i = 0; i < raw.size(); i++) {
            RawMonth m = raw.get(i);
            BigDecimal net = m.totalAsset().subtract(m.totalLiability());
            BigDecimal momDelta = null;
            BigDecimal momRate = null;
            if (i > 0) {
                RawMonth prev = raw.get(i - 1);
                BigDecimal prevNet = prev.totalAsset().subtract(prev.totalLiability());
                momDelta = net.subtract(prevNet);
                momRate = Money.rate(net, prevNet);
            }
            result.add(new MonthSummary(m.id(), m.monthKey(), m.snapshotDate(), m.remark(),
                    m.totalAsset(), m.totalLiability(), m.totalVirtual(), net, m.recordCount(),
                    momDelta, momRate));
        }
        return result;
    }

    public MonthDetail detail(String monthKey) {
        RawMonth m = monthRepository.findSummary(monthKey)
                .orElseThrow(() -> new BizException("月份不存在：" + monthKey));
        List<RecordItem> records = monthRepository.findRecords(m.id());
        return MonthDetail.of(m.monthKey(), m.snapshotDate(), m.remark(), records);
    }

    public List<String> monthKeys() {
        return list().stream().map(MonthSummary::monthKey).toList();
    }

    /**
     * 取指定月份之前最近一次盘点，用于「沿用上次余额」。
     * 没有更早的盘点时返回空模板（而不是错误地沿用最新一期）。
     */
    public MonthDetail template(String before) {
        List<MonthSummary> all = list();
        if (all.isEmpty()) {
            return MonthDetail.of(null, null, null, List.of());
        }
        if (before == null || !MONTH.matcher(before).matches()) {
            return detail(all.get(all.size() - 1).monthKey());
        }
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).monthKey().compareTo(before) < 0) {
                return detail(all.get(i).monthKey());
            }
        }
        return MonthDetail.of(null, null, null, List.of());
    }

    @Transactional
    public MonthDetail create(MonthRequest req) {
        requireRecords(req);
        String monthKey = requireMonth(req.monthKey());
        if (monthRepository.existsMonth(monthKey)) {
            throw new BizException("月份 " + monthKey + " 已有盘点记录，请直接编辑");
        }
        long id = monthRepository.insertMonth(monthKey, resolveDate(monthKey, req.snapshotDate()),
                trim(req.remark()));
        monthRepository.replaceRecords(id, toRows(req.records()));
        return detail(monthKey);
    }

    @Transactional
    public MonthDetail update(String monthKey, MonthRequest req) {
        requireRecords(req);
        RawMonth existing = monthRepository.findSummary(monthKey)
                .orElseThrow(() -> new BizException("月份不存在：" + monthKey));
        monthRepository.updateMonth(existing.id(), resolveDate(monthKey, req.snapshotDate()), trim(req.remark()));
        List<RecordRow> rows = toRows(req.records());
        // 合并语义：请求里缺失的科目保留原值，防止停用科目被静默清零。
        // 要清零某科目请显式填 0，而不是从请求里删掉它。
        Map<Long, RecordRow> merged = new LinkedHashMap<>();
        for (RecordRow row : rows) {
            merged.put(row.accountId(), row);
        }
        for (RecordItem item : monthRepository.findRecords(existing.id())) {
            merged.putIfAbsent(item.accountId(),
                    new RecordRow(item.accountId(), Money.nz(item.amount()), item.remark()));
        }
        monthRepository.replaceRecords(existing.id(), new ArrayList<>(merged.values()));
        return detail(monthKey);
    }

    @Transactional
    public void delete(String monthKey) {
        RawMonth existing = monthRepository.findSummary(monthKey)
                .orElseThrow(() -> new BizException("月份不存在：" + monthKey));
        monthRepository.deleteMonth(existing.id());
    }

    private void requireRecords(MonthRequest req) {
        if (req == null || req.records() == null || req.records().isEmpty()) {
            throw new BizException("盘点记录不能为空");
        }
    }

    private List<RecordRow> toRows(List<MonthRequest.Item> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        Map<Long, Account> cache = new LinkedHashMap<>();
        // 同一科目出现多条时合并求和，保证 (month_id, account_id) 唯一
        Map<Long, BigDecimal> merged = new LinkedHashMap<>();
        Map<Long, String> remarks = new LinkedHashMap<>();
        for (MonthRequest.Item item : items) {
            if (item == null || item.accountId() == null) {
                continue;
            }
            Account account = cache.computeIfAbsent(item.accountId(),
                    id -> accountRepository.findById(id)
                            .orElseThrow(() -> new BizException("科目不存在，id=" + id)));
            BigDecimal amount = Money.nz(item.amount());
            // 负债按「欠款金额」正数存储，避免录入时正负混用
            if (Nature.of(account.nature()) == Nature.LIABILITY) {
                amount = amount.abs();
            }
            merged.merge(account.id(), amount, BigDecimal::add);
            remarks.putIfAbsent(account.id(), trim(item.remark()));
        }
        List<RecordRow> rows = new ArrayList<>(merged.size());
        merged.forEach((accountId, amount) ->
                rows.add(new RecordRow(accountId, Money.nz(amount), remarks.get(accountId))));
        return rows;
    }

    private String requireMonth(String monthKey) {
        if (monthKey == null || !MONTH.matcher(monthKey.trim()).matches()) {
            throw new BizException("月份格式应为 yyyy-MM，例如 2026-11");
        }
        return monthKey.trim();
    }

    private String resolveDate(String monthKey, String snapshotDate) {
        if (snapshotDate == null || snapshotDate.isBlank()) {
            return monthKey + "-01";
        }
        try {
            LocalDate date = LocalDate.parse(snapshotDate.trim());
            if (!date.toString().startsWith(monthKey)) {
                throw new BizException("盘点日期必须在 " + monthKey + " 当月内");
            }
            return date.toString();
        } catch (DateTimeParseException e) {
            throw new BizException("盘点日期格式应为 yyyy-MM-dd");
        }
    }

    private String trim(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
