package com.example.restorekey; // TODO: 自プロジェクトのパッケージ名に置き換える

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * エンドポイント4つ。
 * - POST /restore-keys/options              認証済み（登録用チャレンジ発行）
 * - POST /restore-keys                      認証済み（公開鍵登録）
 * - POST /restore-keys/authenticate/options 未認証（認証用チャレンジ発行）
 * - POST /restore-keys/authenticate         未認証（検証→トークン発行）
 *
 * TODO: 認証済み／未認証の切り分けは既存のSpring Security設定に合わせること。
 *       authenticate系2つはpermitAll、それ以外は既存認証必須。
 *       CSRF対策（カスタムヘッダ必須等）を入れている場合は、アプリからの呼び出しにも適用すること。
 */
@RestController
@RequestMapping("/restore-keys")
public class RestoreKeyController {

    private final RestoreKeyService service;
    private final CurrentUserProvider currentUserProvider;
    private final TokenIssuer tokenIssuer;

    public RestoreKeyController(RestoreKeyService service,
                                CurrentUserProvider currentUserProvider,
                                TokenIssuer tokenIssuer) {
        this.service = service;
        this.currentUserProvider = currentUserProvider;
        this.tokenIssuer = tokenIssuer;
    }

    @PostMapping("/options")
    public Map<String, Object> registrationOptions() {
        String userId = currentUserProvider.requireCurrentUserId();
        return service.registrationOptions(userId);
    }

    @PostMapping
    public Map<String, Object> register(@RequestBody VerifyRequest request) {
        String userId = currentUserProvider.requireCurrentUserId();
        service.register(userId, request.challengeId(), request.responseJson());
        return Map.of("status", "ok");
    }

    @PostMapping("/authenticate/options")
    public Map<String, Object> authenticationOptions() {
        return service.authenticationOptions();
    }

    @PostMapping("/authenticate")
    public Object authenticate(@RequestBody VerifyRequest request) {
        String userId = service.authenticate(request.challengeId(), request.responseJson());
        // TODO: 通常ログインと同じ形式でトークンを返す（Cookie方式ならSet-Cookieに変える）
        return tokenIssuer.issueTokensFor(userId);
    }

    /** responseJsonはCredential Managerが返したJSON文字列そのまま */
    public record VerifyRequest(String challengeId, String responseJson) {
    }
}
