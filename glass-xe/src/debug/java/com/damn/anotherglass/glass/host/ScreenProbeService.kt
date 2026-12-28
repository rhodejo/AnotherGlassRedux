package com.damn.anotherglass.glass.host

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.hardware.Camera
import android.util.Log
import com.damn.anotherglass.glass.host.calendar.AgendaActivity
import com.damn.anotherglass.glass.host.contacts.OutgoingActivity
import com.damn.anotherglass.glass.host.media.MediaCardController
import com.damn.anotherglass.glass.host.media.MediaPlaybackActivity
import com.damn.anotherglass.glass.host.navigation.NavigationCardController
import com.damn.anotherglass.glass.host.notifications.NotificationDetailActivity
import com.damn.anotherglass.glass.host.notifications.NotificationsCardController
import com.damn.anotherglass.glass.host.timer.TimerDoneActivity
import com.damn.anotherglass.glass.host.timer.TimerPickerActivity
import com.damn.anotherglass.glass.host.timer.TimerService
import com.damn.anotherglass.glass.host.voice.AssistantCardController
import com.damn.anotherglass.glass.host.voice.StatusOverlay
import com.damn.anotherglass.shared.BinaryData
import com.damn.anotherglass.shared.calendar.AgendaData
import com.damn.anotherglass.shared.calendar.AgendaEvent
import com.damn.anotherglass.shared.contacts.OutgoingData
import com.damn.anotherglass.shared.gps.MapImage
import com.damn.anotherglass.shared.media.MediaStateData
import com.damn.anotherglass.shared.navigation.NavigationData
import com.damn.anotherglass.shared.notifications.NotificationData
import com.damn.anotherglass.shared.voice.AssistantAnswerData
import com.damn.glass.shared.media.MediaController
import com.damn.glass.shared.notifications.NotificationId
import com.google.android.glass.timeline.LiveCard
import java.io.ByteArrayOutputStream

/**
 * Shows the cards with made-up content, without a phone:
 * `adb shell am startservice -n com.damn.anotherglass.host/com.damn.anotherglass.glass.host.ScreenProbeService --es screen media`, and `--es screen stop` to remove them
 */
class ScreenProbeService : HostService() {

    private val card by lazy {
        LiveCard(this, "probe").apply {
            setAction(PendingIntent.getActivity(
                this@ScreenProbeService, 0, Intent(this@ScreenProbeService, LiveCardMenuActivity::class.java), 0))
        }
    }
    private val media by lazy { MediaCardController(this) }
    private val navigation by lazy { NavigationCardController(this) }
    private val notifications by lazy { NotificationsCardController(this) }
    private val assistant by lazy { AssistantCardController(this) }

