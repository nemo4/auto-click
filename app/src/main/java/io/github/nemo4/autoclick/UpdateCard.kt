package io.github.nemo4.autoclick

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** 새 버전이 있을 때만 보이는 안내. */
@Composable
fun UpdateCard(updates: UpdateChecker) {
    val context = LocalContext.current
    val state by updates.state.collectAsStateWithLifecycle()
    val message = when (val s = state) {
        UpdateState.None -> return
        is UpdateState.Available ->
            if (s.failed) "새 버전을 받지 못했습니다. 다시 눌러 보세요." else "새 버전 ${s.update.tag}이 있습니다."
        is UpdateState.Downloading -> "받는 중… " + (s.percent?.let { "$it%" } ?: "")
        is UpdateState.Ready -> "새 버전 ${s.update.tag}을 받았습니다."
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(message)
            when (val s = state) {
                is UpdateState.Available -> TextButton(onClick = {
                    // 설치 허용을 켜면 앱이 다시 시작될 수 있어 받기 전에 확인한다.
                    if (context.packageManager.canRequestPackageInstalls()) {
                        updates.download()
                    } else {
                        askInstallPermission(context)
                    }
                }) { Text("업데이트") }
                is UpdateState.Ready -> TextButton(onClick = { updates.install(s.file) }) { Text("설치") }
                else -> Unit
            }
        }
    }
}

private fun askInstallPermission(context: Context) {
    Toast.makeText(context, "설치 허용을 켜고 돌아와 업데이트를 다시 눌러 주세요", Toast.LENGTH_LONG).show()
    context.startActivity(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null)),
    )
}
