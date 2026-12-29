package io.github.nemo4.autoclick

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot
import kotlin.math.roundToInt

/** 녹화하는 동안 화면 전체를 덮고 손가락 터치를 대신 받는 창. 빨간 테두리로 녹화 중임을 알린다. */
@SuppressLint("ViewConstructor")
class RecordView(
    context: Context,
    private val onTouch: (RecordedTouch) -> Unit,
    private val onMultiTouch: () -> Unit,
) : View(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val border = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 6 * resources.displayMetrics.density
        color = 0xCCE53935.toInt()
    }
    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var moved = false
    private var acceptAfter = 0L

    /** 받은 터치를 아래 앱에 다시 보내는 중. 이때 들어온 터치는 창이 미처 비켜나지 못해 되돌아온 것이다. */
    var replaying = false
        set(value) {
            field = value
            tracking = false
            bouncedBack = false
            acceptAfter = SystemClock.uptimeMillis()
        }
    var bouncedBack = false
        private set

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (replaying) {
            // 접근성 제스처는 가상 장치(0 이하)로 들어온다. 사용자의 빠른 두 번째 터치와 구별한다.
            if (event.deviceId <= 0) bouncedBack = true
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracking = event.downTime >= acceptAfter
                moved = false
                downX = event.rawX
                downY = event.rawY
            }
            MotionEvent.ACTION_MOVE -> if (hypot(event.rawX - downX, event.rawY - downY) > slop) moved = true
            MotionEvent.ACTION_POINTER_DOWN -> if (tracking) {
                tracking = false
                onMultiTouch()
            }
            MotionEvent.ACTION_CANCEL -> tracking = false
            MotionEvent.ACTION_UP -> if (tracking) {
                tracking = false
                val screen = Screen.of(context)
                onTouch(
                    RecordedTouch(
                        from = screen.toPoint(downX.roundToInt(), downY.roundToInt()),
                        to = screen.toPoint(event.rawX.roundToInt(), event.rawY.roundToInt()),
                        moved = moved,
                        downAt = event.downTime,
                        upAt = event.eventTime,
                    ),
                )
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), border)
    }
}
