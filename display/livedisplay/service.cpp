/*
 * Copyright (C) 2026 YorokobiMaster
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#include <android/binder_manager.h>
#include <android/binder_process.h>
#include <android-base/logging.h>
#include <sys/system_properties.h>

#include <chrono>
#include <memory>
#include <thread>

#include "DashDisplayModes.h"

namespace {

using aidl::vendor::lineage::livedisplay::IDisplayModes;

// The eye-care controller lives in DashEyeCare, which writes
// kEyeCareProperty directly. This loop applies every change to the
// vendor HAL; the connect/reconnect replay covers boot and HAL restarts.
[[noreturn]] void eyeCareWatchLoop(const std::shared_ptr<DashDisplayModes>& modes) {
  dash::DashLiveDisplayCore& core = modes->core();
  const prop_info* pi = nullptr;
  uint32_t serial = 0;
  for (;;) {
    if (pi == nullptr) {
      pi = __system_property_find(dash::kEyeCareProperty);
      if (pi == nullptr) {
        std::this_thread::sleep_for(std::chrono::seconds(1));
        continue;
      }
      serial = __system_property_serial(pi);
      core.applyEyeCareFromProperty();
    }
    // Wake at approximately 60 Hz only while fading. A property change wakes
    // immediately and retargets from the last successfully applied level.
    const timespec frame{0, 16'000'000};
    const timespec* timeout = core.eyeCareTransitionPending() ? &frame : nullptr;
    uint32_t next_serial = serial;
    if (__system_property_wait(pi, serial, &next_serial, timeout)) {
      serial = next_serial;
    }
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
