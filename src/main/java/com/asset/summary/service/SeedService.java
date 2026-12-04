package com.asset.summary.service;

import com.asset.summary.domain.Category;
import com.asset.summary.domain.Nature;
import com.asset.summary.repository.AccountRepository;
import com.asset.summary.repository.MonthRepository;
import com.asset.summary.repository.MonthRepository.RecordRow;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 首次启动时把 Excel 余额记录导出的历史数据导入数据库。
 * 表里已有科目数据则跳过，不会覆盖用户后续录入的内容。
 */
@Component
public class SeedService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedService.class);
    private static final String SEED_PATH = "seed/seed.json";

    private final AccountRepository accountRepository;
    private final MonthRepository monthRepository;
    private final ObjectMapper objectMapper;

    public SeedService(AccountRepository accountRepository, MonthRepository monthRepository,
                       ObjectMapper objectMapper) {
        this.accountRepository = accountRepository;
        this.monthRepository = monthRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws Exception {
        if (accountRepository.countAll() > 0) {
            log.info("数据库已有数据，跳过初始化导入");
            return;
        }
        ClassPathResource resource = new ClassPathResource(SEED_PATH);
        if (!resource.exists()) {
            log.warn("未找到初始化数据 {}，跳过", SEED_PATH);
            return;
        }
        SeedFile seed;
        try (InputStream in = resource.getInputStream()) {
            seed = objectMapper.readValue(in, SeedFile.class);
        }
        Map<String, Long> accountIds = new HashMap<>();
        for (SeedAccount account : seed.accounts()) {
            long id = accountRepository.insert(account.name(), Category.of(account.category()).name(),
                    Nature.of(account.nature()).name(),
                    account.sortNo() == null ? 900 : account.sortNo(), true, account.remark());
            accountIds.put(account.name(), id);
        }
        for (SeedMonth month : seed.months()) {
            long monthId = monthRepository.insertMonth(month.monthKey(), month.snapshotDate(), month.remark());
            List<RecordRow> rows = new ArrayList<>();
            for (SeedRecord record : month.records()) {
                Long accountId = accountIds.get(record.account());
                if (accountId == null) {
                    log.warn("初始化数据里出现未知科目：{}", record.account());
                    continue;
                }
                rows.add(new RecordRow(accountId, record.amount() == null ? BigDecimal.ZERO : record.amount(), null));
            }
            monthRepository.replaceRecords(monthId, rows);
        }
        log.info("初始化导入完成：科目 {} 个，月份 {} 个（{} ~ {}）", seed.accounts().size(),
                seed.months().size(),
                seed.months().isEmpty() ? "-" : seed.months().get(0).monthKey(),
                seed.months().isEmpty() ? "-" : seed.months().get(seed.months().size() - 1).monthKey());
    }

    public record SeedFile(List<SeedAccount> accounts, List<SeedMonth> months) {
    }

    public record SeedAccount(String name, String category, String nature, Integer sortNo, String remark) {
    }

    public record SeedMonth(String monthKey, String snapshotDate, String remark, List<SeedRecord> records) {
    }

    public record SeedRecord(String account, BigDecimal amount) {
    }
}
