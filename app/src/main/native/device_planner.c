#include <jni.h>
#define PY_SSIZE_T_CLEAN
#include <Python.h>
#include <stdio.h>
#include <stdlib.h>

static JNIEnv *current_env;
static jobject current_bridge;
static jmethodID current_rpc;

static jbyteArray java_bytes(JNIEnv *env, const char *bytes, Py_ssize_t size) {
    if (size < 0 || size > 16000000) return NULL;
    jbyteArray array = (*env)->NewByteArray(env, (jsize)size);
    if (array != NULL) (*env)->SetByteArrayRegion(env, array, 0, (jsize)size, (const jbyte *)bytes);
    return array;
}

static PyObject *android_rpc(PyObject *self, PyObject *args) {
    (void)self;
    const char *input;
    Py_ssize_t size;
    if (!PyArg_ParseTuple(args, "y#", &input, &size)) return NULL;
    JNIEnv *env = current_env;
    if (env == NULL) return PyErr_Format(PyExc_RuntimeError, "planning context unavailable");
    jbyteArray request = java_bytes(env, input, size);
    if (request == NULL) return PyErr_NoMemory();
    jbyteArray reply = (*env)->CallObjectMethod(env, current_bridge, current_rpc, request);
    (*env)->DeleteLocalRef(env, request);
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    if (reply == NULL) return PyErr_Format(PyExc_RuntimeError, "planning request rejected");
    jsize length = (*env)->GetArrayLength(env, reply);
    jbyte *bytes = (*env)->GetByteArrayElements(env, reply, NULL);
    PyObject *result = bytes == NULL ? PyErr_NoMemory() : PyBytes_FromStringAndSize((const char *)bytes, length);
    if (bytes != NULL) (*env)->ReleaseByteArrayElements(env, reply, bytes, JNI_ABORT);
    (*env)->DeleteLocalRef(env, reply);
    return result;
}

static PyMethodDef bridge_methods[] = {
    {"request", android_rpc, METH_VARARGS, NULL},
    {NULL, NULL, 0, NULL}
};

static struct PyModuleDef bridge_module = {
    PyModuleDef_HEAD_INIT, "_companion_android", NULL, -1, bridge_methods, NULL, NULL, NULL, NULL
};

static PyObject *init_bridge(void) { return PyModule_Create(&bridge_module); }

static int append_path(PyConfig *config, const char *base, const char *suffix) {
    char path[2048];
    int length = snprintf(path, sizeof(path), "%s/%s", base, suffix);
    if (length < 0 || (size_t)length >= sizeof(path)) return 0;
    wchar_t *wide = Py_DecodeLocale(path, NULL);
    if (wide == NULL) return 0;
    PyStatus status = PyWideStringList_Append(&config->module_search_paths, wide);
    PyMem_RawFree(wide);
    return !PyStatus_Exception(status);
}

JNIEXPORT jboolean JNICALL Java_de_monstercompanion_app_DevicePlanning_initialize(
        JNIEnv *env, jclass type, jstring home, jstring certificates) {
    (void)type;
    if (Py_IsInitialized()) return JNI_TRUE;
    const char *path = (*env)->GetStringUTFChars(env, home, NULL);
    const char *ca = (*env)->GetStringUTFChars(env, certificates, NULL);
    int ok = 0;
    if (path != NULL && ca != NULL && setenv("SSL_CERT_FILE", ca, 1) == 0
            && PyImport_AppendInittab("_companion_android", init_bridge) == 0) {
        PyConfig config;
        PyConfig_InitIsolatedConfig(&config);
        config.install_signal_handlers = 0;
        config.write_bytecode = 0;
        config.site_import = 0;
        config.module_search_paths_set = 1;
        PyStatus status = PyConfig_SetBytesString(&config, &config.home, path);
        if (!PyStatus_Exception(status)
                && append_path(&config, path, "lib/python3.14")
                && append_path(&config, path, "lib/python3.14/lib-dynload")
                && append_path(&config, path, "planner")) {
            status = Py_InitializeFromConfig(&config);
            if (!PyStatus_Exception(status)) {
                PyEval_SaveThread();
                ok = 1;
            }
        }
        PyConfig_Clear(&config);
    }
    if (ca != NULL) (*env)->ReleaseStringUTFChars(env, certificates, ca);
    if (path != NULL) (*env)->ReleaseStringUTFChars(env, home, path);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jbyteArray JNICALL Java_de_monstercompanion_app_DevicePlanning_invoke(
        JNIEnv *env, jobject bridge, jbyteArray request) {
    jclass type = (*env)->GetObjectClass(env, bridge);
    jmethodID rpc = (*env)->GetMethodID(env, type, "plannerRequest", "([B)[B");
    if (rpc == NULL || !Py_IsInitialized()) return NULL;
    jsize size = (*env)->GetArrayLength(env, request);
    jbyte *bytes = (*env)->GetByteArrayElements(env, request, NULL);
    if (bytes == NULL) return NULL;
    PyGILState_STATE state = PyGILState_Ensure();
    current_env = env;
    current_bridge = bridge;
    current_rpc = rpc;
    PyObject *module = PyImport_ImportModule("device_planning");
    PyObject *result = module == NULL ? NULL : PyObject_CallMethod(module, "run_android", "y#", bytes, (Py_ssize_t)size);
    jbyteArray reply = NULL;
    if (result != NULL && PyBytes_Check(result))
        reply = java_bytes(env, PyBytes_AS_STRING(result), PyBytes_GET_SIZE(result));
    Py_XDECREF(result);
    Py_XDECREF(module);
    PyErr_Clear();
    current_env = NULL;
    current_bridge = NULL;
    current_rpc = NULL;
    PyGILState_Release(state);
    (*env)->ReleaseByteArrayElements(env, request, bytes, JNI_ABORT);
    return reply;
}
