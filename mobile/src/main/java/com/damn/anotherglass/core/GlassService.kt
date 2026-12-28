package com.damn.anotherglass.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.damn.xray.core.Logger
import com.damn.anotherglass.R
import com.damn.anotherglass.extensions.GPSExtension
import com.damn.anotherglass.extensions.media.MediaExtension
import com.damn.anotherglass.extensions.assistant.AssistantSession
import com.damn.anotherglass.extensions.assistant.SoundMonitor
import com.damn.anotherglass.extensions.calendar.CalendarExtension
import com.damn.anotherglass.extensions.contacts.ContactsExtension
import com.damn.anotherglass.extensions.navigation.NavigationExtension
import com.damn.anotherglass.extensions.notifications.NotificationExtension
import com.damn.anotherglass.extensions.notifications.NotificationService
import com.damn.anotherglass.extensions.translate.TranslateExtension
import com.damn.anotherglass.extensions.voice.SpeechExtension
import com.damn.anotherglass.extensions.voice.VoiceCommandParser
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.shared.device.BatteryStatusData
import com.damn.anotherglass.shared.device.DeviceAPI
import com.damn.anotherglass.shared.media.MediaAPI
import com.damn.anotherglass.shared.media.MediaCommandData
import com.damn.anotherglass.shared.media.MediaStateData
import com.damn.anotherglass.shared.calendar.AgendaRequestData
import com.damn.anotherglass.shared.calendar.CalendarAPI
import com.damn.anotherglass.shared.contacts.ContactsAPI
import com.damn.anotherglass.shared.contacts.ContactsRequestData
import com.damn.anotherglass.shared.contacts.OutgoingAnswerData
import com.damn.anotherglass.shared.translate.TranslateAPI
import com.damn.anotherglass.shared.translate.TranslateFrameData
import com.damn.anotherglass.shared.voice.AssistantSessionData
import com.damn.anotherglass.shared.voice.VoiceAPI
import com.damn.anotherglass.shared.voice.VoiceAudioData
import com.damn.anotherglass.shared.voice.VoiceCommandData
import com.damn.anotherglass.shared.notifications.NotificationData
import com.damn.anotherglass.shared.notifications.NotificationDismissData
import com.damn.anotherglass.shared.notifications.NotificationReplyData
import com.damn.anotherglass.shared.notifications.NotificationsAPI
import com.damn.anotherglass.shared.rpc.IRPCHost
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.rpc.RPCMessageListener
import com.damn.anotherglass.ui.MainActivity
import com.damn.anotherglass.utility.isServiceRunning
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class GlassService
    : LifecycleService(), SharedPreferences.OnSharedPreferenceChangeListener {

    inner class LocalBinder : Binder() {
        val service: GlassService
            get() = this@GlassService
    }

    private val mBinder: IBinder = LocalBinder()

    private lateinit var mHost: IRPCHost
    private lateinit var mNM: NotificationManager
    private lateinit var mSettings: Settings
    private val mWakeLock: PowerManager.WakeLock by lazy {
        (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AnotherGlass:command")
            .apply { setReferenceCounted(false) }
    }

    private val log = ALog(Logger.get(TAG))

    // Extensions
    // todo: generalize
    private lateinit var mGPS: GPSExtension
    private lateinit var mNotifications: NotificationExtension
    private lateinit var mNavigation: NavigationExtension
    private lateinit var mMedia: MediaExtension
    private lateinit var mSpeech: SpeechExtension
    private lateinit var mAssistant: AssistantSession
    private lateinit var mSound: SoundMonitor
    private lateinit var mCalendar: CalendarExtension
    private lateinit var mTranslate: TranslateExtension
    private lateinit var mContacts: ContactsExtension

    // connected device info
    private val mDeviceName = MutableStateFlow("")
    private val mBatteryStatus = MutableStateFlow<BatteryStatusData?>(null)
    private val mConnectedDeviceData = ConnectedDevice(mDeviceName, mBatteryStatus)
    private val mConnectedDevice = MutableStateFlow<ConnectedDevice?>(null)
    private val mMediaState = MutableStateFlow<MediaStateData?>(null)

    override fun onCreate() {
        super.onCreate()
        mNM = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        createChannels()
        startForeground(NOTIFICATION_ID, buildNotification())

        lifecycleScope.launch {
            combine(mConnectedDevice, mBatteryStatus) { _, _ ->
                mNM.notify(NOTIFICATION_ID, buildNotification())
            }.collect()
        }

        val rpcMessageListener: RPCMessageListener = object : RPCMessageListener {
            override fun onWaiting() {
                log.i(TAG, "Waiting for connection")
                Toast.makeText(this@GlassService, R.string.service_waiting_for_connection, Toast.LENGTH_SHORT)
                    .show()
                mMedia.stop()
                mMediaState.value = null
                mConnectedDevice.value = null
            }

            override fun onConnectionStarted(device: String) {
                log.i(TAG, "Connected to $device")
                Toast.makeText(
                    this@GlassService,
                    getString(R.string.service_connected_to_s, device),
                    Toast.LENGTH_SHORT
                )
                    .show()
                mDeviceName.value = device
                mBatteryStatus.value = null
                mConnectedDevice.value = mConnectedDeviceData
                if (mSettings.isGPSEnabled) mGPS.start()
                if (mSettings.isNotificationsEnabled) {
                    mNotifications.start()
                    mNavigation.start()
                }
                mMediaState.value = null
                mMedia.start()
                mSound.start(device.takeIf { mSettings.hostMode == Settings.HostMode.Bluetooth })
            }

            override fun onDataReceived(data: RPCMessage) {
                log.d(TAG, "Received $data")
                when (data.service) {
                    DeviceAPI.SERVICE_NAME -> {
                        val payload = data.payload
                        if (payload is BatteryStatusData) {
                            mBatteryStatus.value = payload
                        }
                    }

                    MediaAPI.ID -> {
                        val payload = data.payload
                        if (payload is MediaCommandData) {
                            mMedia.onCommand(payload)
                        }
                    }

                    NotificationsAPI.ID -> {
                        val payload = data.payload
                        if (payload is NotificationDismissData) {
                            NotificationService.dismiss(payload.key)
                        } else if (payload is NotificationReplyData) {
                            mContacts.onReply(payload)
                        }
                    }

                    CalendarAPI.ID -> if (data.payload is AgendaRequestData) sendAgenda(false)

                    ContactsAPI.ID -> {
                        val payload = data.payload
                        if (payload is OutgoingAnswerData) mContacts.onAnswer(payload)
                        else if (payload is ContactsRequestData) mContacts.showStarred()
                    }

                    TranslateAPI.ID -> {
                        val payload = data.payload
                        if (payload is TranslateFrameData) mTranslate.onFrame(payload)
                    }

                    VoiceAPI.ID -> {
                        val payload = data.payload
                        if (payload is VoiceAudioData) {
                            mSpeech.onAudio(payload)
                        } else if (payload is VoiceCommandData) {
                            VoiceCommandParser.handle(this@GlassService, payload.phrase)
                        } else if (payload is AssistantSessionData) {
                            mAssistant.start()
                        }
                    }
                }
            }

            override fun onConnectionLost(error: String?) {
                if (null != error) log.e(TAG, "Disconnected with error: $error")
                else log.i(TAG, "Disconnected")
                Toast.makeText(this@GlassService, R.string.service_disconnected, Toast.LENGTH_SHORT).show()
                mGPS.stop()
                mNotifications.stop()
                mNavigation.stop()
                mSpeech.stop()
                mAssistant.stop()
                mSound.stop()
                mTranslate.stop()
                mMedia.stop()
                mMediaState.value = null
                mConnectedDevice.value = null
            }

            override fun onShutdown() {
                log.i(TAG, "RPC host has stopped, terminating GlassService")
                Toast.makeText(
                    this@GlassService,
                    R.string.service_shutdown,
                    Toast.LENGTH_SHORT
                ).show()
                mMedia.stop()
                mMediaState.value = null
                mConnectedDevice.value = null
                stopSelf()
            }
        }

        mSettings = Settings(this)
        mNotifications = NotificationExtension(this)
        mNavigation = NavigationExtension(this) { mGPS.setNavigating(it) }
        mSpeech = SpeechExtension(this)
        mAssistant = AssistantSession(this, lifecycleScope)
        mSound = SoundMonitor(this)
        mCalendar = CalendarExtension(this, lifecycleScope)
        mTranslate = TranslateExtension(this, lifecycleScope)
        mContacts = ContactsExtension(this, lifecycleScope)
        mGPS = GPSExtension(this)
        mMedia = MediaExtension(this) { mediaState ->
            mMediaState.value = mediaState
        }

        val useWifi = Settings.HostMode.WiFi == mSettings.hostMode
        mHost = if (useWifi) WiFiHost(rpcMessageListener) else BluetoothHost(rpcMessageListener)

        // not bound to the lifecycle: a service never gets to the "resumed" state
        mSettings.registerListener(this)

        mHost.start(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // from docs: if there are not any pending start commands to be delivered to the service,
        // it will be called with a null intent object, so you must take care to check for this.
        if (null != intent) {
            val cmd = intent.getStringExtra(CMD_NAME)
            if (null != cmd) {
                if (cmd == CMD_STOP) stopSelf()
                return START_NOT_STICKY
            }
        }
        // todo: receive and route messages to Glass
        return START_STICKY
    }

    override fun onDestroy() {
        mSettings.unregisterListener(this)
        mGPS.stop()
        mNotifications.stop()
        mNavigation.stop()
        mSpeech.stop()
        mAssistant.stop()
        mSound.stop()
        mTranslate.stop()
        mMedia.stop()
        mMediaState.value = null
        mHost.stop()
        mConnectedDevice.value = null
        if (mWakeLock.isHeld) mWakeLock.release()
        super.onDestroy()
    }

    fun send(message: RPCMessage) {
        mHost.send(message)
    }

    fun sendMediaCommand(command: MediaCommandData) {
        mMedia.onCommand(command)
    }

    /** What is planned for the next days, [open] brings it up on Glass. */
    fun sendAgenda(open: Boolean) = mCalendar.send(open)

    /** Lets a voice command finish while the phone is locked, it could fall asleep otherwise. */
    fun keepAwake() = mWakeLock.acquire(KEEP_AWAKE_MS)

    suspend fun playYouTubeMusic(videoIds: List<String>, openApp: Boolean): MediaExtension.PlayResult =
        mMedia.playYouTubeMusic(videoIds, openApp)

    suspend fun resumeMusic(openApp: Boolean): MediaExtension.PlayResult = mMedia.resumeMusic(openApp)

    /** Shows a short message on Glass, for failures the wearer would otherwise never see. */
    fun showOnGlass(title: String, text: String) {
        send(RPCMessage(NotificationsAPI.ID, NotificationData().apply {
            action = NotificationData.Action.Posted
            id = MESSAGE_NOTIFICATION_ID
            packageName = this@GlassService.packageName
            appName = getString(R.string.app_name)
            postedTime = System.currentTimeMillis()
            deliveryMode = NotificationData.DeliveryMode.Sound
            this.title = title
            this.text = text
        }))
    }

    val connectedDevice: StateFlow<ConnectedDevice?>
        get() = mConnectedDevice

    val contacts: ContactsExtension
        get() = mContacts

    val settings: Settings
        get() = mSettings

    val mediaState: StateFlow<MediaStateData?>
        get() = mMediaState


    private fun createChannels() {
        createChannels(this)
    }

    private fun buildNotification(): Notification {
        val builder: NotificationCompat.Builder = NotificationCompat.Builder(this, sCHANNEL_DEFAULT)
            .setOngoing(true)
            .setSmallIcon(R.drawable.ic_stat_glass_24)
            .setColor(ContextCompat.getColor(this, R.color.ic_launcher_background))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVibrate(longArrayOf(0))
            .setSound(null)

        val device = mConnectedDevice.value
        if (null != device) {
            val deviceName = mDeviceName.value
            val batteryStatus = mBatteryStatus.value
            builder.setContentTitle(getString(R.string.connection_connected))
            builder.setContentText(
                if (null == batteryStatus) deviceName
                else getString(
                    if (batteryStatus.isCharging) R.string.device_charging else R.string.device_battery,
                    deviceName, batteryStatus.level
                )
            )
        } else {
            builder.setContentTitle(getString(R.string.service_waiting_for_connection))
        }

        val intent = Intent(this, MainActivity::class.java)
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0

        val contentIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or flag
        )
        builder.setContentIntent(contentIntent)

        val stopIntent = PendingIntent.getService(
            this,
            R.string.btn_stop,
            Intent(this, GlassService::class.java).putExtra(CMD_NAME, CMD_STOP),
            flag
        )
        builder.addAction(R.drawable.ic_baseline_stop_24, getString(R.string.btn_stop), stopIntent)
        return builder.build()
    }


    override fun onBind(intent: Intent): IBinder {
        super.onBind(intent)
        return mBinder
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (mConnectedDevice.value == null) return // they start with the connection
        if (Settings.GPS_ENABLED == key) {
            if (mSettings.isGPSEnabled)
                mGPS.start()
            else
                mGPS.stop()
        } else if (Settings.NOTIFICATIONS_ENABLED == key) {
            if (mSettings.isNotificationsEnabled) {
                mNotifications.start()
                mNavigation.start()
            } else {
                mNotifications.stop()
                mNavigation.stop()
            }
        }
    }

    companion object {
        private const val NOTIFICATION_ID = 10101
        private const val MESSAGE_NOTIFICATION_ID = 10102

        private const val KEEP_AWAKE_MS = 30_000L

        const val sCHANNEL_DEFAULT: String = "CHANNEL_DEFAULT"

        private const val CMD_NAME = "CMD_NAME"
        private const val CMD_STOP = "CMD_STOP"
        private const val TAG = "GlassService"

        @JvmStatic
        fun isRunning(context: Context): Boolean = context.isServiceRunning(GlassService::class.java)

        fun createChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            // Never delete the old one: Android refuses to while the service runs, and brings back
            // its settings anyway.
            val defaultChannel = NotificationChannel(
                sCHANNEL_DEFAULT,
                context.getString(R.string.notification_channel_state),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                enableVibration(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(defaultChannel)
        }
    }
}
