#include <jni.h>
#include <dlfcn.h>

extern "C"
JNIEXPORT jint JNICALL
Java_com_music_bitchord_network_experimental_NativeCheck_run(
    JNIEnv*, jobject
) {
    void* handle = dlopen(
        "libnativecheck.so", RTLD_NOW
    );

    if (!handle) return -1;

    using CheckFn = int (*)();

    auto check = reinterpret_cast<CheckFn>(
        dlsym(handle, "NativeCheck")
    );

    if (!check) return -2;

    return check();
}
