package com.damn.anotherglass.extensions.assistant

import android.content.Context

/** Only does something in debug builds. */
internal object AssistantRecorder {
    fun record(context: Context, phase: String, screen: List<ScreenText>) = Unit
}
