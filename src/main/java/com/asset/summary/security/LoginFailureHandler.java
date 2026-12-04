package com.asset.summary.security;

import com.asset.summary.common.ApiResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 登录失败：累计失败次数并写审计日志，超过阈值直接返回 429 锁定提示。
 *
 * <p>对外只回「账号或密码不正确」，不区分账号是否存在，避免被用来探测账号。</p>
 */
@Component
public class LoginFailureHandler implements AuthenticationFailureHandler {

    private static final Logger log = LoggerFactory.getLogger(LoginFailureHandler.class);

    private final LoginAttemptService attempts;
    private final ObjectMapper objectMapper;

    public LoginFailureHandler(LoginAttemptService attempts, ObjectMapper objectMapper) {
        this.attempts = attempts;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        String ip = request.getRemoteAddr();
        String username = request.getParameter("username");
        long wait = attempts.recordFailure(ip, username);

        log.warn("登录失败：账号={} ip={} 原因={} agent={}",
                username, ip, exception.getClass().getSimpleName(), LoginSuccessHandler.agent(request));

        if (wait > 0) {
            response.setHeader("Retry-After", String.valueOf(wait));
            JsonResponses.write(response, 429,
                    new ApiResponse<>(429, "尝试次数过多，请 " + LoginRateLimitFilter.minutes(wait) + " 分钟后再试", null),
                    objectMapper);
            return;
        }
        String message = exception instanceof DisabledException ? "账号已停用" : "账号或密码不正确";
        JsonResponses.write(response, 401, new ApiResponse<>(401, message, null), objectMapper);
    }
}
