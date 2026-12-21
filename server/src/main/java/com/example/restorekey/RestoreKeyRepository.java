package com.example.restorekey; // TODO: 自プロジェクトのパッケージ名に置き換える

import java.time.Instant;
import java.util.Optional;

/**
 * restore_keys テーブルへのアクセス。実装は既存の永続化方式
 * （JdbcTemplate / MyBatis / JPA等）に合わせて書くこと。
 * スキーマは server/schema.sql 参照。
 */
public interface RestoreKeyRepository {

    /** credential_id は一意。既存があれば上書き（同一端末での再作成）か、失効済みなら復活させないこと */
    void save(RestoreKeyRecord record);

    Optional<RestoreKeyRecord> findByCredentialId(byte[] credentialId);

    void updateSignCount(byte[] credentialId, long signCount, Instant lastUsedAt);

    /** 特定の鍵を失効させる（端末紛失・セッション失効時） */
    void revoke(byte[] credentialId, Instant revokedAt);

    /** ユーザーの全restore keyを失効させる（退会・パスワード変更・全端末サインアウト時） */
    void revokeAllByUserId(String userId, Instant revokedAt);

    /**
     * @param credentialId          WebAuthn credential ID（生バイト）
     * @param userId                アプリ側ユーザーID
     * @param attestedCredentialData AttestedCredentialDataConverterでシリアライズした公開鍵等
     * @param signCount             最後に確認した署名カウンタ
     */
    record RestoreKeyRecord(
            byte[] credentialId,
            String userId,
            byte[] attestedCredentialData,
            long signCount,
            Instant createdAt,
            Instant lastUsedAt,
            Instant revokedAt
    ) {
        public boolean isRevoked() {
            return revokedAt != null;
        }
    }
}
