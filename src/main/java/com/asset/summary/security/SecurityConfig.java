package com.asset.summary.security;

import com.asset.summary.common.ApiResponse;
import com.asset.summary.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 访问控制：除登录页与静态资源外，全部要求登录。
 *
 * <p>几个刻意的设计选择：</p>
 * <ul>
 *   <li>会话 Cookie 为 HttpOnly + SameSite=Lax，JS 读不到，跨站请求不会携带；</li>
 *   <li>写操作必须带 X-XSRF-TOKEN 头，配合 SameSite 形成双重防护；</li>
 *   <li>bcrypt 强度 12，单次校验约 200ms，本身就是暴力破解的成本；</li>
 *   <li>未登录访问 API 返回 JSON 401，访问页面则跳登录页并带回跳地址。</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String CSP = String.join("; ",
            "default-src 'self'",
            "base-uri 'self'",
            "object-src 'none'",
            "frame-ancestors 'none'",
            "img-src 'self' data:",
            "font-src 'self' data:",
            "style-src 'self' 'unsafe-inline'",
            // 脚本全部外链、无内联 <script> 与内联事件，因此不需要 unsafe-inline
            "script-src 'self'",
            "connect-src 'self'",
            "form-action 'self'");

    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    public SecurityConfig(UserRepository userRepository, ObjectMapper objectMapper) {
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public UserDetailsService userDetailsService() {
        return username -> userRepository.findByUsername(username)
                .map(u -> User.withUsername(u.username())
                        .password(u.passwordHash())
                        .roles("ADMIN")
                        .disabled(!u.enabled())
                        .build())
                .orElseThrow(() -> new UsernameNotFoundException("账号不存在"));
    }

    @Bean
    public CookieCsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookiePath("/");
        return repository;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           LoginAttemptService attempts,
                                           LoginSuccessHandler successHandler,
                                           LoginFailureHandler failureHandler,
                                           CookieCsrfTokenRepository csrfTokenRepository) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login.html", "/css/**", "/js/**", "/vendor/**",
                                "/favicon.ico", "/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/session").permitAll()
                        // 健康检查：只返回 pong，供反向代理 / 监控探活
                        .requestMatchers(HttpMethod.GET, "/api/ping").permitAll()
                        .requestMatchers("/api/auth/login").permitAll()
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login.html")
                        .loginProcessingUrl("/api/auth/login")
                        .usernameParameter("username")
                        .passwordParameter("password")
                        .successHandler(successHandler)
                        .failureHandler(failureHandler)
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler((request, response, authentication) ->
                                JsonResponses.write(response, 200, ApiResponse.ok(), objectMapper))
                        .deleteCookies("ASSETSESSION", "XSRF-TOKEN")
                        .invalidateHttpSession(true))
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        // 关闭 XOR 掩码：让 Cookie 里的令牌与请求头可直接比对，前端取 Cookie 即可
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CSP))
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(referrer -> referrer
                                .policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.SAME_ORIGIN)))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(this::commence)
                        .accessDeniedHandler(this::deny));

        http.addFilterBefore(new LoginRateLimitFilter(attempts, objectMapper),
                UsernamePasswordAuthenticationFilter.class);
        http.addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class);
        return http.build();
    }

    /** 未登录：接口返回 JSON 401，页面跳登录页 */
    private void commence(HttpServletRequest request, HttpServletResponse response,
                          AuthenticationException exception) throws IOException {
        if (request.getRequestURI().startsWith("/api/")) {
            JsonResponses.write(response, 401,
                    new ApiResponse<>(401, "登录状态已失效，请重新登录", null), objectMapper);
            return;
        }
        String target = request.getRequestURI();
        String query = request.getQueryString();
        if (query != null && !query.isBlank()) {
            target = target + "?" + query;
        }
        response.sendRedirect("/login.html?redirect=" + URLEncoder.encode(target, StandardCharsets.UTF_8));
    }

    /** 已登录但 CSRF 令牌缺失或过期：统一返回 JSON，避免默认错误页格式不一致 */
    private void deny(HttpServletRequest request, HttpServletResponse response,
                      AccessDeniedException exception) throws IOException {
        JsonResponses.write(response, 403,
                new ApiResponse<>(403, "请求校验失败（页面令牌缺失或已过期），请刷新页面后重试", null), objectMapper);
    }
}
