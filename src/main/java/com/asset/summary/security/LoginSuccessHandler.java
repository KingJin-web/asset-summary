package com.asset.summary.security;

import com.asset.summary.common.ApiResponse;
import com.asset.summary.domain.UserAccount;
import com.asset.summary.dto.SessionVO;
import com.asset.summary.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 登录成功：清空失败计数、记录登录时间与 IP、返回当前账号信息。
 */
@Component
public class LoginSuccessHandler implements AuthenticationSuccessHandler {

    private static final Logger log = LoggerFactory.getLogger(LoginSuccessHandler.class);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final LoginAttemptService attempts;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    public LoginSuccessHandler(LoginAttemptService attempts, UserRepository userRepository,
                               ObjectMapper objectMapper) {
        this.attempts = attempts;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        String username = authentication.getName();
        String ip = request.getRemoteAddr();
        attempts.recordSuccess(ip, username);

        UserAccount user = userRepository.findByUsername(username).orElse(null);
        String previousLogin = user == null ? null : user.lastLoginAt();
        if (user != null) {
            userRepository.markLogin(user.id(), ip, LocalDateTime.now().format(TIME));
        }
        log.info("登录成功：账号={} ip={} agent={}", username, ip, agent(request));

        SessionVO session = new SessionVO(username,
                user == null || user.displayName() == null ? username : user.displayName(),
                user != null && user.mustChangePassword(),
                previousLogin);
        JsonResponses.write(response, 200, ApiResponse.ok(session), objectMapper);
    }

    static String agent(HttpServletRequest request) {
        String ua = request.getHeader("User-Agent");
        if (ua == null) {
            return "-";
        }
        return ua.length() > 120 ? ua.substring(0, 120) : ua;
    }
}
