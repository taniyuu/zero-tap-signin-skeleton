package com.example.zerotap.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * デモ用ログイン。固定ユーザー demo / password123 のみ。
 * 本番では既存のログイン処理に置き換えること。固定パスワードを本番に持ち込まない。
 */
@RestController
public class AuthController {
    private final TokenService tokenService;

    public AuthController(TokenService tokenService) {
        this.tokenService = tokenService;
    }

    public record LoginRequest(String username, String password) {
    }

    @PostMapping("/auth/login")
    public Map<String, Object> login(@RequestBody LoginRequest request) {
        if (!"demo".equals(request.username()) || !"password123".equals(request.password())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return Map.of(
                "accessToken", tokenService.issue("demo"),
                "tokenType", "Bearer",
                "userId", "demo");
    }

    @PostMapping("/auth/logout")
    public Map<String, Object> logout(@RequestHeader(value = "Authorization", required = false) String auth) {
        if (auth != null && auth.startsWith("Bearer ")) {
            tokenService.revoke(auth.substring("Bearer ".length()));
        }
        return Map.of("status", "ok");
    }

    /** サインイン状態の確認用（認証必須） */
    @GetMapping("/auth/me")
    public Map<String, Object> me(Authentication authentication) {
        return Map.of("userId", authentication.getName());
    }
}
