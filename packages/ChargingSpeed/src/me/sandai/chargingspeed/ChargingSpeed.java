/*
 * Copyright (C) 2026 YorokobiMaster
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.chargingspeed;

import android.content.Context;

import lineageos.health.HealthInterface;

public final class ChargingSpeed {
    private ChargingSpeed() {}

    public static boolean isSupported(Context context) {
        return HealthInterface.getInstance(context).isFastChargeSupported();
    }

    public static int getMode(Context context) {
        return HealthInterface.getInstance(context).getFastChargeMode();
    }

    public static boolean setMode(Context context, int mode) {
        return HealthInterface.getInstance(context).setFastChargeMode(mode);
    }
}
