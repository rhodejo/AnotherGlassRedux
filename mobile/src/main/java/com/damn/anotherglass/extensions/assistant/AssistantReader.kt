package com.damn.anotherglass.extensions.assistant

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Reads the answers of Gemini from its window, as screen readers do: it has no other way to share
 * them. Only looks at that window, and only while the wearer talks to it through Glass, see
 * [AssistantSession]. Turned on in the accessibility settings of the phone.
 */
class AssistantReader : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    // it reads when it has to, Android requires to subscribe to something
    override fun onAccessibilityEvent(event: AccessibilityEvent) = Unit
    override fun onInterrupt() = Unit

    /** In the order of the screen, empty if the assistant is not there. */
    fun read(): List<ScreenText> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) clearCache()
        val result = ArrayList<ScreenText>()
        windows.mapNotNull { it.root }
            .filter { it.packageName in PACKAGES }
            .forEach { collect(it, false, 0, bounds(it).width(), result) }
        return result
    }

    private fun bounds(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen)

    /** The panel with the answer can be tapped too, but it is as wide as the window. */
    private fun isButton(node: AccessibilityNodeInfo, windowWidth: Int): Boolean =
        node.className?.endsWith("Button") == true ||
                node.isClickable && bounds(node).width() < windowWidth * MIN_PANEL_WIDTH

    private fun collect(
        node: AccessibilityNodeInfo, isInButton: Boolean, depth: Int, windowWidth: Int,
        result: MutableList<ScreenText>
    ) {
        if (depth > MAX_DEPTH) return
        val isButton = isInButton || isButton(node, windowWidth)
        // buttons describe themselves, an answer is a text
        node.text?.takeIf { it.isNotBlank() }?.let {
            result += ScreenText(
                it.toString(),
                node.className?.toString().orEmpty().substringAfterLast('.'),
                node.viewIdResourceName.orEmpty().substringAfterLast('/'),
                isButton,
                node.isEditable,
                bounds(node).width() * 100 / windowWidth.coerceAtLeast(1)
            )
        }
        for (i in 0 until node.childCount)
            node.getChild(i)?.let { collect(it, isButton, depth + 1, windowWidth, result) }
    }

    companion object {
        private val PACKAGES = setOf(
            "com.google.android.googlequicksearchbox", "com.google.android.apps.bard"
        )
        private const val MAX_DEPTH = 60
        private const val MIN_PANEL_WIDTH = 0.7f

        /** null while it is turned off */
        @Volatile
        var instance: AssistantReader? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, AssistantReader::class.java)
            return Settings.Secure
                .getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
