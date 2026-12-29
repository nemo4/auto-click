package com.nemo4.autoclick.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nemo4.autoclick.data.Limits
import com.nemo4.autoclick.data.MAX_STEPS
import com.nemo4.autoclick.data.Point
import com.nemo4.autoclick.data.Repeat
import com.nemo4.autoclick.data.Script
import com.nemo4.autoclick.data.Step
import com.nemo4.autoclick.data.points
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val LONG_PRESS_MS = 600L

/** 바꾸는 즉시 저장된다. */
@Composable
fun EditScreen(
    script: Script,
    onChange: (Script) -> Unit,
    onOpenController: () -> Unit,
    onBack: () -> Unit,
) = Page("스크립트 편집", onBack) {
    var name by remember(script.id) { mutableStateOf(script.name) }
    var pickingApp by remember { mutableStateOf(false) }
    fun setSteps(steps: List<Step>) = onChange(script.copy(steps = steps))

    OutlinedTextField(
        value = name,
        onValueChange = {
            name = it.take(50)
            if (name.isNotBlank()) onChange(script.copy(name = name.trim()))
        },
        label = { Text("이름") },
        isError = name.isBlank(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )

    Text("반복", style = MaterialTheme.typography.titleMedium)
    RepeatEditor(script.repeat) { onChange(script.copy(repeat = it)) }

    Text("대상 앱", style = MaterialTheme.typography.titleMedium)
    Text(script.targetPackage?.let { "$it 을(를) 벗어나면 멈춥니다." } ?: "정하지 않음. 어느 앱에서나 실행합니다.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { pickingApp = true }) { Text("앱 고르기") }
        if (script.targetPackage != null) {
            TextButton(onClick = { onChange(script.copy(targetPackage = null)) }) { Text("해제") }
        }
    }

    Text("단계 (${script.steps.size}/$MAX_STEPS)", style = MaterialTheme.typography.titleMedium)
    if (script.steps.isEmpty()) Text("아래에서 단계를 넣거나, 컨트롤러의 \"추가\" 버튼으로 지점을 찍으세요.")
    script.steps.forEachIndexed { index, step ->
        StepCard(
            number = index + 1,
            step = step,
            canMoveUp = index > 0,
            canMoveDown = index < script.steps.lastIndex,
            onChange = { setSteps(script.steps.replaced(index, it)) },
            onMove = { by -> setSteps(script.steps.moved(index, index + by)) },
            onDelete = { setSteps(script.steps.filterIndexed { i, _ -> i != index }) },
        )
    }
    if (script.steps.size < MAX_STEPS) {
        val center = Point(0.5f, 0.5f)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { setSteps(script.steps + Step.Tap(center)) }) { Text("탭") }
            OutlinedButton(onClick = { setSteps(script.steps + Step.Tap(center, holdMs = LONG_PRESS_MS)) }) {
                Text("길게 누르기")
            }
            OutlinedButton(onClick = {
                setSteps(script.steps + Step.Swipe(Point(0.5f, 0.7f), Point(0.5f, 0.3f)))
            }) { Text("스와이프") }
            OutlinedButton(onClick = { setSteps(script.steps + Step.Wait(1_000)) }) { Text("대기") }
        }
    }

    Text("위치는 컨트롤러를 열어 번호 마커를 끌어서 정합니다. 여기서 바꾼 내용은 바로 저장됩니다.")
    Button(onClick = onOpenController, modifier = Modifier.fillMaxWidth()) { Text("컨트롤러 열기") }

    if (pickingApp) {
        AppPicker(
            onPick = {
                onChange(script.copy(targetPackage = it))
                pickingApp = false
            },
            onDismiss = { pickingApp = false },
        )
    }
}

@Composable
private fun RepeatEditor(repeat: Repeat, onChange: (Repeat) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = repeat is Repeat.Times,
            onClick = { if (repeat !is Repeat.Times) onChange(Repeat.Times(10)) },
            label = { Text("횟수") },
        )
        FilterChip(
            selected = repeat is Repeat.For,
            onClick = { if (repeat !is Repeat.For) onChange(Repeat.For(60_000)) },
            label = { Text("시간") },
        )
        FilterChip(
            selected = repeat is Repeat.UntilStopped,
            onClick = { onChange(Repeat.UntilStopped) },
            label = { Text("멈출 때까지") },
        )
    }
    when (repeat) {
        is Repeat.Times -> NumberField("횟수", repeat.count.toLong(), Limits.REPEAT_COUNT) {
            onChange(Repeat.Times(it.toInt()))
        }
        is Repeat.For -> NumberField(
            "시간 (초)",
            repeat.millis / 1000,
            Limits.REPEAT_MS.first / 1000..Limits.REPEAT_MS.last / 1000,
        ) { onChange(Repeat.For(it * 1000)) }
        Repeat.UntilStopped -> Text("안전 설정의 최대 실행 시간이 되면 멈춥니다.")
    }
}

@Composable
private fun StepCard(
    number: Int,
    step: Step,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onChange: (Step) -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val kind = when (step) {
            is Step.Tap -> if (step.holdMs >= LONG_PRESS_MS) "길게 누르기" else "탭"
            is Step.Swipe -> "스와이프"
            is Step.Wait -> "대기"
        }
        Text("$number. $kind", style = MaterialTheme.typography.titleSmall)
        if (step !is Step.Wait) Text(step.points.joinToString(" → ") { it.label })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val half = Modifier.weight(1f)
            when (step) {
                is Step.Tap -> {
                    NumberField("누르는 시간 (ms)", step.holdMs, Limits.HOLD_MS, half) {
                        onChange(step.copy(holdMs = it))
                    }
                    NumberField("다음까지 (ms)", step.delayAfterMs, Limits.DELAY_MS, half) {
                        onChange(step.copy(delayAfterMs = it))
                    }
                }
                is Step.Swipe -> {
                    NumberField("미는 시간 (ms)", step.durationMs, Limits.SWIPE_MS, half) {
                        onChange(step.copy(durationMs = it))
                    }
                    NumberField("다음까지 (ms)", step.delayAfterMs, Limits.DELAY_MS, half) {
                        onChange(step.copy(delayAfterMs = it))
                    }
                }
                is Step.Wait -> NumberField("대기 시간 (ms)", step.delayAfterMs, Limits.DELAY_MS, half) {
                    onChange(step.copy(delayAfterMs = it))
                }
            }
        }
        Row {
            TextButton(onClick = { onMove(-1) }, enabled = canMoveUp) { Text("위로") }
            TextButton(onClick = { onMove(1) }, enabled = canMoveDown) { Text("아래로") }
            TextButton(onClick = onDelete) { Text("삭제") }
        }
    }
}

private data class AppEntry(val label: String, val packageName: String)

@Composable
private fun AppPicker(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val apps by produceState<List<AppEntry>?>(null) {
        value = withContext(Dispatchers.IO) { launchableApps(context) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("대상 앱") },
        text = {
            val list = apps
            if (list == null) {
                Text("불러오는 중…")
            } else {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(list, key = { it.packageName }) { entry ->
                        Text(
                            entry.label,
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(entry.packageName) }
                                .padding(vertical = 14.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

private fun launchableApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}

private val Point.label get() = "(${(x * 100).roundToInt()}%, ${(y * 100).roundToInt()}%)"

private fun List<Step>.replaced(index: Int, step: Step) = mapIndexed { i, old -> if (i == index) step else old }

private fun List<Step>.moved(from: Int, to: Int) = toMutableList().apply { add(to, removeAt(from)) }
