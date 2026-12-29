package io.github.nemo4.autoclick

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdateCheckerTest {
    private fun release(tag: String, asset: String = "nemo-auto-click.apk") =
        """{"tag_name":"$tag","draft":false,"assets":[{"name":"$asset","size":1,"browser_download_url":"https://example.test/a.apk"}]}"""

    @Test
    fun findsOnlyNewerVersions() {
        assertEquals(Update(10, "v1.0.10", "https://example.test/a.apk"), findUpdate(release("v1.0.10"), 9))
        assertNull(findUpdate(release("v1.0.10"), 10))
        assertNull(findUpdate(release("v1.0.9"), 10))
    }

    @Test
    fun ignoresUnexpectedResponses() {
        assertNull(findUpdate(release("nightly"), 1))
        assertNull(findUpdate(release("v1.0.10", asset = "other.apk"), 1))
        assertNull(findUpdate("""{"message":"Not Found"}""", 1))
        assertNull(findUpdate("[]", 1))
        assertNull(findUpdate("<html>", 1))
    }
}
