/* Copyright (C) 2026 YorokobiMaster
 * SPDX-License-Identifier: Apache-2.0
 */
package me.sandai.telephony;

import static android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID;
import static android.telephony.SubscriptionManager.PROFILE_CLASS_PROVISIONING;
import static android.telephony.TelephonyManager.ACTION_PRIMARY_SUBSCRIPTION_LIST_CHANGED;
import static android.telephony.TelephonyManager.EXTRA_DEFAULT_SUBSCRIPTION_SELECT_TYPE;
import static android.telephony.TelephonyManager.EXTRA_DEFAULT_SUBSCRIPTION_SELECT_TYPE_ALL;
import static android.telephony.TelephonyManager.EXTRA_DEFAULT_SUBSCRIPTION_SELECT_TYPE_NONE;
import static android.telephony.TelephonyManager.EXTRA_SUBSCRIPTION_ID;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.os.Handler;
import android.os.UserHandle;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;

import com.android.internal.telephony.MultiSimSettingController;
import com.android.internal.telephony.TelephonyComponentFactory;
import com.android.internal.telephony.flags.FeatureFlags;
import com.android.telephony.Rlog;

public final class SimSelectionFactory extends TelephonyComponentFactory {
    @Override
    public MultiSimSettingController initMultiSimSettingController(Context context,
            FeatureFlags flags) {
        // Keep default subscription updates synchronous. Only defer the prompt to Settings.
        return super.initMultiSimSettingController(new SelectionContext(context), flags);
    }

    private static final class SelectionContext extends ContextWrapper {
        private static final long TRAY_SETTLE_MS = 200;
        private final Handler prompts;

        SelectionContext(Context base) {
            super(base);
            prompts = new Handler(base.getMainLooper());
        }

        @Override
        public void sendBroadcastAsUser(Intent intent, UserHandle user) {
            if (!ACTION_PRIMARY_SUBSCRIPTION_LIST_CHANGED.equals(intent.getAction())) {
                super.sendBroadcastAsUser(intent, user);
                return;
            }

            // A newer selection or dismissal supersedes the pending prompt.
            prompts.removeCallbacksAndMessages(null);
            int type = intent.getIntExtra(EXTRA_DEFAULT_SUBSCRIPTION_SELECT_TYPE,
                    EXTRA_DEFAULT_SUBSCRIPTION_SELECT_TYPE_NONE);
            if (type != EXTRA_DEFAULT_SUBSCRIPTION_SELECT_TYPE_ALL) {
                super.sendBroadcastAsUser(intent, user);
                return;
            }

            // The modem reports the two slots on the same tray separately.
            int subId = intent.getIntExtra(EXTRA_SUBSCRIPTION_ID, INVALID_SUBSCRIPTION_ID);
            prompts.postDelayed(() -> {
                if (isOnlyPrimary(subId)) {
                    super.sendBroadcastAsUser(intent, user);
                } else {
                    Rlog.d("SimSelection", "Dropped stale preferred SIM prompt");
                }
            }, TRAY_SETTLE_MS);
        }

        private boolean isOnlyPrimary(int subId) {
            SubscriptionManager manager = getSystemService(SubscriptionManager.class);
            boolean found = false;
            for (SubscriptionInfo info : manager.getCompleteActiveSubscriptionInfoList()) {
                // Match MultiSimSettingController's definition of a primary subscription.
                if (info.isOpportunistic() || info.getProfileClass() == PROFILE_CLASS_PROVISIONING) {
                    continue;
                }
                if (info.getSubscriptionId() != subId) {
                    return false;
                }
                found = true;
            }
            return found;
        }
    }
}
