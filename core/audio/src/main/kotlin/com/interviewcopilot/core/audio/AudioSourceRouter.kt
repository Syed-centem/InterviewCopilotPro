package com.interviewcopilot.core.audio

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import com.interviewcopilot.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

@Singleton
class AudioSourceRouter @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private var captureJob: Job? = null
    private var micRecord: AudioRecord? = null
    private var playbackRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    @SuppressLint("MissingPermission")
    fun startPcmCapture(
        scope: CoroutineScope,
        mediaProjection: MediaProjection?,
        onPcmFrame: (ByteArray) -> Unit,
        onRmsLevel: (Float) -> Unit
    ) {
        stopPcmCapture()

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_BYTES * 4)

        val mic = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf
        )
        if (mic.state != AudioRecord.STATE_INITIALIZED) {
            mic.release()
            return
        }

        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = AcousticEchoCanceler.create(mic.audioSessionId)?.apply { enabled = true }
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = NoiseSuppressor.create(mic.audioSessionId)?.apply { enabled = true }
        }

        val playback = if (mediaProjection != null) {
            runCatching {
                val config = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .addMatchingUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                    .excludeUid(android.os.Process.myUid())
                    .build()

                AudioRecord.Builder()
                    .setAudioPlaybackCaptureConfig(config)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .build()
                    .takeIf { it.state == AudioRecord.STATE_INITIALIZED }
            }.getOrNull()
        } else {
            null
        }

        micRecord = mic
        playbackRecord = playback

        mic.startRecording()
        playback?.startRecording()

        captureJob = scope.launch(ioDispatcher) {
            val micBuffer = ByteArray(FRAME_BYTES)
            val playbackBuffer = ByteArray(FRAME_BYTES)
            val mixedBuffer = ByteArray(FRAME_BYTES)

            while (isActive) {
                val micRead = mic.read(micBuffer, 0, FRAME_BYTES)
                if (micRead <= 0) continue

                val outFrame: ByteArray = if (playback != null) {
                    val sysRead = playback.read(playbackBuffer, 0, micRead)
                    if (sysRead > 0) {
                        mixPcm16(micBuffer, playbackBuffer, mixedBuffer, micRead)
                        mixedBuffer.copyOf(micRead)
                    } else {
                        micBuffer.copyOf(micRead)
                    }
                } else {
                    micBuffer.copyOf(micRead)
                }

                onRmsLevel(computeNormalizedRms(outFrame))
                onPcmFrame(outFrame)
            }
        }
    }

    fun stopPcmCapture() {
        captureJob?.cancel()
        captureJob = null
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching {
            micRecord?.stop()
            micRecord?.release()
        }
        micRecord = null
        runCatching {
            playbackRecord?.stop()
            playbackRecord?.release()
        }
        playbackRecord = null
    }

    suspend fun captureScreenSnapshot(mediaProjection: MediaProjection): Bitmap? {
        val metrics = context.resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(720)
        val height = metrics.heightPixels.coerceAtLeast(1280)
        val density = metrics.densityDpi

        val imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        val deferred = CompletableDeferred<Bitmap?>()
        var virtualDisplay: VirtualDisplay? = null

        imageReader.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * width
                val rawBitmap = Bitmap.createBitmap(
                    width + rowPadding / pixelStride,
                    height,
                    Bitmap.Config.ARGB_8888
                )
                rawBitmap.copyPixelsFromBuffer(buffer)
                val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, width, height)
                if (cropped !== rawBitmap) rawBitmap.recycle()
                deferred.complete(cropped)
            } catch (_: Throwable) {
                deferred.complete(null)
            } finally {
                image.close()
            }
        }, Handler(Looper.getMainLooper()))

        virtualDisplay = mediaProjection.createVirtualDisplay(
            "CopilotScreenSnap",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader.surface,
            null,
            null
        )

        val result = withTimeoutOrNull(2500L) { deferred.await() }
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader.close() }
        return result
    }

    private fun mixPcm16(a: ByteArray, b: ByteArray, out: ByteArray, byteCount: Int) {
        val shortCount = byteCount / 2
        val bufA = ByteBuffer.wrap(a, 0, byteCount).order(ByteOrder.LITTLE_ENDIAN)
        val bufB = ByteBuffer.wrap(b, 0, byteCount).order(ByteOrder.LITTLE_ENDIAN)
        val bufOut = ByteBuffer.wrap(out, 0, byteCount).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until shortCount) {
            val s1 = bufA.short.toInt()
            val s2 = bufB.short.toInt()
            val sum = (s1 + s2).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            bufOut.putShort(sum.toShort())
        }
    }

    private fun computeNormalizedRms(pcm: ByteArray): Float {
        if (pcm.size < 2) return 0f
        val shortCount = pcm.size / 2
        val buf = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        var sumSq = 0.0
        for (i in 0 until shortCount) {
            val sample = buf.short.toDouble() / Short.MAX_VALUE.toDouble()
            sumSq += sample * sample
        }
        val rms = sqrt(sumSq / shortCount.toDouble()).toFloat()
        return (rms * 4f).coerceIn(0f, 1f)
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val FRAME_BYTES = 1280 // 40ms @ 16kHz 16-bit mono
    }
}
