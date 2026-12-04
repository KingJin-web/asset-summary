package com.asset.summary.domain;

/**
 * 登录账号（只读视图，不含明文密码）。
 */
public record UserAccount(
        long id,
        String username,
        String passwordHash,
        String displayName,
        boolean enabled,
        boolean mustChangePassword,
        String lastLoginAt) {
}
