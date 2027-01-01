/* Copyright (C) 2026 YorokobiMaster
 * SPDX-License-Identifier: Apache-2.0
 */
package me.sandai.dasheyecare;

import android.app.ActivityManagerInternal;
import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.hardware.display.ColorDisplayManager;
import android.os.Handler;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings.Secure;
import android.util.Log;

import com.android.internal.os.BackgroundThread;
import com.android.server.SystemService;

/** Night Light owns UI, scheduling and persistence; this service bridges to the vendor adapter. */
public final class NightLightBridge extends SystemService {
    private static final String PROPERTY = "sys.dash.livedisplay.eyecare";
    private final Handler handler = BackgroundThread.getHandler();
    private final Runnable sync = this::syncCurrentUser;

    public NightLightBridge(Context context) {
        super(context);
    }

    @Override
    public void onStart() {
        ContentResolver resolver = getContext().getContentResolver();
        ContentObserver observer = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange) { scheduleSync(); }
        };
        resolver.registerContentObserver(Secure.getUriFor(Secure.NIGHT_DISPLAY_ACTIVATED),
                false, observer, UserHandle.USER_ALL);
        resolver.registerContentObserver(Secure.getUriFor(Secure.NIGHT_DISPLAY_COLOR_TEMPERATURE),
                false, observer, UserHandle.USER_ALL);
        scheduleSync();
    }

    @Override
    public void onUserSwitching(TargetUser from, TargetUser to) {
        scheduleSync();
    }

    private void scheduleSync() {
        if (!handler.hasCallbacks(sync)) handler.post(sync);
    }

    private void syncCurrentUser() {
        Context context = getContext();
        ContentResolver resolver = context.getContentResolver();
        int user = getLocalService(ActivityManagerInternal.class).getCurrentUserId();
        boolean enabled = Secure.getIntForUser(resolver, Secure.NIGHT_DISPLAY_ACTIVATED, 0, user) == 1;
        int defaultTemperature = context.getResources().getInteger(
                com.android.internal.R.integer.config_nightDisplayColorTemperatureDefault);
        int temperature = Secure.getIntForUser(resolver, Secure.NIGHT_DISPLAY_COLOR_TEMPERATURE,
                defaultTemperature, user);
        int level = NightLightLevel.fromTemperature(enabled, temperature,
                ColorDisplayManager.getMinimumColorTemperature(context), defaultTemperature,
                ColorDisplayManager.getMaximumColorTemperature(context));
        if (SystemProperties.getInt(PROPERTY, -1) == level) return;
        try {
            SystemProperties.set(PROPERTY, Integer.toString(level));
        } catch (RuntimeException error) {
            Log.e("NightLightBridge", "Cannot set " + PROPERTY, error);
        }
    }
}
