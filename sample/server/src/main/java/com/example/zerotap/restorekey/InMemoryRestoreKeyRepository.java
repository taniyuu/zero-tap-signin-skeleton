package com.example.zerotap.restorekey;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * サンプル実装: インメモリ。再起動で消える。
 * 本番ではschema.sql相当のテーブルにJdbcTemplate/JPA等で保存すること。
 */
@Component
public class InMemoryRestoreKeyRepository implements RestoreKeyRepository {
    private final Map<String, RestoreKeyRecord> store = new ConcurrentHashMap<>();

    private static String key(byte[] credentialId) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(credentialId);
    }

    @Override
    public void save(RestoreKeyRecord record) {
        store.put(key(record.credentialId()), record);
    }

    @Override
    public Optional<RestoreKeyRecord> findByCredentialId(byte[] credentialId) {
        return Optional.ofNullable(store.get(key(credentialId)));
    }

    @Override
    public void updateSignCount(byte[] credentialId, long signCount, Instant lastUsedAt) {
        store.computeIfPresent(key(credentialId), (k, r) -> new RestoreKeyRecord(
                r.credentialId(), r.userId(), r.attestedCredentialData(),
                signCount, r.createdAt(), lastUsedAt, r.revokedAt()));
    }

    @Override
    public void revoke(byte[] credentialId, Instant revokedAt) {
        store.computeIfPresent(key(credentialId), (k, r) -> new RestoreKeyRecord(
                r.credentialId(), r.userId(), r.attestedCredentialData(),
                r.signCount(), r.createdAt(), r.lastUsedAt(), revokedAt));
    }

    @Override
    public void revokeAllByUserId(String userId, Instant revokedAt) {
        store.replaceAll((k, r) -> r.userId().equals(userId)
                ? new RestoreKeyRecord(r.credentialId(), r.userId(), r.attestedCredentialData(),
                        r.signCount(), r.createdAt(), r.lastUsedAt(), revokedAt)
                : r);
    }
}
