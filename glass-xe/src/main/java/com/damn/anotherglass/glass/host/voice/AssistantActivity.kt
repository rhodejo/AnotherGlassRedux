package com.damn.anotherglass.glass.host.voice

import android.app.Activity
import android.os.Bundle

/** Opened with "ok glass, post a question". It works without the connection of this app. */
class AssistantActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HeadsetAssistant.open(this)
        finish()
    }
}
