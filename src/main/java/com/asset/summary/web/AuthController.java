package com.asset.summary.web;

import com.asset.summary.common.ApiResponse;
import com.asset.summary.dto.PasswordChangeRequest;
import com.asset.summary.dto.SessionVO;
import com.asset.summary.service.AuthService;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * 当前登录态。未登录时返回 data=null（而非 401），登录页据此判断是否直接跳转。
     */
    @GetMapping("/session")
    public ApiResponse<SessionVO> session(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return ApiResponse.ok(null);
        }
        return ApiResponse.ok(authService.describe(authentication.getName()));
    }

    @PutMapping("/password")
    public ApiResponse<SessionVO> changePassword(@RequestBody PasswordChangeRequest request,
                                                 Authentication authentication) {
        SessionVO session = authService.changePassword(authentication.getName(),
                request.currentPassword(), request.newPassword());
        return ApiResponse.ok(session);
    }
}
