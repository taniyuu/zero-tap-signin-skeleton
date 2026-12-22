# ゼロタップサインイン 動くサンプル（Spring Boot + Flutter）

Google Play要件（2027年4月から、サインイン機能のあるアプリは機種変更時に
タップなしでサインイン状態を復元すること）への対応サンプル。
方式は**標準WebAuthn検証**（Android Restore Credentials）。
たたき台（`zero-tap-signin/`）の部品に、起動に必要な接着剤
（ログインAPI、トークン発行、リポジトリ実装、Flutter画面と配線）を足したもの。

> **これはサンプルです。** デモ用固定ユーザー `demo / password123`、
> インメモリのトークン／鍵ストア（再起動で消える）を含みます。
> 本番には持ち込まず、既存の認証・永続化に置き換えてください。

## 構成

```
zero-tap-sample/
  server/   Spring Boot 3.4.13 + WebAuthn4J 0.29.7（Java 21、Maven）
  app/      Flutter（Androidのみ。パッケージ名 com.example.zerotap）
```

### server/
- `POST /auth/login`（デモ用固定ユーザー）→ Bearerトークン発行
- `POST /auth/logout` / `GET /auth/me`
- `POST /restore-keys/options`、`POST /restore-keys`（認証済み）
- `POST /restore-keys/authenticate/options`、`POST /restore-keys/authenticate`（未認証）
- `GET /.well-known/assetlinks.json`（静的配信。値は要差し替え）
- Spring Security: authenticate系とlogin、assetlinksのみpermitAll、他は認証必須。
  Bearer方式（Cookieなし）なのでCSRF無効。Cookie認証に変える場合はCSRF対策が別途必要

### app/
- 起動直後: ゼロタップ復元を試行 → 成功ならホーム、失敗ならログイン画面
- ログイン成功後: restore key作成（無言）→ サーバー登録
- サインアウト: 端末側 `clearCredentialState`（二重クリア）→ サーバーログアウト
- API接続先は `--dart-define=API_BASE_URL=...`（既定 `http://10.0.2.2:8080`＝エミュレータ用）

## clone直後にやること（Flutter側の不足ファイル補完）

このリポジトリにはバイナリファイルが含まれていません。
`sample/app/android/gradle/wrapper/gradle-wrapper.jar` と
`sample/app/android/app/src/main/res/mipmap-*/ic_launcher.png` が無いため、
cloneしたまま `flutter run` するとビルドで止まります。
先に不足ファイルだけを再生成してください（既存ファイルは上書きされません）。

```bash
cd sample/app
flutter create --platforms=android --project-name zero_tap_sample --org com.example .
chmod +x android/gradlew   # macOS/Linuxのみ。実行権限が落ちている場合
git status                 # 追加されたのが不足ファイルだけか確認する
```

- `--project-name` は `pubspec.yaml` の `name:` と合わせること
  （フォルダ名 `app` と違うため、省略すると名前がずれる場合があります）
- `--overwrite` は付けないこと。付けると `lib/main.dart` や
  `AndroidManifest.xml` 等のサンプル実装がテンプレートで上書きされます
- 再生成で `test/widget_test.dart` 等の不要ファイルが増えたら消して構いません

## サーバー起動とスモークテスト

```bash
cd server
mvn spring-boot:run
# 別ターミナルで
curl -s -X POST localhost:8080/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"password123"}'
# → {"accessToken":"...","tokenType":"Bearer","userId":"demo"}
TOKEN=（上のaccessToken）
curl -s localhost:8080/auth/me -H "Authorization: Bearer $TOKEN"
curl -s -X POST localhost:8080/restore-keys/options -H "Authorization: Bearer $TOKEN"
curl -s -X POST localhost:8080/restore-keys/authenticate/options
curl -s localhost:8080/.well-known/assetlinks.json
```

## 実機／エミュレータで移行復元を通す手順（最短）

restore key作成には、RP IDドメインとアプリの紐付け（Digital Asset Links）が必須です。
`example.com` のままでは作成できません。実ドメイン（HTTPS）が必要です。

1. **ドメインを用意し、サーバーをHTTPSで公開する**
   （自前ドメイン＋リバースプロキシ等。assetlinks.jsonが
   `https://<ドメイン>/.well-known/assetlinks.json` で取得できること）
2. **署名証明書フィンガープリントを取得する**（デバッグビルドの場合）

   ```bash
   keytool -list -v -keystore ~/.android/debug.keystore \
     -alias androiddebugkey -storepass android | grep SHA256
   # → AA:BB:... 形式（コロン区切り16進）
   ```

3. **値を3か所に設定する**（形式が違うので注意）
   - `server/src/main/resources/static/.well-known/assetlinks.json`:
     `package_name` と `sha256_cert_fingerprints`（コロン区切り16進のまま）
   - `server/src/main/resources/application.yml`:
     `restore-key.rp-id` = ドメイン、`allowed-origins` =
     `android:apk-key-hash:<フィンガープリントをbase64url化したもの>`
     変換例:

     ```bash
     echo 'AA:BB:...' | tr -d ':' | xxd -r -p | base64 | tr '+/' '-_' | tr -d '=\n'
     ```
   - アプリ起動時の接続先: `--dart-define=API_BASE_URL=https://<ドメイン>`
