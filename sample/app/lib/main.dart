import "package:flutter/material.dart";

import "api_client.dart";
import "restore_key_service.dart";

void main() {
  runApp(const ZeroTapSampleApp());
}

class ZeroTapSampleApp extends StatelessWidget {
  const ZeroTapSampleApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: "Zero Tap Sample",
      theme: ThemeData(useMaterial3: true),
      home: const GatePage(),
    );
  }
}

/// 起動直後の振り分け: まずゼロタップ復元を試し、失敗したらログイン画面へ。
class GatePage extends StatefulWidget {
  const GatePage({super.key});

  @override
  State<GatePage> createState() => _GatePageState();
}

class _GatePageState extends State<GatePage> {
  final _api = ApiClient();
  late final _restore = RestoreKeyService(_api);
  String? _userId;
  bool _checking = true;

  @override
  void initState() {
    super.initState();
    _tryRestore();
  }

  Future<void> _tryRestore() async {
    final res = await _restore.tryRestoreSignIn();
    if (!mounted) return;
    setState(() {
      _checking = false;
      _userId = (res is Map) ? res["userId"] as String? : null;
    });
    if (_userId != null) {
      // 復元できた端末でも鍵の同期状態を整える
      await _restore.ensureRestoreKey();
    }
  }

  @override
  Widget build(BuildContext context) {
    if (_checking) {
      return const Scaffold(body: Center(child: CircularProgressIndicator()));
    }
    if (_userId == null) {
      return LoginPage(
        api: _api,
        restore: _restore,
        onSignedIn: (userId) => setState(() => _userId = userId),
      );
    }
    return HomePage(
      api: _api,
      restore: _restore,
      userId: _userId!,
      onSignedOut: () => setState(() => _userId = null),
    );
  }
}

class LoginPage extends StatefulWidget {
  const LoginPage({
    super.key,
    required this.api,
    required this.restore,
    required this.onSignedIn,
  });

  final ApiClient api;
  final RestoreKeyService restore;
  final void Function(String userId) onSignedIn;

  @override
  State<LoginPage> createState() => _LoginPageState();
}

class _LoginPageState extends State<LoginPage> {
  final _username = TextEditingController(text: "demo");
  final _password = TextEditingController(text: "password123");
  String? _error;
  bool _busy = false;

  Future<void> _login() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final res = await widget.api.login(_username.text, _password.text);
      // ログイン成功後にrestore keyを作成（無言）。失敗してもログインは成立させる
      await widget.restore.ensureRestoreKey();
      widget.onSignedIn(res["userId"] as String);
    } catch (e) {
      setState(() => _error = "ログイン失敗: $e");
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text("ログイン")),
      body: Padding(
        padding: const EdgeInsets.all(24),
        child: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            TextField(
              controller: _username,
              decoration: const InputDecoration(labelText: "ユーザー名"),
            ),
            TextField(
              controller: _password,
              obscureText: true,
              decoration: const InputDecoration(labelText: "パスワード"),
            ),
            const SizedBox(height: 16),
            FilledButton(
              onPressed: _busy ? null : _login,
              child: const Text("ログイン"),
            ),
            if (_error != null) ...[
              const SizedBox(height: 16),
              Text(_error!, style: const TextStyle(color: Colors.red)),
            ],
            const SizedBox(height: 24),
            const Text("デモ用: demo / password123"),
          ],
        ),
      ),
    );
  }
}

class HomePage extends StatelessWidget {
  const HomePage({
    super.key,
    required this.api,
    required this.restore,
    required this.userId,
    required this.onSignedOut,
  });

  final ApiClient api;
  final RestoreKeyService restore;
  final String userId;
  final VoidCallback onSignedOut;

  Future<void> _signOut() async {
    // 端末側のrestore key削除（必須）→サーバー側トークン失効
    await restore.clearOnSignOut();
    await api.logout();
    onSignedOut();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text("ホーム")),
      body: Center(
        child: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Text("$userId としてサインイン中"),
            const SizedBox(height: 16),
            FilledButton(onPressed: _signOut, child: const Text("サインアウト")),
          ],
        ),
      ),
    );
  }
}
