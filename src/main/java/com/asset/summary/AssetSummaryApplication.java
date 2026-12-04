package com.asset.summary;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 月度资产汇总系统启动类。
 * 默认使用 SQLite（data/asset.db），加 --spring.profiles.active=mysql 可切到 MySQL。
 */
@SpringBootApplication
public class AssetSummaryApplication {

    public static void main(String[] args) throws IOException {
        // SQLite 数据库文件目录，提前创建，避免首次启动建库失败
        Files.createDirectories(Path.of("data"));
        SpringApplication.run(AssetSummaryApplication.class, args);
    }
}
