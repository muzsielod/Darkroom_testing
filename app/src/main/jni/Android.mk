LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := darkroom_camera
LOCAL_SRC_FILES := camera_store.c
LOCAL_LDLIBS := -ldl
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := darkroom_film
LOCAL_SRC_FILES := film_processor.cpp
LOCAL_CPPFLAGS := -O3 -fno-exceptions -fno-rtti
include $(BUILD_SHARED_LIBRARY)
