/*
 * Conversión UTF-16 <-> UTF-8 para JNI.
 *
 * GetStringUTFChars/NewStringUTF usan "modified UTF-8", que representa los
 * caracteres fuera del BMP con pares sustitutos de 6 bytes y rompe el
 * contenido cuando el agente escribe texto con emojis. Aquí se convierte de
 * forma estándar para no perder información.
 */
#ifndef C_PIC_AGENT_JNI_UTIL_H
#define C_PIC_AGENT_JNI_UTIL_H

#include <jni.h>

#include <string>
#include <vector>

namespace cpic {

std::string toUtf8(JNIEnv* env, jstring value);
jstring toJavaString(JNIEnv* env, const std::string& value);
std::vector<std::string> toStringVector(JNIEnv* env, jobjectArray array);
jobjectArray toJavaStringArray(JNIEnv* env, const std::vector<std::string>& values);

}  // namespace cpic

#endif  // C_PIC_AGENT_JNI_UTIL_H
