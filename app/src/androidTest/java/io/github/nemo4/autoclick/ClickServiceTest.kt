package io.github.nemo4.autoclick

import android.app.Activity
import android.app.Application
import android.app.UiAutomation
import android.content.Intent
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Point as PixelPoint
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.Window
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 접근성 서비스를 실제로 켜고, 제스처가 앱 창에 도착하는지 확인한다. */
@RunWith(AndroidJUnit4::class)
class ClickServiceTest {
    private data class Touch(val action: Int, val x: Float, val y: Float)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val store get() = context.app.store
    private val touches = CopyOnWriteArrayList<Touch>()
    private val downs get() = touches.filter { it.action == MotionEvent.ACTION_DOWN }

    private val ups get() = touches.filter { it.action == MotionEvent.ACTION_UP }

    private lateinit var device: UiDevice
    private lateinit var service: ClickService
    @Volatile private lateinit var activity: Activity

    @Before
    fun setUp() {
        // 기본값이면 UiAutomation이 다른 접근성 서비스를 모두 멈춘다.
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        // 반복 중에는 화면이 한가해지지 않으므로 기본값(10초)만큼 기다릴 필요가 없다.
        Configurator.getInstance().waitForIdleTimeout = 1_000
        device = UiDevice.getInstance(instrumentation)
        device.wakeUp()
        device.executeShellCommand("wm dismiss-keyguard")
        device.executeShellCommand(
            "settings put secure enabled_accessibility_services ${context.packageName}/${ClickService::class.java.name}",
        )
        device.executeShellCommand("settings put secure accessibility_enabled 1")
        waitUntil("서비스 연결") { ClickService.connected.value != null }
        service = ClickService.connected.value!!

        onMain { store.scripts.value.forEach { store.delete(it.id) } }
        context.app.settings.consented = true
        context.app.registerActivityLifecycleCallbacks(touchLogger)
        activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        device.waitForIdle()
    }

    /** 앱 화면에 닿는 터치를 모두 [touches]에 적는다. 화면은 회전할 때마다 새로 만들어지므로 그때마다 다시 단다. */
    private val touchLogger = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(resumed: Activity) {
            activity = resumed
            val original = resumed.window.callback
            if (original !is TouchLog) resumed.window.callback = TouchLog(original)
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    private inner class TouchLog(original: Window.Callback) : Window.Callback by original {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            touches += Touch(event.actionMasked, event.rawX, event.rawY)
            return true // 화면의 버튼이 눌리지 않게 여기서 끝낸다.
        }
    }

    @After
    fun tearDown() {
        onMain { service.overlay?.close() }
        activity.finish()
        context.app.unregisterActivityLifecycleCallbacks(touchLogger)
        device.setOrientationNatural()
        device.unfreezeRotation()
    }

    @Test
    fun gesturesLandOnTheirTargets() {
        val a = Point(0.3f, 0.6f)
        val b = Point(0.7f, 0.75f)
        val to = Point(0.3f, 0.45f)
        show(Repeat.Times(3), Step.Tap(a, delayAfterMs = 200), Step.Swipe(b, to, delayAfterMs = 200))
        button("시작").click()
        waitUntil("터치 6번") { downs.size == 6 }
        button("시작") // 다 끝나면 편집 버튼이 돌아온다.
        assertEquals(6, downs.size)
        downs.forEachIndexed { i, touch -> assertNear(if (i % 2 == 0) a else b, touch) }
        assertNear(to, touches.last { it.action == MotionEvent.ACTION_UP })
    }

    @Test
    fun draggedMarkerIsWhereTheTapLands() {
        show(Repeat.Times(1), Step.Tap(Point(0.5f, 0.5f)))
        val marker = device.wait(Until.findObject(By.desc("위치 마커 1")), WAIT_MS)
        val center = marker.visibleCenter
        // 마커가 화면 밖으로 잘리면 보이는 중심이 달라지므로 안쪽에서만 끈다.
        device.drag(
            center.x, center.y,
            center.x - device.displayWidth / 5, center.y + device.displayHeight / 5, 40,
        )
        device.waitForIdle()
        button("저장").click()
        val id = store.scripts.value.single().id
        waitUntil("저장") { (store.get(id)!!.steps.single() as Step.Tap).at != Point(0.5f, 0.5f) }
        val saved = (store.get(id)!!.steps.single() as Step.Tap).at
        val onScreen = device.findObject(By.desc("위치 마커 1")).visibleCenter

        button("시작").click()
        waitUntil("터치") { downs.isNotEmpty() }
        assertNear(saved, downs.first())
        assertTrue("마커 $onScreen, 터치 ${downs.first()}", isNear(onScreen, downs.first()))
    }

    @Test
    fun stopButtonWorksDuringFastTaps() {
        val finger = HardwareInput(device)
        // 누르는 도중과 사이 등 여러 순간에 걸리도록 되풀이한다.
        for (holdMs in listOf(50L, 50L, 300L, 300L, 2_000L)) {
            show(Repeat.UntilStopped, Step.Tap(Point(0.5f, 0.7f), holdMs = holdMs, delayAfterMs = 0))
            val before = downs.size
            button("시작").click()
            waitUntil("반복 ($holdMs)") { downs.size > before + 1 }
            finger.tap(button("정지").visibleCenter)
            assertStopped()
        }
    }

