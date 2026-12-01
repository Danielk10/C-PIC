#include <jni.h>

#include <string>
#include <vector>

#include "jni_util.h"
#include "manifest.h"
#include "path_guard.h"
#include "sha256.h"
#include "text_patch.h"

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_diamon_ptc_remote_NativeAgentBridge_nativeSha256Text(JNIEnv* env, jclass, jstring text) {
    if (text == nullptr) {
        return nullptr;
    }
    std::string value = cpic::toUtf8(env, text);
    return cpic::toJavaString(env, cpic::Sha256::hashString(value));
}

JNIEXPORT jstring JNICALL
Java_com_diamon_ptc_remote_NativeAgentBridge_nativeSha256File(JNIEnv* env, jclass, jstring path) {
    if (path == nullptr) {
        return nullptr;
    }
    std::string hash;
    if (!cpic::Sha256::hashFile(cpic::toUtf8(env, path), &hash)) {
        return nullptr;
    }
    return cpic::toJavaString(env, hash);
}

JNIEXPORT jobjectArray JNICALL
Java_com_diamon_ptc_remote_NativeAgentBridge_nativeManifest(JNIEnv* env,
                                                            jclass,
                                                            jstring rootPath,
                                                            jobjectArray excludes) {
    std::vector<cpic::ManifestEntry> entries =
            cpic::buildManifest(cpic::toUtf8(env, rootPath), cpic::toStringVector(env, excludes));

    std::vector<std::string> lines;
    lines.reserve(entries.size());
    for (const cpic::ManifestEntry& entry : entries) {
        lines.push_back(cpic::formatManifestEntry(entry));
    }
    return cpic::toJavaStringArray(env, lines);
}

JNIEXPORT jobjectArray JNICALL
Java_com_diamon_ptc_remote_NativeAgentBridge_nativeManifestDiff(JNIEnv* env,
                                                                jclass,
                                                                jobjectArray before,
                                                                jobjectArray after) {
    std::vector<std::string> changes =
            cpic::diffManifest(cpic::toStringVector(env, before), cpic::toStringVector(env, after));
    return cpic::toJavaStringArray(env, changes);
}

JNIEXPORT jintArray JNICALL
Java_com_diamon_ptc_remote_NativeAgentBridge_nativeLineHunks(JNIEnv* env,
                                                             jclass,
                                                             jstring oldText,
                                                             jstring newText) {
    std::vector<cpic::LineHunk> hunks =
            cpic::computeLineHunks(cpic::toUtf8(env, oldText), cpic::toUtf8(env, newText));
    std::vector<int> flat = cpic::flattenHunks(hunks);

    jintArray result = env->NewIntArray(static_cast<jsize>(flat.size()));
    if (result == nullptr) {
        return nullptr;
    }
    if (!flat.empty()) {
        env->SetIntArrayRegion(result, 0, static_cast<jsize>(flat.size()),
                               reinterpret_cast<const jint*>(flat.data()));
    }
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_diamon_ptc_remote_NativeAgentBridge_nativeIsSafeRelativePath(JNIEnv* env,
                                                                      jclass,
                                                                      jstring path) {
    if (path == nullptr) {
        return JNI_FALSE;
    }
    return cpic::isSafeRelativePath(cpic::toUtf8(env, path)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_diamon_ptc_remote_NativeAgentBridge_nativeSanitizeRelativePath(JNIEnv* env,
                                                                        jclass,
                                                                        jstring path) {
    if (path == nullptr) {
        return nullptr;
    }
    return cpic::toJavaString(env, cpic::sanitizeRelativePath(cpic::toUtf8(env, path)));
}

JNIEXPORT jstring JNICALL
Java_com_diamon_ptc_remote_NativeAgentBridge_nativeVersion(JNIEnv* env, jclass) {
    return cpic::toJavaString(env, "cpic-agent-native/1");
}

}  // extern "C"
