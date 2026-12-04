package com.asset.summary.web;

import com.asset.summary.common.ApiResponse;
import com.asset.summary.common.BizException;
import com.asset.summary.dto.ImportPreviewVO;
import com.asset.summary.service.DataTransferService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * 数据导入导出。除导出 / 模板为 GET 外，导入相关接口都是 POST，受 CSRF 保护。
 */
@RestController
@RequestMapping("/api/data")
public class DataController {

    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private static final long MAX_UPLOAD_BYTES = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_EXT = Set.of("json", "csv", "txt", "xlsx");

    private final DataTransferService service;

    public DataController(DataTransferService service) {
        this.service = service;
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(defaultValue = "json") String format) {
        return switch (format.toLowerCase(Locale.ROOT)) {
            case "json" -> download(service.exportJson(), "json", MediaType.APPLICATION_JSON);
            case "xlsx", "excel" -> download(service.exportXlsx(), "xlsx", XLSX);
            case "csv" -> download(service.exportCsv().getBytes(StandardCharsets.UTF_8),
                    "csv", new MediaType("text", "csv", StandardCharsets.UTF_8));
            default -> throw new BizException("不支持的导出格式：" + format);
        };
    }

    @GetMapping("/template")
    public ResponseEntity<byte[]> template() {
        return download(service.templateXlsx(), "xlsx", XLSX);
    }

    @PostMapping(value = "/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ImportPreviewVO> preview(@RequestPart("file") MultipartFile file) {
        byte[] bytes = read(file);
        return ApiResponse.ok(service.preview(bytes, file.getOriginalFilename()));
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ImportPreviewVO> doImport(@RequestPart("file") MultipartFile file,
                                                 @RequestParam(defaultValue = "MERGE") String mode) {
        byte[] bytes = read(file);
        return ApiResponse.ok(service.doImport(bytes, file.getOriginalFilename(), mode));
    }

    private byte[] read(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要导入的文件");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new BizException("文件超过 5MB，请拆分后再导入");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!ext.isEmpty() && !ALLOWED_EXT.contains(ext)) {
            throw new BizException("只支持 .json / .xlsx / .csv 文件");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new BizException("读取上传文件失败");
        }
    }

    private ResponseEntity<byte[]> download(byte[] body, String ext, MediaType type) {
        String encoded = URLEncoder.encode(service.fileName(ext), StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(type)
                .body(body);
    }
}
