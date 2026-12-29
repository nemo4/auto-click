package com.nemo4.autoclick.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/** 가운데 점이 실제로 눌리는 위치인 번호 마커. */
@SuppressLint("ViewConstructor")
class MarkerView(context: Context, private val label: String) : View(context) {
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        color = Color.WHITE
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 13 * density
        isFakeBoldText = true
    }

    var highlighted = false
        set(value) {
            field = value
            invalidate()
        }

    init {
        contentDescription = "위치 마커 $label"
    }

    override fun onDraw(canvas: Canvas) {
        val c = width / 2f
        fill.color = if (highlighted) 0xCCD9480F.toInt() else 0xAA1F5FBF.toInt()
        canvas.drawCircle(c, c, c - density, fill)
        canvas.drawCircle(c, c, c - 2 * density, ring)
        canvas.drawCircle(c, c, 2.5f * density, dot)
        canvas.drawText(label, c, c - 6 * density, text)
    }
}
