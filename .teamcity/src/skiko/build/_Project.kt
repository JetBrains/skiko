package skiko.build

import jetbrains.buildServer.configs.kotlin.Project

object Project : Project({
    id("SkikoBuild")
    name = "Build"

    buildType(Android)
    buildType(JvmLinuxArm)
    buildType(JvmLinuxX64)
    buildType(JvmMacArm)
    buildType(JvmMacX64)
    buildType(JvmLinuxArmOnX86)
    buildType(JvmWindowsArm64)
    buildType(JvmWindowsX64)
    buildType(JvmRuntimeAll)
    buildType(Multiplatform)
    buildType(NativeIos)
    buildType(NativeLinux)
    buildType(NativeMac)
    buildType(NativeTvos)
    buildType(Web)
})
