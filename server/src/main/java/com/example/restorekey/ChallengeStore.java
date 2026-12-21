package com.example.restorekey; // TODO: 自プロジェクトのパッケージ名に置き換える

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * チャレンジの保持。一度きり使用（consumeで削除）と有効期限を保証する。
 *
 * たたき台としてインメモリ実装を置く。本番で複数インスタンス構成なら
 * Redis等、インスタンス間で共有できるストアに置き換えること。
 * （options発行と検証が別インスタンスに当たると失敗するため）
 */
public interface ChallengeStore {

    void put(String challengeId, Entry entry);

    /** 取得と同時に削除する。再利用はできない */
    Optional<Entry> consume(String challengeId);

    enum Purpose { REGISTRATION, AUTHENTICATION }

    /**
     * @param userId REGISTRATION時は認証済みユーザーID、AUTHENTICATION時はnull
     */
    record Entry(byte[] challenge, String userId, Purpose purpose, Instant expiresAt) {
        public boolean isExpired(Instant now) {
            return now.isAfter(expiresAt);
        }
    }

    @Component
    class InMemory implements ChallengeStore {
        private final Map<String, Entry> map = new ConcurrentHashMap<>();

        @Override
        public void put(String challengeId, Entry entry) {
            // 期限切れの掃除（たたき台なのでput時に間引く。本番ストアではTTL機能を使う）
            Instant now = Instant.now();
            map.entrySet().removeIf(e -> e.getValue().isExpired(now));
            map.put(challengeId, entry);
        }

        @Override
        public Optional<Entry> consume(String challengeId) {
            Entry entry = map.remove(challengeId);
            if (entry == null || entry.isExpired(Instant.now())) {
                return Optional.empty();
            }
            return Optional.of(entry);
        }
    }

    static Instant expiryFromNow(long ttlSeconds) {
        return Instant.now().plus(Duration.ofSeconds(ttlSeconds));
    }
}
