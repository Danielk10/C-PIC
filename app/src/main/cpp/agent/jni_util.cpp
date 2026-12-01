#include "jni_util.h"

#include <cstdint>

namespace cpic {
namespace {

void appendUtf8(std::string* out, uint32_t codePoint) {
    if (codePoint <= 0x7f) {
        out->push_back(static_cast<char>(codePoint));
    } else if (codePoint <= 0x7ff) {
        out->push_back(static_cast<char>(0xc0 | (codePoint >> 6)));
        out->push_back(static_cast<char>(0x80 | (codePoint & 0x3f)));
    } else if (codePoint <= 0xffff) {
        out->push_back(static_cast<char>(0xe0 | (codePoint >> 12)));
        out->push_back(static_cast<char>(0x80 | ((codePoint >> 6) & 0x3f)));
        out->push_back(static_cast<char>(0x80 | (codePoint & 0x3f)));
    } else {
        out->push_back(static_cast<char>(0xf0 | (codePoint >> 18)));
        out->push_back(static_cast<char>(0x80 | ((codePoint >> 12) & 0x3f)));
        out->push_back(static_cast<char>(0x80 | ((codePoint >> 6) & 0x3f)));
        out->push_back(static_cast<char>(0x80 | (codePoint & 0x3f)));
    }
}

std::u16string toUtf16(JNIEnv* env, jstring value) {
    if (value == nullptr) {
        return std::u16string();
    }
    jsize length = env->GetStringLength(value);
    const jchar* chars = env->GetStringChars(value, nullptr);
    if (chars == nullptr) {
        return std::u16string();
    }
    std::u16string result(reinterpret_cast<const char16_t*>(chars), static_cast<size_t>(length));
    env->ReleaseStringChars(value, chars);
    return result;
}

}  // namespace

std::string toUtf8(JNIEnv* env, jstring value) {
    std::u16string utf16 = toUtf16(env, value);
    std::string out;
    out.reserve(utf16.size());

    for (size_t i = 0; i < utf16.size(); ++i) {
        uint32_t codePoint = utf16[i];
        if (codePoint >= 0xd800 && codePoint <= 0xdbff && i + 1 < utf16.size()) {
            uint32_t low = utf16[i + 1];
            if (low >= 0xdc00 && low <= 0xdfff) {
                codePoint = 0x10000 + ((codePoint - 0xd800) << 10) + (low - 0xdc00);
                ++i;
            }
        }
        appendUtf8(&out, codePoint);
    }
    return out;
}

jstring toJavaString(JNIEnv* env, const std::string& value) {
    std::u16string utf16;
    utf16.reserve(value.size());

    size_t i = 0;
    while (i < value.size()) {
        unsigned char byte = static_cast<unsigned char>(value[i]);
        uint32_t codePoint = 0xfffd;
        size_t extra = 0;
        if (byte < 0x80) {
            codePoint = byte;
        } else if ((byte & 0xe0) == 0xc0) {
            codePoint = byte & 0x1f;
            extra = 1;
        } else if ((byte & 0xf0) == 0xe0) {
            codePoint = byte & 0x0f;
            extra = 2;
        } else if ((byte & 0xf8) == 0xf0) {
            codePoint = byte & 0x07;
            extra = 3;
        }
        if (extra > 0 && i + extra < value.size()) {
            bool valid = true;
            for (size_t k = 1; k <= extra; ++k) {
                unsigned char next = static_cast<unsigned char>(value[i + k]);
                if ((next & 0xc0) != 0x80) {
                    valid = false;
                    break;
                }
                codePoint = (codePoint << 6) | (next & 0x3f);
            }
            if (valid) {
                i += extra;
            } else {
                codePoint = 0xfffd;
            }
        } else if (extra > 0) {
            codePoint = 0xfffd;
        }
        i += 1;

        if (codePoint > 0x10ffff) {
            codePoint = 0xfffd;
        }
        if (codePoint >= 0xd800 && codePoint <= 0xdfff) {
            codePoint = 0xfffd;
        }

        if (codePoint <= 0xffff) {
            utf16.push_back(static_cast<char16_t>(codePoint));
        } else {
            uint32_t adjusted = codePoint - 0x10000;
            utf16.push_back(static_cast<char16_t>(0xd800 + (adjusted >> 10)));
            utf16.push_back(static_cast<char16_t>(0xdc00 + (adjusted & 0x3ff)));
        }
    }

    return env->NewString(reinterpret_cast<const jchar*>(utf16.c_str()),
                          static_cast<jsize>(utf16.size()));
}

std::vector<std::string> toStringVector(JNIEnv* env, jobjectArray array) {
    std::vector<std::string> result;
    if (array == nullptr) {
        return result;
    }
    jsize length = env->GetArrayLength(array);
    result.reserve(static_cast<size_t>(length));
    for (jsize i = 0; i < length; ++i) {
        jstring item = static_cast<jstring>(env->GetObjectArrayElement(array, i));
        if (item != nullptr) {
            result.push_back(toUtf8(env, item));
            env->DeleteLocalRef(item);
        }
    }
    return result;
}

jobjectArray toJavaStringArray(JNIEnv* env, const std::vector<std::string>& values) {
    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(static_cast<jsize>(values.size()), stringClass, nullptr);
    if (array == nullptr) {
        return nullptr;
    }
    for (size_t i = 0; i < values.size(); ++i) {
        jstring item = toJavaString(env, values[i]);
        env->SetObjectArrayElement(array, static_cast<jsize>(i), item);
        env->DeleteLocalRef(item);
    }
    return array;
}

}  // namespace cpic
