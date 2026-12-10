LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := darkroom_camera
LOCAL_SRC_FILES := camera_store.c
LOCAL_LDLIBS := -ldl
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := darkroom_film
LOCAL_SRC_FILES := film_processor.cpp pixel_resampler.cpp
LOCAL_CPPFLAGS := -O3 -fno-exceptions -fno-rtti
LOCAL_ARM_MODE := arm
LOCAL_LDLIBS := -ldl
include $(BUILD_SHARED_LIBRARY)

# This library is emitted only in the ARMv7 APK. The app still ships the original
# armeabi build; the native dispatcher checks /proc/cpuinfo before loading this library.
ifeq ($(TARGET_ARCH_ABI),armeabi-v7a)
include $(CLEAR_VARS)
LOCAL_MODULE := darkroom_neon
LOCAL_SRC_FILES := pixel_resampler_neon.cpp
LOCAL_CPPFLAGS := -O3 -fno-exceptions -fno-rtti
LOCAL_ARM_MODE := arm
LOCAL_ARM_NEON := true
include $(BUILD_SHARED_LIBRARY)
endif
