package compress.joshattic.us.utils

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.metrics.LogSessionId
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.transformer.AssetLoader
import androidx.media3.transformer.Codec
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.SampleConsumer
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableMap

/**
 * Fallback [AssetLoader] backed by Android's platform [MediaExtractor] for containers that
 * Media3's bundled extractors fail to sniff or parse (e.g. brandless MP4/MOV files that trigger
 * `UnrecognizedInputFormatException` / `NoDeclaredBrand`).
 */
@OptIn(UnstableApi::class)
class MediaExtractorAssetLoader(
    private val context: Context,
    private val editedMediaItem: EditedMediaItem,
    private val decoderFactory: Codec.DecoderFactory,
    private val hdrMode: Int,
    private val listener: AssetLoader.Listener,
    private val logSessionId: LogSessionId? = null
) : AssetLoader {

    class Factory(
        private val context: Context,
        private val decoderFactory: Codec.DecoderFactory,
        private val logSessionId: LogSessionId? = null
    ) : AssetLoader.Factory {
        override fun createAssetLoader(
            editedMediaItem: EditedMediaItem,
            looper: Looper,
            listener: AssetLoader.Listener,
            compositionSettings: AssetLoader.CompositionSettings
        ): AssetLoader {
            return MediaExtractorAssetLoader(
                context = context.applicationContext,
                editedMediaItem = editedMediaItem,
                decoderFactory = decoderFactory,
                hdrMode = compositionSettings.hdrMode,
                listener = listener,
                logSessionId = logSessionId
            )
        }
    }

    @Volatile
    private var released = false

    @Volatile
    private var progressState = Transformer.PROGRESS_STATE_NOT_STARTED

    @Volatile
    private var durationUs = C.TIME_UNSET

    @Volatile
    private var currentPositionUs = 0L

    @Volatile
    private var videoDecoderName: String? = null

    @Volatile
    private var audioDecoderName: String? = null

    private var workerThread: Thread? = null

    override fun start() {
        progressState = Transformer.PROGRESS_STATE_WAITING_FOR_AVAILABILITY
        val thread = Thread({ runExtraction() }, "MediaExtractorAssetLoader")
        workerThread = thread
        thread.start()
    }

    override fun getProgress(progressHolder: ProgressHolder): Int {
        if (progressState == Transformer.PROGRESS_STATE_AVAILABLE && durationUs > 0L) {
            progressHolder.progress =
                ((currentPositionUs.coerceIn(0L, durationUs) * 100L) / durationUs)
                    .toInt()
                    .coerceIn(0, 100)
        }
        return progressState
    }

    override fun getDecoderNames(): ImmutableMap<Int, String> {
        val builder = ImmutableMap.builder<Int, String>()
        videoDecoderName?.let { builder.put(C.TRACK_TYPE_VIDEO, it) }
        audioDecoderName?.let { builder.put(C.TRACK_TYPE_AUDIO, it) }
        return builder.buildOrThrow()
    }

    override fun release() {
        released = true
        workerThread?.interrupt()
        progressState = Transformer.PROGRESS_STATE_NOT_STARTED
    }

    private fun runExtraction() {
        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null
        var videoDecoder: Codec? = null
        var audioDecoder: Codec? = null

        try {
            val uri = editedMediaItem.mediaItem.localConfiguration?.uri
                ?: throw IllegalStateException("MediaItem has no local URI")

            val probeExtractor = MediaExtractor()
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var videoMediaFormat: MediaFormat? = null
            var audioMediaFormat: MediaFormat? = null
            var maxDurationUs = C.TIME_UNSET

            try {
                probeExtractor.setDataSource(context, uri, null)
                for (i in 0 until probeExtractor.trackCount) {
                    val format = probeExtractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                    if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        val trackDur = format.getLong(MediaFormat.KEY_DURATION)
                        if (trackDur > 0 && (maxDurationUs == C.TIME_UNSET || trackDur > maxDurationUs)) {
                            maxDurationUs = trackDur
                        }
                    }
                    if (videoTrackIndex == -1 && mime.startsWith("video/")) {
                        videoTrackIndex = i
                        videoMediaFormat = format
                    } else if (audioTrackIndex == -1 && mime.startsWith("audio/")) {
                        audioTrackIndex = i
                        audioMediaFormat = format
                    }
                }
            } finally {
                probeExtractor.release()
            }

            val hasVideo = videoTrackIndex != -1 && videoMediaFormat != null
            val hasAudio = audioTrackIndex != -1 && audioMediaFormat != null && !editedMediaItem.removeAudio
            val trackCount = (if (hasVideo) 1 else 0) + (if (hasAudio) 1 else 0)

            if (trackCount == 0) {
                throw IllegalStateException("The asset loader has no audio or video track to output.")
            }

            durationUs = maxDurationUs
            progressState = if (maxDurationUs > 0L && maxDurationUs != C.TIME_UNSET) {
                Transformer.PROGRESS_STATE_AVAILABLE
            } else {
                Transformer.PROGRESS_STATE_UNAVAILABLE
            }
            listener.onDurationUs(maxDurationUs)
            listener.onTrackCount(trackCount)

            val videoInputFormat = if (hasVideo) {
                MediaFormatUtil.createFormatFromMediaFormat(videoMediaFormat)
            } else null
            val audioInputFormat = if (hasAudio) {
                MediaFormatUtil.createFormatFromMediaFormat(audioMediaFormat)
            } else null

            // Register all tracks on this worker thread before requesting SampleConsumers.
            if (videoInputFormat != null) {
                listener.onTrackAdded(videoInputFormat, AssetLoader.SUPPORTED_OUTPUT_TYPE_DECODED)
            }
            if (audioInputFormat != null) {
                listener.onTrackAdded(audioInputFormat, AssetLoader.SUPPORTED_OUTPUT_TYPE_DECODED)
            }

            var videoSampleConsumer: SampleConsumer? = null
            if (videoInputFormat != null) {
                val videoOutputFormat = buildVideoOutputFormat(videoInputFormat)
                while (!released && videoSampleConsumer == null) {
                    videoSampleConsumer = listener.onOutputFormat(videoOutputFormat)
                    if (videoSampleConsumer == null) {
                        Thread.sleep(5)
                    }
                }
                if (released) return

                val isToneMapping = ColorInfo.isTransferHdr(videoInputFormat.colorInfo) &&
                    hdrMode == Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_MEDIACODEC
                videoDecoder = decoderFactory.createForVideoDecoding(
                    videoInputFormat,
                    videoSampleConsumer!!.inputSurface,
                    isToneMapping,
                    logSessionId
                )
                videoDecoderName = videoDecoder.name

                videoExtractor = MediaExtractor().apply {
                    setDataSource(context, uri, null)
                    selectTrack(videoTrackIndex)
                }
            }

            if (audioInputFormat != null) {
                audioDecoder = decoderFactory.createForAudioDecoding(audioInputFormat, logSessionId)
                audioDecoderName = audioDecoder.name

                audioExtractor = MediaExtractor().apply {
                    setDataSource(context, uri, null)
                    selectTrack(audioTrackIndex)
                }
            }

            val videoInputBuffer = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DISABLED)
            val audioInputBuffer = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DISABLED)
            var videoExtractorEof = videoExtractor == null
            var audioExtractorEof = audioExtractor == null
            var videoDone = videoDecoder == null
            var audioDone = audioDecoder == null
            var audioSampleConsumer: SampleConsumer? = null
            var hasPendingAudioConsumerInput = false

            val expectedTimestampDeltaUs = if (
                editedMediaItem.frameRate != C.RATE_UNSET_INT && editedMediaItem.frameRate > 0
            ) {
                C.MICROS_PER_SECOND / editedMediaItem.frameRate
            } else {
                C.TIME_UNSET
            }
            var nextExpectedVideoPtsUs = C.TIME_UNSET

            while (!released && (!videoDone || !audioDone)) {
                var progressMade = false

                // Feed video decoder
                if (!videoDone && videoDecoder != null && videoExtractor != null && !videoExtractorEof) {
                    if (feedDecoderFromExtractor(videoExtractor, videoDecoder, videoInputBuffer)) {
                        if (videoInputBuffer.isEndOfStream) {
                            videoExtractorEof = true
                        }
                        progressMade = true
                    }
                }

                // Drain video decoder
                if (!videoDone && videoDecoder != null && videoSampleConsumer != null) {
                    if (videoDecoder.isEnded) {
                        videoSampleConsumer.signalEndOfVideoInput()
                        videoDone = true
                        progressMade = true
                    } else {
                        val bufferInfo = videoDecoder.outputBufferInfo
                        if (bufferInfo != null) {
                            val ptsUs = bufferInfo.presentationTimeUs
                            if (ptsUs < 0 || (expectedTimestampDeltaUs != C.TIME_UNSET &&
                                    nextExpectedVideoPtsUs != C.TIME_UNSET &&
                                    ptsUs < nextExpectedVideoPtsUs)
                            ) {
                                videoDecoder.releaseOutputBuffer(false)
                                progressMade = true
                            } else if (
                                videoSampleConsumer.pendingVideoFrameCount < videoDecoder.maxPendingFrameCount &&
                                videoSampleConsumer.registerVideoFrame(ptsUs)
                            ) {
                                videoDecoder.releaseOutputBuffer(ptsUs)
                                currentPositionUs = maxOf(currentPositionUs, ptsUs)
                                if (expectedTimestampDeltaUs != C.TIME_UNSET) {
                                    nextExpectedVideoPtsUs = if (nextExpectedVideoPtsUs == C.TIME_UNSET) {
                                        ptsUs + expectedTimestampDeltaUs
                                    } else {
                                        nextExpectedVideoPtsUs + expectedTimestampDeltaUs
                                    }
                                }
                                progressMade = true
                            }
                        }
                    }
                }

                // Feed audio decoder
                if (!audioDone && audioDecoder != null && audioExtractor != null && !audioExtractorEof) {
                    if (feedDecoderFromExtractor(audioExtractor, audioDecoder, audioInputBuffer)) {
                        if (audioInputBuffer.isEndOfStream) {
                            audioExtractorEof = true
                        }
                        progressMade = true
                    }
                }

                // Initialize audio SampleConsumer once decoder output format is known
                if (!audioDone && audioDecoder != null && audioSampleConsumer == null) {
                    val decodedAudioFormat = audioDecoder.outputFormat
                    if (decodedAudioFormat != null) {
                        audioSampleConsumer = listener.onOutputFormat(decodedAudioFormat)
                        if (audioSampleConsumer != null) {
                            progressMade = true
                        }
                    }
                }

                // Drain audio decoder
                if (!audioDone && audioDecoder != null && audioSampleConsumer != null) {
                    val consumerInputBuffer = audioSampleConsumer.inputBuffer
                    if (consumerInputBuffer != null) {
                        if (!hasPendingAudioConsumerInput) {
                            if (audioDecoder.isEnded) {
                                consumerInputBuffer.data?.limit(0)
                                consumerInputBuffer.addFlag(C.BUFFER_FLAG_END_OF_STREAM)
                                if (audioSampleConsumer.queueInputBuffer()) {
                                    audioDone = true
                                }
                                progressMade = true
                            } else {
                                val decoderOutput = audioDecoder.outputBuffer
                                val bufferInfo = audioDecoder.outputBufferInfo
                                if (decoderOutput != null && bufferInfo != null) {
                                    consumerInputBuffer.ensureSpaceForWrite(decoderOutput.limit())
                                    consumerInputBuffer.data!!.put(decoderOutput).flip()
                                    consumerInputBuffer.timeUs = bufferInfo.presentationTimeUs
                                    consumerInputBuffer.setFlags(bufferInfo.flags)
                                    audioDecoder.releaseOutputBuffer(false)
                                    hasPendingAudioConsumerInput = true
                                    progressMade = true
                                }
                            }
                        }
                        if (hasPendingAudioConsumerInput && audioSampleConsumer.queueInputBuffer()) {
                            hasPendingAudioConsumerInput = false
                            progressMade = true
                        }
                    }
                }

                if (!progressMade) {
                    Thread.sleep(5)
                }
            }
        } catch (e: InterruptedException) {
            if (!released) {
                listener.onError(
                    ExportException.createForAssetLoader(e, ExportException.ERROR_CODE_UNSPECIFIED)
                )
            }
        } catch (e: ExportException) {
            if (!released) {
                listener.onError(e)
            }
        } catch (e: Exception) {
            if (!released) {
                listener.onError(
                    ExportException.createForAssetLoader(e, ExportException.ERROR_CODE_UNSPECIFIED)
                )
            }
        } finally {
            try { videoDecoder?.release() } catch (_: Exception) {}
            try { audioDecoder?.release() } catch (_: Exception) {}
            try { videoExtractor?.release() } catch (_: Exception) {}
            try { audioExtractor?.release() } catch (_: Exception) {}
        }
    }

    private fun buildVideoOutputFormat(inputFormat: Format): Format {
        val validColor = inputFormat.colorInfo?.takeIf { it.isDataSpaceValid } ?: ColorInfo.SDR_BT709_LIMITED
        val outputColor = if (
            ColorInfo.isTransferHdr(validColor) &&
            hdrMode == Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_MEDIACODEC
        ) {
            ColorInfo.SDR_BT709_LIMITED
        } else {
            validColor
        }
        return inputFormat.buildUpon().setColorInfo(outputColor).build()
    }

    private fun feedDecoderFromExtractor(
        extractor: MediaExtractor,
        decoder: Codec,
        inputBuffer: DecoderInputBuffer
    ): Boolean {
        if (!decoder.maybeDequeueInputBuffer(inputBuffer)) {
            return false
        }
        val data = inputBuffer.data ?: return false
        data.clear()
        val sampleSize = extractor.readSampleData(data, 0)
        if (sampleSize < 0) {
            data.limit(0)
            inputBuffer.addFlag(C.BUFFER_FLAG_END_OF_STREAM)
            decoder.queueInputBuffer(inputBuffer)
            return true
        }
        data.position(0)
        data.limit(sampleSize)
        inputBuffer.timeUs = extractor.sampleTime
        decoder.queueInputBuffer(inputBuffer)
        extractor.advance()
        return true
    }
}
