package com.damn.anotherglass.glass.host.wifi;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import android.text.TextUtils;
import android.util.Log;
import android.view.WindowManager;

import com.damn.anotherglass.glass.host.MessageView;
import com.damn.anotherglass.glass.host.R;
import com.damn.anotherglass.glass.host.voice.StatusOverlay;
import com.damn.anotherglass.shared.wifi.WiFiConfiguration;

public class WiFiActivity extends Activity {

    private static final String ARG_WIFI_SSID = "ssid";
    private static final String ARG_WIFI_PASS = "pass";
    private static final String TAG = "WiFiActivity";

    private WiFiConnector mConnector;

    public static void start(@NonNull Context context,
                             @NonNull WiFiConfiguration wifiConfiguration) {
        Intent intent = new Intent(context, WiFiActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(ARG_WIFI_SSID, wifiConfiguration.ssid)
                .putExtra(ARG_WIFI_PASS, wifiConfiguration.password);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        String ssid = getIntent().getStringExtra(ARG_WIFI_SSID);
        String pass = getIntent().getStringExtra(ARG_WIFI_PASS);
        if (TextUtils.isEmpty(ssid)) {
            finish();
            return;
        }

        // turning the screen off would stop the attempt
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(new MessageView(
                this, getString(R.string.msg_wifi_connecting, ssid), R.drawable.ic_wifi_large).getView());

        mConnector = new WiFiConnector(this, new WiFiConnector.Listener() {
            @Override
            public void onConnected() {
                close(R.string.msg_wifi_connected, ssid);
            }

            @Override
            public void onFailed(int message) {
                close(message, ssid);
            }
        });
        mConnector.start(ssid, pass);
    }

    private void close(@StringRes int message, String ssid) {
        Log.i(TAG, "Result: " + getResources().getResourceEntryName(message));
        StatusOverlay.flash(this, getString(message, ssid));
        finish();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (null != mConnector)
            mConnector.stop();
        finish();
    }

}