    @Test
    fun volumeKeyStops() {
        show(Repeat.UntilStopped, Step.Tap(Point(0.5f, 0.7f), delayAfterMs = 0))
        button("시작").click()
        waitUntil("반복") { downs.size > 2 }
        HardwareInput(device).pressVolumeDown()
        assertStopped()
    }

    @Test
    fun screenOffStops() {
        show(Repeat.UntilStopped, Step.Tap(Point(0.5f, 0.7f)))
        button("시작").click()
        waitUntil("반복") { downs.size > 2 }
        device.sleep()
        SystemClock.sleep(1_500)
        device.wakeUp()
        device.executeShellCommand("wm dismiss-keyguard")
        assertStopped()
    }

    @Test
    fun stoppingCancelsLongPressInProgress() {
        show(Repeat.Times(1), Step.Tap(Point(0.5f, 0.7f), holdMs = 10_000))
        button("시작").click()
        waitUntil("누르기 시작") { downs.isNotEmpty() }
        SystemClock.sleep(500)
        onMain { service.onInterrupt() } // 볼륨 키와 같은 정지 경로. 화면을 만지지 않고 멈춘다.
        waitUntil("누르기 취소", 2_000) { touches.last().action == MotionEvent.ACTION_CANCEL }
        assertStopped()
    }

    @Test
    fun circleShowsWhilePressing() {
        val at = Point(0.5f, 0.7f)
        show(Repeat.Times(1), Step.Tap(at, holdMs = 10_000))
        button("시작")
        assertFalse("시작 전인데 표시가 있음", circleVisibleAt(at))
        button("시작").click()
        waitUntil("누르기 시작") { downs.isNotEmpty() }
        waitUntil("표시") { circleVisibleAt(at) }
        assertNear(at, downs.single()) // 표시가 터치를 가로채지 않는다.
        onMain { service.onInterrupt() }
        assertStopped()
        assertFalse("멈췄는데 표시가 남음", circleVisibleAt(at))
    }

    @Test
    fun recordingPassesTouchesThroughAndSavesThem() {
        val a = Point(0.3f, 0.6f)
        val b = Point(0.7f, 0.75f)
        val to = Point(0.3f, 0.45f)
        val screen = Screen.of(service)
        val from = screen.toPixels(b)
        val end = screen.toPixels(to)
        show(Repeat.Times(1))
        button("녹화").click()
        button("정지")
        SystemClock.sleep(500)

        screen.toPixels(a).let { device.click(it.x, it.y) }
        waitUntil("아래 앱에 탭 전달") { ups.size == 1 }
        SystemClock.sleep(1_000)
        device.swipe(from.x, from.y, end.x, end.y, 40)
        waitUntil("아래 앱에 스와이프 전달") { ups.size == 2 }
        SystemClock.sleep(1_000)
        button("정지").click()
        button("시작")

        assertEquals("한 번씩만 전달", 2, downs.size)
        assertNear(a, downs[0])
        assertNear(b, downs[1])
        val steps = store.scripts.value.single().steps
        assertEquals("$steps", 2, steps.size)
        val tap = steps[0] as Step.Tap
        assertNear(tap.at, downs[0])
        assertTrue("대기 시간 $tap", tap.delayAfterMs in 1_000..6_000)
        assertNear((steps[1] as Step.Swipe).from, downs[1])
        assertNear((steps[1] as Step.Swipe).to, ups[1])

        SystemClock.sleep(500) // 녹화를 끝낸 직후에는 버튼이 잠깐 눌리지 않는다.
        button("시작").click()
        waitUntil("녹화한 대로 실행", 20_000) { ups.size == 4 }
        assertNear(a, downs[2])
        assertNear(b, downs[3])
    }

    @Test
    fun worksAfterTurningToLandscape() {
        show(Repeat.Times(1)) // 세로에서 컨트롤러를 연 뒤 가로 앱으로 넘어간 상황
        turnToLandscape()
        assertEquals("화면 크기", Screen(device.displayWidth, device.displayHeight), Screen.of(service))

        button("지점 추가").click()
        val marker = device.wait(Until.findObject(By.desc("위치 마커 1")), WAIT_MS)
        assertNotNull("마커 없음", marker)
        val from = marker.visibleCenter
        val to = PixelPoint(device.displayWidth * 7 / 10, device.displayHeight * 7 / 10)
        device.drag(from.x, from.y, to.x, to.y, 40)
        device.waitForIdle()
        val onScreen = device.findObject(By.desc("위치 마커 1")).visibleCenter
        button("시작").click()
        waitUntil("가로에서 터치") { ups.size == 1 }
        assertTrue("마커 $onScreen, 터치 ${downs[0]}", isNear(onScreen, downs[0]))
    }

