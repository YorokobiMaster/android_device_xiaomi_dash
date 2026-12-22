/*
 * Copyright (C) 2026 YorokobiMaster
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.wificoncurrency;

import static android.net.wifi.SoftApCapability.SOFTAP_FEATURE_ACS_OFFLOAD;
import static android.net.wifi.SoftApConfiguration.BAND_2GHZ;
import static android.net.wifi.SoftApConfiguration.BAND_5GHZ;
import static android.net.wifi.SoftApConfiguration.SECURITY_TYPE_WPA3_OWE_TRANSITION;
import static android.net.wifi.WifiManager.WIFI_MULTI_INTERNET_MODE_DBS_AP;
import static android.net.wifi.WifiManager.WIFI_MULTI_INTERNET_MODE_DISABLED;
import static android.net.wifi.WifiManager.WIFI_MULTI_INTERNET_MODE_MULTI_AP;

import android.Manifest;
import android.content.pm.PackageManager;
import android.net.wifi.SoftApCapability;
import android.net.wifi.SoftApConfiguration;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.UserManager;
import android.util.SparseIntArray;
import android.widget.Toast;

import androidx.preference.PreferenceCategory;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.SelectorWithWidgetPreference;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;

import java.util.function.BooleanSupplier;

public final class WifiSettingsActivity extends CollapsingToolbarBaseActivity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!getSystemService(UserManager.class).isAdminUser()
                || checkSelfPermission(Manifest.permission.NETWORK_SETTINGS)
                        != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, R.string.unavailable, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setTitle(R.string.title);
        if (state == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new BandPreferences())
                    .commit();
        }
    }

    public static final class BandPreferences extends SettingsBasePreferenceFragment
            implements WifiManager.SoftApCallback {
        // Like Settings' WifiHotspotRepository, allow 2.4 GHz fallback on the 5 GHz AP.
        private static final int BAND_2_OR_5 = BAND_2GHZ | BAND_5GHZ;

        private WifiManager mWifi;
        private UserManager mUsers;
        private SoftApCapability mCapability;
        private DualWifi mController;
        private PreferenceCategory mDualWifi;
        private PreferenceCategory mHotspot;
        private SelectorWithWidgetPreference mOff;
        private SelectorWithWidgetPreference mSameNetwork;
        private SelectorWithWidgetPreference mAnyNetwork;
        private SelectorWithWidgetPreference mBand2;
        private SelectorWithWidgetPreference mBand5;
        private SelectorWithWidgetPreference mDualBand;

        @Override
        public void onCreatePreferences(Bundle state, String rootKey) {
            mWifi = requireContext().getSystemService(WifiManager.class);
            mController = (DualWifi) requireActivity().getApplication();
            mUsers = requireContext().getSystemService(UserManager.class);
            setPreferenceScreen(getPreferenceManager().createPreferenceScreen(requireContext()));

            mDualWifi = category(R.string.dual_wifi);
            mOff = choice(mDualWifi, R.string.off, 0,
                    () -> mController.setMode(WIFI_MULTI_INTERNET_MODE_DISABLED));
            mSameNetwork = choice(mDualWifi, R.string.same_network, R.string.same_network_summary,
                    () -> mController.setMode(WIFI_MULTI_INTERNET_MODE_DBS_AP));
            mAnyNetwork = choice(mDualWifi, R.string.any_network, R.string.any_network_summary,
                    () -> mController.setMode(WIFI_MULTI_INTERNET_MODE_MULTI_AP));

            mHotspot = category(R.string.hotspot);
            mBand2 = choice(mHotspot, R.string.band_2g, 0, () -> setBands(BAND_2GHZ));
            mBand5 = choice(mHotspot, R.string.band_5g, R.string.band_5g_summary,
                    () -> setBands(BAND_2_OR_5));
            mDualBand = choice(mHotspot, R.string.dual_band, R.string.dual_band_summary,
                    () -> setBands(BAND_2GHZ, BAND_2_OR_5));
        }

        private PreferenceCategory category(int title) {
            PreferenceCategory category = new PreferenceCategory(requireContext());
            category.setTitle(title);
            getPreferenceScreen().addPreference(category);
            return category;
        }

        private SelectorWithWidgetPreference choice(PreferenceCategory group, int title,
                int summary, BooleanSupplier save) {
            SelectorWithWidgetPreference option = new SelectorWithWidgetPreference(requireContext());
            option.setPersistent(false);
            option.setTitle(title);
            if (summary != 0) option.setSummary(summary);
            option.setOnClickListener(item -> {
                if (item.isChecked()) return;
                boolean saved = save.getAsBoolean();
                refresh();
                if (!saved || !item.isChecked()) {
                    Toast.makeText(requireContext(), R.string.save_error, Toast.LENGTH_SHORT).show();
                }
            });
            group.addPreference(option);
            return option;
        }

        @Override
        public void onResume() {
            super.onResume();
            mController.setListener(this::refreshDualWifi);
            refresh();
            mWifi.registerSoftApCallback(requireContext().getMainExecutor(), this);
        }

        @Override
        public void onPause() {
            mController.setListener(null);
            mWifi.unregisterSoftApCallback(this);
            mCapability = null;
            super.onPause();
        }

        @Override
        public void onCapabilityChanged(SoftApCapability capability) {
            if (!isResumed()) return;
            mCapability = capability;
            refreshHotspot();
        }

        private boolean canConfigureHotspot() {
            return !mUsers.hasUserRestriction(UserManager.DISALLOW_CONFIG_TETHERING)
                    && !mUsers.hasUserRestriction(UserManager.DISALLOW_WIFI_TETHERING);
        }

        private boolean setBands(int... bands) {
            if (!canConfigureHotspot()) return false;
            // Read again at the point of change to preserve edits from the hotspot screen.
            SoftApConfiguration config = new SoftApConfiguration.Builder(
                    mWifi.getSoftApConfiguration()).setBands(bands).build();
            return mWifi.setSoftApConfiguration(config);
        }

        private void refresh() {
            refreshDualWifi();
            refreshHotspot();
        }

        private void refreshDualWifi() {
            boolean available = mController.canConfigure();
            mDualWifi.setEnabled(available);
            mOff.setSummary(available ? null : getString(R.string.unavailable));
            int mode = mController.mode();
            mOff.setChecked(mode == WIFI_MULTI_INTERNET_MODE_DISABLED);
            mSameNetwork.setChecked(mode == WIFI_MULTI_INTERNET_MODE_DBS_AP);
            mAnyNetwork.setChecked(mode == WIFI_MULTI_INTERNET_MODE_MULTI_AP);
            mSameNetwork.setSummary(mSameNetwork.isChecked()
                    ? mController.status() : R.string.same_network_summary);
            mAnyNetwork.setSummary(mAnyNetwork.isChecked()
                    ? mController.status() : R.string.any_network_summary);
        }

        private void refreshHotspot() {
            mHotspot.setEnabled(canConfigureHotspot());
            SoftApConfiguration config = mWifi.getSoftApConfiguration();
            SparseIntArray channels = config.getChannels();
            int bands = 0;
            for (int i = 0; i < channels.size(); i++) {
                bands |= channels.keyAt(i);
            }
            // A single mask allowing both bands still represents just one AP.
            mBand2.setChecked(channels.size() == 1 && bands == BAND_2GHZ);
            mBand5.setChecked(channels.size() == 1 && (bands == BAND_5GHZ || bands == BAND_2_OR_5));
            mDualBand.setChecked(channels.size() == 2 && bands == BAND_2_OR_5);

            if (mCapability == null) {
                mBand5.setEnabled(false);
                mDualBand.setEnabled(false);
                return;
            }
            boolean has5g = mCapability.getSupportedChannelList(BAND_5GHZ).length > 0;
            boolean dual = has5g && mWifi.isBridgedApConcurrencySupported()
                    && mCapability.areFeaturesSupported(SOFTAP_FEATURE_ACS_OFFLOAD)
                    && mCapability.getSupportedChannelList(BAND_2GHZ).length > 0
                    && config.getSecurityType() != SECURITY_TYPE_WPA3_OWE_TRANSITION;
            mBand5.setEnabled(has5g);
            mDualBand.setEnabled(dual);
            mBand5.setSummary(has5g ? R.string.band_5g_summary : R.string.unavailable);
            mDualBand.setSummary(dual ? R.string.dual_band_summary : R.string.unavailable);
        }
    }
}
