/* Exact-build, one-shot Dart context probe. No hooks or device commands. */
#define _GNU_SOURCE
#include <jni.h>
#include <android/log.h>
#include <link.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdbool.h>
#include <pthread.h>

static int read_word(int fd, uintptr_t address, uintptr_t *value) {
    if (!address || (address & 7)) return 0;
    return pread64(fd, value, sizeof(*value), (off64_t)address) == sizeof(*value);
}

/* Read only VM port metadata under its existing mutex, never Dart heap data.
 * Offsets below are verified against the exact engine build. No port messages. */

#include "native_exact_build.h"

/* Entries come from this engine's own relocated Dart API DL table. */
static void *api(const struct module *m, uintptr_t off, const char *name) {
    const uintptr_t *entry = (const uintptr_t *)(m->base + off);
    if (!within(m, (uintptr_t)entry, 16, PF_R) ||
        !within(m, entry[0], strlen(name) + 1, PF_R) ||
        strcmp((const char *)entry[0], name) ||
        !within(m, entry[1], 4, PF_X)) return NULL;
    return (void *)entry[1];
}

static void *owned_isolate(const struct module *m, int64_t *port_id, int *ambiguous) {
    int fd = open("/proc/self/mem", O_RDONLY | O_CLOEXEC);
    if (fd < 0) return NULL;
    uintptr_t mutex = 0, ports = 0, entries = 0, capacity = 0;
    void *result = NULL;
    if (!within(m, m->base + 0xb5e498, 16, PF_R) ||
        !read_word(fd, m->base + 0xb5e498, &mutex) || !mutex ||
        pthread_mutex_trylock((pthread_mutex_t *)mutex) != 0) {
        close(fd); return NULL;
    }
    if (!read_word(fd, m->base + 0xb5e4a0, &ports) ||
        !read_word(fd, ports, &entries) || !read_word(fd, ports + 8, &capacity) ||
        !capacity || capacity > 4096) goto done;
    for (uintptr_t n = 0; n < capacity; n++) {
        uintptr_t key = 0, handler = 0, vtable = 0, getter = 0;
        if (!read_word(fd, entries + n * 16, &key) || !key || (int64_t)key < 0 ||
            !read_word(fd, entries + n * 16 + 8, &handler) ||
            !read_word(fd, handler, &vtable) ||
            !within(m, vtable + 0x20, 8, PF_R) ||
            !read_word(fd, vtable + 0x20, &getter) ||
            !within(m, getter, 8, PF_X)) continue;
        /* Accept only a trivial side-effect-free ldr x0,[x0,#imm]; ret getter.
         * Do not call vtable methods or guess layouts of unknown handlers. */
        uint32_t instructions[2];
        memcpy(instructions, (void *)getter, sizeof(instructions));
        if ((instructions[0] & 0xffc003ffu) != 0xf9400000u ||
            instructions[1] != 0xd65f03c0u) continue;
        uintptr_t offset = ((instructions[0] >> 10) & 4095u) * 8;
        uintptr_t isolate = 0, owner = 0; unsigned char pinned = 0;
        if (!read_word(fd, handler + offset, &isolate) ||
            !read_word(fd, isolate + 0xf8, &owner) ||
            pread64(fd, &pinned, 1, (off64_t)(isolate + 0x100)) != 1 ||
            owner != (uintptr_t)pthread_self() || pinned != 1) continue;
        if (result && result != (void *)isolate) {
            *ambiguous = 1; result = NULL; break;
        }
        result = (void *)isolate; *port_id = (int64_t)key;
    }
done:
    pthread_mutex_unlock((pthread_mutex_t *)mutex); close(fd); return result;
}

/* Fixed metadata API entries in the exact guarded engine. No Dart_GetField,
 * Dart_Invoke, user getter, provider initialization or control message. */
static void *metadata_entry(const struct module *m, uintptr_t offset, uint32_t first, uint32_t second) {
    uint32_t actual[2];
    if (!within(m, m->base + offset, sizeof(actual), PF_X)) return NULL;
    memcpy(actual, (void *)(m->base + offset), sizeof(actual));
    if (actual[0] != first || actual[1] != second) return NULL;
    return (void *)(m->base + offset);
}
static int library_presence(const struct module *m, int found[5]) {
    void *(*root)(void) = metadata_entry(m, 0xa999d0, 0xd10183ff, 0xf9001bfe);
    void *(*lookup)(void *) = metadata_entry(m, 0xa9b268, 0xd10203ff, 0xa90467fe);
    void *(*string)(const char *) = metadata_entry(m, 0xa8d244, 0xd10303ff, 0xa9095ffe);
    bool (*is_library)(void *) = metadata_entry(m, 0xa8a80c, 0xd10143ff, 0xf90013fe);
    bool (*is_error)(void *) = api(m, 0xb34ed0, "Dart_IsError");
    if (!root || !lookup || !string || !is_library || !is_error) return 0;
    void *handle = root();
    found[0] = !is_error(handle) && is_library(handle);
    const char *urls[] = {"dart:core", "package:faraday/main.dart",
        "package:faraday/pages/free_train/free_training_page.dart",
        "package:speediance_core/runtime/speediance_config.dart"};
    for (size_t n = 0; n < 4; n++) {
        void *name = string(urls[n]);
        if (is_error(name)) return 0;
        handle = lookup(name);found[n+1] = !is_error(handle) && is_library(handle);
    }
    return 1;
}

