# ゼロタップサインイン（Restore Credentials）たたき台

Google Play要件（2027年4月から、サインイン機能のあるアプリは機種変更時に
タップなしでサインイン状態を復元すること）への対応たたき台。
方式は**標準WebAuthn検証**（largeBlob方式ではない）。
サーバーはSpring Boot + WebAuthn4J直接利用（Spring Securityの `webAuthn()` DSLは使わない）、
クライアントはFlutter + 自前MethodChannel。

> **サーバー側コンパイル確認済み（2026-12-19）**: JDK 21で、Spring Boot 3.4.13 /
> Spring Framework 6.2.15 / Jackson 2.18.5 / WebAuthn4J 0.29.7.RELEASE の組み合わせで
> 全7ファイルがコンパイル成功。`RestoreKeyService`を生成して登録・認証optionsを
> 出力するスモークテストも実行成功。警告は`ServerProperty`コンストラクタの
> deprecated警告2件のみ（動作に影響なし）。
> Flutter（Dart/Kotlin）側と実機での移行復元は未検証。

## 全体像

```
旧端末（サインイン中）
  Flutter ──POST /restore-keys/options（認証済み）──▶ Spring Boot（チャレンジ発行）
  Flutter ──Credential Manager createCredential()──▶ restore key作成（無言）
  Flutter ──POST /restore-keys（認証済み）──▶ Spring Boot（検証・公開鍵保存）

新端末（初回起動、未サインイン）
  Flutter ──POST /restore-keys/authenticate/options（未認証）──▶ チャレンジ発行
  Flutter ──Credential Manager getCredential()──▶ assertion取得（無言）
  Flutter ──POST /restore-keys/authenticate（未認証）──▶ 検証→既存トークン発行に合流
```

前提条件: Android 9 (API 28)+ / Google Play services 24.22+ / `androidx.credentials` 1.5.0+。
非対応端末では通常ログインに落とす（Dart側で例外を握りつぶす実装にしてある）。

## ファイル構成

### server/
- `src/main/java/com/example/restorekey/RestoreKeyController.java` — エンドポイント4つ
- `src/main/java/com/example/restorekey/RestoreKeyService.java` — チャレンジ発行・WebAuthn4J検証・失効
- `src/main/java/com/example/restorekey/RestoreKeyRepository.java` — 永続化インターフェース（実装は要作成）
- `src/main/java/com/example/restorekey/ChallengeStore.java` — チャレンジ保持（インメモリ版同梱）
- `src/main/java/com/example/restorekey/RestoreKeyProperties.java` — 設定プロパティ
- `src/main/java/com/example/restorekey/CurrentUserProvider.java` — 既存認証との合流点（要実装）
- `src/main/java/com/example/restorekey/TokenIssuer.java` — 既存トークン発行との合流点（要実装）
- `schema.sql` — `restore_keys` テーブル（PostgreSQL想定）
- `assetlinks.json` — `/.well-known/assetlinks.json` 用サンプル
- `application-restorekey.yml` — 設定サンプル

依存追加（pom.xml / build.gradle）:

```xml
<dependency>
    <groupId>com.webauthn4j</groupId>
    <artifactId>webauthn4j-core</artifactId>
    <!-- Bootの依存管理には入っていない（spring-boot-dependencies 3.4.13で確認）。
         バージョンは明示指定が必要。Spring Security公式ドキュメント（6.5）が
         示すのは0.29.7.RELEASEで、このたたき台のコンパイル確認もその版。
         最新版（0.32系）はJackson 3依存になるので、Boot 3.4系では0.29系が無難 -->
    <version>0.29.7.RELEASE</version>
</dependency>
```

設定クラスに `@ConfigurationPropertiesScan`（または `@EnableConfigurationProperties(RestoreKeyProperties.class)`）が必要。

### flutter/
- `lib/restore_key_service.dart` — Dart側サービス（ensure / tryRestore / clear）
- `android/RestoreCredentialsPlugin.kt` — MethodChannel実装（create/get/clear＋同期マーカー）
- `android/MainActivity.snippet.kt` — MainActivityへの登録
- `android/build.gradle.snippet` — 依存追加とallowBackupの注意

## 置き換え箇所（プレースホルダ一覧）

最初に置き換えるもの:

1. **パッケージ名**: Java側 `com.example.restorekey`、Kotlin/Dartのチャンネル名 `com.example.app/restore_credentials`、assetlinks.jsonの `package_name`
2. **ドメイン／RP ID**: `application-restorekey.yml` の `rp-id`、`rp-name`
3. **署名証明書**: `allowed-origins` の `android:apk-key-hash:<SHA-256のbase64url>` と、
   assetlinks.jsonの `sha256_cert_fingerprints`（こちらはコロン区切り16進。形式が違うので注意）。
   Playアプリ署名使用時はPlay側証明書、デバッグビルドはデバッグ証明書の値。環境ごとに分ける
