package org.jetbrains.skiko.build.context

import org.jetbrains.skiko.build.utils.Arch
import org.jetbrains.skiko.build.utils.SkikoGradleProperties

enum class SkiaTarget(
    val id: String,
    val gradleProperties: List<String>
) {
    IOS("ios", listOf(
        "-P${SkikoGradleProperties.AWT_ENABLED}=false",
        "-P${SkikoGradleProperties.NATIVE_IOS_ARM64}=true",
    )),
    IOS_SIM("iosSim", listOf(
        "-P${SkikoGradleProperties.AWT_ENABLED}=false",
        "-P${SkikoGradleProperties.NATIVE_IOS_SIMULATOR_ARM64}=true",
    )),
    MACOS("macos", listOf("-P${SkikoGradleProperties.AWT_ENABLED}=true")),
    WINDOWS("windows", listOf("-P${SkikoGradleProperties.AWT_ENABLED}=true")),
    LINUX("linux", listOf("-P${SkikoGradleProperties.AWT_ENABLED}=true")),
    WASM("wasm", listOf("-P${SkikoGradleProperties.WASM_ENABLED}=true", "-P${SkikoGradleProperties.AWT_ENABLED}=false"));

    fun machines(hostArch: Arch): List<Arch> = when (this) {
        IOS, IOS_SIM -> listOf(Arch.Arm64)
        MACOS -> if (hostArch == Arch.Arm64) listOf(Arch.Arm64, Arch.X64) else listOf(Arch.X64)
        WINDOWS -> listOf(hostArch)
        LINUX -> listOf(hostArch)
        WASM -> listOf(hostArch)
    }

    companion object {
        fun fromString(target: String): SkiaTarget = when (target) {
            "ios" -> IOS
            "iosSim" -> IOS_SIM
            "macos" -> MACOS
            "windows" -> WINDOWS
            "linux" -> LINUX
            "wasm" -> WASM
            else -> throw IllegalArgumentException(
                "Unknown SKIA_TARGET: $target. Valid targets: ios, iosSim, macos, windows, linux, wasm"
            )
        }
    }
}
