package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.network.MediaAnalyzer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app metadata and developer credit strings are configured`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("PulseDL", context.getString(R.string.app_name))
        assertEquals("Home", context.getString(R.string.nav_home))
        assertEquals("Downloads", context.getString(R.string.nav_downloads))
        assertEquals("Jawad Ahmad", context.getString(R.string.developer_name))
    }

    @Test
    fun `home portals exclude vimeo archive and pexels`() {
        val ids = com.example.util.Formatters.defaultPortals().map { it.id }.toSet()
        assertEquals(8, ids.size)
        assertTrue("vimeo should be removed", "vimeo" !in ids)
        assertTrue("archive should be removed", "archive" !in ids)
        assertTrue("pexels should be removed", "pexels" !in ids)
    }

    @Test
    fun `share intent resolves to translucent SharePopupActivity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            setPackage(context.packageName)
        }
        val matches = context.packageManager.queryIntentActivities(shareIntent, 0)
        assertTrue(
            "Expected SharePopupActivity to handle ACTION_SEND",
            matches.any { it.activityInfo.name.endsWith("SharePopupActivity") }
        )
    }

    @Test
    fun `youtube urls return clear policy note instead of failing silently`() = runTest {
        val result = MediaAnalyzer.analyze("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertEquals("YouTube", result.platform)
        assertTrue("Expected empty direct options for YouTube", result.options.isEmpty())
        assertTrue("Expected informative note", !result.note.isNullOrBlank())
    }
}
