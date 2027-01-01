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

# Keep the optional Android bitmap API separate from the film fallback.
include $(CLEAR_VARS)
LOCAL_MODULE := darkroom_copy
LOCAL_SRC_FILES := bitmap_copy.cpp
LOCAL_CPPFLAGS := -O3 -fno-exceptions -fno-rtti
LOCAL_ARM_MODE := arm
LOCAL_LDLIBS := -ljnigraphics
include $(BUILD_SHARED_LIBRARY)
