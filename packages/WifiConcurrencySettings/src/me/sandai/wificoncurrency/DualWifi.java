/*
 * Copyright (C) 2026 YorokobiMaster
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.wificoncurrency;

import static android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET;
import static android.net.NetworkCapabilities.TRANSPORT_WIFI;
import static android.net.wifi.ScanResult.WIFI_BAND_24_GHZ;
import static android.net.wifi.ScanResult.WIFI_BAND_5_GHZ;
import static android.net.wifi.WifiManager.WIFI_MULTI_INTERNET_MODE_DISABLED;

import android.Manifest;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkRequest;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.util.Log;

/** Own the band requests independently of the lifetime of the Settings screen. */
public final class DualWifi extends Application {
    private static final String MODE = "mode";

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private WifiManager mWifi;
    private ConnectivityManager mConnectivity;
    private UserManager mUsers;
    private SharedPreferences mPreferences;
    private BandRequest mLow;
    private BandRequest mHigh;
    private Runnable mListener;

    @Override
    public void onCreate() {
        super.onCreate();
        mUsers = getSystemService(UserManager.class);
        if (!mUsers.isSystemUser() || checkSelfPermission(Manifest.permission.NETWORK_SETTINGS)
                != PackageManager.PERMISSION_GRANTED) return;

        mWifi = getSystemService(WifiManager.class);
        mConnectivity = getSystemService(ConnectivityManager.class);
        mPreferences = getSharedPreferences("dual_wifi", MODE_PRIVATE);
        IntentFilter filter = new IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION);
        filter.addAction(UserManager.ACTION_USER_RESTRICTIONS_CHANGED);
        registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                reconcile();
            }
        }, filter, RECEIVER_NOT_EXPORTED);
        reconcile();
    }

    boolean canConfigure() {
        return mWifi != null && !mUsers.hasUserRestriction(UserManager.DISALLOW_CONFIG_WIFI)
                && mWifi.isStaConcurrencyForMultiInternetSupported();
    }

    int mode() {
        if (mWifi == null) return WIFI_MULTI_INTERNET_MODE_DISABLED;
        return mPreferences.contains(MODE) ? mPreferences.getInt(MODE, 0)
                : mWifi.getStaConcurrencyForMultiInternetMode();
    }

    boolean setMode(int mode) {
        if (!canConfigure()) return false;
        // Re-select the secondary even when switching between two enabled policies.
        release();
        boolean saved = mWifi.setStaConcurrencyForMultiInternetMode(mode);
        if (saved) mPreferences.edit().putInt(MODE, mode).apply();
        reconcile();
        return saved;
    }

    private void reconcile() {
        int mode = mode();
        if (!mWifi.isWifiEnabled() || !canConfigure()) {
            release();
        } else if (mWifi.getStaConcurrencyForMultiInternetMode() != mode
                && !mWifi.setStaConcurrencyForMultiInternetMode(mode)) {
            release();
        } else if (mode == WIFI_MULTI_INTERNET_MODE_DISABLED) {
            release();
        } else if (mLow == null) {
            // The primary satisfies one band. AOSP selects a saved network on the
            // other, and swaps the roles itself when the primary changes band.
            try {
                mLow = new BandRequest(WIFI_BAND_24_GHZ);
                mHigh = new BandRequest(WIFI_BAND_5_GHZ);
            } catch (RuntimeException e) {
                release();
                Log.e("DualWifi", "Cannot request concurrent Wi-Fi", e);
            }
        }
        notifyChanged();
    }

    private void release() {
        if (mLow != null) mConnectivity.unregisterNetworkCallback(mLow);
        if (mHigh != null) mConnectivity.unregisterNetworkCallback(mHigh);
        mLow = mHigh = null;
    }

    int status() {
        if (!canConfigure()) return R.string.unavailable;
        if (!mWifi.isWifiEnabled()) return R.string.wifi_off;
        if (mLow == null || mHigh == null) return R.string.unavailable;
        if (mLow.network == null && mHigh.network == null) return R.string.waiting_wifi;
        if (mLow.network == null) return R.string.waiting_2g;
        if (mHigh.network == null) return R.string.waiting_5g;
        return mLow.network.equals(mHigh.network) ? R.string.waiting_wifi : R.string.connected;
    }

    void setListener(Runnable listener) {
        mListener = listener;
    }

    private void notifyChanged() {
        if (mListener != null) mListener.run();
    }

    private final class BandRequest extends ConnectivityManager.NetworkCallback {
        private Network network;

        BandRequest(int band) {
            NetworkRequest request = new NetworkRequest.Builder()
                    .addTransportType(TRANSPORT_WIFI)
                    .addCapability(NET_CAPABILITY_INTERNET)
                    .setNetworkSpecifier(new WifiNetworkSpecifier.Builder().setBand(band).build())
                    .build();
            mConnectivity.requestNetwork(request, this, mMain);
        }

        @Override
        public void onAvailable(Network available) {
            network = available;
            notifyChanged();
        }

        @Override
        public void onLost(Network lost) {
            if (lost.equals(network)) {
                network = null;
                notifyChanged();
            }
        }
    }
}
