#include <jni.h>
#include <dlfcn.h>

static void* tunnelHandle() {
    static void* handle =
        dlopen("libnativetunnel.so", RTLD_NOW);
    return handle;
}

static jint invoke(const char* name) {
    void* handle = tunnelHandle();
    if (!handle) return -100;

    using Fn = int (*)();
    auto fn = reinterpret_cast<Fn>(
        dlsym(handle, name)
    );

    if (!fn) return -101;
    return fn();
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_music_bitchord_network_experimental_NativeTunnel_start(
    JNIEnv* env, jobject, jstring config
) {
    if (!config) return -102;

    void* handle = tunnelHandle();
    if (!handle) return -100;

    using Fn = int (*)(const char*);
    auto fn = reinterpret_cast<Fn>(
        dlsym(handle, "TunnelStart")
    );

    if (!fn) return -101;

    const char* raw =
        env->GetStringUTFChars(config, nullptr);

    if (!raw) return -103;

    int result = fn(raw);

    env->ReleaseStringUTFChars(config, raw);

    return result;
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_music_bitchord_network_experimental_NativeTunnel_stop(
    JNIEnv*, jobject
) {
    return invoke("TunnelStop");
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_music_bitchord_network_experimental_NativeTunnel_status(
    JNIEnv*, jobject
) {
    return invoke("TunnelStatus");
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_music_bitchord_network_experimental_NativeTunnel_test(
    JNIEnv*, jobject
) {
    return invoke("TunnelTest");
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_music_bitchord_network_experimental_NativeTunnel_bridgeTest(
    JNIEnv*, jobject
) {
    return invoke("TunnelBridgeTest");
}
