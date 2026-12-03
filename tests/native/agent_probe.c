/* Opt-in, one-shot Android agent capability probe. No control entry points,
 * hooks, threads, files written, Java calls or Dart calls. Not part of APK. */
#define _GNU_SOURCE
#include <jni.h>
#include <android/log.h>
#include <link.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>

struct images { int app; int flutter; };
static int image(struct dl_phdr_info *info, size_t size, void *data) {
    (void)size;
    struct images *result = data;
    const char *name = strrchr(info->dlpi_name, '/');
    name = name ? name + 1 : info->dlpi_name;
    if (strcmp(name, "libapp.so") == 0) result->app++;
    if (strcmp(name, "libflutter.so") == 0) result->flutter++;
    return 0;
}

JNIEXPORT jint JNICALL Agent_OnAttach(JavaVM *vm, char *options, void *reserved) {
    (void)reserved;
    if (!vm || !options || strcmp(options, "probe-native31502") != 0)
        return JNI_ERR;
    if (getuid() != 1000) return JNI_ERR;
    char process[64] = {0};
    int fd = open("/proc/self/cmdline", O_RDONLY | O_CLOEXEC);
    if (fd < 0) return JNI_ERR;
    ssize_t n = read(fd, process, sizeof(process) - 1);
    close(fd);
    if (n <= 0 || strcmp(process, "com.speediance.faraday") != 0)
        return JNI_ERR;
    void *jni = NULL, *jvmti = NULL;
    jint jni_status = (*vm)->GetEnv(vm, &jni, JNI_VERSION_1_6);
    /* JVMTI_VERSION_1_2. Query capability only; do not use its function table. */
    jint jvmti_status = (*vm)->GetEnv(vm, &jvmti, 0x30010200);
    struct images result = {0, 0};
    dl_iterate_phdr(image, &result);
    __android_log_print(ANDROID_LOG_INFO, "MCNativeProbe",
        "probe-native31502 uid=%u jni=%d jvmti=%d libapp=%d libflutter=%d control_calls=0",
        (unsigned)getuid(), (int)jni_status, (int)jvmti_status,
        result.app, result.flutter);
    return JNI_OK;
}
