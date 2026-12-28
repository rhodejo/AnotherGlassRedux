package com.damn.anotherglass.glass.host;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioManager;
import android.os.IBinder;
import android.util.Log;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.damn.anotherglass.glass.host.bluetooth.BluetoothClient;
import com.damn.anotherglass.glass.host.calendar.AgendaActivity;
import com.damn.anotherglass.glass.host.contacts.OutgoingActivity;
import com.damn.anotherglass.glass.host.media.MediaCardController;
import com.damn.anotherglass.glass.host.timer.TimerService;
import com.damn.anotherglass.shared.rpc.IRPCClient;
import com.damn.glass.shared.gps.MockGPS;
import com.damn.glass.shared.media.MediaController;
import com.damn.glass.shared.notifications.NotificationController;
import com.damn.glass.shared.rpc.WiFiClient;
import com.damn.anotherglass.glass.host.navigation.NavigationCardController;
import com.damn.anotherglass.glass.host.notifications.NotificationsCardController;
import com.damn.anotherglass.glass.host.translate.TranslateActivity;
import com.damn.anotherglass.glass.host.voice.AssistantCardController;
import com.damn.anotherglass.glass.host.voice.HeadsetAssistant;
import com.damn.anotherglass.glass.host.voice.StatusOverlay;
import com.damn.anotherglass.glass.host.voice.VoiceLink;
import com.damn.anotherglass.glass.host.wifi.WiFiActivity;
import com.damn.anotherglass.shared.BinaryData;
import com.damn.anotherglass.shared.calendar.AgendaData;
import com.damn.anotherglass.shared.calendar.CalendarAPI;
import com.damn.anotherglass.shared.contacts.ContactsAPI;
import com.damn.anotherglass.shared.contacts.OutgoingData;
import com.damn.anotherglass.shared.contacts.OutgoingStatusData;
import com.damn.anotherglass.shared.device.DeviceAPI;
import com.damn.anotherglass.shared.timer.TimerAPI;
import com.damn.anotherglass.shared.timer.TimerData;
import com.damn.anotherglass.shared.translate.TranslateAPI;
import com.damn.anotherglass.shared.translate.TranslationData;
import com.damn.anotherglass.shared.rpc.RPCMessage;
import com.damn.anotherglass.shared.rpc.RPCMessageListener;
import com.damn.anotherglass.shared.gps.GPSServiceAPI;
import com.damn.anotherglass.shared.gps.Location;
import com.damn.anotherglass.shared.gps.MapImage;
import com.damn.anotherglass.shared.media.MediaAPI;
import com.damn.anotherglass.shared.media.MediaStateData;
import com.damn.anotherglass.shared.navigation.NavigationAPI;
import com.damn.anotherglass.shared.navigation.NavigationData;
import com.damn.anotherglass.shared.voice.AssistantAnswerData;
import com.damn.anotherglass.shared.voice.AssistantSoundFailedData;
import com.damn.anotherglass.shared.voice.OpenAssistantData;
import com.damn.anotherglass.shared.voice.VoiceAPI;
import com.damn.anotherglass.shared.voice.VoiceCommandData;
import com.damn.anotherglass.shared.voice.VoiceStatusData;
import com.damn.anotherglass.shared.notifications.NotificationData;
import com.damn.anotherglass.shared.notifications.NotificationDismissData;
import com.damn.anotherglass.shared.notifications.NotificationsAPI;
import com.damn.anotherglass.shared.wifi.WiFiAPI;
import com.damn.anotherglass.shared.wifi.WiFiConfiguration;
import com.google.android.glass.media.Sounds;
import com.google.android.glass.timeline.LiveCard;
import com.google.android.glass.timeline.LiveCard.PublishMode;
import com.google.android.glass.widget.CardBuilder;
import com.damn.anotherglass.glass.host.core.BatteryStatus;

import kotlin.Unit;

/**
 * A {@link Service} that publishes a {@link LiveCard} in the timeline.
 */

public class HostService extends Service {

