package com.nemo4.autoclick.engine

import com.nemo4.autoclick.data.Orientation
import com.nemo4.autoclick.data.Point
import com.nemo4.autoclick.data.Repeat
import com.nemo4.autoclick.data.Script
import com.nemo4.autoclick.data.Step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class ScriptEngineTest {
    private val a = Point(0.1f, 0.2f)
    private val b = Point(0.8f, 0.9f)

    private class Fake(
        private val scope: TestScope,
        private val result: GestureResult = GestureResult.COMPLETED,
    ) : GestureExecutor {
        val log = mutableListOf<Pair<Long, Gesture>>()
        override suspend fun perform(gesture: Gesture): GestureResult {
            log += scope.currentTime to gesture
            delay(gesture.durationMs)
            return result
        }
    }

    private fun script(repeat: Repeat, vararg steps: Step) =
        Script("id", "test", orientation = Orientation.PORTRAIT, repeat = repeat, steps = steps.toList())

    @Test
    fun runsStepsInOrderAndWaitsForEachGesture() = runTest {
        val fake = Fake(this)
        val s = script(
            Repeat.Times(1),
            Step.Tap(a, holdMs = 50, delayAfterMs = 200),
            Step.Wait(1_000),
            Step.Swipe(a, b, durationMs = 300, delayAfterMs = 150),
            Step.Tap(b, holdMs = 700, delayAfterMs = 100),
        )
        assertEquals(StopReason.COMPLETED, ScriptEngine(fake).run(s, RunLimits()))
        assertEquals(
            listOf(0L to Gesture(a, a, 50), 1_250L to Gesture(a, b, 300), 1_700L to Gesture(b, b, 700)),
            fake.log,
        )
        assertEquals(2_500L, currentTime)
    }

    @Test
    fun repeatsGivenTimesAndReportsIteration() = runTest {
        val fake = Fake(this)
        val seen = mutableListOf<Int>()
        ScriptEngine(fake).run(script(Repeat.Times(3), Step.Tap(a)), RunLimits()) { seen += it }
        assertEquals(3, fake.log.size)
        assertEquals(listOf(1, 2, 3), seen)
    }

    @Test
    fun enforcesMinimumGapEvenForWaits() = runTest {
        val fake = Fake(this)
        val s = script(Repeat.Times(2), Step.Tap(a, holdMs = 10, delayAfterMs = 0), Step.Wait(0))
        ScriptEngine(fake).run(s, RunLimits(minGapMs = 100))
        assertEquals(listOf(0L, 210L), fake.log.map { it.first })
    }

    @Test
    fun repeatForStopsAtDuration() = runTest {
        val s = script(Repeat.For(5_000), Step.Tap(a))
        assertEquals(StopReason.COMPLETED, ScriptEngine(Fake(this)).run(s, RunLimits()))
        assertEquals(5_000L, currentTime)
    }

    @Test
    fun maxRunTimeStopsEndlessAndOverlongRuns() = runTest {
        for (repeat in listOf(Repeat.UntilStopped, Repeat.For(60_000))) {
            val start = currentTime
            val reason = ScriptEngine(Fake(this)).run(script(repeat, Step.Tap(a)), RunLimits(maxRunMs = 10_000))
            assertEquals(StopReason.MAX_TIME, reason)
            assertEquals(10_000L, currentTime - start)
        }
    }

    @Test
    fun cancelledGestureContinuesButFailedGestureStops() = runTest {
        val s = script(Repeat.Times(3), Step.Tap(a))
        val cancelled = Fake(this, GestureResult.CANCELLED)
        assertEquals(StopReason.COMPLETED, ScriptEngine(cancelled).run(s, RunLimits()))
        assertEquals(3, cancelled.log.size)
        val failed = Fake(this, GestureResult.FAILED)
        assertEquals(StopReason.GESTURE_FAILED, ScriptEngine(failed).run(s, RunLimits()))
        assertEquals(1, failed.log.size)
    }

    @Test
    fun stopCancelsImmediatelyAndKeepsFirstReason() = runTest {
        val fake = Fake(this)
        val runner = ScriptRunner(this, fake)
        assertTrue(runner.start(script(Repeat.UntilStopped, Step.Tap(a)), RunLimits()))
        assertFalse(runner.start(script(Repeat.UntilStopped, Step.Tap(a)), RunLimits()))
        advanceTimeBy(1_200)
        val count = fake.log.size
        assertTrue(runner.stop(StopReason.VOLUME_KEY))
        runner.stop(StopReason.SCREEN_OFF)
        runCurrent()
        assertEquals(RunState.Idle(StopReason.VOLUME_KEY), runner.state.value)
        advanceTimeBy(10_000)
        assertEquals(count, fake.log.size)
        assertFalse(runner.stop(StopReason.USER))
    }

    @Test
    fun stopDuringPrepareSendsNoGestureAndAllowsRestart() = runTest {
        val fake = Fake(this)
        val runner = ScriptRunner(this, fake)
        val s = script(Repeat.Times(1), Step.Tap(a))
        runner.start(s, RunLimits()) { delay(200) }
        runner.stop(StopReason.USER)
        advanceUntilIdle()
        assertTrue(fake.log.isEmpty())
        assertTrue(runner.start(s, RunLimits()))
        advanceUntilIdle()
        assertEquals(RunState.Idle(StopReason.COMPLETED), runner.state.value)
        assertEquals(1, fake.log.size)
    }
}