4. **アプリをビルド・インストールしてログイン**（demo / password123）。
   ログイン後にrestore keyが作成され、サーバーに公開鍵が保存される
5. **移行を再現する**: Android Studio Otter (2025.2.1) 以降の
   Backup and Restore 機能で、別エミュレータ／実機へ復元する
   （Google Play入りイメージ、Play services 24.22以上、Googleアカウント＋画面ロック必須）
6. **復元先でアプリを起動**: ログイン画面なしにホーム画面（サインイン済み）になれば成功
7. サインアウト後に再度復元してもサインイン状態にならないことも確認する

Playアプリ署名を使う本番ビルドでは、フィンガープリントはPlay側証明書の値になります。
デバッグ署名の値を本番設定に混ぜないこと。

## AWSサーバレス（API Gateway + Lambda等）へ載せる場合の注意

このサンプルは単体Spring Bootだが、実機テスト環境をAWSサーバレス構成にする場合の論点:

- **assetlinks.jsonはRP IDドメイン直下でHTTPS配信必須**。
  `https://<ドメイン>/.well-known/assetlinks.json` が200で返ること。
  API Gatewayのカスタムドメインでも、S3+CloudFrontで静的配信してもよいが、
  ドメインは `restore-key.rp-id` およびアプリの接続先と一致させること。
  リダイレクトで別ドメインに飛ばす構成は避ける
- **状態を持つものは外部化必須**: チャレンジ（5分・一度きり）、トークン、
  restore key公開鍵は、このサンプルのインメモリ実装のままではLambdaの
  インスタンス間で共有できず、options発行と検証が別インスタンスに当たって失敗する。
  DynamoDB（TTL付き）等に置き換えること
- **Spring BootをLambdaに載せる場合**は `aws-serverless-java-container` 等のアダプタが要る。
  コールドスタートでチャレンジ有効期限（5分）に影響しないか確認すること。
  代替として、検証エンドポイントだけをLambda関数として書き直す手もある
  （WebAuthn4Jの検証ロジックはそのまま流用できる）
- **IP制限（許可IPを自宅等に絞る場合）**: assetlinks.jsonの取得もAPI呼び出しも、
  **端末が今つながっているネットワークから届く必要がある**。
  自宅Wi-Fiでテストする分には問題ないが、モバイル回線や外出先Wi-Fiでは
  許可IP外になって失敗する（restore key作成も復元もできない）。
  また、assetlinks.jsonの取得はAndroid側（Google Play services）が行うため、
  端末のネットワーク経路で到達できることが前提になる。
  IP制限を掛けるなら、テストは自宅Wi-Fi接続時に限る運用にすること。
  なお自宅のグローバルIPが動的IPの場合は、変わるたびに許可リスト更新が要る点にも注意

## 検証状況（2026-12-20）

- **サーバー: ビルド・起動・スモークテスト済み**。JDK 21 / Spring Boot 3.4.13 /
  WebAuthn4J 0.29.7.RELEASE で `mvn package` 成功、jar起動後curlで確認:
  ログイン成功→トークン発行、誤パスワード401、`/auth/me` 認証あり200・なし401、
  登録options（認証あり200・なし401）、認証options（未認証200）、
  不正なauthenticate 401、assetlinks.json 200、ログアウト後のトークン失効
- **Flutter（Dart）: `flutter analyze` 問題なし**（Flutter 3.38.5）。
  `flutter create` 生成物（gradle wrapper、アイコン等）を補完済み
- **Kotlin / APKビルド: 未検証**。作成環境にAndroid SDKがなく、
  Gradle依存取得もできなかったため。Android Studioのある環境で
  `cd app && flutter run` して確認すること
- WebAuthn `verify` 成功経路と実機移行復元は未実施（下記）

## 未検証・注意点

- WebAuthn `verify` の成功経路（実機で作成したrestore keyのassertion検証）は
  実ドメイン＋実機が要るため未実施。上記手順で確認すること
- Tier 1（`BackupAgent.onRestoreFinished` でのバックグラウンド復元）は未実装。
  このサンプルはTier 2（初回起動時復元）のみ。
  `android:allowBackup="true"` の場合、公式はTier 1＋Tier 2の2段構えを推奨。
  Tier 1はFlutterエンジン起動前のため、Kotlin側でHTTP呼び出しまで完結させる必要がある
- サインアウト時のサーバー側失効は、このサンプルではトークン失効のみ
  （restore keyのサーバー側失効は端末側クリアに任せている）。
  機種変更では同じcredIdが新端末に移るため、通常サインアウトで即失効すると
  移行中の復元を壊す場合がある。全体サインアウト・パスワード変更・紛失時は
  `RestoreKeyService.revokeAllForUser` で即時失効させること
- チャレンジ／トークン／鍵ストアはインメモリ。複数インスタンス・本番では
  Redis／DBに置き換える
- 孤児鍵（アンインストール等で残る）の定期失効は未実装

## 出典

- [Restore Credentials実装ガイド（Android公式）](https://developer.android.com/identity/sign-in/restore-credentials-implementation)
- [Restore Credentialsのテスト（Android公式）](https://developer.android.com/identity/sign-in/test-restore-credentials)
- [WebAuthn4J（GitHub）](https://github.com/webauthn4j/webauthn4j)
- [Spring Security パスキー公式ドキュメント](https://docs.spring.io/spring-security/reference/6.5/servlet/authentication/passkeys.html)
