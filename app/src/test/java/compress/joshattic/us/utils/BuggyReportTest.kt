package compress.joshattic.us.utils

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import compress.joshattic.us.model.CompressorUiState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BuggyReportTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun decodePayload(url: String): JSONObject {
        val fragment = url.substringAfter('#')
        assertFalse(fragment.contains('+'))
        assertFalse(fragment.contains('/'))
        val bytes = Base64.decode(fragment, Base64.URL_SAFE)
        val json = GZIPInputStream(ByteArrayInputStream(bytes)).bufferedReader().use { it.readText() }
        return JSONObject(json)
    }

    @Test
    fun buildUrl_encodesStateAsGzipBase64UrlPayload() {
        val state = CompressorUiState(
            originalSize = 48_000_000,
            originalWidth = 1920,
            originalHeight = 1080,
            originalBitrate = 8_600_000,
            originalAudioBitrate = 192_000,
            originalFps = 59.94f,
            originalVideoMime = "video/avc",
            durationMs = 72_500,
            targetResolutionHeight = 720,
            targetFps = 30,
            videoCodec = "video/avc",
            error = "Encoder failed",
            errorLog = "java.lang.IllegalStateException\n\tat compress.joshattic.us.Foo()",
            appInfoVersion = "1.7.0"
        )

        val url = BuggyReport.buildUrl(state, context)
        assertTrue(url.startsWith("https://buggy.joshattic.us/r/compressor#"))

        val payload = decodePayload(url)
        assertEquals("1.7.0", payload.getJSONObject("app").getString("version"))

        val video = payload.getJSONObject("video")
        assertEquals("1920x1080 @ 59.94fps", video.getString("original"))
        assertEquals("720p @ 30fps", video.getString("target"))
        assertEquals("video/avc", video.getString("codec"))
        assertEquals("video/avc", video.getString("source"))
        assertEquals("45.8 MB", video.getString("size"))
        assertEquals("1m 12s", video.getString("duration"))
        assertEquals("8600 kbps video, 192 kbps audio", video.getString("bitrate"))
        assertEquals("Custom", video.getString("preset"))
        assertEquals("10 MB", video.getString("target_size"))

        val hardware = payload.getJSONObject("hardware")
        assertTrue(hardware.getString("chipset").isNotEmpty())
        assertTrue(hardware.getString("ram").isNotEmpty())

        val device = payload.getJSONObject("device")
        assertTrue(device.getString("model").isNotEmpty())
        assertTrue(device.getString("os").startsWith("Android "))
        assertTrue(device.getString("workarounds").isNotEmpty())

        assertEquals("Encoder failed", payload.getJSONObject("crash").getString("message"))
        assertEquals(
            "java.lang.IllegalStateException\n\tat compress.joshattic.us.Foo()",
            payload.getJSONObject("crash").getString("stacktrace")
        )
    }

    @Test
    fun buildPayload_fallsBackToOriginalVideoSettingsAndOmitsMissingDetail() {
        val state = CompressorUiState(
            originalWidth = 1080,
            originalHeight = 1920,
            originalFps = 24f,
            targetSizeMb = 10.5f
        )

        val video = JSONObject(BuggyReport.buildPayload(state, context)).getJSONObject("video")
        assertEquals("1920p @ 24fps", video.getString("target"))
        assertEquals("10.5 MB", video.getString("target_size"))
        assertFalse(video.has("source"))
        assertFalse(video.has("bitrate"))
        assertFalse(video.has("duration"))
    }

    @Test
    fun buildPayload_reportsAllCodecsSetting() {
        val disabled = JSONObject(BuggyReport.buildPayload(CompressorUiState(), context)).getJSONObject("settings")
        assertFalse(disabled.getBoolean("all_codecs_enabled"))

        val enabled = JSONObject(BuggyReport.buildPayload(CompressorUiState(allCodecsEnabled = true), context))
            .getJSONObject("settings")
        assertTrue(enabled.getBoolean("all_codecs_enabled"))
    }

    @Test
    fun buildPayload_withoutErrorLogOmitsStacktrace() {
        val state = CompressorUiState(error = null, errorLog = null)
        val crash = JSONObject(BuggyReport.buildPayload(state, context)).getJSONObject("crash")
        assertEquals("Compressed file larger than original", crash.getString("message"))
        assertFalse(crash.has("stacktrace"))
    }
}
