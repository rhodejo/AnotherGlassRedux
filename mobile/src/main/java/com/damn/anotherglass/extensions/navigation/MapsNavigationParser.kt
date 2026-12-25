package com.damn.anotherglass.extensions.navigation

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.damn.anotherglass.extensions.notifications.Converter
import com.damn.anotherglass.shared.BinaryData
import com.damn.anotherglass.shared.navigation.NavigationData
import com.damn.anotherglass.utility.toPngBinaryData

/**
 * Turns a Google Maps navigation notification into a [NavigationData].
 *
 * Maps builds its guidance notification with custom RemoteViews, so the structured
 * [Notification] extras are only sometimes populated. We try extras first (cheap and
 * clean on modern Maps), then fall back to scanning the RemoteViews TextViews.
 *
 * This is reverse-engineering, not a stable API: a Maps app update can change the
 * notification layout and require tweaks here.
 */
object MapsNavigationParser {

    const val MAPS_PACKAGE = "com.google.android.apps.maps"

    fun isNavigation(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName != MAPS_PACKAGE) return false
        val n = sbn.notification ?: return false
        if (Notification.CATEGORY_NAVIGATION == n.category) return true
        // Fallback: during guidance Maps posts the turn card as an ongoing notification.
        return sbn.isOngoing
    }

    fun parse(context: Context, sbn: StatusBarNotification): NavigationData {
        val data = NavigationData()
        data.isNavigating = true
        data.timestamp = System.currentTimeMillis()

        val n = sbn.notification
        val extras = n.extras

        var maneuver = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        var road = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        var eta = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
            ?: extras?.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()

        // Fallback: pull text out of the custom RemoteViews when extras are empty.
        if (maneuver.isNullOrBlank() && road.isNullOrBlank()) {
            val texts = extractTexts(context, n)
            maneuver = texts.getOrNull(0)
            road = texts.getOrNull(1)
            if (eta.isNullOrBlank()) eta = texts.getOrNull(2)
        }

        if (maneuver.isNullOrBlank()) {
            maneuver = n.tickerText?.toString()
        }

        data.maneuver = maneuver?.trim()
        data.road = road?.trim()
        data.eta = eta?.trim()
        data.icon = extractIcon(context, n)
        return data
    }

    fun ended(): NavigationData {
        val data = NavigationData()
        data.isNavigating = false
        data.timestamp = System.currentTimeMillis()
        return data
    }

    private fun extractIcon(context: Context, n: Notification): BinaryData? {
        return try {
            val icon = n.getLargeIcon() ?: n.smallIcon ?: return null
            val drawable = icon.loadDrawable(context) ?: return null
            Converter.drawableToBitmap(drawable).toPngBinaryData()
        } catch (e: Exception) {
            null
        }
    }

    private fun extractTexts(context: Context, n: Notification): List<String> {
        @Suppress("DEPRECATION")
        val views = n.bigContentView ?: n.contentView ?: return emptyList()
        val out = LinkedHashSet<String>()
        try {
            val applied: View = views.apply(context, FrameLayout(context))
            collectTexts(applied, out)
        } catch (e: Exception) {
            // RemoteViews from another package can fail to inflate here; extras path still applies.
        }
        return out.toList()
    }

    private fun collectTexts(view: View, out: MutableSet<String>) {
        when (view) {
            is TextView -> view.text?.toString()?.trim()?.let { if (it.isNotEmpty()) out.add(it) }
            is ViewGroup -> for (i in 0 until view.childCount) collectTexts(view.getChildAt(i), out)
        }
    }
}
