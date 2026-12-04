package com.asset.summary.web;

import com.asset.summary.common.ApiResponse;
import com.asset.summary.dto.DashboardVO;
import com.asset.summary.dto.MatrixVO;
import com.asset.summary.service.DashboardService;
import com.asset.summary.service.ReportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api")
public class ReportController {

    private final DashboardService dashboardService;
    private final ReportService reportService;

    public ReportController(DashboardService dashboardService, ReportService reportService) {
        this.dashboardService = dashboardService;
        this.reportService = reportService;
    }

    @GetMapping("/dashboard")
    public ApiResponse<DashboardVO> dashboard() {
        return ApiResponse.ok(dashboardService.build());
    }

    @GetMapping("/report/matrix")
    public ApiResponse<MatrixVO> matrix() {
        return ApiResponse.ok(reportService.matrix());
    }

    @GetMapping("/report/export/summary")
    public ResponseEntity<byte[]> exportSummary() {
        return csv("月度汇总", reportService.exportSummaryCsv());
    }

    @GetMapping("/report/export/matrix")
    public ResponseEntity<byte[]> exportMatrix() {
        return csv("科目月度明细", reportService.exportMatrixCsv());
    }

    @GetMapping("/ping")
    public ApiResponse<String> ping() {
        return ApiResponse.ok("pong");
    }

    private ResponseEntity<byte[]> csv(String name, String content) {
        String fileName = java.net.URLEncoder.encode(name + ".csv", StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + fileName)
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(content.getBytes(StandardCharsets.UTF_8));
    }
}
