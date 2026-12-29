package com.nemo4.autoclick

import android.content.Context
import android.graphics.Point as PixelPoint
import android.os.Build
import android.view.WindowManager
import com.nemo4.autoclick.data.Orientation
import com.nemo4.autoclick.data.Point
import kotlin.math.roundToInt

/** 상태 표시줄과 내비게이션 바를 포함한 화면 전체 크기. 제스처 좌표와 같은 기준이다. */
data class Screen(val width: Int, val height: Int) {
    val orientation get() = if (width > height) Orientation.LANDSCAPE else Orientation.PORTRAIT

    fun toPixels(p: Point) = PixelPoint(
        (p.x * width).roundToInt().coerceIn(0, width - 1),
        (p.y * height).roundToInt().coerceIn(0, height - 1),
    )

    fun toPoint(x: Int, y: Int) = Point(
        (x.toFloat() / width).coerceIn(0f, 1f),
        (y.toFloat() / height).coerceIn(0f, 1f),
    )

    companion object {
        fun of(context: Context): Screen {
            val wm = context.getSystemService(WindowManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = wm.maximumWindowMetrics.bounds
                return Screen(bounds.width(), bounds.height())
            }
            val size = PixelPoint()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealSize(size)
            return Screen(size.x, size.y)
        }
    }
}