    private static final String TAG = "HostService";
    private static final String LIVE_CARD_TAG = "HostService";
    private static final String PREFS_NAME = "host_service";
    private static final String PREF_CONNECTION_TYPE = "connection_type";

    public static final String EXTRA_CONNECTION_TYPE = "connection_type";
    public static final String EXTRA_IP = "ip";
    public static final String EXTRA_VOICE_COMMAND = "voice_command";

    public static final String CONNECTION_TYPE_BLUETOOTH = "bluetooth";
    public static final String CONNECTION_TYPE_WIFI = "wifi";

    public static final String DEFAULT_WIFI_IP = "192.168.1.180"; // kept for source compatibility, prefer gateway auto-detection

    private LiveCard mLiveCard;

    private boolean mIsDestroyed; // main thread only, as the callbacks of the connection

    private MockGPS mGPS;

    private IRPCClient mRPCClient;

    private String mDevice;

    private NotificationsCardController mNotificationsCardController;
    private MediaCardController mMediaCardController;
    private NavigationCardController mNavigationCardController;
    private AssistantCardController mAssistantCardController;

    private boolean mConnected; // main thread only

    private BatteryStatus mBatteryStatus;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    @SuppressLint("WrongConstant")
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.hasExtra(EXTRA_VOICE_COMMAND)) {
            String phrase = intent.getStringExtra(EXTRA_VOICE_COMMAND);
            if (mConnected && mRPCClient != null) {
                mRPCClient.send(new RPCMessage(VoiceAPI.ID, new VoiceCommandData(phrase)));
                StatusOverlay.flash(this, getString(R.string.voice_sent, phrase));
            } else {
                StatusOverlay.flash(this, R.string.voice_not_connected);
            }
            if (mLiveCard == null) {
                stopSelf(); // started only for this command, there is no session to keep alive
                return START_NOT_STICKY;
            }
            return START_STICKY;
        }
        if (mLiveCard == null) {
            mLiveCard = new LiveCard(this, LIVE_CARD_TAG);

            mLiveCard.setViews(statusCard(R.string.status_connecting, null));

            // Display the options menu when the live card is tapped.
            Intent menuIntent = new Intent(this, LiveCardMenuActivity.class);
            mLiveCard.setAction(PendingIntent.getActivity(this, 0, menuIntent, 0));
            mLiveCard.publish(PublishMode.REVEAL);

            mGPS = new MockGPS(this);

            try {
                mGPS.start();
            } catch (SecurityException e) {
                // Will not happen on Explorer Edition
                Log.e(TAG, "Can't set the location", e);
            }

            mNotificationsCardController = new NotificationsCardController(this);
            NotificationController.getInstance().setOnDismissedByUser(data -> {
                if (null != mRPCClient && null != data.key) {
                    mRPCClient.send(new RPCMessage(
                            NotificationsAPI.ID, new NotificationDismissData(data.key)));
                }
                mNotificationsCardController.refreshStack();
                return Unit.INSTANCE;
            });
            mMediaCardController = new MediaCardController(this);
            mNavigationCardController = new NavigationCardController(this);
            mAssistantCardController = new AssistantCardController(this);

            mBatteryStatus = new BatteryStatus(this, data -> {
                if(null != mRPCClient) {
                    mRPCClient.send(new RPCMessage(DeviceAPI.SERVICE_NAME, data));
                }
            });
            mBatteryStatus.start();

            AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

            final String connectionType = resolveConnectionType(intent);
            final String wifiIp = intent != null ? intent.getStringExtra(EXTRA_IP) : null;
            mRPCClient = createClient(connectionType, wifiIp);
            MediaController.getInstance().setService(message -> {
                if (mRPCClient != null) {
                    mRPCClient.send(message);
                }
            });
            mRPCClient.start(this, new RPCMessageListener() {

                @Override
                public void onWaiting() {
                    if (mIsDestroyed) return;
                    displayStatusCard(R.string.status_connecting, getString(R.string.status_connecting_hint));
                }

                @Override
                public void onConnectionStarted(@NonNull String device) {
                    if (mIsDestroyed) return; // it was on its way when the service stopped
                    mConnected = true;
                    if (null != mBatteryStatus) { // reports it once more, now somebody listens
                        mBatteryStatus.stop();
                        mBatteryStatus.start();
                    }
                    VoiceLink.setSender(message -> mRPCClient.send(message));
                    // their cards are gone, and they could be cleared on the phone since then
                    NotificationController.getInstance().onServiceConnected();
                    //noinspection ConstantConditions
                    audio.playSoundEffect(Sounds.SUCCESS);
                    displayStatusCard(R.string.status_connected, device);
                    mDevice = device;
                    mMediaCardController.onServiceConnected();
                }

                @Override
                public void onDataReceived(@NonNull RPCMessage data) {
                    if (mIsDestroyed) return;
                    route(data);
                }

                @Override
                public void onConnectionLost(@Nullable String error) {
                    if (mIsDestroyed) return; // the wearer has just disconnected it
                    Log.w(TAG, "Connection lost: " + error);
                    VoiceLink.setSender(null);
                    //noinspection ConstantConditions
                    audio.playSoundEffect(Sounds.ERROR);
                    // the assistant says that it is reconnecting
                    if (!HeadsetAssistant.isReconnecting()) StatusOverlay.flash(HostService.this,
                            mConnected ? R.string.msg_disconnected : R.string.msg_phone_not_found);
                    mConnected = false;
                    stopSelf(); // do not restart for now
                }

                @Override
                public void onShutdown() {
                    stopSelf(); // there was nothing to connect to, or it is stopped already
                }
            });
        } else {
            mLiveCard.navigate();
        }
        return START_STICKY;
    }

    private void route(@NonNull RPCMessage data) {
        // can use instanceof instead of .type, but for future sub-routing strings are more convenient
        if (GPSServiceAPI.ID.equals(data.service)) {
            if (data.type.equals(Location.class.getName()))
                mGPS.publish((Location) data.payload);
            else if (data.type.equals(MapImage.class.getName()))
                showMap(((MapImage) data.payload).image);
        } else if (NotificationsAPI.ID.equals(data.service)) {
            if (data.type.equals(NotificationData.class.getName())) {
                mNotificationsCardController.onNotificationUpdate((NotificationData) data.payload);
            }
        } else if (MediaAPI.ID.equals(data.service)) {
            if (data.type.equals(MediaStateData.class.getName())) {
                MediaStateData state = (MediaStateData) data.payload;
                MediaController.getInstance().onMediaStateUpdate(state);
                if (mMediaCardController != null) {
                    mMediaCardController.onMediaStateUpdate(state);
                }
            }
        } else if (NavigationAPI.ID.equals(data.service)) {
            if (data.type.equals(NavigationData.class.getName())) {
                mNavigationCardController.onNavigationUpdate((NavigationData) data.payload);
            } else if (data.type.equals(MapImage.class.getName())) {
                mNavigationCardController.onMapUpdate((MapImage) data.payload);
            }
        } else if (VoiceAPI.ID.equals(data.service)) {
            if (data.type.equals(VoiceStatusData.class.getName()) && null != VoiceLink.getListener())
                VoiceLink.getListener().invoke((VoiceStatusData) data.payload);
            else if (data.type.equals(OpenAssistantData.class.getName()))
                HeadsetAssistant.open(this);
            else if (data.type.equals(AssistantSoundFailedData.class.getName()))
                HeadsetAssistant.onSoundFailed(this);
            else if (data.type.equals(AssistantAnswerData.class.getName()))
                mAssistantCardController.onAnswer((AssistantAnswerData) data.payload);
        } else if (TimerAPI.ID.equals(data.service)) {
            if (data.type.equals(TimerData.class.getName()))
                TimerService.handle(this, (TimerData) data.payload);
        } else if (CalendarAPI.ID.equals(data.service)) {
            if (data.type.equals(AgendaData.class.getName()))
                AgendaActivity.onAgenda(this, (AgendaData) data.payload);
        } else if (ContactsAPI.ID.equals(data.service)) {
            if (data.type.equals(OutgoingData.class.getName()))
                OutgoingActivity.start(this, (OutgoingData) data.payload);
            else if (data.type.equals(OutgoingStatusData.class.getName()))
                OutgoingActivity.onStatus((OutgoingStatusData) data.payload);
        } else if (TranslateAPI.ID.equals(data.service)) {
            if (data.type.equals(TranslationData.class.getName()))
                TranslateActivity.onTranslation((TranslationData) data.payload);
        } else if (WiFiAPI.ID.equals(data.service)) {
            if (data.type.equals(WiFiConfiguration.class.getName()))
                WiFiActivity.start(this, (WiFiConfiguration) data.payload);
        }
    }

    /** Shows the map on the main card, or the connection status again if there is none. */
    private void showMap(@Nullable BinaryData map) {
        if (mLiveCard == null || !mLiveCard.isPublished())
            return;
        Bitmap bitmap = null == map || null == map.bytes ? null
                : BitmapFactory.decodeByteArray(map.bytes, 0, map.bytes.length);
        if (null == bitmap) {
            displayStatusCard(R.string.status_connected, mDevice);
            return;
        }
        RemoteViews views = new RemoteViews(getPackageName(), R.layout.layout_map_card);
        views.setImageViewBitmap(R.id.map_image, bitmap);
        mLiveCard.setViews(views);
    }

    private void displayStatusCard(@StringRes int status, @Nullable String details) {
        if (mLiveCard == null || !mLiveCard.isPublished())
            return;
        mLiveCard.setViews(statusCard(status, details));
    }

    RemoteViews statusCard(@StringRes int status, @Nullable String details) {
        return new CardBuilder(getApplicationContext(), CardBuilder.Layout.MENU)
                .setIcon(R.drawable.ic_phone_large)
                .setText(status)
                .setFootnote(null != details ? details : "")
                .getRemoteViews();
    }

    @NonNull
    private IRPCClient createClient(@NonNull String connectionType, @Nullable String wifiIp) {
        if (CONNECTION_TYPE_WIFI.equals(connectionType)) {
            return new WiFiClient(wifiIp); // null → WiFiClient auto-detects gateway via ConnectionUtils
        }
        return new BluetoothClient();
    }

    @NonNull
    private String resolveConnectionType(@Nullable Intent intent) {
        String requestedType = intent != null ? intent.getStringExtra(EXTRA_CONNECTION_TYPE) : null;
        if (requestedType != null && isKnownConnectionType(requestedType)) {
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .putString(PREF_CONNECTION_TYPE, requestedType)
                    .apply();
            return requestedType;
        }

        String persistedType = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString(PREF_CONNECTION_TYPE, CONNECTION_TYPE_BLUETOOTH);
        return isKnownConnectionType(persistedType) ? persistedType : CONNECTION_TYPE_BLUETOOTH;
    }

    private boolean isKnownConnectionType(@Nullable String type) {
        return CONNECTION_TYPE_BLUETOOTH.equals(type) || CONNECTION_TYPE_WIFI.equals(type);
    }

    @Override
    public void onDestroy() {
        mIsDestroyed = true;
        VoiceLink.setSender(null);
        if(null != mBatteryStatus) {
            mBatteryStatus.stop();
            mBatteryStatus = null;
        }
        if (mRPCClient != null) {
            mRPCClient.stop();
        }
        MediaController.getInstance().clearService();
        NotificationController.getInstance().setOnDismissedByUser(null);
        if (mNotificationsCardController != null) {
            mNotificationsCardController.remove();
        }
        if (mMediaCardController != null) {
            mMediaCardController.remove();
            mMediaCardController = null;
        }
        if (mNavigationCardController != null) {
            mNavigationCardController.remove();
            mNavigationCardController = null;
        }
        if (mAssistantCardController != null) {
            mAssistantCardController.remove();
            mAssistantCardController = null;
        }
        if (mGPS != null) {
            mGPS.remove();
        }
        if (mLiveCard != null && mLiveCard.isPublished()) {
            mLiveCard.unpublish();
            mLiveCard = null;
        }
        super.onDestroy();
    }

}