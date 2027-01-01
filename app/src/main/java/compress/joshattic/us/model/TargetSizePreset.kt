package compress.joshattic.us.model

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import compress.joshattic.us.R

data class TargetSizePreset(
    val id: String,
    val sizeMb: Float,
    val label: String,
    val isCustom: Boolean = false
)

private fun defaultLabelForId(id: String): String? = when (id) {
    "discord" -> "Discord"
    "github" -> "GitHub"
    "email" -> "Email"
    "stories" -> "Stories • Nitro Basic"
    "messenger" -> "Messenger • BlueSky"
    "nitro" -> "Nitro • Reels"
    "twitter" -> "Twitter/X"
    "whatsapp" -> "WhatsApp • Telegram"
    "tg_premium" -> "TG Premium • Feed"
    "x_premium" -> "X Premium"
    else -> null
}

/**
 * Presets at or above the original size would grow the file, so they are never offered.
 * An unknown original size offers none: the comparison cannot be made yet.
 */
fun TargetSizePreset.isApplicableTo(originalSizeBytes: Long): Boolean =
    originalSizeBytes > 0L && sizeMb < originalSizeBytes.toFloat() / (1024f * 1024f)

@Composable
fun TargetSizePreset.getLocalizedSize(): String {
    val unitGb = stringResource(R.string.unit_gb)
    val unitMb = stringResource(R.string.unit_mb)
    val unitKb = stringResource(R.string.unit_kb)
    return when {
        sizeMb >= 1024f -> "${(sizeMb / 1024f).toInt()} $unitGb"
        sizeMb < 1f -> "${(sizeMb * 1024f).toInt()} $unitKb"
        else -> "${sizeMb.toInt()} $unitMb"
    }
}

@Composable
fun TargetSizePreset.getLocalizedLabel(): String {
    if (isCustom) return label
    // Allow renaming of built-in presets: if stored label differs from the
    // default English label, treat it as a user-customized name.
    val defaultLabel = defaultLabelForId(id)
    if (defaultLabel != null && label != defaultLabel && label.isNotBlank()) {
        return label
    }
    return when (id) {
        "discord" -> stringResource(R.string.size_discord)
        "github" -> stringResource(R.string.size_github)
        "email" -> stringResource(R.string.size_email)
        "stories" -> stringResource(R.string.size_stories)
        "messenger" -> stringResource(R.string.size_messenger)
        "nitro" -> stringResource(R.string.size_nitro)
        "twitter" -> stringResource(R.string.size_twitter)
        "whatsapp" -> stringResource(R.string.size_whatsapp)
        "tg_premium" -> stringResource(R.string.size_tg_premium)
        "x_premium" -> stringResource(R.string.size_x_premium)
        else -> label
    }
}
