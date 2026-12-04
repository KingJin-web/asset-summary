package com.asset.summary.web;

import com.asset.summary.common.ApiResponse;
import com.asset.summary.domain.Account;
import com.asset.summary.domain.Category;
import com.asset.summary.domain.Nature;
import com.asset.summary.dto.AccountRequest;
import com.asset.summary.service.AccountService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/accounts")
    public ApiResponse<List<Account>> list() {
        return ApiResponse.ok(accountService.list());
    }

    @PostMapping("/accounts")
    public ApiResponse<Account> create(@RequestBody AccountRequest request) {
        return ApiResponse.ok(accountService.create(request));
    }

    @PutMapping("/accounts/{id}")
    public ApiResponse<Account> update(@PathVariable Long id, @RequestBody AccountRequest request) {
        return ApiResponse.ok(accountService.update(id, request));
    }

    @DeleteMapping("/accounts/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        accountService.delete(id);
        return ApiResponse.ok();
    }

    /** 前端下拉框用的字典 */
    @GetMapping("/meta")
    public ApiResponse<Map<String, Object>> meta() {
        List<Map<String, String>> categories = Arrays.stream(Category.values())
                .map(c -> Map.of("code", c.name(), "label", c.label()))
                .toList();
        List<Map<String, String>> natures = Arrays.stream(Nature.values())
                .map(n -> Map.of("code", n.name(), "label", n.label()))
                .toList();
        return ApiResponse.ok(Map.of("categories", categories, "natures", natures));
    }
}
