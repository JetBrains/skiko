plugins {
    id("com.android.application")
}

repositories {
    mavenLocal()
    google()
    mavenCentral()
}

val skikoVersion: String = providers.gradleProperty("skiko.version").get()
val skikoModules = listOf("skiko", "skiko-ganesh", "skiko-platform", "skiko-skottie")
val androidAbis = mapOf("arm64" to "arm64-v8a", "x64" to "x86_64")

// Skiko publishes each ABI's shared libraries at the root of runtime JARs.
val jniDir = layout.buildDirectory.dir("generated/skiko/jniLibs")
val unpackSkiko by tasks.registering(Sync::class) {
    into(jniDir)
}

for ((arch, abi) in androidAbis) {
    val runtime = configurations.create("skikoRuntime-$arch") {
        isCanBeConsumed = false
        isTransitive = false
    }
    for (module in skikoModules) {
        dependencies.add(runtime.name, "org.jetbrains.skiko:$module-android-runtime-$arch:$skikoVersion")
    }
    unpackSkiko.configure {
        into(abi) {
            from(runtime.elements.map { files -> files.map { zipTree(it) } })
            include("*.so")
        }
    }
}

tasks.named("preBuild") {
    dependsOn(unpackSkiko)
}

android {
    namespace = "org.jetbrains.skiko.sample.extensions"
    compileSdk = 35

    defaultConfig {
        minSdk = 27
        targetSdk = 35
    }

    sourceSets["main"].apply {
        kotlin.srcDir(rootProject.file("src/commonMain/kotlin"))
        jniLibs.srcDir(jniDir.get().asFile)
    }
}

dependencies {
    for (module in skikoModules) {
        implementation("org.jetbrains.skiko:$module-android:$skikoVersion")
    }
}
