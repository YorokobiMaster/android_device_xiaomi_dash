// Copyright (C) 2026 YorokobiMaster
// SPDX-License-Identifier: Apache-2.0
package vendor.xiaomi.hw.touchfeature;

// Client subset of the stock V1 interface. Keep the original transaction offsets.
interface ITouchFeature {
    int getModeCurValue(int touchId, int mode) = 0;
    int setModeValue(int touchId, int mode, int value) = 8;
    String getModeCurValueString(int touchId, int mode) = 9;
}
