package com.damn.anotherglass.glass.host.wifi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.NetworkInfo;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.damn.anotherglass.glass.host.R;

import java.util.List;

/**
 * Connects to a WiFi network and reports the actual result, once.
 * <p>
 * Selecting a network makes the system disable all the others, so they are always enabled back,
 * otherwise a wrong password would leave Glass without any network.
 */
public class WiFiConnector {

    public interface Listener {
        void onConnected();

        /** @param message has a single argument, the network name */
        void onFailed(@StringRes int message);
    }

    private static final String TAG = "WiFiConnector";

    private static final int MAX_SCANS = 3;
    private static final long TIMEOUT_MS = 45_000;
    private static final int NO_NETWORK = -1;

    private final Context mCtx;
    private final WifiManager mWiFi;
    private final Listener mListener;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mTimeout = () -> fail(R.string.msg_wifi_timeout);

    private String mSSID;
    private String mPass;

    private boolean mActive;
    private int mScans;
    private int mNetworkId = NO_NETWORK; // set once we are trying to connect
    private boolean mIsNewNetwork;

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (!mActive || null == action)
                return;
            switch (action) {
                case WifiManager.WIFI_STATE_CHANGED_ACTION:
                    if (mWiFi.isWifiEnabled() && NO_NETWORK == mNetworkId)
                        mWiFi.startScan();
                    break;
                case WifiManager.SCAN_RESULTS_AVAILABLE_ACTION:
                    if (NO_NETWORK == mNetworkId)
                        onScanResults();
                    break;
                case WifiManager.NETWORK_STATE_CHANGED_ACTION:
                    NetworkInfo info = intent.getParcelableExtra(WifiManager.EXTRA_NETWORK_INFO);
                    if (null != info && info.isConnected() && isOnRequestedNetwork())
                        succeed();
                    break;
                case WifiManager.SUPPLICANT_STATE_CHANGED_ACTION:
                    // the last state is sticky, it can hold an error of an earlier attempt
                    if (NO_NETWORK != mNetworkId && !isInitialStickyBroadcast() &&
                            WifiManager.ERROR_AUTHENTICATING ==
                                    intent.getIntExtra(WifiManager.EXTRA_SUPPLICANT_ERROR, 0))
                        fail(R.string.msg_wifi_wrong_password);
                    break;
            }
        }
    };

    public WiFiConnector(@NonNull Context ctx, @NonNull Listener listener) {
        mCtx = ctx;
        mListener = listener;
        mWiFi = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
    }

    public void start(@NonNull String ssid, @Nullable String password) {
        mSSID = ssid;
        mPass = password;
        mActive = true;
        mHandler.postDelayed(mTimeout, TIMEOUT_MS);

        IntentFilter filter = new IntentFilter();
        filter.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION); // sticky, starts the first scan
        filter.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        filter.addAction(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION);
        mCtx.registerReceiver(mReceiver, filter);

        if (!mWiFi.isWifiEnabled())
            mWiFi.setWifiEnabled(true);
    }

    /** Gives up without reporting a result. */
    public void stop() {
        finish(false);
    }

    private void onScanResults() {
        List<ScanResult> results = mWiFi.getScanResults();
        if (null != results) {
            for (ScanResult result : results) {
                if (mSSID.equals(result.SSID)) {
                    connect(result.capabilities);
                    return;
                }
            }
        }
        if (++mScans < MAX_SCANS)
            mWiFi.startScan();
        else
            fail(R.string.msg_wifi_not_found);
    }

    private void connect(@NonNull String capabilities) {
        WifiConfiguration configuration = createConfiguration(capabilities);
        if (null == configuration) {
            fail(R.string.msg_wifi_unsupported);
            return;
        }
        mIsNewNetwork = !isSaved(configuration.SSID);
        int id = mWiFi.addNetwork(configuration); // updates the saved one, if any
        if (NO_NETWORK == id) {
            // the password can't be valid, for example it is too short
            fail(R.string.msg_wifi_wrong_password);
            return;
        }
        mNetworkId = id;
        mWiFi.disconnect();
        mWiFi.enableNetwork(id, true);
        mWiFi.reconnect();
    }

    private void succeed() {
        if (finish(true))
            mListener.onConnected();
    }

    private void fail(@StringRes int message) {
        Log.w(TAG, "Failed: " + mCtx.getResources().getResourceEntryName(message));
        if (finish(false))
            mListener.onFailed(message);
    }

    /** @return false if it was already finished */
    private boolean finish(boolean connected) {
        if (!mActive)
            return false;
        mActive = false;
        mHandler.removeCallbacks(mTimeout);
        mCtx.unregisterReceiver(mReceiver);

        if (NO_NETWORK != mNetworkId) {
            if (!connected && mIsNewNetwork)
                mWiFi.removeNetwork(mNetworkId);
            List<WifiConfiguration> saved = mWiFi.getConfiguredNetworks();
            if (null != saved) {
                for (WifiConfiguration network : saved)
                    mWiFi.enableNetwork(network.networkId, false);
            }
            mWiFi.saveConfiguration();
            if (!connected)
                mWiFi.reconnect(); // back to a network that works
        }
        return true;
    }

    private boolean isOnRequestedNetwork() {
        WifiInfo info = mWiFi.getConnectionInfo();
        return null != info && quote(mSSID).equals(info.getSSID());
    }

    private boolean isSaved(String quotedSSID) {
        List<WifiConfiguration> saved = mWiFi.getConfiguredNetworks();
        if (null != saved) {
            for (WifiConfiguration network : saved) {
                if (quotedSSID.equals(network.SSID))
                    return true;
            }
        }
        return false;
    }

    /** Returns null if the network uses something Glass can't do, like WPA3 or a user login. */
    @Nullable
    private WifiConfiguration createConfiguration(@NonNull String capabilities) {
        WifiConfiguration configuration = new WifiConfiguration();
        configuration.SSID = quote(mSSID);
        if (capabilities.contains("PSK")) {
            configuration.preSharedKey = quote(mPass);
            configuration.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK);
        } else if (capabilities.contains("WEP")) {
            configuration.wepKeys[0] = quote(mPass);
            configuration.wepTxKeyIndex = 0;
            configuration.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
        } else if (capabilities.contains("WPA") || capabilities.contains("RSN") ||
                capabilities.contains("EAP")) {
            return null;
        } else {
            configuration.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
        }
        return configuration;
    }

    @NonNull
    private static String quote(@Nullable String value) {
        return "\"" + (null != value ? value : "") + "\"";
    }
}
