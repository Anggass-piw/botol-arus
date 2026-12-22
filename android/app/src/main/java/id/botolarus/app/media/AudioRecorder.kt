package id.botolarus.app.media

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import java.io.File

data class RecordedAudio(
    val bytes: ByteArray,
    val mime: String,
    val durationMs: Int,
)

/**
 * Perekam pesan suara pendek. Di Android 10+ memakai Opus dalam Ogg (24 kbps, mono, 16 kHz).
 * Bila encoder Opus tidak tersedia di perangkat, otomatis jatuh ke AAC dalam MP4.
 */
class AudioRecorder(context: Context) {
    private val appContext = context.applicationContext
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAt = 0L
    private var mime = "audio/ogg"

    @SuppressLint("MissingPermission")
    fun start(): Result<Unit> = runCatching {
        if (recorder != null) error("Perekam masih berjalan")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val opusFile = File(appContext.cacheDir, "voice_${System.currentTimeMillis()}.ogg")
            val opus = runCatching { createRecorder(useOpus = true, file = opusFile) }.getOrNull()
            if (opus != null) {
                recorder = opus
                outputFile = opusFile
                mime = "audio/ogg"
                startedAt = SystemClock.elapsedRealtime()
                return@runCatching
            }
            opusFile.delete()
        }
        val aacFile = File(appContext.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        val aac = createRecorder(useOpus = false, file = aacFile)
        recorder = aac
        outputFile = aacFile
        mime = "audio/mp4"
        startedAt = SystemClock.elapsedRealtime()
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(useOpus: Boolean, file: File): MediaRecorder {
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(appContext) else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(if (useOpus) MediaRecorder.OutputFormat.OGG else MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(if (useOpus) MediaRecorder.AudioEncoder.OPUS else MediaRecorder.AudioEncoder.AAC)
            rec.setAudioChannels(1)
            rec.setAudioSamplingRate(16000)
            rec.setAudioEncodingBitRate(24000)
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()
            return rec
        } catch (error: Exception) {
            runCatching { rec.reset() }
            runCatching { rec.release() }
            file.delete()
            throw error
        }
    }

    fun stop(): Result<RecordedAudio> = runCatching {
        val rec = recorder ?: error("Belum ada rekaman")
        val file = outputFile
        val elapsed = (SystemClock.elapsedRealtime() - startedAt).toInt().coerceAtLeast(1)
        recorder = null
        outputFile = null
        try {
            rec.stop()
        } finally {
            runCatching { rec.release() }
        }
        val bytes = file?.takeIf { it.exists() }?.readBytes() ?: error("Berkas rekaman kosong")
        file.delete()
        if (bytes.size > MAX_AUDIO_BYTES) error("Pesan suara terlalu besar (${bytes.size / 1024} KB). Ulangi dengan durasi lebih singkat.")
        RecordedAudio(bytes = bytes, mime = mime, durationMs = elapsed)
    }

    fun cancel() {
        val rec = recorder
        val file = outputFile
        recorder = null
        outputFile = null
        if (rec != null) {
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
        file?.delete()
    }

    companion object {
        private const val MAX_AUDIO_BYTES = 340 * 1024
        const val MAX_DURATION_MS = 20_000
    }
}
