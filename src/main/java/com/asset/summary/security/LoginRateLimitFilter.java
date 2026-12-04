package com.asset.summary.security;

import com.asset.summary.common.ApiResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 登录接口限流：在认证过滤器之前拦下已被锁定的来源，直接返回 429。
 */
class LoginRateLimitFilter extends OncePerRequestFilter {

    private static final String LOGIN_PATH = "/api/auth/login";

    private final LoginAttemptService attempts;
    private final ObjectMapper objectMapper;

    LoginRateLimitFilter(LoginAttemptService attempts, ObjectMapper objectMapper) {
        this.attempts = attempts;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !("POST".equalsIgnoreCase(request.getMethod()) && LOGIN_PATH.equals(request.getRequestURI()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        long wait = attempts.lockedSeconds(request.getRemoteAddr(), request.getParameter("username"));
        if (wait > 0) {
            response.setHeader("Retry-After", String.valueOf(wait));
            JsonResponses.write(response, 429,
                    new ApiResponse<>(429, "尝试次数过多，请 " + minutes(wait) + " 分钟后再试", null),
                    objectMapper);
            return;
        }
        chain.doFilter(request, response);
    }

    static String minutes(long seconds) {
        return String.valueOf(Math.max(1, (seconds + 59) / 60));
    }
}
