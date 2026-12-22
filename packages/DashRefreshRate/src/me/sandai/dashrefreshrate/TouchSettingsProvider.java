/*
 * Copyright (C) 2026 YorokobiMaster
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.dashrefreshrate;

import android.content.SharedPreferences;

import com.android.settingslib.drawer.DynamicSummary;
import com.android.settingslib.drawer.EntriesProvider;
import com.android.settingslib.drawer.EntryController;

import java.util.List;

public final class TouchSettingsProvider extends EntriesProvider {
    @Override
    protected List<? extends EntryController> createEntryControllers() {
        Entry entry = new Entry();
        TouchSampling.preferences(getContext()).registerOnSharedPreferenceChangeListener(entry);
        return List.of(entry);
    }

    private final class Entry extends EntryController implements DynamicSummary,
            SharedPreferences.OnSharedPreferenceChangeListener {
        @Override
        public String getKey() {
            return TouchSampling.KEY;
        }

        @Override
        protected MetaData getMetaData() {
            return new MetaData("com.android.settings.category.ia.display")
                    .setTitle(R.string.touch_sampling_rate);
        }

        @Override
        public String getDynamicSummary() {
            return getContext().getString(TouchSampling.selected(getContext()).title);
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
            if (TouchSampling.KEY.equals(key)) notifySummaryChanged(getContext());
        }
    }
}
