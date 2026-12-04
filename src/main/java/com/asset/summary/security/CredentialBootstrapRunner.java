package com.asset.summary.security;

import com.asset.summary.service.AuthService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时确保存在登录账号（首次启动创建管理员并打印初始密码）。
 */
@Component
public class CredentialBootstrapRunner implements ApplicationRunner {

    private final AuthService authService;

    public CredentialBootstrapRunner(AuthService authService) {
        this.authService = authService;
    }

    @Override
    public void run(ApplicationArguments args) {
        authService.bootstrapCredentials();
    }
}
