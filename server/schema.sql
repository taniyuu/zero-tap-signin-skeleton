-- Restore Credentials（ゼロタップサインイン）用テーブル
-- TODO: DB製品に合わせて型を調整する（下記はPostgreSQL想定）
-- restore keyは通常のパスキーと区別するため専用テーブルにする。
-- ユーザー1人に対して複数端末分の鍵が並ぶ（1:N）。

CREATE TABLE restore_keys (
    credential_id            BYTEA       NOT NULL PRIMARY KEY,
    user_id                  TEXT        NOT NULL,  -- TODO: 既存ユーザーテーブルの型・FKに合わせる
    -- AttestedCredentialDataConverterでシリアライズした公開鍵等
    attested_credential_data BYTEA       NOT NULL,
    sign_count               BIGINT      NOT NULL DEFAULT 0,
    created_at               TIMESTAMPTZ NOT NULL,
    last_used_at             TIMESTAMPTZ,
    revoked_at               TIMESTAMPTZ  -- NULLなら有効
);

CREATE INDEX idx_restore_keys_user_id ON restore_keys (user_id);

-- 運用メモ:
-- - アプリのアンインストール等ではサーバーに通知が来ないため、孤児鍵が残る。
--   last_used_at / created_at を見て古い鍵を定期的に失効させる運用を入れること。
-- - 単一端末サインアウト時に即失効させるか、機種変更の移行猶予（TTL）を置くかは
--   サインインモデル次第。退会・パスワード変更・全端末サインアウトでは即時全失効。
