package compress.joshattic.us.utils

import android.content.Context
import android.os.Build
import android.util.Base64
import compress.joshattic.us.model.CompressorUiState
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.GZIPOutputStream

object BuggyReport {

    const val REPORT_URL = "https://buggy.joshattic.us/r/compressor"

    fun buildUrl(state: CompressorUiState, context: Context): String =
        "$REPORT_URL#${encode(buildPayload(state, context))}"

    fun buildPayload(state: CompressorUiState, context: Context): String {
        val hardware = HardwareUtils.getHardwareInfo(context)
        val workarounds = HardwareUtils.getDeviceWorkarounds()
        val targetHeight = if (state.targetResolutionHeight > 0) {
            "${state.targetResolutionHeight}p"
        } else {
            "${state.originalHeight}p"
        }
        val targetFps = if (state.targetFps > 0) state.targetFps else state.originalFps.toInt()

        return JSONObject().apply {
            put("app", JSONObject().put("version", state.appInfoVersion))
            put("device", JSONObject().apply {
                put("model", "${Build.MANUFACTURER} ${Build.MODEL}")
                put("os", "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                put("workarounds", activeWorkarounds(workarounds))
            })
            put("hardware", JSONObject().apply {
                put("chipset", hardware.chipset)
                put("gpu", hardware.gpu)
                put("ram", hardware.totalRam)
                put("abi", hardware.cpuArch)
            })
            put("video", JSONObject().apply {
                put("original", "${state.originalWidth}x${state.originalHeight} @ ${state.originalFps}fps")
                put("target", "$targetHeight @ ${targetFps}fps")
                put("codec", state.videoCodec)
                state.originalVideoMime?.let { put("source", it) }
                put("size", formatFileSize(state.originalSize))
                if (state.durationMs > 0) put("duration", formatDuration(state.durationMs))
                bitrateSummary(state)?.let { put("bitrate", it) }
                put("preset", state.activePreset.name.lowercase(Locale.US).replaceFirstChar { it.uppercase(Locale.US) })
                put("target_size", formatSizeMb(state.targetSizeMb))
            })
            put("settings", JSONObject().apply {
                put("all_codecs_enabled", state.allCodecsEnabled)
            })
            put("crash", JSONObject().apply {
                put("message", state.error ?: "Compressed file larger than original")
                state.errorLog?.let { put("stacktrace", it) }
            })
        }.toString()
    }

    private fun activeWorkarounds(workarounds: DeviceWorkarounds): String {
        val labels = buildList {
            if (workarounds.isMediaTekVbrPatchActive) add("MediaTek VBR")
            if (workarounds.isPixel10HdrPatchActive) add("Pixel 10 HDR")
            if (workarounds.isHuaweiMuxerPatchActive) add("Huawei muxer")
        }
        return labels.joinToString(", ").ifEmpty { "None" }
    }

    private fun bitrateSummary(state: CompressorUiState): String? {
        val parts = buildList {
            if (state.originalBitrate > 0) add("${state.originalBitrate / 1000} kbps video")
            if (state.originalAudioBitrate > 0) add("${state.originalAudioBitrate / 1000} kbps audio")
        }
        return parts.joinToString(", ").ifEmpty { null }
    }

    private fun formatDuration(durationMs: Long): String {
        val totalSeconds = durationMs / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return if (minutes > 0) "${minutes}m ${seconds}s" else "${seconds}s"
    }

    private fun formatSizeMb(sizeMb: Float): String =
        if (sizeMb % 1f == 0f) "${sizeMb.toInt()} MB" else String.format(Locale.US, "%.1f MB", sizeMb)

    private fun encode(json: String): String {
        val buffer = ByteArrayOutputStream()
        GZIPOutputStream(buffer).use { it.write(json.toByteArray(Charsets.UTF_8)) }
        return Base64.encodeToString(buffer.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
    }
}
