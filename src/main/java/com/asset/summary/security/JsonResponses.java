package com.asset.summary.security;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * 安全过滤器内直接写 JSON 响应（此时尚未进入 Spring MVC，无法用 ResponseEntity）。
 */
final class JsonResponses {

    private JsonResponses() {
    }

    static void write(HttpServletResponse response, int status, Object body, ObjectMapper mapper)
            throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        mapper.writeValue(response.getWriter(), body);
    }
}
