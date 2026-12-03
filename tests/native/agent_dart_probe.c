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

JNIEXPORT jint JNICALL Agent_OnAttach(JavaVM *vm, char *options, void *reserved) {
    (void)reserved;
    int scope_probe = options && strcmp(options, "probe-scope31502") == 0;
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
    int entered = 0, null_ok = 0, ambiguous = 0;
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
                unscope();
            }
            leave();
        }
    }
    __android_log_print(ANDROID_LOG_INFO, "MCDartProbe",
        "probe-dart31502 exact_build=1 tid=%d main_thread=%d current_isolate=%d owns_isolate=%d entered=%d null_ok=%d ambiguous=%d exited=%d control_calls=0",
        (int)gettid(), main_thread, isolate != NULL, owner, entered, null_ok, ambiguous,
        current() == isolate);
    return JNI_OK;
}
