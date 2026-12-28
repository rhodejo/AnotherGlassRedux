package com.damn.anotherglass.core

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner

class Settings(context: Context) {

    private val preferences = context.getSharedPreferences(sPreferencesName, Context.MODE_PRIVATE)

    enum class HostMode(val value: String) {
        Bluetooth("bluetooth"),
        WiFi("wifi")
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        preferences.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        preferences.unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun registerListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener,
        lifecycle: Lifecycle
    ) {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                super.onResume(owner)
                preferences.registerOnSharedPreferenceChangeListener(listener)
            }

            override fun onPause(owner: LifecycleOwner) {
                super.onPause(owner)
                preferences.unregisterOnSharedPreferenceChangeListener(listener)
            }
        })
    }

    var isGPSEnabled: Boolean
        get() = preferences.getBoolean(GPS_ENABLED, false)
        set(enabled) = preferences.edit { putBoolean(GPS_ENABLED, enabled) }

    var isNotificationsEnabled: Boolean
        get() = preferences.getBoolean(NOTIFICATIONS_ENABLED, false)
        set(enabled) = preferences.edit { putBoolean(NOTIFICATIONS_ENABLED, enabled) }

    var isCalendarEnabled: Boolean
        get() = preferences.getBoolean(CALENDAR_ENABLED, false)
        set(enabled) = preferences.edit { putBoolean(CALENDAR_ENABLED, enabled) }

    var isCallsEnabled: Boolean
        get() = preferences.getBoolean(CALLS_ENABLED, false)
        set(enabled) = preferences.edit { putBoolean(CALLS_ENABLED, enabled) }

    var isTextsEnabled: Boolean
        get() = preferences.getBoolean(TEXTS_ENABLED, false)
        set(enabled) = preferences.edit { putBoolean(TEXTS_ENABLED, enabled) }

    var isMediaNotificationsIgnored: Boolean
        get() = preferences.getBoolean(IGNORE_MEDIA_NOTIFICATIONS, true)
        set(enabled) = preferences.edit { putBoolean(IGNORE_MEDIA_NOTIFICATIONS, enabled) }

    var hostMode: HostMode
        get() = preferences.getString(HOST_MODE, HostMode.Bluetooth.value)?.let { mode ->
            HostMode.entries.firstOrNull { mode == it.value }
        } ?: HostMode.Bluetooth
        set(mode) = preferences.edit { putString(HOST_MODE, mode.value) }

    /** Each user adds their own, it enables "play <song>" by voice. Empty if not set. */
    var youTubeApiKey: String
        get() = preferences.getString(YOUTUBE_API_KEY, null).orEmpty()
        set(key) = preferences.edit { putString(YOUTUBE_API_KEY, key) }

    /** Codes such as "fr". Empty to find it out for each text. */
    var translateFrom: String
        get() = preferences.getString(TRANSLATE_FROM, null).orEmpty()
        set(language) = preferences.edit { putString(TRANSLATE_FROM, language) }

    /** Empty for the language of the phone. */
    var translateTo: String
        get() = preferences.getString(TRANSLATE_TO, null).orEmpty()
        set(language) = preferences.edit { putString(TRANSLATE_TO, language) }

    companion object {
        private const val sPreferencesName = "anotherglass"
        const val GPS_ENABLED = "gps_enabled"
        const val NOTIFICATIONS_ENABLED = "notifications_enabled"
        const val IGNORE_MEDIA_NOTIFICATIONS = "ignore_media_notifications"
        const val CALENDAR_ENABLED = "calendar_enabled"
        const val CALLS_ENABLED = "calls_enabled"
        const val TEXTS_ENABLED = "texts_enabled"
        const val HOST_MODE = "host_mode"
        const val YOUTUBE_API_KEY = "youtube_api_key"
        const val TRANSLATE_FROM = "translate_from"
        const val TRANSLATE_TO = "translate_to"
    }
}
