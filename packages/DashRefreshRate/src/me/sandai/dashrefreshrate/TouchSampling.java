/*
 * Copyright (C) 2026 YorokobiMaster
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.dashrefreshrate;

import static me.sandai.touchfeature.TouchPanel.GAME;
import static me.sandai.touchfeature.TouchPanel.SUPER_REPORT;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Binder;
import android.os.Handler;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;

import java.util.function.Consumer;

import me.sandai.scheduling.display.DisplayProfiles;
import me.sandai.touchfeature.TouchClient;
import me.sandai.touchfeature.TouchPanel;

/** Local binder. Display transitions and user requests run on the display service's worker. */
final class TouchSampling extends Binder {
    static final String KEY = "touch_sampling_rate";
    private static final String TAG = "TouchSampling";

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
    private final TouchClient mClient;
    private final Runnable mRetry = this::sync;
    private boolean mAwake;
    private int mRetries;

    TouchSampling(Context context, Handler worker, DisplayProfiles profiles) {
        mProfiles = profiles;
        mContext = context;
        mWorker = worker;
        mClient = new TouchClient(worker, this::onServiceDied);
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
                mProfiles.setManualTouch(rate != Rate.SYSTEM);
            } else if (mAwake) {
                // The second HAL call can fail after the first mode has changed.
                restore();
            }
            mContext.getMainExecutor().execute(() -> result.accept(success));
        });
    }

    void onDisplayChanged(boolean awake) {
        mAwake = awake;
        if (selected(mContext) != Rate.SYSTEM) restore();
    }

    private void onServiceDied() {
        if (mAwake && selected(mContext) != Rate.SYSTEM) restore();
    }

    private void restore() {
        // A delayed SYSTEM rollback must finish before automatic GAME tuning resumes.
        mProfiles.setManualTouch(true);
        mWorker.removeCallbacks(mRetry);
        mRetries = 0;
        sync();
    }

    private void sync() {
        Rate saved = selected(mContext);
        Rate rate = mAwake ? saved : Rate.SYSTEM;
        if (!apply(rate)) {
            if (mRetries++ < 3) {
                mWorker.postDelayed(mRetry, 1000);
                return;
            }
            Log.w(TAG, "Could not restore " + rate);
        }
        mProfiles.setManualTouch(saved != Rate.SYSTEM);
    }

    private boolean apply(Rate rate) {
        try {
            TouchPanel panel = mClient.panel();
            int game = rate == Rate.SYSTEM ? 0 : 1;
            int boost = rate == Rate.ULTRA ? 1 : 0;
            if (game == 1) {
                if (panel.command(GAME, 1) < 0
                        || panel.command(SUPER_REPORT, boost) < 0) return false;
            } else {
                // Always release GAME, even if the HAL rejects the super-report reset.
                int release;
                try {
                    if (panel.command(SUPER_REPORT, 0) < 0) return false;
                } finally {
                    release = panel.command(GAME, 0);
                }
                if (release < 0) return false;
            }

            // The HAL queues both writes on its own thread. Retry only the reads on our
            // worker: an immediate stale value must not roll back a still-pending change.
            int report;
            int current;
            for (int delay = 16; ; delay *= 2) {
                SystemClock.sleep(delay);
                current = panel.read(GAME);
                report = panel.read(SUPER_REPORT);
                if (current == game && report == boost) return true;
                if (delay >= 64) break;
            }
            Log.w(TAG, "Unconfirmed " + rate + ": game=" + current + ", report=" + report);
            return false;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "Cannot apply " + rate, e);
            return false;
        }
    }

    void close() {
        mWorker.removeCallbacks(mRetry);
        if (mAwake && selected(mContext) != Rate.SYSTEM) apply(Rate.SYSTEM);
        mClient.close();
    }
}
