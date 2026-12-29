package io.github.nemo4.autoclick

import android.graphics.Point
import android.os.Build
import androidx.test.uiautomator.UiDevice

/**
 * 커널 입력 장치에 직접 써서 진짜 손가락과 볼륨 키처럼 입력한다.
 * UiAutomation 클릭은 접근성 제스처와 같은 가상 장치로 들어가 서로 충돌하고,
 * 접근성 키 필터도 거치지 않아 정지 기능을 검증할 수 없다.
 */
class HardwareInput(private val device: UiDevice) {
    private class Node(val path: String, val info: String)

    private val nodes: List<Node> = device.executeShellCommand("getevent -p")
        .split("add device ").drop(1)
        .map { Node(it.lineSequence().first().substringAfter(": ").trim(), it) }

    private val touch = nodes.filter { MT_X.containsMatchIn(it.info) }
        .let { all -> all.find { "\"virtio_input_multi_touch_1\"" in it.info } ?: all.firstOrNull() }
        ?: error("터치 장치 없음:\n${nodes.joinToString("\n") { it.info }}")

    private val volume = nodes.find { VOLUME_DOWN.containsMatchIn(it.info) }
        ?: error("볼륨 키 장치 없음:\n${nodes.joinToString("\n") { it.info }}")

    private val maxX = MT_X.find(touch.info)!!.groupValues[1].toLong()
    private val maxY = MT_Y.find(touch.info)!!.groupValues[1].toLong()

    init {
        val mode = device.executeShellCommand("getenforce").trim()
        check(Build.VERSION.SDK_INT < 30 || mode != "Enforcing") {
            "입력 장치에 쓸 수 없습니다. 에뮬레이터에서 adb root 후 adb shell setenforce 0을 실행하세요"
        }
    }

    fun tap(at: Point) {
        send(touch, ABS, 47, 0)
        send(touch, ABS, 57, 1)
        send(touch, ABS, 53, at.x * (maxX + 1) / device.displayWidth)
        send(touch, ABS, 54, at.y * (maxY + 1) / device.displayHeight)
        send(touch, ABS, 58, 1024)
        send(touch, KEY, 330, 1)
        send(touch, SYN, 0, 0)
        send(touch, ABS, 57, -1)
        send(touch, KEY, 330, 0)
        send(touch, SYN, 0, 0)
    }

    fun pressVolumeDown() {
        for (value in listOf(1L, 0L)) {
            send(volume, KEY, 114, value)
            send(volume, SYN, 0, 0)
        }
    }

    private fun send(node: Node, type: Int, code: Int, value: Long) {
        device.executeShellCommand("sendevent ${node.path} $type $code $value")
    }

    private companion object {
        const val SYN = 0
        const val KEY = 1
        const val ABS = 3
        val MT_X = Regex("""\b0035\s*: value -?\d+, min -?\d+, max (\d+)""")
        val MT_Y = Regex("""\b0036\s*: value -?\d+, min -?\d+, max (\d+)""")
        val VOLUME_DOWN = Regex("""KEY \(0001\):[0-9a-f\s]*\b0072\b""")
    }
}
