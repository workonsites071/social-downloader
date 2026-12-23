package com.example

import com.example.data.model.MediaCategory
import com.example.util.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun extractFirstUrl_handlesSharedText() {
        val text = "Check out this clip https://www.pexels.com/video/12345/ amazing!"
        assertEquals("https://www.pexels.com/video/12345/", Formatters.extractFirstUrl(text))
        assertNull(Formatters.extractFirstUrl("no link here"))
    }

    @Test
    fun detectPlatform_identifiesMajorPlatforms() {
        assertEquals("YouTube", Formatters.detectPlatform("https://youtu.be/abc123"))
        assertEquals("Instagram", Formatters.detectPlatform("https://www.instagram.com/reel/xyz/"))
        assertEquals("TikTok", Formatters.detectPlatform("https://www.tiktok.com/@u/video/1"))
        assertEquals("Pexels", Formatters.detectPlatform("https://www.pexels.com/videos/"))
        assertEquals("HLS Stream", Formatters.detectPlatform("https://cdn.example.com/master.m3u8"))
    }

    @Test
    fun formatHelpers_returnExpectedStrings() {
        assertEquals("1.0 MB", Formatters.formatBytes(1024L * 1024L))
        assertEquals("2.5 MB/s", Formatters.formatSpeed((2.5 * 1024 * 1024).toLong()))
        assertEquals("01:05", Formatters.formatEta(65L))
        assertEquals("1h 02m", Formatters.formatEta(3720L))
    }

    @Test
    fun sanitizeFileName_andDetectCategory() {
        assertEquals("My Clip HD.mp4", Formatters.sanitizeFileName("My:Clip/HD", "mp4"))
        assertEquals(MediaCategory.AUDIO, Formatters.detectCategory("audio/mpeg", "track.mp3"))
        assertEquals(MediaCategory.VIDEO, Formatters.detectCategory("video/mp4", "movie.mp4"))
        assertFalse(Formatters.isValidHttpUrl("ftp://example.com/a.mp4"))
        assertTrue(Formatters.isValidHttpUrl("https://example.com/a.mp4"))
    }
}
