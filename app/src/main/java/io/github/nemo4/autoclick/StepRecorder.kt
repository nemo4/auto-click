package io.github.nemo4.autoclick

/** 손가락 터치 하나. 시각은 같은 시계의 밀리초다. [moved]가 아니면 제자리에서 누른 것으로 본다. */
data class RecordedTouch(val from: Point, val to: Point, val moved: Boolean, val downAt: Long, val upAt: Long)

/** 터치를 단계로 바꿔 모은다. 다음 터치까지 걸린 시간이 앞 단계의 대기 시간이 된다. */
class StepRecorder {
    private val _steps = mutableListOf<Step>()
    val steps: List<Step> get() = _steps

    private var lastUpAt = 0L

    fun add(touch: RecordedTouch): Step {
        if (_steps.isNotEmpty()) {
            val gap = (touch.downAt - lastUpAt).coerceIn(Limits.DELAY_MS)
            _steps[_steps.lastIndex] = when (val last = _steps.last()) {
                is Step.Tap -> last.copy(delayAfterMs = gap)
                is Step.Swipe -> last.copy(delayAfterMs = gap)
                is Step.Wait -> last
            }
        }
        lastUpAt = touch.upAt
        val heldMs = touch.upAt - touch.downAt
        val step = if (touch.moved) {
            Step.Swipe(touch.from, touch.to, heldMs.coerceIn(Limits.SWIPE_MS))
        } else {
            Step.Tap(touch.from, heldMs.coerceIn(Limits.HOLD_MS))
        }
        _steps += step
        return step
    }
}
