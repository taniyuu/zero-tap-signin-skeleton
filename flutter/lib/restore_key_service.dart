import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

/// サーバーAPI呼び出し。既存のHTTPクライアント／認証ヘッダ付与に合わせて実装する。
/// TODO: 既存API層への接続を実装する（URL・認証Cookie/ヘッダ・CSRF用カスタムヘッダ等）。
abstract class RestoreKeyApi {
  /// POST /restore-keys/options（認証済み）→ {"challengeId": ..., "options": {...}}
  Future<Map<String, dynamic>> fetchRegistrationOptions();

  /// POST /restore-keys（認証済み）body: {"challengeId": ..., "responseJson": ...}
  Future<void> registerRestoreKey(String challengeId, String responseJson);

  /// POST /restore-keys/authenticate/options（未認証）
  Future<Map<String, dynamic>> fetchAuthenticationOptions();

  /// POST /restore-keys/authenticate（未認証）→ トークン等（既存ログインと同じ形式）
  /// 失敗時は例外を投げること。
  Future<dynamic> authenticateWithRestoreKey(
      String challengeId, String responseJson);
}

/// ゼロタップサインイン（Restore Credentials）のDart側サービス。
///
/// 使い方:
/// - ログイン成功後／サインイン済みでアプリ起動時: [ensureRestoreKey]
/// - 未サインインで初回起動時（ログイン画面を出す前）: [tryRestoreSignIn]
/// - サインアウト時: [clearOnSignOut]（必須。忘れると次の端末で勝手に復元される）
///
/// Android以外・非対応端末では何もせず通常フローに落とす。
class RestoreKeyService {
  RestoreKeyService(this._api);

  final RestoreKeyApi _api;

  // TODO: Kotlin側 RestoreCredentialsPlugin のチャンネル名と一致させる
  static const _channel = MethodChannel('com.example.app/restore_credentials');

  bool get _isAndroid => defaultTargetPlatform == TargetPlatform.android;

  /// サインイン済みの状態で呼ぶ。未作成ならrestore keyを作成してサーバーに登録する。
  Future<void> ensureRestoreKey() async {
    if (!_isAndroid) return;
    try {
      final hasMarker =
          await _channel.invokeMethod<bool>('hasSyncedMarker') ?? false;
      if (hasMarker) return;

      final res = await _api.fetchRegistrationOptions();
      final challengeId = res['challengeId'] as String;
      final optionsJson = jsonEncode(res['options']);

      final responseJson = await _channel.invokeMethod<String>(
        'createRestoreKey',
        {'requestJson': optionsJson},
      );
      if (responseJson == null) return;

      await _api.registerRestoreKey(challengeId, responseJson);
      // サーバー保存が成功してからマーカーを立てる（失敗時は次回起動で再試行）
      await _channel.invokeMethod('setSyncedMarker');
    } on PlatformException {
      // 非対応端末（Play services古い等）。通常利用に影響させない
    } catch (_) {
      // ネットワーク失敗等。次回起動時に再試行される
    }
  }

  /// 未サインイン状態で呼ぶ。復元できればトークン等を返し、できなければnull。
  /// 呼び出し側はnullなら通常のログイン画面へ進むこと。
  Future<dynamic> tryRestoreSignIn() async {
    if (!_isAndroid) return null;
    try {
      final res = await _api.fetchAuthenticationOptions();
      final challengeId = res['challengeId'] as String;
      final optionsJson = jsonEncode(res['options']);

      final responseJson = await _channel.invokeMethod<String>(
        'getRestoreKey',
        {'requestJson': optionsJson},
      );
      if (responseJson == null) return null; // この端末に鍵がない

      return await _api.authenticateWithRestoreKey(challengeId, responseJson);
    } on PlatformException {
      return null;
    } catch (_) {
      return null;
    }
  }

  /// サインアウト時に必ず呼ぶ。端末側の鍵とマーカーを消す。
  /// サーバー側の失効（revokeAllForUser等）も併せて行うこと。
  Future<void> clearOnSignOut() async {
    if (!_isAndroid) return;
    try {
      await _channel.invokeMethod('clearRestoreKey');
    } on PlatformException {
      // 消せなくてもサインアウト自体は止めない。サーバー側失効で担保する
    }
  }
}
