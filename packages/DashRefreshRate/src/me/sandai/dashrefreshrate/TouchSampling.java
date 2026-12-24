/*
 * Copyright (C) 2026 YorokobiMaster
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.dashrefreshrate;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.os.SystemClock;
import android.util.Log;

import java.util.function.Consumer;

import me.sandai.scheduling.display.DisplayProfiles;
import vendor.xiaomi.hw.touchfeature.ITouchFeature;

/** Local binder. Display transitions and user requests run on the display service's worker. */
final class TouchSampling extends Binder {
    static final String KEY = "touch_sampling_rate";
    private static final String TAG = "TouchSampling";
    private static final String SERVICE = ITouchFeature.DESCRIPTOR + "/default";
    private static final int PANEL = 0;
    private static final int GAME = 0;
    private static final int SUPER_REPORT = 202;

    enum Rate {
        SYSTEM(0, R.string.touch_auto, R.string.touch_auto_summary),
        HIGH(240, R.string.touch_high, R.string.touch_high_summary),
        ULTRA(480, R.string.touch_ultra, R.string.touch_ultra_summary);

        final int hz;
        final int title;
        final int summary;

        Rate(int hz, int title, int summary) {
            this.hz = hz;
            this.title = title;
            this.summary = summary;
        }
    }

    private final DisplayProfiles mProfiles;
    private final Context mContext;
    private final Handler mWorker;
    private final Runnable mRetry = this::sync;
    private ITouchFeature mTouch;
    private boolean mAwake;
    private int mRetries;
    private final IBinder.DeathRecipient mDeath = this::onServiceDied;

    TouchSampling(Context context, Handler worker, DisplayProfiles profiles) {
        mProfiles = profiles;
        mContext = context;
        mWorker = worker;
    }

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("touch", Context.MODE_PRIVATE);
    }

    static Rate selected(Context context) {
        int hz = preferences(context).getInt(KEY, 0);
        for (Rate rate : Rate.values()) {
            if (rate.hz == hz) return rate;
        }
        return Rate.SYSTEM;
    }

    void select(Rate rate, Consumer<Boolean> result) {
        mWorker.post(() -> {
            if (mAwake) mProfiles.setManualTouch(true);
            boolean success = mAwake && apply(rate);
            if (success) {
                mWorker.removeCallbacks(mRetry);
                preferences(mContext).edit().putInt(KEY, rate.hz).apply();
            } else if (mAwake) {
                // The second HAL call can fail after the first mode has changed.
                restore();
            }
            mProfiles.setManualTouch(selected(mContext) != Rate.SYSTEM);
            mContext.getMainExecutor().execute(() -> result.accept(success));
        });
    }

    void onDisplayChanged(boolean awake) {
        mAwake = awake;
        mProfiles.setManualTouch(selected(mContext) != Rate.SYSTEM);
        if (selected(mContext) != Rate.SYSTEM) restore();
    }

    private void onServiceDied() {
        mWorker.post(() -> {
            mTouch = null;
            if (mAwake && selected(mContext) != Rate.SYSTEM) restore();
        });
    }

    private void restore() {
        mWorker.removeCallbacks(mRetry);
        mRetries = 0;
        sync();
    }

    private void sync() {
        Rate rate = mAwake ? selected(mContext) : Rate.SYSTEM;
        if (apply(rate)) return;
        if (mRetries++ < 3) {
            mWorker.postDelayed(mRetry, 1000);
        } else {
            Log.w(TAG, "Could not restore " + rate);
        }
    }

    private boolean apply(Rate rate) {
        try {
            if (mTouch == null) {
                IBinder binder = ServiceManager.checkService(SERVICE);
                if (binder == null) return false;
                binder.linkToDeath(mDeath, 0);
                mTouch = ITouchFeature.Stub.asInterface(binder);
            }
            int game = rate == Rate.SYSTEM ? 0 : 1;
            int boost = rate == Rate.ULTRA ? 1 : 0;
            if (game == 1) {
                if (mTouch.setModeValue(PANEL, GAME, 1) < 0
                        || mTouch.setModeValue(PANEL, SUPER_REPORT, boost) < 0) return false;
            } else {
                // Always release GAME, even if the HAL rejects the super-report reset.
                int release;
                try {
                    if (mTouch.setModeValue(PANEL, SUPER_REPORT, 0) < 0) return false;
                } finally {
                    release = mTouch.setModeValue(PANEL, GAME, 0);
                }
                if (release < 0) return false;
            }

            // The HAL queues both writes on its own thread. Retry only the reads on our
            // worker: an immediate stale value must not roll back a still-pending change.
            String status;
            int current;
            for (int delay = 16; ; delay *= 2) {
                SystemClock.sleep(delay);
                current = mTouch.getModeCurValue(PANEL, GAME);
                // Mode 202's integer getter returns zero even when enabled.
                status = mTouch.getModeCurValueString(PANEL, SUPER_REPORT);
                if (current == game && status != null
                        && status.substring(status.lastIndexOf(':') + 1).trim()
                                .equals(Integer.toString(boost))) return true;
                if (delay >= 64) break;
            }
            Log.w(TAG, "Unconfirmed " + rate + ": game=" + current + ", report=" + status);
            return false;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "Cannot apply " + rate, e);
            return false;
        }
    }

    void close() {
        mWorker.removeCallbacks(mRetry);
        if (mAwake && selected(mContext) != Rate.SYSTEM) apply(Rate.SYSTEM);
        if (mTouch != null) mTouch.asBinder().unlinkToDeath(mDeath, 0);
    }
}
