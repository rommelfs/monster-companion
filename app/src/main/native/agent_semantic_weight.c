/* Guarded Flutter absolute-scroll bridge; no raw Dart/motor calls. */
#define _GNU_SOURCE
#include <jni.h>
#include <android/log.h>
#include <link.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <stdint.h>
#include "native_exact_build.h"
#include "native_weight_dex.inc"

static jclass bridge_class;
static jobject object_field(JNIEnv *e, jobject o, const char *name, const char *type) {
    if (!o || (*e)->ExceptionCheck(e)) return NULL;
    jclass c = (*e)->GetObjectClass(e, o);
    jfieldID f = (*e)->GetFieldID(e, c, name, type);
    (*e)->DeleteLocalRef(e, c);
    return f ? (*e)->GetObjectField(e, o, f) : NULL;
}
static jobject activity(JNIEnv *e) {
    jclass c = (*e)->FindClass(e, "android/app/ActivityThread");
    if (!c) return NULL;
    jfieldID f = (*e)->GetStaticFieldID(e,c,"sCurrentActivityThread","Landroid/app/ActivityThread;");
    if (!f) return NULL;
    jobject thread = (*e)->GetStaticObjectField(e,c,f);
    jobject map = object_field(e,thread,"mActivities","Landroid/util/ArrayMap;");
    jobjectArray values = object_field(e,map,"mArray","[Ljava/lang/Object;");
    if (!values || (*e)->ExceptionCheck(e)) return NULL;
    jsize count = (*e)->GetArrayLength(e,values);
    if (count < 2 || count > 128) return NULL;
    jclass cls = (*e)->FindClass(e,"java/lang/Class");
    jmethodID name = cls ? (*e)->GetMethodID(e,cls,"getName","()Ljava/lang/String;") : NULL;
    jobject result = NULL;
    for (jsize n=1; name && n<count; n+=2) {
        jobject record=(*e)->GetObjectArrayElement(e,values,n);
        if (!record) continue;
        jobject candidate=object_field(e,record,"activity","Landroid/app/Activity;");
        if ((*e)->ExceptionCheck(e)) return NULL;
        if (candidate) {
            jclass type=(*e)->GetObjectClass(e,candidate);
            jstring text=(*e)->CallObjectMethod(e,type,name);
            if (!text || (*e)->ExceptionCheck(e)) return NULL;
            const char *s=(*e)->GetStringUTFChars(e,text,NULL);
            int match=s && strcmp(s,"com.speediance.faraday.MainActivity")==0;
            if (s) (*e)->ReleaseStringUTFChars(e,text,s);
            if (match) { if (result) return NULL; result=candidate; }
        }
    }
    return result;
}
JNIEXPORT jint JNICALL Agent_OnAttach(JavaVM *vm, char *options, void *reserved) {
    (void)reserved;
    if (!vm || !options || strlen(options)>2048 || getuid()!=1000 || gettid()!=getpid() ||
        (strncmp(options,"probe-semantic31502|",sizeof("probe-semantic31502|")-1) &&
         strncmp(options,"set-semantic31502|",sizeof("set-semantic31502|")-1) &&
         strncmp(options,"set-mapped31502|",sizeof("set-mapped31502|")-1) &&
         strncmp(options,"probe-mapped31502|",sizeof("probe-mapped31502|")-1)))
        return JNI_ERR;
    char process[64]={0};int fd=open("/proc/self/cmdline",O_RDONLY|O_CLOEXEC);
    if(fd<0)return JNI_ERR;
    ssize_t n=read(fd,process,sizeof(process)-1);close(fd);
    if(n<=0||strcmp(process,"com.speediance.faraday"))return JNI_ERR;
    struct modules images;
    if(!native_exact_build(&images))return JNI_ERR;
    JNIEnv *e=NULL;
    if((*vm)->GetEnv(vm,(void **)&e,JNI_VERSION_1_6)!=JNI_OK)return JNI_ERR;
    if((*e)->PushLocalFrame(e,128)!=JNI_OK)return JNI_ERR;
    jobject current=activity(e);
    if(!current||(*e)->ExceptionCheck(e))goto failed;
    if(!bridge_class) {
        jclass loaders=(*e)->FindClass(e,"java/lang/ClassLoader");
        jmethodID system=loaders?(*e)->GetStaticMethodID(e,loaders,"getSystemClassLoader","()Ljava/lang/ClassLoader;"):NULL;
        jobject parent=system?(*e)->CallStaticObjectMethod(e,loaders,system):NULL;
        jclass memory=(*e)->FindClass(e,"dalvik/system/InMemoryDexClassLoader");
        jmethodID ctor=memory?(*e)->GetMethodID(e,memory,"<init>","(Ljava/nio/ByteBuffer;Ljava/lang/ClassLoader;)V"):NULL;
        if(!ctor||(*e)->ExceptionCheck(e))goto failed;
        jobject bytes=(*e)->NewDirectByteBuffer(e,native_weight_dex,sizeof(native_weight_dex));
        jobject loader=bytes?(*e)->NewObject(e,memory,ctor,bytes,parent):NULL;
        jmethodID load=loaders?(*e)->GetMethodID(e,loaders,"loadClass","(Ljava/lang/String;)Ljava/lang/Class;"):NULL;
        if(!loader||!load||(*e)->ExceptionCheck(e))goto failed;
        jstring name=(*e)->NewStringUTF(e,"de.monstercompanion.nativebridge.NativeWeightBridge");
        jclass local=(*e)->CallObjectMethod(e,loader,load,name);
        if(!local||(*e)->ExceptionCheck(e))goto failed;
        bridge_class=(*e)->NewGlobalRef(e,local);
    }
    jmethodID run=(*e)->GetStaticMethodID(e,bridge_class,"run","(Landroid/app/Activity;Ljava/lang/String;)V");
    if(!run||(*e)->ExceptionCheck(e))goto failed;
    jstring args=(*e)->NewStringUTF(e,options);
    (*e)->CallStaticVoidMethod(e,bridge_class,run,current,args);
    if((*e)->ExceptionCheck(e))goto failed;
    (*e)->PopLocalFrame(e,NULL);return JNI_OK;
failed:
    if((*e)->ExceptionCheck(e))(*e)->ExceptionClear(e);
    __android_log_print(ANDROID_LOG_ERROR,"MCNativeWeight","native_bridge_setup_rejected");
    (*e)->PopLocalFrame(e,NULL);return JNI_ERR;
}
