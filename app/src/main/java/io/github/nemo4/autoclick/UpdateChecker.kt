package io.github.nemo4.autoclick

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val LATEST_API = "https://api.github.com/repos/nemo4/auto-click/releases/latest"
private const val APK_NAME = "nemo-auto-click.apk"

data class Update(val versionCode: Int, val tag: String, val apkUrl: String)

sealed interface UpdateState {
    data object None : UpdateState
    data class Available(val update: Update, val failed: Boolean = false) : UpdateState

    /** [percent]는 크기를 모르면 null. */
    data class Downloading(val update: Update, val percent: Int?) : UpdateState
    data class Ready(val update: Update, val file: File) : UpdateState
}

/**
 * 앱 안 업데이트. GitHub Releases의 최신 버전(v1.0.<번호>)이 지금 앱보다 새것이면 알리고, 받아서 설치 화면에 넘긴다.
 * 같은 서명 키가 아니면 안드로이드가 설치를 거부한다.
 */
class UpdateChecker(private val context: Context, private val scope: CoroutineScope = MainScope()) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.None)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    fun check() {
        if (_state.value != UpdateState.None) return
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                try {
                    open(LATEST_API) { conn ->
                        findUpdate(conn.inputStream.bufferedReader().use { it.readText() }, BuildConfig.VERSION_CODE)
                    }
                } catch (_: IOException) {
                    null // 인터넷이 없으면 조용히 넘어가고 다음에 켤 때 다시 확인한다.
                }
            }
            if (found != null && _state.value == UpdateState.None) _state.value = UpdateState.Available(found)
        }
    }

    fun download() {
        val update = (_state.value as? UpdateState.Available)?.update ?: return
        _state.value = UpdateState.Downloading(update, null)
        scope.launch {
            _state.value = try {
                UpdateState.Ready(update, withContext(Dispatchers.IO) { fetch(update) })
            } catch (_: IOException) {
                UpdateState.Available(update, failed = true)
            }
        }
    }

    /** 안드로이드 설치 화면을 띄운다. */
    fun install(file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun fetch(update: Update): File {
        val dir = File(context.cacheDir, "updates")
        dir.deleteRecursively() // 예전에 받은 파일 정리
        if (!dir.mkdirs()) throw IOException("폴더를 만들 수 없음: $dir")
        val file = File(dir, "nemo-auto-click-${update.tag}.apk")
        open(update.apkUrl) { conn ->
            val total = conn.contentLengthLong
            var done = 0L
            conn.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        if (total > 0) {
                            _state.value = UpdateState.Downloading(update, (done * 100 / total).toInt())
                        }
                    }
                }
            }
            if (total > 0 && done != total) throw IOException("받다가 끊김: $done/$total")
        }
        return file
    }

    private fun <T> open(address: String, read: (HttpURLConnection) -> T): T {
        val conn = URL(address).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "NemoAutoClick (Android)")
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            return read(conn)
        } finally {
            conn.disconnect()
        }
    }
}

/** GitHub의 최신 릴리스 응답에서 [currentCode]보다 새 버전을 찾는다. 없거나 모르는 형식이면 null. */
fun findUpdate(releaseJson: String, currentCode: Int): Update? = try {
    val release = Json.parseToJsonElement(releaseJson).jsonObject
    val tag = release.getValue("tag_name").jsonPrimitive.content
    val code = tag.substringAfterLast('.').toIntOrNull()
    val apkUrl = release.getValue("assets").jsonArray
        .map { it.jsonObject }
        .find { it["name"]?.jsonPrimitive?.content == APK_NAME }
        ?.getValue("browser_download_url")?.jsonPrimitive?.content
    if (code != null && code > currentCode && apkUrl != null) Update(code, tag, apkUrl) else null
} catch (_: IllegalArgumentException) {
    null
} catch (_: NoSuchElementException) {
    null
}
