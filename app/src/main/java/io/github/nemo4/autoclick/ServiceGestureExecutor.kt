package io.github.nemo4.autoclick

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.GestureResultCallback
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Point
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [harmlessSpot]은 눌러도 아무 일이 없는 화면 위치. 안드로이드에는 보낸 제스처를 거두는 API가 없고
 * 새 제스처를 보내면 이전 것이 취소되므로, 긴 제스처 도중 정지할 때 이곳을 짧게 누른다.
 * [onPress]와 [onRelease]는 스크립트가 누르기 시작할 때와 끝낼 때 불린다.
 */
class ServiceGestureExecutor(
    private val service: AccessibilityService,
    private val harmlessSpot: () -> Point?,
    private val onPress: (from: Point, to: Point, durationMs: Long) -> Unit,
    private val onRelease: () -> Unit,
) : GestureExecutor {

    override suspend fun perform(gesture: Gesture): GestureResult =
        try {
            // 콜백이 끝내 오지 않아도 실행이 매달리지 않게 한다.
            withTimeoutOrNull(gesture.durationMs + CALLBACK_GRACE_MS) { dispatch(gesture) }
                ?: GestureResult.FAILED
        } finally {
            onRelease()
        }

    private suspend fun dispatch(gesture: Gesture): GestureResult = suspendCancellableCoroutine { cont ->
        val screen = Screen.of(service)
        val from = screen.toPixels(gesture.from)
        val to = screen.toPixels(gesture.to)
        val callback = object : GestureResultCallback() {
            override fun onCompleted(description: GestureDescription?) {
                if (cont.isActive) cont.resume(GestureResult.COMPLETED)
            }

            override fun onCancelled(description: GestureDescription?) {
                if (cont.isActive) cont.resume(GestureResult.CANCELLED)
            }
        }
        if (!service.dispatchGesture(describe(from, to, gesture.durationMs), callback, null)) {
            cont.resume(GestureResult.FAILED)
            return@suspendCancellableCoroutine
        }
        onPress(from, to, gesture.durationMs)
        cont.invokeOnCancellation {
            if (gesture.durationMs > LONG_GESTURE_MS) {
                harmlessSpot()?.let { service.dispatchGesture(describe(it, it, 1), null, null) }
            }
        }
    }

    private fun describe(from: Point, to: Point, durationMs: Long): GestureDescription {
        val path = Path().apply {
            moveTo(from.x.toFloat(), from.y.toFloat())
            if (from != to) lineTo(to.x.toFloat(), to.y.toFloat())
        }
        return GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
    }

    private companion object {
        const val CALLBACK_GRACE_MS = 3_000L
        const val LONG_GESTURE_MS = 200L
    }
}
