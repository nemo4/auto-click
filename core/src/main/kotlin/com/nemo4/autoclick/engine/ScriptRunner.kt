package com.nemo4.autoclick.engine

import com.nemo4.autoclick.data.Script
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface RunState {
    /** [reason]은 직전 실행이 멈춘 까닭. 아직 실행한 적이 없으면 null. */
    data class Idle(val reason: StopReason?) : RunState
    data class Running(val iteration: Int) : RunState
}

/** 실행은 한 번에 하나만. 모든 정지 경로가 [stop] 하나로 모인다. 한 스레드에서만 호출한다. */
class ScriptRunner(private val scope: CoroutineScope, gestures: GestureExecutor) {
    private val engine = ScriptEngine(gestures)
    private val _state = MutableStateFlow<RunState>(RunState.Idle(null))
    val state: StateFlow<RunState> = _state.asStateFlow()

    private var job: Job? = null
    private var requested: StopReason? = null

    val isRunning get() = _state.value is RunState.Running

    /** [prepare]는 첫 제스처 전에 한 번 실행된다. */
    fun start(script: Script, limits: RunLimits, prepare: suspend () -> Unit = {}): Boolean {
        if (isRunning || script.steps.isEmpty()) return false
        requested = null
        _state.value = RunState.Running(0)
        // UNDISPATCHED: 시작 직후 취소되어도 finally가 반드시 실행된다.
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var reason = StopReason.GESTURE_FAILED
            try {
                prepare()
                reason = engine.run(script, limits) { _state.value = RunState.Running(it) }
            } catch (e: CancellationException) {
                reason = requested ?: StopReason.SERVICE_OFF
                throw e
            } finally {
                _state.value = RunState.Idle(reason)
            }
        }
        return true
    }

    fun stop(reason: StopReason): Boolean {
        if (!isRunning) return false
        if (requested == null) requested = reason
        job?.cancel()
        return true
    }
}
