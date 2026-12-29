package io.github.nemo4.autoclick

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Point as PixelPoint
import android.os.SystemClock
import android.view.View

/** 자동으로 누르는 위치를 원으로 보여 준다. 누르는 동안 머물고, 떼면 퍼지면서 사라진다. */
class TouchIndicatorView(context: Context) : View(context) {
    private class Press(val from: PixelPoint, val to: PixelPoint, val startedAt: Long, val durationMs: Long)
    private class Ripple(val at: PointF, val startedAt: Long)

    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3 * density
    }
    private val origin = IntArray(2)
    private var press: Press? = null
    private val ripples = ArrayDeque<Ripple>()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    /** 화면 좌표 [from]에서 [to]까지 [durationMs] 동안 누른다. 같은 위치면 제자리에서 누른다. */
    fun press(from: PixelPoint, to: PixelPoint, durationMs: Long) {
        press = Press(from, to, SystemClock.uptimeMillis(), durationMs)
        invalidate()
    }

    fun release() {
        val ended = press ?: return
        press = null
        val now = SystemClock.uptimeMillis()
        ripples += Ripple(ended.positionAt(now), now)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        while (ripples.isNotEmpty() && now - ripples.first().startedAt >= FADE_MS) ripples.removeFirst()

        // 노치 등으로 창이 밀려 있어도 화면 좌표에 맞춰 그린다.
        getLocationOnScreen(origin)
        canvas.translate(-origin[0].toFloat(), -origin[1].toFloat())
        for (ripple in ripples) {
            val progress = (now - ripple.startedAt).toFloat() / FADE_MS
            drawTouch(canvas, ripple.at, RADIUS_DP + SPREAD_DP * progress, 1 - progress)
        }
        press?.let { drawTouch(canvas, it.positionAt(now), RADIUS_DP, 1f) }

        if (ripples.isNotEmpty() || press?.let { it.from != it.to } == true) postInvalidateOnAnimation()
    }

    private fun drawTouch(canvas: Canvas, at: PointF, radiusDp: Float, opacity: Float) {
        fill.color = Color.argb((0x99 * opacity).toInt(), 0xFF, 0x6D, 0x00)
        ring.color = Color.argb((0xFF * opacity).toInt(), 0xFF, 0xFF, 0xFF)
        canvas.drawCircle(at.x, at.y, radiusDp * density, fill)
        canvas.drawCircle(at.x, at.y, radiusDp * density, ring)
    }

    private fun Press.positionAt(now: Long): PointF {
        val progress = if (durationMs <= 0) 1f else ((now - startedAt).toFloat() / durationMs).coerceIn(0f, 1f)
        return PointF(from.x + (to.x - from.x) * progress, from.y + (to.y - from.y) * progress)
    }

    companion object {
        const val FADE_MS = 350L

        /** 마커(반지름 24dp)에 가리지 않도록 더 크게 그린다. */
        const val RADIUS_DP = 30f
        private const val SPREAD_DP = 14f
    }
}