4. **assetlinks.jsonの配置**: RP IDドメインの `https://<ドメイン>/.well-known/assetlinks.json` で配信する
5. **CurrentUserProvider実装**: 既存認証（独自トークンCookie等）からユーザーIDを取る
6. **TokenIssuer実装**: 既存ログインのトークン発行に合流させる（Cookie方式ならSet-Cookieに変更）
7. **RestoreKeyRepository実装**: 既存の永続化方式（JdbcTemplate/MyBatis/JPA等）で書く
8. **RestoreKeyApi実装（Dart）**: 既存API層への接続（URL・認証ヘッダ・CSRF用カスタムヘッダ等）
9. **Spring Security設定**: `/restore-keys/authenticate/**` はpermitAll、それ以外は既存認証必須に
10. **user.idの決め方**: たたき台はユーザーIDのSHA-256。不透明な内部IDがあるならそちらでもよいが一貫させる

本番前に見直すもの:

- **ChallengeStore**: 複数インスタンス構成ならRedis等に置き換える（インメモリだとoptionsと検証が別インスタンスに当たって失敗する）
- **孤児鍵の掃除**: アンインストール等で通知なく残る鍵を、`last_used_at` 等で定期失効させる
- **Tier 1（バックグラウンド復元）**: このたたき台はTier 2（初回起動時）のみ。
  `android:allowBackup="true"` なら `BackupAgent.onRestoreFinished()` での復元も公式推奨。
  ただしFlutterエンジン起動前の処理になるため、Kotlin側でHTTP呼び出しまで完結させる必要がある

## セキュリティ上の注意

- **uv=falseを受け入れる**: restore keyのassertionはユーザー検証なし（uv=false）・ユーザー存在あり（up=true）で来る。
  検証は `userVerificationRequired=false, userPresenceRequired=true`。通常パスキーと検証ポリシーを混ぜないこと
- **origin照合**: `android:apk-key-hash:...` の許可リスト照合を外さない。署名証明書が変わるとoriginも変わる
- **チャレンジ**: 32バイト乱数、サーバー側保持、有効期限5分、一度きり使用（consumeで削除）
- **sign_count**: WebAuthn4Jが単調増加を検証する。検証成功後にDBへ更新すること（たたき台は実装済み）
- **失効タイミング**:
  - サインアウト時: 端末側 `clearCredentialState`（二重クリア）＋マーカー削除は必須。
    サーバー側を即失効させるか移行猶予TTLを置くかはサインインモデル次第
    （機種変更では同じcredIdが新端末にコピーされるため、旧端末サインアウトの扱いが曖昧になる）
  - 退会・パスワード変更・全端末サインアウト・端末紛失: サーバー側で即時失効（`revokeAllForUser`）
  - ローカル削除だけでは不十分（クラウドバックアップの削除は非同期。オフライン端末では実行されない）
- **失敗理由を返さない**: 認証失敗は一律401（鍵の有無を漏らさない）
- **生トークンのバックアップ除外**: セッショントークンを保存するファイルは
  `noBackupFilesDir` に置くか `dataExtractionRules` で除外する。同期マーカーも同様（たたき台は対応済み）
- **1ユーザー:N鍵**: 端末ごとに鍵が増える。単一セッション制約があるなら、復元成功時に旧端末セッションを失効させる

## テスト手順

1. Android Studio Otter (2025.2.1) 以降の Backup and Restore 機能で、
   実機2台なしにクラウド／端末間転送の復元を再現できる
2. 確認項目:
   - ログイン後にrestore keyが作成され、サーバーに公開鍵が保存される
   - 復元後の初回起動で、ログイン画面なしにサインイン状態になる
   - サインアウト後に復元してもサインイン状態にならない（端末側クリア＋サーバー失効）
   - Play servicesが古い／画面ロックなしの端末で、通常ログインに落ちる（クラッシュしない）
   - チャレンジ再利用・期限切れが401になる
3. デバッグ署名と本番（Play）署名でorigin／assetlinksの値が違う点に注意。
   テスト環境の値を本番設定に混ぜない

## 未検証点

- サーバー側コンパイルは確認済み（上記）。ただしattestation/assertionの実データでの
  検証（`verify`の成功経路）は未実施。実機で作成したrestore keyのresponseJsonで確認すること
- Dart / Kotlin側はコンパイル未確認
- 実機でのcreate/get/clear、E2eeUnavailableExceptionフォールバック、移行復元の動作
- Tier 1（BackupAgent）未実装。Tier 2のみでPlay要件を満たすかは、要件文面と実測で確認すること
  （合否は「復元が成功するか」で測られるとされる）

## 出典

- [Restore Credentials実装ガイド（Android公式）](https://developer.android.com/identity/sign-in/restore-credentials-implementation)
- [Restore Credentialsのテスト（Android公式）](https://developer.android.com/identity/sign-in/test-restore-credentials)
- [WebAuthn4J（GitHub）](https://github.com/webauthn4j/webauthn4j)
- [WebAuthn4Jリファレンス](https://webauthn4j.github.io/webauthn4j/en/)
- [Spring Security パスキー公式ドキュメント](https://docs.spring.io/spring-security/reference/6.5/servlet/authentication/passkeys.html)
