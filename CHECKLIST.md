# Zero Tap Sign-In（Restore Credentials）追加チェックリスト

前提: Flutter / Spring Boot 3.4以上（正確な版は未確認）/ 失効可能なトークン / パスキー基盤なし。
本線は標準WebAuthn検証方式。以下は公式実装ガイドで確認した、先の全体像に足すべき点。
出典: https://developer.android.com/identity/sign-in/restore-credentials-implementation （2026-12-18更新）
テスト: https://developer.android.com/identity/sign-in/test-restore-credentials

## 1. 復元は2段構えが公式推奨（Flutterではここが追加作業）

- Tier 1（推奨）: `BackupAgent.onRestoreFinished()` で端末セットアップ直後にバックグラウンド復元。アプリ初回起動前にサインイン済みになり、プッシュ通知や同期も先に動く。
- Tier 2（フォールバック）: 起動時 `Activity.onCreate()` で復元。Tier 1が失敗した場合（セットアップ時オフライン等）や `android:allowBackup="false"` の場合の受け皿。
- 注意: Tier 1はFlutterエンジンが動いていない状態で走る。MethodChannel経由では呼べないので、Kotlin側から直接サーバーのチャレンジ取得→assertion送信まで書く必要がある。`BackupAgent` のマニフェスト宣言も要る。
- `allowBackup="false"` ならTier 2のみでも成立するが、公式は `true` への変更を推奨。その場合は生トークンをバックアップ対象から除外する（`getNoBackupFilesDir()` か dataExtractionRules / fullBackupContent の exclude）こととセットで検討する。restore key自体の転送は allowBackup に依存しない。

## 2. 作成済みフラグの置き場所

- 「この端末で作成済み」の同期マーカーは `Context.getNoBackupFilesDir()` に置く。
- SharedPreferences等のバックアップ対象に置くと、新端末に「作成済み=true」がコピーされ、新端末側で鍵の作成・ローテーションが走らなくなる。
- マーカーはサーバーが公開鍵の保存を確認した後に書く。
- 作成はログイン直後だけでなく、既存サインイン済みユーザーのアプリ起動時（未作成なら）にも走らせる。
- `E2eeUnavailableException` の場合は `isCloudBackupEnabled=false` で再試行するフォールバックが公式手順。

## 3. 削除は二重クリア

- サインアウト時は `clearCredentialState()` を2回: 通常の `ClearCredentialStateRequest()` と `TYPE_CLEAR_RESTORE_CREDENTIAL` 指定の両方。片方だけだとrestore keyが残る。
- ローカルの同期マーカーも消す。

## 4. サーバー側の鍵ライフサイクル（設計判断が要る）

- restore keyはパスキーと区別してタグ付けし、パスキー管理UIに出さない。検証は `uv=false`（`up=true`）を許容。
- ユーザー:鍵は 1:N（スマホ＋タブレット等、端末ごとに最大1つ）。機種変更では同じ鍵ペアと `credId` が新端末へ移って再ラップされる（新規発行ではない）。旧端末のコピーもサインアウト等まで使える。
- そのため「サインアウトしたら即サーバー側失効」と単純にやると、移行途中の新端末の復元を壊す場合がある。公式は通常の単体サインアウトでは移行用TTLの間は公開鍵を有効に保ち、全体サインアウト・パスワードリセット・紛失報告のときだけ即時失効、という切り分けを推奨。
- 単一端末セッションを強制している場合は、新端末での復元サインイン時に旧端末セッションをサーバー側で無効化する（Androidから旧端末へ自動通知は来ない）。
- アンインストールやストレージ消去はサーバーに通知されないので、孤児鍵のTTL／上限ローテーションが要る。
- originは `android:apk-key-hash:<署名証明書SHA-256のbase64url>`。Play App Signing利用時はアップロード鍵ではなくアプリ署名鍵のもの（デバッグ鍵は非本番のみ追加）。

## 5. テスト

- Android StudioのBackup and Restore、または `adb shell bmgr` で実機2台・初期化なしに再現可能（公式テストガイド）。
- 前提: Android Studio Otter 2025.2.1以上、Google Play入りイメージ、Play services 24.22以上（largeBlobなら26.43以上）、Googleアカウント＋画面ロック（E2EE有効化のため）。
- クラウド復元テストには `allowBackup="true"` が必要。D2Dテストは不要。
- Tier 2フォールバックは、復元時に機内モードにしてTier 1を失敗させ、解除後に初回起動で復元するかで確認できる。

## 未確認（たたき台を作る前に決まると楽な点）

- Spring Bootの正確なバージョン（3.4系か4系かで依存の置き方が変わる）
- `android:allowBackup` の現在値（Tier 1を入れるか、Tier 2のみでいくか）
- 単一端末セッション強制の有無（移行TTLと旧端末無効化の設計に効く）
