package com.damn.anotherglass.glass.host

/**
 * Screens that the wearer is busy with: cards that can wait must not come up over them, that
 * would close the camera or lose a message.
 */
object Uninterrupted {
    /** Set when such a screen is resumed, and cleared when it is paused. */
    @JvmStatic
    var isShown = false
}
