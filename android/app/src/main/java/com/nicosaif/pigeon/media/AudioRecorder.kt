package com.nicosaif.pigeon.media

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.nicosaif.pigeon.data.repository.DefaultAuthRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

/** Enregistre un message vocal en AAC dans un conteneur MPEG-4 (`.m4a`), dans `cacheDir`. */
class AudioRecorder @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    data class Recording(val file: File, val durationMs: Long)

    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    val isRecording: Boolean get() = recorder != null

    fun start(): Boolean {
        if (recorder != null) return true
        val dir = context.cacheDir.resolve(DefaultAuthRepository.AUDIO_DIR).apply { mkdirs() }
        val output = File(dir, "${UUID.randomUUID()}.m4a")
        val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        return try {
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(64_000)
                setAudioSamplingRate(44_100)
                setAudioChannels(1)
                setOutputFile(output.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            file = output
            startedAt = SystemClock.elapsedRealtime()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Impossible de démarrer l'enregistrement", e)
            mediaRecorder.release()
            output.delete()
            false
        }
    }

    fun elapsedMs(): Long = if (recorder == null) 0 else SystemClock.elapsedRealtime() - startedAt

    /** Arrête l'enregistrement. Renvoie null s'il est trop court ou invalide (le fichier est supprimé). */
    fun stop(): Recording? {
        val mediaRecorder = recorder ?: return null
        val output = file
        val duration = elapsedMs()
        recorder = null
        file = null
        val stopped = try {
            mediaRecorder.stop()
            true
        } catch (e: RuntimeException) {
            // MediaRecorder.stop() échoue si aucune donnée n'a été enregistrée.
            false
        } finally {
            mediaRecorder.release()
        }
        if (output == null) return null
        if (!stopped || !isLongEnough(duration)) {
            output.delete()
            return null
        }
        return Recording(output, duration)
    }

    fun cancel() {
        stop()?.file?.delete()
    }

    companion object {
        private const val TAG = "AudioRecorder"
        const val MIN_DURATION_MS = 500L

        fun isLongEnough(durationMs: Long): Boolean = durationMs >= MIN_DURATION_MS
    }
}
