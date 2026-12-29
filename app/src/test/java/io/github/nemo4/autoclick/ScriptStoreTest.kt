package io.github.nemo4.autoclick

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class ScriptStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val steps = listOf(
        Step.Tap(Point(0.25f, 0.5f), holdMs = 600),
        Step.Swipe(Point(0f, 0f), Point(1f, 1f)),
        Step.Wait(1_500),
    )

    @Test
    fun survivesReload() {
        for (repeat in listOf(Repeat.Times(7), Repeat.For(5_000), Repeat.UntilStopped)) {
            val store = ScriptStore(tmp.root)
            val saved = store.create(Orientation.LANDSCAPE)
                .copy(repeat = repeat, steps = steps, targetPackage = "com.example")
            store.save(saved)
            assertEquals(saved, ScriptStore(tmp.root).get(saved.id))
        }
        assertTrue(tmp.root.listFiles()!!.none { it.extension == "tmp" })
    }

    @Test
    fun duplicateAndDeleteAreIndependent() {
        val store = ScriptStore(tmp.root)
        val original = store.create(Orientation.PORTRAIT)
        val copy = store.duplicate(original.id)!!
        assertNotEquals(original.id, copy.id)
        store.delete(original.id)
        assertEquals(listOf(copy), ScriptStore(tmp.root).scripts.value)
        assertNull(store.get(original.id))
    }

    @Test
    fun unreadableAndNewerFilesAreReportedNotDeleted() {
        File(tmp.root, "broken.json").writeText("{ nope")
        File(tmp.root, "newer.json").writeText(
            """{"id":"newer","name":"n","schemaVersion":99,"orientation":"PORTRAIT"}""",
        )
        val store = ScriptStore(tmp.root)
        assertTrue(store.scripts.value.isEmpty())
        assertEquals(setOf("broken.json", "newer.json"), store.unreadableFiles.toSet())
        assertTrue(File(tmp.root, "broken.json").exists())
    }

    @Test
    fun outOfRangeValuesAreClampedOnLoad() {
        File(tmp.root, "x.json").writeText(
            """{"id":"x","name":"n","orientation":"PORTRAIT","repeat":{"type":"times","count":0},
            "steps":[{"type":"tap","at":{"x":-3,"y":9},"holdMs":999999,"delayAfterMs":-5}]}""",
        )
        val script = ScriptStore(tmp.root).get("x")!!
        assertEquals(Repeat.Times(1), script.repeat)
        assertEquals(Step.Tap(Point(0f, 1f), 10_000, 0), script.steps.single())
    }
}
