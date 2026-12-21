package com.example.restorekey; // TODO: 自プロジェクトのパッケージ名に置き換える

/**
 * 既存認証との合流点。ここはプロジェクト側で実装するプレースホルダ。
 */
public interface CurrentUserProvider {

    /**
     * 認証済みリクエストからユーザーIDを取得する。
     * TODO: 既存の認証（独自トークンCookie等）の仕組みに合わせて実装する。
     * 例: SecurityContextHolder、リクエスト属性、自前フィルタがセットした値など。
     * 未認証なら例外（401相当）を投げること。
     */
    String requireCurrentUserId();
}
