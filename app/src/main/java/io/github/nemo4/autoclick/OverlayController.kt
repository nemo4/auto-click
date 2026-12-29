package io.github.nemo4.autoclick

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point as PixelPoint
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 대상 앱 위에 뜨는 컨트롤러와 위치 마커. 접근성 오버레이라 별도 권한이 필요 없다. */
class OverlayController(
    private val service: ClickService,
    private val store: ScriptStore,
    private val settings: Settings,
    private val runner: ScriptRunner,
    private val gestures: GestureExecutor,
    private val scope: CoroutineScope,
) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val density = service.resources.displayMetrics.density
    private val markerSize = dp(48)

    /** 편집 중인 사본. 저장을 눌러야 [store]에 들어간다. */
    private var script: Script? = null
    private var stored: Script? = null
    private var selectedStep = -1
    private val markers = mutableListOf<Marker>()

    private var panel: LinearLayout? = null
    private lateinit var handle: View
    private lateinit var stopButton: TextView
    private lateinit var editButtons: List<View>
    private val panelParams = overlayParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
        x = dp(8)
        y = dp(80)
    }

    /** 실행 중에만 떠 있는, 누르는 위치 표시. */
    private var indicator: TouchIndicatorView? = null

    /** 녹화 중에만 값이 있다. [recordView]는 컨트롤러보다 아래에 있도록 먼저 만들어 숨겨 둔다. */
    private var recorder: StepRecorder? = null
    private var recordView: RecordView? = null
    private var recordParams: LayoutParams? = null
    private var replayJob: Job? = null

    private var lastScreen: Screen? = null
    private var ignoreClicksUntil = 0L
    private var pendingConfirm: Pair<String, Long>? = null

    private class Marker(
        val view: MarkerView,
        val params: LayoutParams,
        val step: Int,
        val isEnd: Boolean,
    ) {
        /** 창에 요청한 위치와 실제 화면 위치의 차이. 기기마다 다를 수 있어 배치 후에 잰다. */
        var offsetX = 0
        var offsetY = 0
    }

    init {
        scope.launch { runner.state.collect(::onRunState) }
        scope.launch {
            store.scripts.collect { list ->
                val current = script ?: return@collect
                val latest = list.find { it.id == current.id }
                when {
                    latest == null -> close()
                    latest != stored -> {
                        // 앱의 편집 화면에서 고친 내용을 따라간다.
                        runner.stop(StopReason.USER)
                        endRecording()
                        load(latest)
                    }
                }
            }
        }
    }

    /** 지금 스크립트가 누를 지점들의 화면 좌표. 터치 테스트 화면이 오차를 잴 때 쓴다. */
    fun targetPixels(): List<PixelPoint> {
        val screen = Screen.of(service)
        return script?.steps.orEmpty().flatMap { it.points }.map(screen::toPixels)
    }

    /** 컨트롤러 손잡이의 가운데. 탭에는 반응하지 않는 자리다. */
    fun harmlessSpot(): PixelPoint? {
        if (panel == null) return null
        val r = boundsOf(handle)
        return PixelPoint(r.centerX(), r.centerY())
    }

    fun showPress(from: PixelPoint, to: PixelPoint, durationMs: Long) {
        indicator?.press(from, to, durationMs)
    }

    fun showRelease() {
        indicator?.release()
    }

    fun show(target: Script) {
        runner.stop(StopReason.USER)
        finishRecording()
        lastScreen = Screen.of(service)
        if (panel == null) addPanel()
        load(target)
    }

    fun close() {
        runner.stop(StopReason.USER)
        finishRecording()
        recordView?.let(wm::removeViewImmediate)
        recordView = null
        clearMarkers()
        indicator?.let(wm::removeViewImmediate)
        indicator = null
        panel?.let(wm::removeViewImmediate)
        panel = null
        script = null
        stored = null
    }

    fun onScreenChanged() {
        // 다크 모드 전환 같은 다른 설정 변경에도 불리므로 크기가 바뀐 때만 처리한다.
        val screen = Screen.of(service)
        if (panel == null || screen == lastScreen) return
        lastScreen = screen
        runner.stop(StopReason.ROTATED)
        finishRecording()
        rebuildMarkers()
        panel?.post { movePanel(panelParams.x, panelParams.y) }
    }

    fun onWindowChanged(pkg: String) {
        val target = script?.targetPackage ?: return
        if (pkg != target) runner.stop(StopReason.LEFT_APP)
    }

    private fun load(target: Script) {
        script = target
        stored = target
        selectedStep = target.steps.indexOfLast { it.points.isNotEmpty() }
        rebuildMarkers()
    }

    // ---- 컨트롤러 버튼 ----

    private fun start() {
        val current = script ?: return
        if (runner.isRunning) return
        val screen = Screen.of(service)
        val pixels = targetPixels()
        val panelBounds = panel?.let(::boundsOf) ?: return
        when {
            current.steps.isEmpty() -> return toast("먼저 지점을 추가하세요")
            pixels.isNotEmpty() && screen.orientation != current.orientation ->
                return toast(
                    "${current.orientation.label}용 스크립트입니다. " +
                        "녹화나 추가를 누르면 ${screen.orientation.label}용을 새로 만듭니다",
                )
            pixels.any { panelBounds.contains(it.x, it.y) } ->
                return toast("컨트롤러가 누를 위치를 가리고 있습니다. 손잡이를 끌어 옮겨 주세요")
        }
        val target = current.targetPackage
        if (target != null && service.foregroundPackage != target &&
            !confirmed("start", "대상 앱이 앞에 있지 않은 것 같습니다. 그래도 실행하려면 시작을 한 번 더 누르세요")
        ) {
            return
        }
        // 마커가 터치를 받으면 아래 앱 대신 마커를 누르게 된다.
        setMarkersPassThrough(true)
        runner.start(current, settings.limits) { delay(MARKER_SETTLE_MS) }
    }

    /**
     * 지금 화면 방향에서 지점을 넣을 수 있는 스크립트. 방향이 다른 지점이 이미 있으면 그 스크립트는 그대로 두고
     * 지금 방향용을 새로 만들어 바꿔 연다. 넣을 수 없으면 알리고 null.
     */
    private fun scriptForNewPoints(): Script? {
        val current = script ?: return null
        val now = Screen.of(service).orientation
        if (current.orientation == now || current.steps.all { it.points.isEmpty() }) {
            if (current.steps.size < MAX_STEPS) return current.copy(orientation = now)
            toast("단계는 ${MAX_STEPS}개까지 넣을 수 있습니다")
            return null
        }
        if (current != stored &&
            !confirmed("switch", "저장하지 않은 변경이 있습니다. 버리고 ${now.label}용을 만들려면 한 번 더 누르세요")
        ) {
            return null
        }
        val fresh = try {
            store.create(now)
                .copy(name = "${current.name} (${now.label})", targetPackage = current.targetPackage, repeat = current.repeat)
                .also(store::save)
        } catch (_: IOException) {
            toast("저장하지 못했습니다. 저장 공간을 확인하세요")
            return null
        }
        load(fresh)
        toast("${now.label}용 스크립트를 새로 만들었습니다")
        return fresh
    }

    private fun addPoint() {
        val current = scriptForNewPoints() ?: return
        // 새 마커가 정확히 겹치지 않게 조금씩 비켜 놓는다.
        val shift = (current.steps.size % 5) * 0.06f
        script = current.copy(
            steps = current.steps + Step.Tap(Point(0.5f, 0.4f + shift)),
        )
        selectedStep = current.steps.size
        rebuildMarkers()
    }

    private fun deletePoint() {
        val current = script ?: return
        if (current.steps.getOrNull(selectedStep)?.points.isNullOrEmpty()) {
            return toast("삭제할 마커를 먼저 누르세요")
        }
        val steps = current.steps.filterIndexed { i, _ -> i != selectedStep }
        script = current.copy(steps = steps)
        selectedStep = steps.indexOfLast { it.points.isNotEmpty() }
        rebuildMarkers()
    }

    // ---- 녹화 ----

    private fun startRecording() {
        val params = recordParams ?: return
        script = scriptForNewPoints() ?: return
        val screen = Screen.of(service)
        recorder = StepRecorder()
        clearMarkers()
        params.width = screen.width
        params.height = screen.height
        setRecordPassThrough(false)
        recordView?.visibility = View.VISIBLE
        addIndicator()
        showControls(busy = true)
        stopButton.text = "녹화 끝 (0)"
        toast("평소처럼 누르세요. 한 번 누르고 화면이 반응한 뒤 다음을 누르면 됩니다")
    }

    /** 손가락 터치를 단계로 적고, 같은 터치를 아래 앱에 대신 보낸다. */
    private fun onRecorded(touch: RecordedTouch) {
        val current = script ?: return
        val active = recorder ?: return
        val before = current.steps.dropLast(active.steps.size)
        val gesture = active.add(touch).toGesture() ?: return
        script = current.copy(steps = before + active.steps)
        stopButton.text = "녹화 끝 (${active.steps.size})"
        replayJob = scope.launch {
            replay(gesture)
            if (script?.steps.orEmpty().size >= MAX_STEPS && finishRecording()) {
                toast("단계 ${MAX_STEPS}개를 모두 채워 녹화를 끝내고 저장했습니다")
            }
        }
    }

    private suspend fun replay(gesture: Gesture) {
        val view = recordView ?: return
        view.replaying = true
        setRecordPassThrough(true)
        try {
            // 창이 비켜난 것이 시스템에 반영되기 전에 보내면 우리 창이 다시 받는다. 그때는 더 기다렸다 보낸다.
            for (attempt in 1..REPLAY_ATTEMPTS) {
                delay(REPLAY_SETTLE_MS * attempt)
                gestures.perform(gesture)
                delay(REPLAY_CHECK_MS)
                if (!view.bouncedBack) break
                view.replaying = true
            }
        } finally {
            // 새 녹화가 시작됐거나 창이 닫혔을 수 있다.
            if (view === recordView) setRecordPassThrough(false)
            view.replaying = false
        }
    }

    /** 녹화를 끝내고 저장한다. 녹화 중이 아니면 false. */
    fun finishRecording(): Boolean {
        val recorded = recorder?.steps?.size ?: return false
        endRecording()
        selectedStep = script?.steps.orEmpty().indexOfLast { it.points.isNotEmpty() }
        rebuildMarkers()
        if (recorded > 0) save("동작 ${recorded}개를 녹화해 저장했습니다") else toast("녹화된 동작이 없습니다")
        return true
    }

    private fun endRecording() {
        if (recorder == null) return
        recorder = null
        replayJob?.cancel()
        replayJob = null
        recordView?.visibility = View.GONE
        fadeOutIndicator()
        showControls(busy = false)
        ignoreClicksUntil = SystemClock.uptimeMillis() + CLICK_GUARD_MS
    }

    private fun setRecordPassThrough(passThrough: Boolean) {
        val view = recordView ?: return
        val params = recordParams ?: return
        params.flags = if (passThrough) {
            params.flags or LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            params.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        wm.updateViewLayout(view, params)
    }

    private fun save(message: String = "저장했습니다") {
        val current = script ?: return
        val previous = stored
        stored = current // store 갱신을 외부 수정으로 오해하지 않게 먼저 맞춘다.
        try {
            store.save(current)
            toast(message)
        } catch (_: IOException) {
            stored = previous
            toast("저장하지 못했습니다. 저장 공간을 확인하세요")
        }
    }

    private fun requestClose() {
        if (script != stored &&
            !confirmed("close", "저장하지 않은 변경이 있습니다. 버리려면 닫기를 한 번 더 누르세요")
        ) {
            return
        }
        close()
    }

    private fun confirmed(key: String, message: String): Boolean {
        val now = SystemClock.uptimeMillis()
        val pending = pendingConfirm
        pendingConfirm = null
        if (pending != null && pending.first == key && now < pending.second) return true
        pendingConfirm = key to now + CONFIRM_MS
        toast(message)
        return false
    }

    private fun onRunState(state: RunState) {
        val running = state is RunState.Running
        if (panel == null || recorder != null) return
        if (state is RunState.Running) stopButton.text = "정지 (${state.iteration}회)"
        if (running == (stopButton.visibility == View.VISIBLE)) return
        if (running) addIndicator() else fadeOutIndicator()
        showControls(running)
        if (state is RunState.Idle) {
            // 정지 직후 남은 터치가 새로 나타난 버튼을 누르지 않게 한다.
            ignoreClicksUntil = SystemClock.uptimeMillis() + CLICK_GUARD_MS
            setMarkersPassThrough(false)
            state.reason?.let { toast(it.message) }
        }
    }

    /** 실행이나 녹화 중에는 정지 버튼만 남긴다. */
    private fun showControls(busy: Boolean) {
        stopButton.visibility = if (busy) View.VISIBLE else View.GONE
        editButtons.forEach { it.visibility = if (busy) View.GONE else View.VISIBLE }
        panelParams.flags = if (busy) {
            panelParams.flags or LayoutParams.FLAG_KEEP_SCREEN_ON
        } else {
            panelParams.flags and LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
        }
        panel?.let { wm.updateViewLayout(it, panelParams) }
    }

    private fun stopOrFinish() {
        if (!finishRecording()) runner.stop(StopReason.USER)
    }

    // ---- 창 만들기 ----

    @SuppressLint("ClickableViewAccessibility")
    private fun addPanel() {
        val root = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 12 * density
                setColor(0xEE202124.toInt())
            }
        }
        handle = button("⠿", "컨트롤러 옮기기")
        handle.setOnTouchListener(
            DragListener({ panelParams.x to panelParams.y }, ::movePanel),
        )
        stopButton = button("정지", "정지").apply {
            setTextColor(0xFFFF8A80.toInt())
            visibility = View.GONE
            // 자동 제스처가 나가면 진행 중인 손가락 터치가 취소된다. 떼는 순간을 기다리지 않고 닿자마자 멈춘다.
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) stopOrFinish()
                true
            }
            setOnClickListener { stopOrFinish() }
        }
        editButtons = listOf(
            button("시작", "시작", ::start),
            button("추가", "지점 추가", ::addPoint),
            button("녹화", "녹화", ::startRecording),
            button("삭제", "지점 삭제", ::deletePoint),
            button("저장", "저장") { save() },
            button("닫기", "닫기", ::requestClose),
        )
        root.addView(handle)
        root.addView(stopButton)
        editButtons.forEach(root::addView)
        addRecordView()
        wm.addView(root, panelParams)
        panel = root
    }

    private fun button(label: String, description: String, onClick: (() -> Unit)? = null) =
        TextView(service).apply {
            text = label
            contentDescription = description
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            minWidth = dp(44) // 폭이 320dp인 화면에도 버튼이 모두 들어가야 한다.
            minHeight = dp(48)
            setPadding(dp(6), 0, dp(6), 0)
            if (onClick != null) {
                setOnClickListener {
                    if (SystemClock.uptimeMillis() >= ignoreClicksUntil && !runner.isRunning) onClick()
                }
            }
        }

    private fun addRecordView() {
        val screen = Screen.of(service)
        val params = overlayParams(screen.width, screen.height).apply {
            flags = flags or LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }
        val view = RecordView(service, ::onRecorded) { toast("두 손가락 동작은 녹화할 수 없습니다") }
        view.visibility = View.GONE
        wm.addView(view, params)
        recordView = view
        recordParams = params
    }

    private fun addIndicator() {
        val screen = Screen.of(service)
        val params = overlayParams(screen.width, screen.height).apply {
            // 손가락 터치도 자동 터치도 이 창을 그대로 지나간다.
            flags = flags or LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }
        indicator = TouchIndicatorView(service).also { wm.addView(it, params) }
    }

    /** 마지막 터치 표시가 사라질 때까지 기다렸다가 창을 없앤다. */
    private fun fadeOutIndicator() {
        val view = indicator ?: return
        indicator = null
        view.release()
        view.postDelayed({ if (view.isAttachedToWindow) wm.removeViewImmediate(view) }, TouchIndicatorView.FADE_MS)
    }

    private fun movePanel(x: Int, y: Int) {
        val view = panel ?: return
        val screen = Screen.of(service)
        panelParams.x = x.coerceIn(0, maxOf(0, screen.width - view.width))
        panelParams.y = y.coerceIn(0, maxOf(0, screen.height - view.height))
        wm.updateViewLayout(view, panelParams)
    }

    private fun clearMarkers() {
        markers.forEach { wm.removeViewImmediate(it.view) }
        markers.clear()
    }

    private fun rebuildMarkers() {
        clearMarkers()
        val current = script ?: return
        val screen = Screen.of(service)
        // 방향이 다르면 엉뚱한 자리에 보이므로 숨긴다.
        if (screen.orientation != current.orientation) return
        current.steps.forEachIndexed { index, step ->
            val number = "${index + 1}"
            when (step) {
                is Step.Tap -> addMarker(index, false, number, screen.toPixels(step.at))
                is Step.Swipe -> {
                    addMarker(index, false, "$number 시작", screen.toPixels(step.from))
                    addMarker(index, true, "$number 끝", screen.toPixels(step.to))
                }
                is Step.Wait -> Unit
            }
        }
        highlightSelected()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addMarker(step: Int, isEnd: Boolean, label: String, center: PixelPoint) {
        val params = overlayParams(markerSize, markerSize).apply {
            flags = flags or LayoutParams.FLAG_LAYOUT_NO_LIMITS
            x = center.x - markerSize / 2
            y = center.y - markerSize / 2
        }
        val marker = Marker(MarkerView(service, label), params, step, isEnd)
        marker.view.setOnTouchListener(
            DragListener(
                position = { params.x to params.y },
                onDown = {
                    selectedStep = step
                    highlightSelected()
                },
                onUp = { updatePoint(marker) },
                onMove = { x, y ->
                    val screen = Screen.of(service)
                    val half = markerSize / 2
                    params.x = x.coerceIn(-half - marker.offsetX, screen.width - 1 - half - marker.offsetX)
                    params.y = y.coerceIn(-half - marker.offsetY, screen.height - 1 - half - marker.offsetY)
                    wm.updateViewLayout(marker.view, params)
                },
            ),
        )
        marker.view.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int,
            ) {
                v.removeOnLayoutChangeListener(this)
                v.post { calibrate(marker) }
            }
        })
        markers += marker
        wm.addView(marker.view, params)
    }

    /** 노치 등으로 창이 밀렸다면 그만큼 되돌려 마커 가운데가 저장된 좌표와 맞게 한다. */
    private fun calibrate(marker: Marker) {
        if (!marker.view.isAttachedToWindow) return
        val actual = boundsOf(marker.view)
        marker.offsetX = actual.left - marker.params.x
        marker.offsetY = actual.top - marker.params.y
        if (marker.offsetX == 0 && marker.offsetY == 0) return
        marker.params.x -= marker.offsetX
        marker.params.y -= marker.offsetY
        wm.updateViewLayout(marker.view, marker.params)
    }

    private fun updatePoint(marker: Marker) {
        val current = script ?: return
        val point = Screen.of(service).toPoint(
            marker.params.x + marker.offsetX + markerSize / 2,
            marker.params.y + marker.offsetY + markerSize / 2,
        )
        val steps = current.steps.mapIndexed { i, step ->
            when {
                i != marker.step -> step
                step is Step.Tap -> step.copy(at = point)
                step is Step.Swipe && marker.isEnd -> step.copy(to = point)
                step is Step.Swipe -> step.copy(from = point)
                else -> step
            }
        }
        script = current.copy(steps = steps)
    }

    private fun highlightSelected() = markers.forEach { it.view.highlighted = it.step == selectedStep }

    private fun setMarkersPassThrough(passThrough: Boolean) = markers.forEach {
        it.params.flags = if (passThrough) {
            it.params.flags or LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            it.params.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        it.params.alpha = if (passThrough) 0.4f else 1f
        wm.updateViewLayout(it.view, it.params)
    }

    private fun overlayParams(width: Int, height: Int) = LayoutParams(
        width,
        height,
        LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun boundsOf(view: View): Rect {
        val at = IntArray(2)
        view.getLocationOnScreen(at)
        return Rect(at[0], at[1], at[0] + view.width, at[1] + view.height)
    }

    private fun toast(message: String) = Toast.makeText(service, message, Toast.LENGTH_SHORT).show()

    private fun dp(value: Int) = (value * density).roundToInt()

    private companion object {
        const val MARKER_SETTLE_MS = 200L
        const val CLICK_GUARD_MS = 400L
        const val CONFIRM_MS = 4_000L
        const val REPLAY_SETTLE_MS = 80L
        const val REPLAY_CHECK_MS = 20L
        const val REPLAY_ATTEMPTS = 3
    }
}

/** 창을 손가락으로 끈다. 살짝 떨린 정도는 이동으로 치지 않는다. */
private class DragListener(
    private val position: () -> Pair<Int, Int>,
    private val onMove: (Int, Int) -> Unit,
    private val onDown: () -> Unit = {},
    private val onUp: () -> Unit = {},
) : View.OnTouchListener {
    private var startX = 0
    private var startY = 0
    private var downX = 0f
    private var downY = 0f
    private var dragging = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val (x, y) = position()
                startX = x
                startY = y
                downX = event.rawX
                downY = event.rawY
                dragging = false
                onDown()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (!dragging && hypot(dx, dy) > 4 * v.resources.displayMetrics.density) dragging = true
                if (dragging) onMove(startX + dx.roundToInt(), startY + dy.roundToInt())
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) onUp()
        }
        return true
    }
}

private val StopReason.message
    get() = when (this) {
        StopReason.COMPLETED -> "실행을 마쳤습니다"
        StopReason.MAX_TIME -> "최대 실행 시간이 되어 멈췄습니다"
        StopReason.USER -> "멈췄습니다"
        StopReason.VOLUME_KEY -> "볼륨 키로 멈췄습니다"
        StopReason.SCREEN_OFF -> "화면이 꺼져 멈췄습니다"
        StopReason.LEFT_APP -> "대상 앱을 벗어나 멈췄습니다"
        StopReason.ROTATED -> "화면이 바뀌어 멈췄습니다"
        StopReason.GESTURE_FAILED -> "시스템이 터치를 받지 않아 멈췄습니다"
        StopReason.SERVICE_OFF -> "접근성 서비스가 꺼져 멈췄습니다"
    }
