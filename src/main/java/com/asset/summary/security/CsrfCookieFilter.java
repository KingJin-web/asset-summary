package com.asset.summary.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 保证每个响应都带上 XSRF-TOKEN Cookie。
 *
 * <p>Cookie 形式的 CSRF 令牌默认只在被读取时才写回；静态页面不会主动读取，
 * 前端拿不到令牌就无法提交表单。这里在每次请求后强制取一次令牌，让 Cookie 稳定存在。</p>
 */
class CsrfCookieFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (token != null) {
            token.getToken();
        }
        chain.doFilter(request, response);
    }
}
