LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := darkroom_camera
LOCAL_SRC_FILES := camera_store.c
LOCAL_LDLIBS := -ldl
include $(BUILD_SHARED_LIBRARY)
