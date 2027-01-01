LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := darkroom_camera
LOCAL_SRC_FILES := camera_store.c
LOCAL_LDLIBS := -ldl
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := darkroom_film
LOCAL_SRC_FILES := film_processor.cpp pixel_resampler.cpp jpeg_encoder.cpp
LOCAL_CPPFLAGS := -O3 -ffp-contract=off -fno-fast-math -fno-exceptions -fno-rtti
LOCAL_ARM_MODE := arm
include $(BUILD_SHARED_LIBRARY)

# Standalone diagnostic library. Keep libjpeg symbols private on legacy Android.
ifneq ($(JPEG_ROOT),)
include $(CLEAR_VARS)
LOCAL_MODULE := darkroom_scan
LOCAL_SRC_FILES := jpeg_scan.c
LOCAL_C_INCLUDES := $(JPEG_ROOT)/build-$(TARGET_ARCH_ABI) $(JPEG_ROOT)/src
LOCAL_LDLIBS := $(JPEG_ROOT)/build-$(TARGET_ARCH_ABI)/libjpeg.a
LOCAL_LDFLAGS := -Wl,--exclude-libs,ALL
LOCAL_CFLAGS := -O3 -std=c99
LOCAL_ARM_MODE := arm
include $(BUILD_SHARED_LIBRARY)
endif
