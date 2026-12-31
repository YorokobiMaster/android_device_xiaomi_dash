# Copyright (C) 2026 YorokobiMaster
# SPDX-License-Identifier: Apache-2.0

DEVICE_PATH := device/xiaomi/dash
HARDWARE_PATH ?= hardware/xiaomi/dash

$(call inherit-product, $(HARDWARE_PATH)/dash.mk)
$(call inherit-product-if-exists, vendor/xiaomi/dash-miuicamera/miuicamera.mk)

$(call inherit-product, $(HARDWARE_PATH)/boot/virtual_ab.mk)

PRODUCT_SOONG_NAMESPACES += $(DEVICE_PATH)

$(call soong_config_set_bool,dash,wake_app,true)
PRODUCT_PACKAGES += DashWake privapp-permissions-dashwake
DEVICE_PACKAGE_OVERLAYS += $(HARDWARE_PATH)/gestures/aov/overlay

$(call inherit-product, hardware/pin-layout/pin-layout.mk)
DEVICE_PACKAGE_OVERLAYS += $(HARDWARE_PATH)/fingerprint/overlay
PRODUCT_ENFORCE_RRO_EXCLUDED_OVERLAYS += $(HARDWARE_PATH)/fingerprint/overlay/frameworks/base/packages/SystemUI
DEVICE_PACKAGE_OVERLAYS += $(DEVICE_PATH)/overlay

# SurfaceFlinger supports per-rate work durations on this ROM.
PRODUCT_SYSTEM_PROPERTIES += \
    debug.sf.late.app.duration.120=11600000 \
    debug.sf.late.sf.duration.120=10300000 \
    debug.sf.early.app.duration.120=11600000 \
    debug.sf.early.sf.duration.120=10300000 \
    debug.sf.earlyGl.app.duration.120=11600000 \
    debug.sf.earlyGl.sf.duration.120=10300000

# LiveDisplay applies Night Light requests through the Xiaomi HAL.
PRODUCT_PACKAGES += \
    dash-livedisplay \
    dash-eyecare \
    DashEyeCareOverlay
PRODUCT_SYSTEM_SERVER_JARS_EXTRA += \
    system_ext:dash-fod \
    system_ext:dash-brightness \
    system_ext:dual-ambient-light \
    system_ext:brightness-memory \
    system_ext:dash-eyecare \
    system_ext:mtk-thermal-service

$(call inherit-product, $(HARDWARE_PATH)/connectivity/device.mk)

PRODUCT_PACKAGES += \
    DashFrameworkResOverlay \
    DashSystemUIOverlay \
    DashTelephonyOverlay \
    DashWifiOverlay
