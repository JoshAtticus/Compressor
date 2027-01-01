package compress.joshattic.us.model

/**
 * Preset applied automatically once a video is selected.
 * Target size presets are referenced by id so a renamed preset keeps its default.
 */
sealed interface DefaultPreset {
    data object None : DefaultPreset
    data class Quality(val preset: QualityPreset) : DefaultPreset
    data class TargetSize(val presetId: String) : DefaultPreset
}
