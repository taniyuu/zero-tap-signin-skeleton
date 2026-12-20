package com.example.zerotap.restorekey;

import com.example.zerotap.auth.TokenService;
import org.springframework.stereotype.Component;

import java.util.Map;

/** サンプル実装: 通常ログインと同じ形式でBearerトークンを発行する */
@Component
public class SampleTokenIssuer implements TokenIssuer {
    private final TokenService tokenService;

    public SampleTokenIssuer(TokenService tokenService) {
        this.tokenService = tokenService;
    }

    @Override
    public Object issueTokensFor(String userId) {
        return Map.of(
                "accessToken", tokenService.issue(userId),
                "tokenType", "Bearer",
                "userId", userId);
    }
}
