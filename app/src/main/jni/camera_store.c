/* Darkroom - GPL-2.0-or-later.
 * Sony backup IPC based on OpenMemories-Platform, Copyright (c) 2017 ma1co.
 * See OPENMEMORIES-LICENSE in the repository root.
 */
#include <jni.h>
#include <dlfcn.h>
#include <stdint.h>
#include <string.h>

#define BACKUP_QUEUE 0x3e014d
typedef int (*allocate_fn)(int, void **, int, int);
typedef int (*message_fn)(int, void *);
struct backup_msg {
    int function, result, arg_count, type, padding[2], args[10];
};
static void *library;
static allocate_fn allocate_msg;
static message_fn send_msg, free_msg;

static int init(void) {
    if (library) return 1;
    void *lib = dlopen("libosal_uipc.so", RTLD_NOW);
    if (!lib) return 0;
    allocate_fn alloc = (allocate_fn)dlsym(lib, "osal_valloc_msg_wait");
    message_fn send = (message_fn)dlsym(lib, "osal_snd_sync_msg");
    message_fn release = (message_fn)dlsym(lib, "osal_free_msg");
    if (!alloc || !send || !release) { dlclose(lib); return 0; }
    allocate_msg = alloc; send_msg = send; free_msg = release; library = lib;
    return 1;
}

static int request(int function, int count, int a, int b, int c) {
    struct backup_msg *msg = 0;
    if (!init() || allocate_msg(BACKUP_QUEUE, (void **)&msg, sizeof(*msg), 1)) return -1000;
    memset(msg, 0, sizeof(*msg));
    msg->function = function; msg->arg_count = count; msg->type = BACKUP_QUEUE;
    msg->args[0] = a; msg->args[1] = b; msg->args[2] = c;
    int error = send_msg(BACKUP_QUEUE, msg);
    int result = error ? -1001 : msg->result;
    if (free_msg(BACKUP_QUEUE, msg)) return -1002;
    return result;
}

JNIEXPORT jint JNICALL Java_org_darkroom_CameraStore_nativeSize(JNIEnv *e, jclass c, jint id) {
    return request(0, 1, id, 0, 0);
}
JNIEXPORT jint JNICALL Java_org_darkroom_CameraStore_nativeRead(JNIEnv *e, jclass c, jint id) {
    unsigned char value = 0;
    int result = request(3, 2, id, (int)(intptr_t)&value, 0);
    return result == 1 ? value : (result < 0 ? result : -1003);
}
