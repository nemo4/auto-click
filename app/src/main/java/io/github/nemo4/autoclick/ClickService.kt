package io.github.nemo4.autoclick

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.provider.Settings.Secure
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 실행 로직을 붙들고 있는 곳. 다른 앱이 앞에 있어도 시스템이 이 서비스를 유지한다. */
class ClickService : AccessibilityService() {
    private var session: Session? = null

    val overlay: OverlayController? get() = session?.overlay

    /** 다른 앱의 창이 마지막으로 앞에 나왔을 때의 패키지. */
    var foregroundPackage: String? = null
        private set

    /** 실행 중이면 멈추고, 녹화 중이면 저장하고 끝낸다. 둘 다 아니면 false. */
    private fun stopAny(reason: StopReason): Boolean {
        val current = session ?: return false
        return current.runner.stop(reason) || current.overlay.finishRecording()
    }

    /** 서비스가 연결되어 있는 동안만 사는 것들. */
    private inner class Session {
        val scope: CoroutineScope = MainScope()
        val gestures = ServiceGestureExecutor(
            service = this@ClickService,
            harmlessSpot = { this@ClickService.overlay?.harmlessSpot() },
            onPress = { from, to, durationMs -> this@ClickService.overlay?.showPress(from, to, durationMs) },
            onRelease = { this@ClickService.overlay?.showRelease() },
        )
        val runner = ScriptRunner(scope, gestures)
        val overlay: OverlayController =
            OverlayController(this@ClickService, app.store, app.settings, runner, gestures, scope)
        val screenOff = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                stopAny(StopReason.SCREEN_OFF)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        closeSession()
        session = Session().also {
            ContextCompat.registerReceiver(
                this,
                it.screenOff,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        _connected.value = this
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val isVolume = event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_UP
        // 실행 중이 아니면 평소처럼 음량을 조절한다.
        return isVolume && event.action == KeyEvent.ACTION_DOWN &&
            stopAny(StopReason.VOLUME_KEY)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // 우리 오버레이가 낸 이벤트는 앱 전환이 아니다.
        if (pkg == packageName && event.className?.toString()?.startsWith(packageName) != true) return
        if (pkg == keyboardPackage()) return
        if (pkg != SYSTEM_UI) foregroundPackage = pkg
        session?.overlay?.onWindowChanged(pkg)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        session?.overlay?.onScreenChanged()
    }

    override fun onInterrupt() {
        stopAny(StopReason.SERVICE_OFF)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        closeSession()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        closeSession()
        super.onDestroy()
    }

    private fun closeSession() {
        val old = session ?: return
        session = null
        if (_connected.value === this) _connected.value = null
        old.runner.stop(StopReason.SERVICE_OFF)
        old.overlay.close()
        old.scope.cancel()
        unregisterReceiver(old.screenOff)
    }

    private fun keyboardPackage(): String? =
        Secure.getString(contentResolver, Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')

    companion object {
        private const val SYSTEM_UI = "com.android.systemui"
        private val _connected = MutableStateFlow<ClickService?>(null)

        /** 지금 연결된 서비스. 꺼져 있으면 null. */
        val connected: StateFlow<ClickService?> = _connected.asStateFlow()
    }
}
