package com.asset.summary.web;

import com.asset.summary.common.ApiResponse;
import com.asset.summary.domain.MonthDetail;
import com.asset.summary.domain.MonthSummary;
import com.asset.summary.dto.MonthRequest;
import com.asset.summary.service.MonthService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/months")
public class MonthController {

    private final MonthService monthService;

    public MonthController(MonthService monthService) {
        this.monthService = monthService;
    }

    @GetMapping
    public ApiResponse<List<MonthSummary>> list() {
        return ApiResponse.ok(monthService.list());
    }

    /** 录入新月份时沿用最近一次盘点余额，before 传目标月份 */
    @GetMapping("/template")
    public ApiResponse<MonthDetail> template(@RequestParam(required = false) String before) {
        return ApiResponse.ok(monthService.template(before));
    }

    @GetMapping("/{monthKey}")
    public ApiResponse<MonthDetail> detail(@PathVariable String monthKey) {
        return ApiResponse.ok(monthService.detail(monthKey));
    }

    @PostMapping
    public ApiResponse<MonthDetail> create(@RequestBody MonthRequest request) {
        return ApiResponse.ok(monthService.create(request));
    }

    @PutMapping("/{monthKey}")
    public ApiResponse<MonthDetail> update(@PathVariable String monthKey, @RequestBody MonthRequest request) {
        return ApiResponse.ok(monthService.update(monthKey, request));
    }

    @DeleteMapping("/{monthKey}")
    public ApiResponse<Void> delete(@PathVariable String monthKey) {
        monthService.delete(monthKey);
        return ApiResponse.ok();
    }
}
