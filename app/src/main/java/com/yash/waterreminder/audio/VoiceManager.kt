package com.yash.waterreminder.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

class VoiceManager(private val context: Context) {

    companion object {
        private const val TAG = "VoiceManager"
    }

    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var currentRecordingFile: File? = null

    fun startRecording(): File? {
        stopRecording()
        stopPlayback()

        val recordDir = File(context.filesDir, "recordings").apply { if (!exists()) mkdirs() }
        val file = File(recordDir, "custom_reminder_${System.currentTimeMillis()}.m4a")
        currentRecordingFile = file

        return try {
            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            Log.i(TAG, "Started recording custom voice to: ${file.absolutePath}")
            file
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start media recorder", e)
            currentRecordingFile = null
            null
        }
    }

    fun stopRecording(): File? {
        return try {
            mediaRecorder?.apply {
                stop()
                release()
            }
            mediaRecorder = null
            Log.i(TAG, "Stopped recording successfully.")
            currentRecordingFile
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping recorder", e)
            mediaRecorder = null
            null
        }
    }

    fun playAudio(audioPath: String, onComplete: (() -> Unit)? = null) {
        stopPlayback()
        val file = File(audioPath)
        if (!file.exists()) {
            Log.e(TAG, "Audio file does not exist at path: $audioPath")
            return
        }

        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(audioPath)
                prepare()
                setOnCompletionListener {
                    Log.d(TAG, "Playback completed for $audioPath")
                    onComplete?.invoke()
                    stopPlayback()
                }
                start()
            }
            Log.i(TAG, "Started audio preview for: $audioPath")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to play audio file", e)
            onComplete?.invoke()
        }
    }

    fun stopPlayback() {
        try {
            mediaPlayer?.apply {
                if (isPlaying) stop()
                release()
            }
            mediaPlayer = null
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping media player", e)
            mediaPlayer = null
        }
    }
}
