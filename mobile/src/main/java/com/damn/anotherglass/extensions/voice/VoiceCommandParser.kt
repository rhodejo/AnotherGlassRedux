package com.damn.anotherglass.extensions.voice

import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.lifecycle.lifecycleScope
import com.damn.anotherglass.R
import com.damn.xray.core.Logger
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.shared.media.MediaCommandData
import com.damn.anotherglass.shared.media.MediaCommandData.Command
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.timer.TimerAPI
import com.damn.anotherglass.shared.timer.TimerData
import com.damn.anotherglass.shared.voice.OpenAssistantData
import com.damn.anotherglass.shared.voice.VoiceAPI
import com.damn.anotherglass.extensions.media.MediaExtension.PlayResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


/** Carries out a phrase spoken to Glass and forwarded to the phone. */
object VoiceCommandParser {

    private const val TAG = "VoiceCommandParser"
    private val log = ALog(Logger.get(TAG))

    private const val MAPS_PACKAGE = "com.google.android.apps.maps"
    private const val MAX_ATTEMPTS = 3
    private var songRequest: Job? = null

    fun handle(service: GlassService, phrase: String?) {
        val command = VoiceCommand.parse(phrase) ?: return
        log.i(TAG, "Voice -> $command")
        service.keepAwake()
        when (command) {
            is VoiceCommand.PlaySong -> playSong(service, command.query)
            is VoiceCommand.Media ->
                if (command.command == Command.Play) resumeMusic(service)
                else service.sendMediaCommand(MediaCommandData(command.command))
            is VoiceCommand.Navigate -> launchNavigation(service, command.destination)
            VoiceCommand.TalkToAssistant ->
                service.send(RPCMessage(VoiceAPI.ID, OpenAssistantData()))
            is VoiceCommand.StartTimer -> sendTimer(service, TimerData.Action.Start, command.durationMs)
            VoiceCommand.CancelTimer -> sendTimer(service, TimerData.Action.Cancel)
            VoiceCommand.PickTimer -> sendTimer(service, TimerData.Action.Pick)
            VoiceCommand.ShowAgenda -> service.sendAgenda(true)
            VoiceCommand.ShowContacts -> service.contacts.showStarred()
            is VoiceCommand.Call -> service.contacts.call(command.who)
            is VoiceCommand.SendText -> service.contacts.text(command)
            VoiceCommand.StopNavigation -> service.showOnGlass(
                "Can't stop navigation", "Maps only lets you do that on the phone."
            )
        }
    }

    private fun sendTimer(service: GlassService, action: TimerData.Action, durationMs: Long = 0) =
        service.send(RPCMessage(TimerAPI.ID, TimerData(action, durationMs)))

    private fun resumeMusic(service: GlassService) {
        songRequest?.cancel()
        songRequest = service.lifecycleScope.launch {
            when (service.resumeMusic(canOpenApps(service))) {
                PlayResult.Played -> Unit
                PlayResult.NotAvailable -> service.showOnGlass(
                    "Nothing to play", "Ask for a song, or pick one on the phone."
                )
                PlayResult.NotRunning -> showNotRunning(service)
            }
        }
    }

    private fun showNotRunning(service: GlassService) {
        log.w(TAG, "YouTube Music has no media session")
        if (canOpenApps(service)) service.showOnGlass(
            "Can't open YouTube Music", "Open it on the phone once, then ask again."
        ) else showCantOpen(service, "YouTube Music")
    }

    private fun showCantOpen(service: GlassService, app: String) = service.showOnGlass(
        "Can't open $app",
        "In the phone app, turn on \"${service.getString(R.string.lbl_open_apps)}\"."
    )

    private fun playSong(service: GlassService, query: String) {
        val apiKey = service.settings.youTubeApiKey
        if (apiKey.isEmpty()) {
            log.w(TAG, "YouTube API key is not set")
            service.showOnGlass("Can't play \"$query\"", "Add a YouTube API key in the menu of the phone app.")
            return
        }
        songRequest?.cancel() // a newer request wins
        songRequest = service.lifecycleScope.launch {
            try {
                val videos = withContext(Dispatchers.IO) { YouTubeSearch.findMusic(query, apiKey) }
                    .take(MAX_ATTEMPTS)
                if (videos.isEmpty()) {
                    service.showOnGlass("Nothing found", "No music matched \"$query\".")
                    return@launch
                }
                log.i(TAG, "Matches: ${videos.joinToString { "${it.title} [${it.channel}]" }}")
                when (service.playYouTubeMusic(videos.map { it.id }, canOpenApps(service))) {
                    PlayResult.Played -> Unit
                    PlayResult.NotAvailable -> service.showOnGlass(
                        "Can't play \"$query\"", "YouTube Music doesn't have it."
                    )
                    PlayResult.NotRunning -> showNotRunning(service)
                }
            } catch (e: YouTubeSearch.ApiException) {
                log.e(TAG, "YouTube rejected the search: ${e.message}")
                service.showOnGlass("Can't play \"$query\"", "YouTube says: ${e.message}")
            } catch (e: CancellationException) {
                throw e // a newer request replaced this one
            } catch (e: ActivityNotFoundException) {
                log.e(TAG, "YouTube Music is not installed", e)
                service.showOnGlass("Can't play \"$query\"", "Install YouTube Music on the phone.")
            } catch (e: Exception) { // a failed song must never stop the whole service
                log.e(TAG, "Song search failed", e)
                service.showOnGlass("Can't play \"$query\"", "Can't reach YouTube. Check the phone's internet.")
            }
        }
    }

    private fun launchNavigation(service: GlassService, destination: String) {
        // Android silently ignores it otherwise
        if (!canOpenApps(service)) {
            showCantOpen(service, "Maps")
            return
        }
        try {
            val uri = Uri.parse("google.navigation:q=" + Uri.encode(destination))
            val intent = Intent(Intent.ACTION_VIEW, uri)
                .setPackage(MAPS_PACKAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val keyguard = service.getSystemService(KeyguardManager::class.java)
            val isScreenOn = service.getSystemService(PowerManager::class.java).isInteractive
            if (isScreenOn && !keyguard.isKeyguardLocked) service.startActivity(intent)
            else WakeUpActivity.open(service, intent)
            if (keyguard.isDeviceLocked) service.showOnGlass(
                "Unlock your phone", "Directions to $destination start as soon as it is unlocked."
            )
        } catch (e: Exception) {
            log.e(TAG, "Failed to launch navigation for '$destination'", e)
        }
    }

    private fun canOpenApps(service: GlassService): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || Settings.canDrawOverlays(service))
            return true
        val state = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        return state.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }
}
