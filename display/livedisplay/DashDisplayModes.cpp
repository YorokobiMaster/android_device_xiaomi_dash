/*
 * Copyright (C) 2026 YorokobiMaster
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#include "DashDisplayModes.h"

using aidl::vendor::lineage::livedisplay::DisplayMode;
using dash::DashLiveDisplayCore;
using ndk::ScopedAStatus;

ScopedAStatus DashDisplayModes::getDisplayModes(std::vector<DisplayMode>* out) {
  out->clear();
  for (int32_t id = 0; const char* name = DashLiveDisplayCore::profileName(id); ++id) {
    out->push_back({id, name});
  }
  return ScopedAStatus::ok();
}

ScopedAStatus DashDisplayModes::getCurrentDisplayMode(DisplayMode* out) {
  const int32_t id = core_.currentModeId();
  *out = {id, DashLiveDisplayCore::profileName(id)};
  return ScopedAStatus::ok();
}

ScopedAStatus DashDisplayModes::getDefaultDisplayMode(DisplayMode* out) {
  const int32_t id = DashLiveDisplayCore::defaultModeId();
  *out = {id, DashLiveDisplayCore::profileName(id)};
  return ScopedAStatus::ok();
}

ScopedAStatus DashDisplayModes::setDisplayMode(int32_t modeID, bool makeDefault) {
  return core_.setMode(modeID, makeDefault);
}
