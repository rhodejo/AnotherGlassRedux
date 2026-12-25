package com.damn.anotherglass.glass.host.voice

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import android.util.Log
import com.damn.anotherglass.shared.voice.VoiceAudioData
import kotlin.concurrent.thread
import kotlin.math.abs

/** Sends sound from the microphone to the phone until it is stopped, or for [MAX_CHUNKS]. */
class VoiceRecorder(private val session: Int) {

    @Volatile
    private var state = State.Recording

    private enum class State { Recording, Finished, Cancelled }

    fun start() {
        thread(name = TAG) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            record()
            // always sent, it lets the phone release the recognizer
            VoiceLink.send(VoiceAudioData(session, null, true, state == State.Cancelled))
        }
    }

    /** That was all, recognize it */
    fun finish() {
        if (state == State.Recording) state = State.Finished
    }

    fun cancel() {
        state = State.Cancelled
    }

    private fun record() {
        val minSize = AudioRecord.getMinBufferSize(
            VoiceAudioData.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, VoiceAudioData.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minSize, CHUNK_BYTES * 10)
        )
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "Microphone is not available")
                return
            }
            recorder.startRecording()
            var chunks = 0
            var peak = 0
            while (state == State.Recording && chunks++ < MAX_CHUNKS) {
                val chunk = ByteArray(CHUNK_BYTES)
                val read = recorder.read(chunk, 0, chunk.size)
                if (read <= 0) {
                    Log.e(TAG, "Microphone error $read")
                    return
                }
                VoiceLink.send(VoiceAudioData(session, chunk.copyOf(read), false, false))
                for (i in 0 until read - 1 step 2)
                    peak = maxOf(peak, abs((chunk[i + 1].toInt() shl 8) or (chunk[i].toInt() and 0xff)))
            }
            Log.i(TAG, "Recorded $chunks chunks, peak level ${peak * 100 / Short.MAX_VALUE}%")
        } finally {
            recorder.release()
        }
    }

    companion object {
        private const val TAG = "VoiceRecorder"
        private const val CHUNK_BYTES = VoiceAudioData.SAMPLE_RATE * 2 / 10 // 0.1 s
        private const val MAX_CHUNKS = 80
    }
}
