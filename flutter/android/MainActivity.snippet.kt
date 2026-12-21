// MainActivity.kt への組み込みスニペット（既存のMainActivityに合わせて調整）
// 配置先: android/app/src/main/kotlin/<パッケージ>/MainActivity.kt
// RestoreCredentialsPlugin.kt も同じパッケージに置く

package com.example.app // TODO: 自アプリのパッケージ名

import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine

class MainActivity : FlutterActivity() {
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        RestoreCredentialsPlugin.register(this, flutterEngine)
    }
}