    @Test
    fun portraitScriptGetsLandscapeCopyWhenAddingPoints() {
        show(Repeat.Times(1), Step.Tap(Point(0.5f, 0.7f)))
        val portrait = store.scripts.value.single()
        turnToLandscape()
        button("시작").click()
        SystemClock.sleep(1_000)
        assertTrue("세로 좌표를 가로에서 누름", downs.isEmpty())

        button("녹화").click()
        button("정지")
        SystemClock.sleep(500)
        val at = PixelPoint(device.displayWidth * 8 / 10, device.displayHeight * 7 / 10)
        device.click(at.x, at.y)
        waitUntil("터치 전달") { ups.size == 1 }
        SystemClock.sleep(500)
        button("정지").click()
        button("시작")
        assertEquals("세로용은 그대로", portrait, store.get(portrait.id))
        val landscape = store.scripts.value.single { it.id != portrait.id }
        assertEquals(Orientation.LANDSCAPE, landscape.orientation)
        assertEquals("$landscape", 1, landscape.steps.size)
        SystemClock.sleep(500)
        button("시작").click()
        waitUntil("가로용 실행") { ups.size == 2 }
        assertTrue("누른 곳 $at, 실행 ${downs[1]}", isNear(at, downs[1]))
    }

    @Test
    fun recordsInLandscape() {
        show(Repeat.Times(1))
        turnToLandscape()
        button("녹화").click()
        button("정지")
        SystemClock.sleep(500)
        val at = PixelPoint(device.displayWidth * 8 / 10, device.displayHeight * 7 / 10)
        device.click(at.x, at.y)
        waitUntil("가로에서 녹화 중 터치 전달") { ups.size == 1 }
        assertTrue("누른 곳 $at, 전달 ${downs[0]}", isNear(at, downs[0]))
        SystemClock.sleep(500)
        button("정지").click()
        button("시작")
        assertEquals(Orientation.LANDSCAPE, store.scripts.value.single().orientation)
        SystemClock.sleep(500)
        button("시작").click()
        waitUntil("가로에서 녹화한 대로 실행") { ups.size == 2 }
        assertTrue("누른 곳 $at, 실행 ${downs[1]}", isNear(at, downs[1]))
    }

    @Test
    fun leavingTargetAppStops() {
        show(Repeat.UntilStopped, Step.Tap(Point(0.5f, 0.7f)), target = context.packageName)
        waitUntil("앞에 있는 앱 확인") { service.foregroundPackage != null }
        button("시작").click()
        SystemClock.sleep(500)
        // 앞에 있는 앱을 확신하지 못해 한 번 더 묻는 경우
        device.findObject(By.desc("시작"))?.click()
        waitUntil("반복") { downs.size > 2 }
        device.pressHome()
        assertStopped()
    }

    private fun show(repeat: Repeat, vararg steps: Step, target: String? = null) = onMain {
        val script = Script(
            "test", "테스트", orientation = Orientation.PORTRAIT,
            targetPackage = target, repeat = repeat, steps = steps.toList(),
        )
        store.save(script)
        service.overlay!!.show(script)
    }

    /** 마커 바깥, 터치 표시 안쪽의 색이 주황색인지 화면을 찍어 확인한다. */
    private fun circleVisibleAt(point: Point): Boolean {
        val file = File(context.cacheDir, "screen.png")
        assertTrue("화면을 찍지 못함", device.takeScreenshot(file))
        val image = BitmapFactory.decodeFile(file.path)
        val center = Screen.of(service).toPixels(point)
        val offset = (27 * context.resources.displayMetrics.density).toInt()
        val color = image.getPixel(center.x + offset, center.y)
        return Color.red(color) - Color.blue(color) > 60
    }

    private fun turnToLandscape() {
        device.setOrientationLeft()
        waitUntil("가로 전환") {
            device.displayWidth > device.displayHeight &&
                activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        }
        device.waitForIdle()
        touches.clear()
    }

    private fun button(description: String): UiObject2 {
        val found = device.wait(Until.findObject(By.desc(description)), WAIT_MS)
        assertNotNull("버튼 없음: $description", found)
        return found
    }

    private fun assertStopped() {
        button("시작")
        val count = downs.size
        SystemClock.sleep(1_500)
        assertEquals("정지한 뒤에도 눌림", count, downs.size)
        assertNotNull("다시 실행됨", device.findObject(By.desc("시작")))
    }

    private fun assertNear(expected: Point, touch: Touch) {
        val pixels = Screen.of(service).toPixels(expected)
        assertTrue("기대 $pixels, 실제 $touch", isNear(pixels, touch))
    }

    private fun isNear(expected: PixelPoint, touch: Touch) =
        abs(expected.x - touch.x) <= 2 && abs(expected.y - touch.y) <= 2

    private fun waitUntil(what: String, timeoutMs: Long = WAIT_MS, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (!condition()) {
            assertTrue("시간 초과: $what", SystemClock.uptimeMillis() < deadline)
            SystemClock.sleep(50)
        }
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
