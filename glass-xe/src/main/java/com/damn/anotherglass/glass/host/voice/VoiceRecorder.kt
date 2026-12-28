package com.damn.anotherglass.glass.host.voice

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import android.util.Log
import com.damn.anotherglass.shared.voice.VoiceAudioData
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Sends sound from the microphone to the phone until it is stopped, or for [MAX_CHUNKS]. With
 * [isDictation], what is said is a message and can take longer.
 */
class VoiceRecorder(private val session: Int, private val isDictation: Boolean = false) {

    @Volatile
    private var state = State.Recording

    private enum class State { Recording, Finished, Cancelled }

    fun start() {
        thread(name = TAG) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            record()
            // always sent, it lets the phone release the recognizer
            VoiceLink.send(data(null, true, state == State.Cancelled))
        }
    }

    /** That was all, recognize it */
    fun finish() {
        if (state == State.Recording) state = State.Finished
    }

    fun cancel() {
        state = State.Cancelled
    }

    private fun data(pcm: ByteArray?, last: Boolean, cancelled: Boolean) =
        VoiceAudioData(session, pcm, last, cancelled).also { it.dictation = isDictation }

    private fun record() {
        val minSize = AudioRecord.getMinBufferSize(
            VoiceAudioData.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        var recorder = open(maxOf(minSize, CHUNK_BYTES * 10))
        // the last recording can still be closing it
        for (attempt in 1..OPEN_ATTEMPTS) {
            if (recorder.state == AudioRecord.STATE_INITIALIZED) break
            recorder.release()
            Thread.sleep(OPEN_RETRY_MS)
            recorder = open(maxOf(minSize, CHUNK_BYTES * 10))
        }
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "Microphone is not available")
                return
            }
            recorder.startRecording()
            var chunks = 0
            var peak = 0
            val limit = if (isDictation) MAX_DICTATION_CHUNKS else MAX_CHUNKS
            while (state == State.Recording && chunks++ < limit) {
                val chunk = ByteArray(CHUNK_BYTES)
                val read = recorder.read(chunk, 0, chunk.size)
                if (read <= 0) {
                    Log.e(TAG, "Microphone error $read")
                    return
                }
                VoiceLink.send(data(chunk.copyOf(read), false, false))
                for (i in 0 until read - 1 step 2)
                    peak = maxOf(peak, abs((chunk[i + 1].toInt() shl 8) or (chunk[i].toInt() and 0xff)))
            }
            Log.i(TAG, "Recorded $chunks chunks, peak level ${peak * 100 / Short.MAX_VALUE}%")
        } finally {
            recorder.release()
        }
    }

    private fun open(size: Int) = AudioRecord(
        MediaRecorder.AudioSource.VOICE_RECOGNITION, VoiceAudioData.SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size
    )

    companion object {
        private const val OPEN_ATTEMPTS = 5
        private const val OPEN_RETRY_MS = 100L
        private const val TAG = "VoiceRecorder"
        private const val CHUNK_BYTES = VoiceAudioData.SAMPLE_RATE * 2 / 10 // 0.1 s
        private const val MAX_CHUNKS = 80
        private const val MAX_DICTATION_CHUNKS = 250
    }
}
