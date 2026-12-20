package com.example.restorekey; // TODO: 自プロジェクトのパッケージ名に置き換える

/**
 * 既存のトークン発行との合流点。ここはプロジェクト側で実装するプレースホルダ。
 */
public interface TokenIssuer {

    /**
     * restore key検証成功後に、通常ログインと同じセッション／トークンを発行する。
     * TODO: 既存ログイン処理のトークン発行部分を呼び出す。
     * 戻り値はそのままレスポンスJSONになる想定（Mapや専用DTO等、既存形式に合わせる）。
     * Cookieで返す方式なら、Controller側でSet-Cookieする形に変えてよい。
     */
    Object issueTokensFor(String userId);
}
