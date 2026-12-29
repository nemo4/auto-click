package io.github.nemo4.autoclick

import kotlin.test.Test
import kotlin.test.assertEquals

class StepRecorderTest {
    private val a = Point(0.1f, 0.2f)
    private val b = Point(0.8f, 0.9f)

    @Test
    fun turnsTouchesIntoStepsWithTheTimeBetweenThem() {
        val recorder = StepRecorder()
        recorder.add(RecordedTouch(a, a, moved = false, downAt = 5_000, upAt = 5_080))
        recorder.add(RecordedTouch(a, b, moved = true, downAt = 6_280, upAt = 6_680))
        recorder.add(RecordedTouch(b, b, moved = false, downAt = 7_000, upAt = 8_000))
        assertEquals(
            listOf(
                Step.Tap(a, holdMs = 80, delayAfterMs = 1_200),
                Step.Swipe(a, b, durationMs = 400, delayAfterMs = 320),
                Step.Tap(b, holdMs = 1_000),
            ),
            recorder.steps,
        )
    }

    @Test
    fun keepsValuesInsideTheAllowedRange() {
        val recorder = StepRecorder()
        recorder.add(RecordedTouch(a, b, moved = true, downAt = 0, upAt = 10))
        recorder.add(RecordedTouch(a, a, moved = false, downAt = 5_000_000, upAt = 5_060_000))
        assertEquals(
            listOf(
                Step.Swipe(a, b, durationMs = 50, delayAfterMs = 3_600_000),
                Step.Tap(a, holdMs = 10_000),
            ),
            recorder.steps,
        )
    }
}
