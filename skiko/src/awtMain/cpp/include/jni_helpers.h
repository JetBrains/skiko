#pragma once

#include <bit>
#include <cstdint>
#include <string>
#include <type_traits>
#include <jni.h>

template<typename T>
T inline fromJavaPointer(jlong ptr) {
    if constexpr (std::is_pointer_v<T>) {
        return reinterpret_cast<T>(static_cast<uintptr_t>(ptr));
    } else {
        return static_cast<T>(ptr);
    }
}

template<typename T>
jlong inline toJavaPointer(T ptr) {
    if constexpr (std::is_pointer_v<T>) {
        return static_cast<jlong>(reinterpret_cast<uintptr_t>(ptr));
    } else {
        return static_cast<jlong>(ptr);
    }
}

template<typename T>
T inline fromJavaHandle(jlong handle) {
    if constexpr (std::is_pointer_v<T>) {
        return fromJavaPointer<T>(handle);
    } else {
        static_assert(std::is_integral_v<T> && sizeof(T) == sizeof(uint64_t));
        return static_cast<T>(std::bit_cast<uint64_t>(handle));
    }
}

template<typename T>
jlong inline toJavaHandle(T handle) {
    if constexpr (std::is_pointer_v<T>) {
        return toJavaPointer(handle);
    } else {
        static_assert(std::is_integral_v<T> && sizeof(T) == sizeof(uint64_t));
        return std::bit_cast<jlong>(static_cast<uint64_t>(handle));
    }
}

std::wstring inline toStdString(JNIEnv *env, jstring jstr) {
    const jchar* jchars = env->GetStringCritical(jstr, NULL);
    std::wstring wstr = reinterpret_cast<const wchar_t*>(jchars);
    env->ReleaseStringCritical(jstr, jchars);
    return wstr;
}
