package compress.joshattic.us.viewmodel

import android.app.Application
import android.media.MediaCodecList
import androidx.media3.common.MimeTypes
import androidx.test.core.app.ApplicationProvider
import compress.joshattic.us.model.CompressorUiState
import compress.joshattic.us.model.DefaultAudioConfig
import compress.joshattic.us.model.DefaultPreset
import compress.joshattic.us.model.DefaultVideoConfig
import compress.joshattic.us.model.FilenameSegment
import compress.joshattic.us.model.QualityPreset
import compress.joshattic.us.model.QualityPresetConfig
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CompressorViewModelTest {

    private lateinit var viewModel: CompressorViewModel
    private val application: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun setup() {
        viewModel = CompressorViewModel(application)
    }

    @Test
    fun testSerializeSegments() {
        val segments = listOf(
            FilenameSegment.Token("original_name"),
            FilenameSegment.Text("_"),
            FilenameSegment.Token("compressed")
        )
        val serialized = viewModel.serializeSegments(segments)
        assertEquals("token:original_name|text:_|token:compressed", serialized)
    }

    @Test
    fun testDeserializeSegments() {
        val raw = "token:original_name|text:_|token:compressed"
        val segments = viewModel.deserializeSegments(raw)
        
        // deserializeSegments calls normalizeSegments, which adds empty Text segments if needed
        // Based on the code, it adds Text segments around tokens if they are not there.
        // Actually, normalizeSegments in the code:
        // result.add(FilenameSegment.Text(currentText))
        // result.add(seg)
        // ...
        // result.add(FilenameSegment.Text(currentText))
        
        assertTrue(segments.any { it is FilenameSegment.Token && it.key == "original_name" })
        assertTrue(segments.any { it is FilenameSegment.Text && it.value == "_" })
        assertTrue(segments.any { it is FilenameSegment.Token && it.key == "compressed" })
    }

    @Test
    fun testNormalizeSegments() {
        val input = listOf(
            FilenameSegment.Text("a"),
            FilenameSegment.Text("b"),
            FilenameSegment.Token("t1"),
            FilenameSegment.Text("c")
        )
        val normalized = viewModel.normalizeSegments(input)
        
        // Expected: Text("ab"), Token("t1"), Text("c")
        assertEquals(3, normalized.size)
        assertEquals("ab", (normalized[0] as FilenameSegment.Text).value)
        assertEquals("t1", (normalized[1] as FilenameSegment.Token).key)
        assertEquals("c", (normalized[2] as FilenameSegment.Text).value)
    }

    @Test
    fun testApplyPreset_High() {
        viewModel.applyPreset(QualityPreset.HIGH)
        val state = viewModel.uiState.value
        assertEquals(QualityPreset.HIGH, state.activePreset)
        assertTrue(state.targetResolutionLocked)
        assertTrue(state.targetFpsLocked)
        assertTrue(state.audioBitrateLocked)
    }

    @Test
    fun testApplyPreset_Medium() {
        viewModel.applyPreset(QualityPreset.MEDIUM)
        val state = viewModel.uiState.value
        assertEquals(QualityPreset.MEDIUM, state.activePreset)
    }

    @Test
    fun testApplyPreset_Low() {
        viewModel.applyPreset(QualityPreset.LOW)
        val state = viewModel.uiState.value
        assertEquals(QualityPreset.LOW, state.activePreset)
    }

    @Test
    fun testDefaultPresetDefaultsToNone() {
        assertEquals(DefaultPreset.None, viewModel.uiState.value.defaultPreset)
    }

    @Test
    fun testSetDefaultPresetPersists() {
        viewModel.setDefaultPreset(DefaultPreset.Quality(QualityPreset.MEDIUM))
        assertEquals(DefaultPreset.Quality(QualityPreset.MEDIUM), viewModel.uiState.value.defaultPreset)

        val reloaded = CompressorViewModel(application)
        assertEquals(DefaultPreset.Quality(QualityPreset.MEDIUM), reloaded.uiState.value.defaultPreset)
    }

    @Test
    fun testSetTargetSizeDefaultPresetPersists() {
        viewModel.addTargetSizePreset("Custom test preset", 17f)
        val preset = viewModel.uiState.value.targetSizePresets.first { it.sizeMb == 17f }

        viewModel.setDefaultPreset(DefaultPreset.TargetSize(preset.id))
        assertEquals(DefaultPreset.TargetSize(preset.id), viewModel.uiState.value.defaultPreset)

        val reloaded = CompressorViewModel(application)
        assertEquals(DefaultPreset.TargetSize(preset.id), reloaded.uiState.value.defaultPreset)
    }

    @Test
    fun testResetKeepsDefaultPreset() {
        viewModel.setDefaultPreset(DefaultPreset.Quality(QualityPreset.LOW))
        viewModel.reset()
        assertEquals(DefaultPreset.Quality(QualityPreset.LOW), viewModel.uiState.value.defaultPreset)
    }

    @Test
    fun testPinTargetSizePresetsPersists() {
        val initial = viewModel.uiState.value.pinTargetSizePresets
        viewModel.togglePinTargetSizePresets()

        assertEquals(!initial, viewModel.uiState.value.pinTargetSizePresets)
        assertEquals(!initial, CompressorViewModel(application).uiState.value.pinTargetSizePresets)
    }

    @Test
    fun testDefaultQualityPresetAppliesOnSelection() {
        viewModel.setDefaultPreset(DefaultPreset.Quality(QualityPreset.MEDIUM))

        viewModel.applyDefaultPreset()

        assertEquals(QualityPreset.MEDIUM, viewModel.uiState.value.activePreset)
    }

    @Test
    fun testDefaultTargetSizePresetKeepsTargetWhenOriginalSizeIsUnknown() {
        viewModel.setDefaultPreset(DefaultPreset.TargetSize("discord"))

        viewModel.applyDefaultPreset()

        assertEquals(10f, viewModel.uiState.value.targetSizeMb, 0.01f)
    }

    @Test
    fun testResetQualityPresetsClearsDefaultPreset() {
        viewModel.setDefaultPreset(DefaultPreset.Quality(QualityPreset.LOW))
        viewModel.updateLowPresetConfig(
            QualityPresetConfig(
                resolutionShortSide = 540,
                targetFps = 24,
                sizeRatio = 0.18f,
                audioBitrate = 96_000,
                label = "Custom Low"
            )
        )

        viewModel.resetQualityPresets()

        val state = viewModel.uiState.value
        assertEquals(DefaultPreset.None, state.defaultPreset)
        assertEquals(720, state.lowPresetConfig.resolutionShortSide)
        assertNull(state.lowPresetConfig.label)

        val reloaded = CompressorViewModel(application)
        assertEquals(DefaultPreset.None, reloaded.uiState.value.defaultPreset)
        assertEquals(720, reloaded.uiState.value.lowPresetConfig.resolutionShortSide)
    }

    @Test
    fun testResetKeepsFilenamePattern() {
        val pattern = listOf(
            FilenameSegment.Token("original_name"),
            FilenameSegment.Text("-final"),
            FilenameSegment.Token("date")
        )
        viewModel.updateFilenameSegments(pattern)
        val normalizedPattern = viewModel.uiState.value.filenameSegments

        viewModel.reset()

        assertEquals(normalizedPattern, viewModel.uiState.value.filenameSegments)
    }

    @Test
    fun testResetKeepsExtraSizeCushion() {
        if (!viewModel.uiState.value.extraSizeCushion) {
            viewModel.toggleExtraSizeCushion()
        }

        viewModel.reset()

        assertTrue(viewModel.uiState.value.extraSizeCushion)
    }

    @Test
    fun testResetKeepsAllPersistentSettings() {
        viewModel.toggleShowBitrate()
        viewModel.toggleBitrateUnit()
        viewModel.toggleShowStorageSaved()
        viewModel.toggleShowTargetSizePreset()
        viewModel.togglePinTargetSizePresets()
        viewModel.toggleAutoSaveToPhotos()
        viewModel.toggleExtraSizeCushion()
        viewModel.setDefaultPreset(DefaultPreset.Quality(QualityPreset.HIGH))
        viewModel.updateHighPresetConfig(
            QualityPresetConfig(
                resolutionShortSide = 1440,
                targetFps = 60,
                sizeRatio = 0.65f,
                audioBitrate = 256_000,
                label = "Custom High"
            )
        )
        viewModel.updateMediumPresetConfig(
            QualityPresetConfig(
                resolutionShortSide = 900,
                targetFps = 24,
                sizeRatio = 0.35f,
                audioBitrate = 160_000,
                label = "Custom Medium"
            )
        )
        viewModel.updateLowPresetConfig(
            QualityPresetConfig(
                resolutionShortSide = 540,
                targetFps = 24,
                sizeRatio = 0.18f,
                audioBitrate = 96_000,
                label = "Custom Low"
            )
        )
        viewModel.updateDefaultVideoConfig(
            DefaultVideoConfig(
                defaultVideoCodec = MimeTypes.VIDEO_H264,
                defaultTargetResolutionHeight = 720,
                defaultTargetFps = 30,
                defaultSizeRatio = 0.5f
            )
        )
        viewModel.updateDefaultAudioConfig(
            DefaultAudioConfig(
                defaultAudioBitrate = 96_000,
                defaultRemoveAudio = true,
                defaultAudioVolume = 0.75f
            )
        )
        viewModel.updateFilenameSegments(
            listOf(
                FilenameSegment.Token("original_name"),
                FilenameSegment.Text("-saved"),
                FilenameSegment.Token("date")
            )
        )
        val customTargetPresetLabel = "Custom test preset"
        viewModel.addTargetSizePreset(customTargetPresetLabel, 17f)

        val beforeReset = viewModel.uiState.value
        viewModel.reset()
        val afterReset = viewModel.uiState.value

        assertEquals(beforeReset.totalSavedBytes, afterReset.totalSavedBytes)
        assertEquals(beforeReset.showBitrate, afterReset.showBitrate)
        assertEquals(beforeReset.useMbps, afterReset.useMbps)
        assertEquals(beforeReset.showStorageSaved, afterReset.showStorageSaved)
        assertEquals(beforeReset.showTargetSizePreset, afterReset.showTargetSizePreset)
        assertEquals(beforeReset.pinTargetSizePresets, afterReset.pinTargetSizePresets)
        assertEquals(beforeReset.extraSizeCushion, afterReset.extraSizeCushion)
        assertEquals(beforeReset.autoSaveToPhotos, afterReset.autoSaveToPhotos)
        assertEquals(beforeReset.customOutputTreeUri, afterReset.customOutputTreeUri)
        assertEquals(beforeReset.customOutputFolderName, afterReset.customOutputFolderName)
        assertEquals(beforeReset.defaultPreset, afterReset.defaultPreset)
        assertEquals(beforeReset.highPresetConfig, afterReset.highPresetConfig)
        assertEquals(beforeReset.mediumPresetConfig, afterReset.mediumPresetConfig)
        assertEquals(beforeReset.lowPresetConfig, afterReset.lowPresetConfig)
        assertEquals(beforeReset.targetSizePresets, afterReset.targetSizePresets)
        assertEquals(beforeReset.defaultVideoConfig, afterReset.defaultVideoConfig)
        assertEquals(beforeReset.defaultAudioConfig, afterReset.defaultAudioConfig)
        assertEquals(beforeReset.filenameSegments, afterReset.filenameSegments)
        assertEquals(beforeReset.allCodecsEnabled, afterReset.allCodecsEnabled)
        assertEquals(beforeReset.allCodecsUnlocked, afterReset.allCodecsUnlocked)
    }

    @Test
    fun testSetTargetSize() {
        viewModel.setTargetSize(25f)
        assertEquals(25f, viewModel.uiState.value.targetSizeMb, 0.01f)
        assertEquals(QualityPreset.CUSTOM, viewModel.uiState.value.activePreset)
    }

    @Test
    fun testSelectTargetSizePreset_clearsPresetLocks() {
        viewModel.applyPreset(QualityPreset.HIGH)
        assertTrue(viewModel.uiState.value.targetResolutionLocked)
        assertTrue(viewModel.uiState.value.targetFpsLocked)
        assertTrue(viewModel.uiState.value.audioBitrateLocked)

        viewModel.selectTargetSizePreset(20f)
        val state = viewModel.uiState.value
        assertEquals(20f, state.targetSizeMb, 0.01f)
        assertEquals(QualityPreset.CUSTOM, state.activePreset)
        assertFalse(state.targetResolutionLocked)
        assertFalse(state.targetFpsLocked)
        assertFalse(state.audioBitrateLocked)
    }

    @Test
    fun testSetTargetSize_clearsPresetLocksWhenComingFromPreset() {
        viewModel.applyPreset(QualityPreset.HIGH)
        assertTrue(viewModel.uiState.value.targetResolutionLocked)

        viewModel.setTargetSize(15f)
        val state = viewModel.uiState.value
        assertEquals(15f, state.targetSizeMb, 0.01f)
        assertEquals(QualityPreset.CUSTOM, state.activePreset)
        assertFalse(state.targetResolutionLocked)
    }

    @Test
    fun testSetTargetSizePreview_updatesTargetSizeAndRunsAutoAdjust() {
        viewModel.applyPreset(QualityPreset.HIGH)
        assertTrue(viewModel.uiState.value.targetResolutionLocked)

        viewModel.setTargetSizePreview(10f)
        val state = viewModel.uiState.value
        assertEquals(10f, state.targetSizeMb, 0.01f)
        assertEquals(QualityPreset.CUSTOM, state.activePreset)
        assertFalse(state.targetResolutionLocked)
    }

    @Test
    fun testSetVideoCodec() {
        viewModel.setVideoCodec(MimeTypes.VIDEO_H264)
        assertEquals(MimeTypes.VIDEO_H264, viewModel.uiState.value.videoCodec)
        assertFalse(viewModel.uiState.value.useH265)
        assertEquals(QualityPreset.CUSTOM, viewModel.uiState.value.activePreset)
    }

    @Test
    fun dolbyVisionWithoutAdvertisedDecoderReachesOutputPlanning() {
        val error = planWithNoAdvertisedCodecs(MimeTypes.VIDEO_DOLBY_VISION)
        assertTrue(error.startsWith("This device can't encode"))
    }

    @Test
    fun unsupportedHevcStillReportsDecoderFailure() {
        val error = planWithNoAdvertisedCodecs(MimeTypes.VIDEO_H265)
        assertEquals(
            application.getString(
                compress.joshattic.us.R.string.error_decoder_config_unsupported_details,
                3840, 2160, 60f, "hevc"
            ),
            error
        )
    }

    private fun planWithNoAdvertisedCodecs(sourceMime: String): String {
        // With no advertised decoders, Dolby Vision should still reach output
        // planning so Media3 can later validate the profile and try HEVC fallback.
        assertTrue(MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.isEmpty())
        val videoInfoClass = CompressorViewModel::class.java.declaredClasses
            .single { it.simpleName == "VideoTrackInfo" }
        val videoInfo = videoInfoClass.getDeclaredConstructor(
            String::class.java, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Float::class.javaPrimitiveType
        ).apply { isAccessible = true }.newInstance(sourceMime, 3840, 2160, 60f)
        val probeClass = CompressorViewModel::class.java.declaredClasses
            .single { it.simpleName == "TrackProbe" }
        val probe = probeClass.getDeclaredConstructor(
            videoInfoClass, String::class.java,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType
        ).apply { isAccessible = true }.newInstance(videoInfo, null, 0, -1)
        val method = CompressorViewModel::class.java.getDeclaredMethod(
            "buildCompressionPlan", probeClass, CompressorUiState::class.java
        ).apply { isAccessible = true }
        val state = CompressorUiState(
            originalVideoMime = sourceMime, originalWidth = 3840,
            originalHeight = 2160, originalFps = 60f,
            targetResolutionHeight = 2160, targetFps = 0
        )
        val plan = method.invoke(viewModel, probe, state)
        return plan.javaClass.getDeclaredMethod("getBlockingError")
            .apply { isAccessible = true }.invoke(plan) as String
    }

    @Test
    fun testCompressedOutputFileName() {
        val state = CompressorUiState(
            originalName = "myvideo.mp4",
            targetResolutionHeight = 720,
            targetFps = 30,
            videoCodec = MimeTypes.VIDEO_H264,
            filenameSegments = listOf(
                FilenameSegment.Token("original_name"),
                FilenameSegment.Text("_"),
                FilenameSegment.Token("resolution"),
                FilenameSegment.Text("_"),
                FilenameSegment.Token("compressed")
            )
        )
        val fileName = viewModel.compressedOutputFileName(state)
        assertEquals("myvideo_720p_Compressed.mp4", fileName)
    }

    @Test
    fun testCreateMediaItemSequence_withAudio() {
        val mediaItem = androidx.media3.common.MediaItem.fromUri("file:///test.mp4")
        val editedMediaItem = androidx.media3.transformer.EditedMediaItem.Builder(mediaItem).build()
        val sequence = viewModel.createMediaItemSequence(editedMediaItem, shouldIncludeAudio = true)
        assertNotNull(sequence)
        assertEquals(1, sequence.editedMediaItems.size)
    }

    @Test
    fun testCreateMediaItemSequence_withoutAudio() {
        val mediaItem = androidx.media3.common.MediaItem.fromUri("file:///test.mp4")
        val editedMediaItem = androidx.media3.transformer.EditedMediaItem.Builder(mediaItem)
            .setRemoveAudio(true)
            .build()
        val sequence = viewModel.createMediaItemSequence(editedMediaItem, shouldIncludeAudio = false)
        assertNotNull(sequence)
        assertEquals(1, sequence.editedMediaItems.size)
    }
    @Test
    fun testToggleExtraSizeCushion() {
        assertFalse(viewModel.uiState.value.extraSizeCushion)
        viewModel.toggleExtraSizeCushion()
        assertTrue(viewModel.uiState.value.extraSizeCushion)

        val prefs = application.getSharedPreferences("compressor_prefs", android.content.Context.MODE_PRIVATE)
        assertTrue(prefs.getBoolean("extra_size_cushion", false))

        viewModel.toggleExtraSizeCushion()
        assertFalse(viewModel.uiState.value.extraSizeCushion)
        assertFalse(prefs.getBoolean("extra_size_cushion", false))
    }

    @Test
    fun testDeleteOriginalVideoState() {
        assertFalse(viewModel.uiState.value.isOriginalDeleted)
        assertFalse(viewModel.uiState.value.isDeletingOriginal)
        assertNull(viewModel.uiState.value.deleteOriginalError)

        viewModel.onOriginalDeleted()
        assertTrue(viewModel.uiState.value.isOriginalDeleted)
        assertFalse(viewModel.uiState.value.isDeletingOriginal)

        viewModel.onDeleteConsentFailed("User denied")
        assertEquals("User denied", viewModel.uiState.value.deleteOriginalError)
        assertFalse(viewModel.uiState.value.isDeletingOriginal)

        viewModel.clearDeleteOriginalError()
        assertNull(viewModel.uiState.value.deleteOriginalError)

        viewModel.reset()
        assertFalse(viewModel.uiState.value.isOriginalDeleted)
        assertFalse(viewModel.uiState.value.isDeletingOriginal)
        assertNull(viewModel.uiState.value.deleteOriginalError)
    }

    @Test
    fun testVideoPickerMode() {
        assertEquals(compress.joshattic.us.model.VideoPickerMode.PHOTO_PICKER, viewModel.uiState.value.videoPickerMode)
        viewModel.setVideoPickerMode(compress.joshattic.us.model.VideoPickerMode.GALLERY_APP)
        assertEquals(compress.joshattic.us.model.VideoPickerMode.GALLERY_APP, viewModel.uiState.value.videoPickerMode)

        val prefs = application.getSharedPreferences("compressor_prefs", android.content.Context.MODE_PRIVATE)
        assertEquals("GALLERY_APP", prefs.getString("video_picker_mode", null))

        // Create new ViewModel instance to test loading from preferences
        val newViewModel = CompressorViewModel(application)
        assertEquals(compress.joshattic.us.model.VideoPickerMode.GALLERY_APP, newViewModel.uiState.value.videoPickerMode)
    }

    @Test
    fun testIsUnrecognizedInputFormatError() {
        val unrecognized = androidx.media3.exoplayer.source.UnrecognizedInputFormatException(
            "None of the available extractors could read the stream.",
            android.net.Uri.parse("content://media/external/video/media/1"),
            com.google.common.collect.ImmutableList.of()
        )
        val wrapped = androidx.media3.transformer.ExportException.createForAssetLoader(
            IllegalStateException("Source error", unrecognized),
            androidx.media3.transformer.ExportException.ERROR_CODE_IO_UNSPECIFIED
        )

        assertTrue(viewModel.isUnrecognizedInputFormatError(wrapped))
        assertFalse(viewModel.isUnrecognizedInputFormatError(IllegalStateException("Other error")))
        assertFalse(viewModel.isUnrecognizedInputFormatError(null))
    }
}
