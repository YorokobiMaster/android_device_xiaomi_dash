/*
 * Copyright (C) 2026 YorokobiMaster
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.dashrefreshrate;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.widget.Toast;

import androidx.preference.PreferenceCategory;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.SelectorWithWidgetPreference;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;

import java.util.EnumMap;

public final class TouchSettingsActivity extends CollapsingToolbarBaseActivity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle(R.string.touch_sampling_rate);
        if (state == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new RatePreferences())
                    .commit();
        }
    }

    public static final class RatePreferences extends SettingsBasePreferenceFragment
            implements ServiceConnection {
        private final EnumMap<TouchSampling.Rate, SelectorWithWidgetPreference> mOptions =
                new EnumMap<>(TouchSampling.Rate.class);
        private TouchSampling mController;

        @Override
        public void onCreatePreferences(Bundle state, String rootKey) {
            setPreferenceScreen(getPreferenceManager().createPreferenceScreen(requireContext()));
            PreferenceCategory group = new PreferenceCategory(requireContext());
            group.setTitle(R.string.touch_scope);
            getPreferenceScreen().addPreference(group);
            for (TouchSampling.Rate rate : TouchSampling.Rate.values()) {
                SelectorWithWidgetPreference option =
                        new SelectorWithWidgetPreference(requireContext());
                option.setPersistent(false);
                option.setTitle(rate.title);
                option.setSummary(rate.summary);
                option.setOnClickListener(item -> {
                    if (item.isChecked() || mController == null) return;
                    getPreferenceScreen().setEnabled(false);
                    mController.select(rate, success -> {
                        if (!isAdded() || mController == null) return;
                        refresh();
                        if (!success) showError();
                    });
                });
                mOptions.put(rate, option);
                group.addPreference(option);
            }
        }

        @Override
        public void onStart() {
            super.onStart();
            refresh();
            Context context = requireContext();
            if (!context.bindService(new Intent(context, RefreshRateService.class), this,
                    Context.BIND_AUTO_CREATE)) {
                showError();
            }
        }

        @Override
        public void onStop() {
            requireContext().unbindService(this);
            mController = null;
            super.onStop();
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            mController = (TouchSampling) binder;
            refresh();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            mController = null;
            refresh();
        }

        private void refresh() {
            TouchSampling.Rate selected = TouchSampling.selected(requireContext());
            mOptions.forEach((rate, option) -> option.setChecked(rate == selected));
            getPreferenceScreen().setEnabled(mController != null);
        }

        private void showError() {
            Toast.makeText(requireContext(), R.string.touch_error, Toast.LENGTH_SHORT).show();
        }
    }
}
