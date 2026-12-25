package com.damn.anotherglass.extensions.assistant

/** A piece of text in the window of the assistant. */
data class ScreenText(
    val text: String,
    val className: String = "",
    val viewId: String = "",
    /** It is on a button, or it is a button */
    val isButton: Boolean = false,
    val isEditable: Boolean = false,
    /** Percents of the window */
    val width: Int = 0
)
