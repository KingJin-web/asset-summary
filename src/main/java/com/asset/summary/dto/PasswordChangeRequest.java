package com.asset.summary.dto;

/**
 * 修改密码请求。
 */
public record PasswordChangeRequest(String currentPassword, String newPassword) {
}
