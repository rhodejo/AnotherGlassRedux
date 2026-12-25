package com.damn.anotherglass.extensions.assistant

import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Saves what the reader sees, to find out how the assistant lays out its screen. Only while there
 * is a file files/assistant_screens.jsonl, which has to be created from adb.
 */
internal object AssistantRecorder {
    private var last: Pair<String, List<ScreenText>>? = null

    fun record(context: Context, phase: String, screen: List<ScreenText>) {
        val file = File(context.filesDir, "assistant_screens.jsonl")
        if (!file.exists() || last == phase to screen) return
        last = phase to screen
        val texts = JSONArray(screen.map {
            JSONArray(listOf(it.className, it.viewId, it.isButton, it.isEditable, it.text, it.width))
        })
        file.appendText(
            JSONObject().put("t", SystemClock.elapsedRealtime()).put("phase", phase).put("screen", texts).toString() + "\n"
        )
    }
}
