package io.github.nemo4.autoclick

import android.graphics.Point as PixelPoint
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInteropFilter
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val MAX_RECORDS = 30

private data class Touch(val number: Int, val x: Int, val y: Int, val downAt: Long, val gapMs: Long?, val errorPx: Int?)

/** 눌린 좌표와 시각을 기록해 마커 위치와의 오차, 실제 간격을 확인하는 화면. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TouchTestScreen(targets: () -> List<PixelPoint>, onBack: () -> Unit) {
    val touches = remember { mutableStateListOf<Touch>() }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .pointerInteropFilter { event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    val previous = touches.firstOrNull()
                    val error = targets().minOfOrNull { hypot(event.rawX - it.x, event.rawY - it.y) }
                    touches.add(
                        0,
                        Touch(
                            number = (previous?.number ?: 0) + 1,
                            x = event.rawX.roundToInt(),
                            y = event.rawY.roundToInt(),
                            downAt = event.eventTime,
                            gapMs = previous?.let { event.eventTime - it.downAt },
                            errorPx = error?.roundToInt(),
                        ),
                    )
                    if (touches.size > MAX_RECORDS) touches.removeAt(touches.lastIndex)
                }
                true
            },
    ) {
        Column(Modifier.safeDrawingPadding()) {
            Row {
                TextButton(onClick = onBack) { Text("뒤로") }
                TextButton(onClick = { touches.clear() }) { Text("지우기") }
            }
            Text("컨트롤러를 띄우고 여기서 실행해 보세요. 오차는 가장 가까운 마커와의 거리입니다.")
            touches.forEach { t ->
                val gap = t.gapMs?.let { " · 간격 ${it}ms" }.orEmpty()
                val error = t.errorPx?.let { " · 오차 ${it}px" }.orEmpty()
                Text("${t.number}. (${t.x}, ${t.y})$gap$error")
            }
        }
    }
}
