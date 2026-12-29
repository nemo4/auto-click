package io.github.nemo4.autoclick

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun ScriptListScreen(
    updates: UpdateChecker,
    scripts: List<Script>,
    unreadableCount: Int,
    serviceOn: Boolean,
    onCreate: () -> Unit,
    onEdit: (Script) -> Unit,
    onDuplicate: (Script) -> Unit,
    onDelete: (Script) -> Unit,
    onOpenController: (Script) -> Unit,
    onPermission: () -> Unit,
    onTest: () -> Unit,
    onSettings: () -> Unit,
) = Page("자동 클릭") {
    var deleting by remember { mutableStateOf<Script?>(null) }

    UpdateCard(updates)
    if (!serviceOn) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("접근성 서비스가 꺼져 있어 실행할 수 없습니다.")
                TextButton(onClick = onPermission) { Text("켜는 방법 보기") }
            }
        }
    }
    if (unreadableCount > 0) Text("읽지 못한 스크립트 파일이 ${unreadableCount}개 있습니다. 지우지 않고 남겨 두었습니다.")

    Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) { Text("새 스크립트") }
    if (scripts.isEmpty()) Text("아직 스크립트가 없습니다.")
    scripts.forEach { script ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(script.name, style = MaterialTheme.typography.titleMedium)
                Text("${script.orientation.label}용 · 단계 ${script.steps.size}개 · ${script.repeat.summary}")
                FlowRow {
                    TextButton(onClick = { onOpenController(script) }) { Text("컨트롤러 열기") }
                    TextButton(onClick = { onEdit(script) }) { Text("편집") }
                    TextButton(onClick = { onDuplicate(script) }) { Text("복제") }
                    TextButton(onClick = { deleting = script }) { Text("삭제") }
                }
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onTest) { Text("터치 테스트") }
        OutlinedButton(onClick = onSettings) { Text("안전 설정") }
    }

    deleting?.let { script ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("스크립트 삭제") },
            text = { Text("\"${script.name}\"을(를) 삭제할까요? 되돌릴 수 없습니다.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(script)
                    deleting = null
                }) { Text("삭제") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("취소") } },
        )
    }
}

private val Repeat.summary
    get() = when (this) {
        is Repeat.Times -> "${count}번 반복"
        is Repeat.For -> "${millis / 1000}초 동안 반복"
        Repeat.UntilStopped -> "멈출 때까지 반복"
    }

@Composable
fun SettingsScreen(settings: Settings, onBack: () -> Unit) = Page("안전 설정", onBack) {
    var gap by remember { mutableStateOf(settings.minGapMs) }
    var maxRun by remember { mutableStateOf(settings.maxRunMinutes) }
    Text("모든 스크립트에 적용됩니다. 다음 실행부터 반영됩니다.")
    NumberField("동작 사이 최소 간격 (ms)", gap, Settings.MIN_GAP_MS, Modifier.fillMaxWidth()) {
        gap = it
        settings.minGapMs = it
    }
    NumberField("최대 실행 시간 (분)", maxRun, Settings.MAX_RUN_MINUTES, Modifier.fillMaxWidth()) {
        maxRun = it
        settings.maxRunMinutes = it
    }
    Text("반복 조건이 더 길거나 무한이어도 최대 실행 시간이 되면 멈춥니다.")
    Text("앱 버전 ${BuildConfig.VERSION_NAME}")
}
