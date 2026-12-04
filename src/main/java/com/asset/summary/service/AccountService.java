package com.asset.summary.service;

import com.asset.summary.common.BizException;
import com.asset.summary.domain.Account;
import com.asset.summary.domain.Category;
import com.asset.summary.domain.Nature;
import com.asset.summary.dto.AccountRequest;
import com.asset.summary.repository.AccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class AccountService {

    private final AccountRepository repository;

    public AccountService(AccountRepository repository) {
        this.repository = repository;
    }

    public List<Account> list() {
        return repository.findAll().stream()
                .sorted(Comparator.comparingInt(Account::sortNo).thenComparing(Account::id))
                .toList();
    }

    @Transactional
    public Account create(AccountRequest req) {
        if (req == null) {
            throw new BizException("请求体不能为空");
        }
        String name = requireName(req.name());
        if (repository.existsName(name, null)) {
            throw new BizException("科目名称已存在：" + name);
        }
        Category category = parseCategory(req.category());
        Nature nature = parseNature(req.nature());
        int sortNo = req.sortNo() == null ? defaultSort(category) : req.sortNo();
        long id = repository.insert(name, category.name(), nature.name(), sortNo,
                req.enabled() == null || req.enabled(), trim(req.remark()));
        return repository.findById(id).orElseThrow(() -> new BizException("新增科目失败"));
    }

    @Transactional
    public Account update(Long id, AccountRequest req) {
        if (req == null) {
            throw new BizException("请求体不能为空");
        }
        Account old = repository.findById(id).orElseThrow(() -> new BizException("科目不存在"));
        String name = requireName(req.name());
        if (repository.existsName(name, id)) {
            throw new BizException("科目名称已存在：" + name);
        }
        Category category = parseCategory(req.category());
        Nature nature = parseNature(req.nature());
        int sortNo = req.sortNo() == null ? old.sortNo() : req.sortNo();
        boolean enabled = req.enabled() == null ? old.enabled() : req.enabled();
        repository.update(id, name, category.name(), nature.name(), sortNo, enabled, trim(req.remark()));
        return repository.findById(id).orElseThrow(() -> new BizException("科目不存在"));
    }

    @Transactional
    public void delete(Long id) {
        Account account = repository.findById(id).orElseThrow(() -> new BizException("科目不存在"));
        int used = repository.countRecords(id);
        if (used > 0) {
            throw new BizException("科目「" + account.name() + "」已被 " + used + " 条月度记录引用，不能删除；可将其停用");
        }
        repository.delete(id);
    }

    private int defaultSort(Category category) {
        return switch (category) {
            case BANK -> 150;
            case PAY -> 250;
            case INVEST -> 350;
            case RECEIVABLE -> 450;
            case OTHER -> 550;
            case LIABILITY -> 650;
            case VIRTUAL -> 750;
        };
    }

    /**
     * 写路径严格解析：拼写错误直接报 400，而不是静默把负债当成资产
     * （读路径才允许 of() 的 OTHER 兜底）。
     */
    private Category parseCategory(String code) {
        Category category = Category.find(code);
        if (category == null) {
            throw new BizException("未知科目分类：" + code + "，可选值："
                    + Arrays.stream(Category.values()).map(Enum::name).collect(Collectors.joining(" / ")));
        }
        return category;
    }

    private Nature parseNature(String code) {
        Nature nature = Nature.find(code);
        if (nature == null) {
            throw new BizException("未知科目性质：" + code + "，可选值："
                    + Arrays.stream(Nature.values()).map(Enum::name).collect(Collectors.joining(" / ")));
        }
        return nature;
    }

    private String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new BizException("科目名称不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > 32) {
            throw new BizException("科目名称不能超过 32 个字符");
        }
        return trimmed;
    }

    private String trim(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
