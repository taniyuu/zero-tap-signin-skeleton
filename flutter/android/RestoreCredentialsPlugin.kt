package com.example.app // TODO: 自アプリのパッケージ名に置き換える

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CreateRestoreCredentialRequest
import androidx.credentials.CreateRestoreCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetRestoreCredentialOption
import androidx.credentials.RestoreCredential
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.E2eeUnavailableException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Restore Credentials（ゼロタップサインイン）のMethodChannel橋渡し。
 * MainActivity.configureFlutterEngine から register() を呼ぶ（MainActivity.snippet.kt 参照）。
 *
 * 前提: Android 9 (API 28)+ / Google Play services 24.22+ / androidx.credentials 1.5.0+
 * 対応していない端末では例外になるので、Dart側で握りつぶして通常ログインに落とすこと。
 */
object RestoreCredentialsPlugin {

    // TODO: Dart側 restore_key_service.dart のチャンネル名と一致させる
    private const val CHANNEL = "com.example.app/restore_credentials"
    private const val MARKER_FILE = "has_synced_restore_credential"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun register(context: Context, flutterEngine: FlutterEngine) {
        val appContext = context.applicationContext
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "createRestoreKey" -> {
                        val requestJson = call.argument<String>("requestJson")
                        if (requestJson == null) {
                            result.error("BAD_ARGS", "requestJson is required", null)
                        } else {
                            scope.launch {
                                try {
                                    result.success(createRestoreKey(appContext, requestJson))
                                } catch (e: CreateCredentialException) {
                                    result.error("CREATE_FAILED", e.message, e.type)
                                }
                            }
                        }
                    }
                    "getRestoreKey" -> {
                        val requestJson = call.argument<String>("requestJson")
                        if (requestJson == null) {
                            result.error("BAD_ARGS", "requestJson is required", null)
                        } else {
                            scope.launch {
                                try {
                                    result.success(getRestoreKey(appContext, requestJson))
                                } catch (e: NoCredentialException) {
                                    // この端末にrestore keyがない（新規・移行なし）。正常系
                                    result.success(null)
                                } catch (e: GetCredentialException) {
                                    result.error("GET_FAILED", e.message, e.type)
                                }
                            }
                        }
                    }
                    "clearRestoreKey" -> scope.launch {
                        try {
                            clearRestoreKey(appContext)
                            result.success(null)
                        } catch (e: ClearCredentialException) {
                            result.error("CLEAR_FAILED", e.message, e.type)
                        }
                    }
                    // 同期済みマーカーは noBackupFilesDir に置く。
                    // バックアップ対象に置くと新端末に「作成済み」がコピーされ、
                    // 新端末側で鍵を作り直せなくなるため。
                    "hasSyncedMarker" -> result.success(markerFile(appContext).exists())
                    "setSyncedMarker" -> {
                        markerFile(appContext).writeText("1")
                        result.success(null)
                    }
                    "clearSyncedMarker" -> {
                        markerFile(appContext).delete()
                        result.success(null)
                    }
                    else -> result.notImplemented()
                }
            }
    }

    private suspend fun createRestoreKey(context: Context, requestJson: String): String {
        val credentialManager = CredentialManager.create(context)
        val response = try {
            // まずクラウドバックアップ有効で試す
            credentialManager.createCredential(
                context,
                CreateRestoreCredentialRequest(requestJson, isCloudBackupEnabled = true)
            )
        } catch (e: E2eeUnavailableException) {
            // クラウドバックアップ／画面ロック未設定等。端末間転送のみ有効にして再試行
            credentialManager.createCredential(
                context,
                CreateRestoreCredentialRequest(requestJson, isCloudBackupEnabled = false)
            )
        } as CreateRestoreCredentialResponse
        return response.responseJson
    }

    private suspend fun getRestoreKey(context: Context, requestJson: String): String? {
        val credentialManager = CredentialManager.create(context)
        val response = credentialManager.getCredential(
            context,
            GetCredentialRequest(listOf(GetRestoreCredentialOption(requestJson)))
        )
        // RestoreCredentialはPublicKeyCredentialのサブクラスではないので型を間違えないこと
        val credential = response.credential
        return if (credential is RestoreCredential) {
            credential.authenticationResponseJson
        } else {
            null
        }
    }

    private suspend fun clearRestoreKey(context: Context) {
        val credentialManager = CredentialManager.create(context)
        // 公式ガイド推奨の二重クリア（通常のclear + restore credential専用clear）
        credentialManager.clearCredentialState(ClearCredentialStateRequest())
        credentialManager.clearCredentialState(
            ClearCredentialStateRequest(ClearCredentialStateRequest.TYPE_CLEAR_RESTORE_CREDENTIAL)
        )
        markerFile(context).delete()
    }

    private fun markerFile(context: Context): File = File(context.noBackupFilesDir, MARKER_FILE)
}
