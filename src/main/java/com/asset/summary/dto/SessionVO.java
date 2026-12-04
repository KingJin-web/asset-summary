package com.asset.summary.dto;

/**
 * 当前登录态，前端用于渲染侧边栏用户区与"建议修改密码"提示。
 */
public record SessionVO(
        String username,
        String displayName,
        boolean mustChangePassword,
        String lastLoginAt) {
}
