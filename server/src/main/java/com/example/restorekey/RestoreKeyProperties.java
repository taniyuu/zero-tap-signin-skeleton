package com.example.restorekey; // TODO: 自プロジェクトのパッケージ名に置き換える

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml の restore-key: 配下に対応。
 * 例は server/application-restorekey.yml を参照。
 */
@ConfigurationProperties(prefix = "restore-key")
public record RestoreKeyProperties(
        /** RP ID。ドメインそのもの（例: example.com）。スキームやパスは付けない */
        String rpId,
        /** RP表示名（例: Example App） */
        String rpName,
        /**
         * 許可するorigin一覧。Androidアプリは
         * android:apk-key-hash:<署名証明書SHA-256のbase64url（パディングなし）>
         * 形式。Playアプリ署名を使っている場合はPlay側の証明書のもの。
         * デバッグ署名と本番署名で値が違うので、環境ごとに分けること。
         */
        java.util.List<String> allowedOrigins,
        /** チャレンジ有効期限（秒） */
        long challengeTtlSeconds
) {
    public RestoreKeyProperties {
        if (challengeTtlSeconds <= 0) {
            challengeTtlSeconds = 300;
        }
    }
}
