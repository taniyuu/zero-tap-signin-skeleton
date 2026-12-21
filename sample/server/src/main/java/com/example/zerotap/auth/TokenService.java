package com.example.zerotap.auth;

import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * デモ用の不透明Bearerトークン。サーバー側で保持するので失効可能。
 * 本番では既存のトークン基盤（独自トークン等）に置き換えること。
 */
@Service
public class TokenService {
    private final Map<String, String> tokens = new ConcurrentHashMap<>(); // token -> userId
    private final SecureRandom random = new SecureRandom();

    public String issue(String userId) {
        byte[] buf = new byte[32];
        random.nextBytes(buf);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
        tokens.put(token, userId);
        return token;
    }

    public Optional<String> resolve(String token) {
        return Optional.ofNullable(tokens.get(token));
    }

    public void revoke(String token) {
        tokens.remove(token);
    }
}
