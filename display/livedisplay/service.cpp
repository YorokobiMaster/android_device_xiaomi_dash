/*
 * Copyright (C) 2026 YorokobiMaster
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#include <android/binder_manager.h>
#include <android/binder_process.h>
#include <android-base/logging.h>
#include <android-base/properties.h>

#include <chrono>
#include <memory>
#include <thread>

#include "DashDisplayModes.h"

namespace {

using aidl::vendor::lineage::livedisplay::IDisplayModes;

[[noreturn]] void eyeCareWatchLoop(const std::shared_ptr<DashDisplayModes>& modes) {
  dash::DashLiveDisplayCore& core = modes->core();
  android::base::CachedProperty request(dash::kEyeCareProperty);
  for (;;) {
    // Only the activation fade needs a frame timer. Otherwise wait for Night Light.
    request.WaitForChange(core.eyeCareTransitionPending() ? std::chrono::milliseconds(16)
                                                         : std::chrono::milliseconds::max());
    core.applyEyeCareFromProperty();
  }
}

}  // namespace

int main() {
  ABinderProcess_setThreadPoolMaxThreadCount(4);
  ABinderProcess_startThreadPool();

  auto modes = ndk::SharedRefBase::make<DashDisplayModes>();
  const std::string instance = std::string(IDisplayModes::descriptor) + "/default";
  binder_status_t result =
      AServiceManager_addService(modes->asBinder().get(), instance.c_str());
  if (result != STATUS_OK) {
    LOG(ERROR) << "Failed to publish " << instance << ": " << result;
    return 1;
  }

  std::thread(eyeCareWatchLoop, modes).detach();
  modes->core().monitor();
}
