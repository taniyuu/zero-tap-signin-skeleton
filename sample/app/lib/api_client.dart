import "dart:convert";

import "package:http/http.dart" as http;

import "restore_key_service.dart";

/// サーバーAPIクライアント。baseUrlは --dart-define=API_BASE_URL=... で差し替える。
/// 既定値はAndroidエミュレータからホストPCのlocalhostを見る 10.0.2.2。
/// 実機ではPCのLAN IPか、assetlinksを配信する実ドメイン（HTTPS）を指定する。
class ApiClient implements RestoreKeyApi {
  ApiClient({String? baseUrl, this.token})
      : baseUrl = baseUrl ??
            const String.fromEnvironment(
              "API_BASE_URL",
              defaultValue: "http://10.0.2.2:8080",
            );

  final String baseUrl;
  String? token;

  Map<String, String> get _headers => {
        "Content-Type": "application/json",
        if (token != null) "Authorization": "Bearer $token",
      };

  Future<Map<String, dynamic>> _post(String path, [Object? body]) async {
    final res = await http.post(
      Uri.parse("$baseUrl$path"),
      headers: _headers,
      body: body == null ? null : jsonEncode(body),
    );
    if (res.statusCode < 200 || res.statusCode >= 300) {
      throw StateError("POST $path failed: ${res.statusCode} ${res.body}");
    }
    if (res.body.isEmpty) return {};
    return jsonDecode(res.body) as Map<String, dynamic>;
  }

  Future<Map<String, dynamic>> login(String username, String password) async {
    final res = await _post("/auth/login", {
      "username": username,
      "password": password,
    });
    token = res["accessToken"] as String?;
    return res;
  }

  Future<void> logout() async {
    try {
      await _post("/auth/logout");
    } finally {
      token = null;
    }
  }

  @override
  Future<Map<String, dynamic>> fetchRegistrationOptions() =>
      _post("/restore-keys/options");

  @override
  Future<void> registerRestoreKey(String challengeId, String responseJson) =>
      _post("/restore-keys", {
        "challengeId": challengeId,
        "responseJson": responseJson,
      });

  @override
  Future<Map<String, dynamic>> fetchAuthenticationOptions() =>
      _post("/restore-keys/authenticate/options");

  @override
  Future<dynamic> authenticateWithRestoreKey(
      String challengeId, String responseJson) async {
    final res = await _post("/restore-keys/authenticate", {
      "challengeId": challengeId,
      "responseJson": responseJson,
    });
    token = res["accessToken"] as String?;
    return res;
  }
}
