package com.nemo4.autoclick.engine

import com.nemo4.autoclick.data.Point
import com.nemo4.autoclick.data.Repeat
import com.nemo4.autoclick.data.Script
import com.nemo4.autoclick.data.Step
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** 화면에 보낼 제스처 하나. [from]과 [to]가 같으면 탭이다. */
data class Gesture(val from: Point, val to: Point, val durationMs: Long)

enum class GestureResult {
    COMPLETED,

    /** 사용자가 화면을 만지는 등으로 취소됨. 다음 단계로 계속 간다. */
    CANCELLED,

    /** 시스템이 제스처를 받지 않음. 실행을 멈춘다. */
    FAILED,
}

fun interface GestureExecutor {
    /** 제스처가 끝나거나 취소될 때까지 기다린다. */
    suspend fun perform(gesture: Gesture): GestureResult
}

data class RunLimits(val minGapMs: Long = 100, val maxRunMs: Long = 30 * 60_000L)

enum class StopReason {
    COMPLETED, MAX_TIME, USER, VOLUME_KEY, SCREEN_OFF, LEFT_APP, ROTATED, GESTURE_FAILED, SERVICE_OFF
}

class ScriptEngine(private val gestures: GestureExecutor) {

    /** 스크립트를 끝까지 돌린다. 중간 정지는 호출한 코루틴을 취소해서 한다. */
    suspend fun run(script: Script, limits: RunLimits, onIteration: (Int) -> Unit = {}): StopReason {
        val forMs = (script.repeat as? Repeat.For)?.millis
        val budgetMs = minOf(forMs ?: Long.MAX_VALUE, limits.maxRunMs)
        val onTimeout =
            if (forMs != null && forMs <= limits.maxRunMs) StopReason.COMPLETED else StopReason.MAX_TIME
        return withTimeoutOrNull(budgetMs) { loop(script, limits, onIteration) } ?: onTimeout
    }

    private suspend fun loop(script: Script, limits: RunLimits, onIteration: (Int) -> Unit): StopReason {
        if (script.steps.isEmpty()) return StopReason.COMPLETED
        val lastIteration = (script.repeat as? Repeat.Times)?.count ?: Int.MAX_VALUE
        var iteration = 0
        while (iteration < lastIteration) {
            onIteration(++iteration)
            for (step in script.steps) {
                val gesture = step.toGesture()
                if (gesture != null && gestures.perform(gesture) == GestureResult.FAILED) {
                    return StopReason.GESTURE_FAILED
                }
                delay(maxOf(step.delayAfterMs, limits.minGapMs))
            }
        }
        return StopReason.COMPLETED
    }

    private fun Step.toGesture(): Gesture? = when (this) {
        is Step.Tap -> Gesture(at, at, holdMs)
        is Step.Swipe -> Gesture(from, to, durationMs)
        is Step.Wait -> null
    }
}
