# Copyright (C) 2026 YorokobiMaster
# SPDX-License-Identifier: Apache-2.0

DEVICE_PATH := device/xiaomi/dash
HARDWARE_PATH ?= hardware/xiaomi/dash
KERNEL_WORKSPACE := kernel/platform/kernel-6.6

include $(HARDWARE_PATH)/BoardConfig.mk

ifneq ($(wildcard vendor/lineage-priv/keys/avb.pk8),)
BOARD_AVB_KEY_PATH := vendor/lineage-priv/keys/avb.pk8
BOARD_AVB_ALGORITHM := SHA256_RSA4096
endif

# Keep Lineage's native UAPI-only Kleaf target. Soong owns the kernel image.
TARGET_KERNEL_SOURCE := $(KERNEL_WORKSPACE)/kernel_device_modules-6.6
TARGET_KERNEL_PLATFORM_TARGET := kernel
include $(KERNEL_WORKSPACE)/build/bazel_mgk_rules/android/config.mk

AB_OTA_UPDATER := true
AB_OTA_PARTITIONS := $(DASH_OTA_PARTITIONS)
BOARD_PARTIAL_OTA_UPDATE_PARTITIONS_LIST := $(AB_OTA_PARTITIONS)
BOARD_SUPER_PARTITION_SIZE := 12884901888

SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += $(HARDWARE_PATH)/display/livedisplay/sepolicy/system_ext/private
ifeq ($(TARGET_PRODUCT),lineage_dash)
SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += \
    $(HARDWARE_PATH)/charging/sepolicy/system_ext/private \
    $(HARDWARE_PATH)/charging/sepolicy/mode \
    $(DEVICE_PATH)/sepolicy/system_ext/private
include packages/apps/Pentas/sepolicy/sepolicy.mk
endif