    // never calls the original, it would connect to the phone
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.getStringExtra("screen")) {
            "media" -> playing().let { MediaController.instance.onMediaStateUpdate(it); media.onMediaStateUpdate(it) }
            "media_no_art" -> media.onMediaStateUpdate(playing().copy(artwork = null, artist = null))
            "controls" -> {
                MediaController.instance.onMediaStateUpdate(playing())
                open(MediaPlaybackActivity::class.java)
            }
            "navigation" -> navigation.onNavigationUpdate(directions())
            "navigation_map" -> {
                navigation.onNavigationUpdate(directions())
                navigation.onMapUpdate(MapImage(picture(640, 360)))
            }
            "status" -> {
                val details = intent.getStringExtra("details")
                card.setViews(
                    if (details == null) statusCard(R.string.status_connecting, getString(R.string.status_connecting_hint))
                    else statusCard(R.string.status_connected, details)
                )
                if (!card.isPublished) card.publish(LiveCard.PublishMode.REVEAL)
            }
            "message" -> notifications.onNotificationUpdate(message())
            "message_detail" -> {
                notifications.onNotificationUpdate(message())
                startActivity(newTask(NotificationDetailActivity::class.java)
                    .putExtra(NotificationDetailActivity.EXTRA_ID, NotificationId(message())))
            }
            "call" -> OutgoingActivity.start(this, outgoing(OutgoingData.Kind.Call, null, "Alice" to "Mobile"))
            "call_who" -> OutgoingActivity.start(this, outgoing(OutgoingData.Kind.Call, null, "John Doe" to "Mobile", "John Smith" to "Work"))
            "contacts" -> OutgoingActivity.start(this, outgoing(OutgoingData.Kind.Any, null, "Alice" to "", "Bob Miller" to "", "Mom" to "").also {
                it.pick = true
                it.options[0].photo = picture(96, 96)
            })
            "text" -> OutgoingActivity.start(this, outgoing(OutgoingData.Kind.Text,
                "I'm running late, please start without me", "Alice" to "Mobile"))
            "answer" -> assistant.onAnswer(AssistantAnswerData(ANSWER, true, false))
            "agenda" -> AgendaActivity.onAgenda(this, agenda(true, listOf(
                event("Today", "9:00 AM – 10:00 AM", "Design review with the whole team", "Room 4", 0x4285F4),
                event("Tomorrow", "All day", "Holiday", null, 0x0B8043))))
            "agenda_empty" -> AgendaActivity.onAgenda(this, agenda(true, emptyList()))
            "timer" -> TimerService.start(this, 5 * 60_000L)
            "timer_pick" -> open(TimerPickerActivity::class.java)
            "timer_done" -> startActivity(newTask(TimerDoneActivity::class.java)
                .putExtra(TimerDoneActivity.EXTRA_DURATION, 5 * 60_000L))
            "translate", "translate_menu", "translate_moved", "translate_read", "translate_read_long" -> startActivity(
                newTask(TranslateProbeActivity::class.java).putExtra("screen", intent.getStringExtra("screen")))
            "translate_speed" -> TranslateSpeedProbe.start()
            // only if it opens, without a picture
            @Suppress("DEPRECATION")
            "camera" -> try {
                val camera = Camera.open()
                val sizes = camera.parameters.supportedPreviewSizes.joinToString { "${it.width}x${it.height}" }
                camera.release()
                Log.i("ScreenProbe", "The camera works: $sizes")
            } catch (e: RuntimeException) {
                Log.e("ScreenProbe", "The camera doesn't open", e)
            }
            "flash" -> StatusOverlay.flash(this, R.string.msg_phone_not_found)
            "assistant" -> StatusOverlay(this)
                .show(getString(R.string.assistant_listening), 4000, icon = R.drawable.ic_assistant_large)
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (card.isPublished) card.unpublish()
        media.remove()
        navigation.remove()
        notifications.remove()
        assistant.remove()
        TimerService.cancel(this)
        super.onDestroy()
    }

    private fun open(activity: Class<*>) = startActivity(newTask(activity))
    private fun newTask(activity: Class<*>) = Intent(this, activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun playing() = MediaStateData(
        playbackState = MediaStateData.PlaybackStateValue.Playing,
        title = "A Song With Quite a Long Title", artist = "The Artists", sourceApp = "YouTube Music",
        artwork = picture(300, 300)
    )

    /** Its id is unknown to the phone, so nobody gets called. */
    private fun outgoing(kind: OutgoingData.Kind, text: String?, vararg options: Pair<String, String>) =
        OutgoingData().also {
            it.id = -1
            it.kind = kind
            it.text = text
            it.options = options.map { (name, label) -> OutgoingData.Option(name, label) }
        }

    private fun directions() = NavigationData().apply {
        isNavigating = true
        maneuver = "0.2 mi"
        road = "Turn right onto Main Street"
        eta = "12 min · 3.4 mi · 5:42 PM"
    }

    private fun agenda(enabled: Boolean, events: List<AgendaEvent>) = AgendaData().also {
        it.enabled = enabled
        it.open = true
        it.events = events
    }

    private fun event(day: String, time: String, title: String, location: String?, color: Int) = AgendaEvent().also {
        it.day = day
        it.time = time
        it.title = title
        it.location = location
        it.color = color
    }

    private fun message() = NotificationData().apply {
        action = NotificationData.Action.Posted
        id = 1
        packageName = "com.example"
        appName = "Messages"
        title = "Alice"
        key = "probe" // not on the phone, so nobody gets a reply
        canReply = true
        text = "Are you free for dinner tonight? There is a new place around the corner."
        postedTime = System.currentTimeMillis()
        icon = picture(128, 128)
    }

    private fun picture(width: Int, height: Int): BinaryData {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawPaint(Paint().apply {
            shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
                Color.rgb(20, 80, 120), Color.rgb(200, 120, 60), Shader.TileMode.CLAMP)
        })
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        return BinaryData(bytes, "image/png")
    }

    private companion object {
        const val ANSWER = "Rain is likely this afternoon, with a high of 54 degrees. " +
                "It should clear up by 7 PM, so the evening will be dry but windy."
    }
}
