package io.github.nemo4.autoclick

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val SCHEMA_VERSION = 1
const val MAX_STEPS = 50

@Serializable
data class Script(
    val id: String,
    val name: String,
    val schemaVersion: Int = SCHEMA_VERSION,
    /** 지점을 잡았을 때의 화면 방향. 다르면 실행하지 않는다. */
    val orientation: Orientation,
    /** 값이 있으면 이 앱을 벗어나는 순간 정지한다. */
    val targetPackage: String? = null,
    val repeat: Repeat = Repeat.Times(1),
    val steps: List<Step> = emptyList(),
)

@Serializable
enum class Orientation { PORTRAIT, LANDSCAPE }

val Orientation.label get() = if (this == Orientation.LANDSCAPE) "가로" else "세로"

/** 화면 크기에 대한 비율 좌표 (0.0 ~ 1.0). */
@Serializable
data class Point(val x: Float, val y: Float)

@Serializable
sealed interface Step {
    val delayAfterMs: Long

    /** [holdMs]를 늘리면 길게 누르기가 된다. */
    @Serializable
    @SerialName("tap")
    data class Tap(
        val at: Point,
        val holdMs: Long = 50,
        override val delayAfterMs: Long = 500,
    ) : Step

    @Serializable
    @SerialName("swipe")
    data class Swipe(
        val from: Point,
        val to: Point,
        val durationMs: Long = 300,
        override val delayAfterMs: Long = 500,
    ) : Step

    @Serializable
    @SerialName("wait")
    data class Wait(override val delayAfterMs: Long) : Step
}

@Serializable
sealed interface Repeat {
    @Serializable
    @SerialName("times")
    data class Times(val count: Int) : Repeat

    @Serializable
    @SerialName("for")
    data class For(val millis: Long) : Repeat

    @Serializable
    @SerialName("untilStopped")
    data object UntilStopped : Repeat
}

/** 편집 화면의 입력 검사와 불러오기 보정이 함께 쓰는 허용 범위. */
object Limits {
    val HOLD_MS = 1L..10_000L
    val SWIPE_MS = 50L..10_000L
    val DELAY_MS = 0L..3_600_000L
    val REPEAT_COUNT = 1L..1_000_000L
    val REPEAT_MS = 1_000L..86_400_000L
}

val Step.points: List<Point>
    get() = when (this) {
        is Step.Tap -> listOf(at)
        is Step.Swipe -> listOf(from, to)
        is Step.Wait -> emptyList()
    }

/** 파일이 손으로 고쳐졌더라도 엔진에 범위 밖의 값이 들어가지 않게 한다. */
fun Script.sanitized(): Script = copy(
    repeat = when (val r = repeat) {
        is Repeat.Times -> Repeat.Times(r.count.toLong().coerceIn(Limits.REPEAT_COUNT).toInt())
        is Repeat.For -> Repeat.For(r.millis.coerceIn(Limits.REPEAT_MS))
        Repeat.UntilStopped -> r
    },
    steps = steps.take(MAX_STEPS).map { step ->
        val delay = step.delayAfterMs.coerceIn(Limits.DELAY_MS)
        when (step) {
            is Step.Tap -> Step.Tap(step.at.clamped(), step.holdMs.coerceIn(Limits.HOLD_MS), delay)
            is Step.Swipe -> Step.Swipe(
                step.from.clamped(),
                step.to.clamped(),
                step.durationMs.coerceIn(Limits.SWIPE_MS),
                delay,
            )
            is Step.Wait -> Step.Wait(delay)
        }
    },
)

private fun Point.clamped() = Point(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