JNIEXPORT jint JNICALL Agent_OnAttach(JavaVM *vm, char *options, void *reserved) {
    (void)reserved;
    const char *prefix = "probe-library31502|";
    int library_probe = options && strlen(options) == strlen(prefix) + 16 && !strncmp(options, prefix, strlen(prefix));
    if (library_probe) for (size_t n = strlen(prefix); options[n]; n++)
        if (!((options[n] >= '0' && options[n] <= '9') || (options[n] >= 'a' && options[n] <= 'f'))) return JNI_ERR;
    int scope_probe = library_probe || (options && strcmp(options, "probe-scope31502") == 0);
    if (!vm || !options || (!scope_probe && strcmp(options, "probe-dart31502")) || getuid() != 1000)
        return JNI_ERR;
    char process[64] = {0};
    int fd = open("/proc/self/cmdline", O_RDONLY | O_CLOEXEC);
    if (fd < 0) return JNI_ERR;
    ssize_t n = read(fd, process, sizeof(process) - 1); close(fd);
    if (n <= 0 || strcmp(process, "com.speediance.faraday")) return JNI_ERR;
    struct modules m; if (!native_exact_build(&m)) return JNI_ERR;
    void *(*current)(void) = api(&m.engine, 0xb35030, "Dart_CurrentIsolate");
    int64_t (*port)(void) = api(&m.engine, 0xb35060, "Dart_GetMainPortId");
    bool (*owns)(int64_t) = api(&m.engine, 0xb350c0, "Dart_GetCurrentThreadOwnsIsolate");
    if (!current || !port || !owns) return JNI_ERR;
    int main_thread = gettid() == getpid();
    void *isolate = main_thread ? current() : NULL;
    int owner = isolate ? owns(port()) : 0;
    int entered = 0, null_ok = 0, ambiguous = 0, metadata_ok = 0, found[5] = {0};
    if (scope_probe && main_thread && !isolate) {
        int64_t candidate_port = 0;
        void *candidate = owned_isolate(&m.engine, &candidate_port, &ambiguous);
        void (*enter)(void *) = api(&m.engine, 0xb35050, "Dart_EnterIsolate");
        void (*leave)(void) = api(&m.engine, 0xb35040, "Dart_ExitIsolate");
        void (*scope)(void) = api(&m.engine, 0xb350d0, "Dart_EnterScope");
        void (*unscope)(void) = api(&m.engine, 0xb350e0, "Dart_ExitScope");
        void *(*null_handle)(void) = api(&m.engine, 0xb35100, "Dart_Null");
        bool (*is_null)(void *) = api(&m.engine, 0xb350f0, "Dart_IsNull");
        if (candidate && !ambiguous && owns(candidate_port) && !current() &&
            enter && leave && scope && unscope && null_handle && is_null) {
            enter(candidate);
            entered = current() == candidate && owns(port());
            if (entered) {
                scope(); null_ok = is_null(null_handle());
                if (library_probe && null_ok) metadata_ok = library_presence(&m.engine, found);
                unscope();
            }
            leave();
        }
    }
    if (library_probe) {
        __android_log_print(ANDROID_LOG_INFO, "MCDartLibraries",
            "run=%s exact_build=1 main_thread=%d entered=%d null_ok=%d ambiguous=%d exited=%d metadata_ok=%d root=%d core=%d main_lookup=%d free_lookup=%d config_lookup=%d user_getters=0 control_calls=0",
            options + strlen(prefix), main_thread, entered, null_ok, ambiguous, current() == isolate,
            metadata_ok, found[0], found[1], found[2], found[3], found[4]);
        return JNI_OK;
    }
    __android_log_print(ANDROID_LOG_INFO, "MCDartProbe",
        "probe-dart31502 exact_build=1 tid=%d main_thread=%d current_isolate=%d owns_isolate=%d entered=%d null_ok=%d ambiguous=%d exited=%d control_calls=0",
        (int)gettid(), main_thread, isolate != NULL, owner, entered, null_ok, ambiguous,
        current() == isolate);
    return JNI_OK;
}
