import java.io.File

fun findBenchmarkProjectDir(): File {
    val current = File(".").canonicalFile
    if (current.resolve("build.gradle.kts").exists() && current.name == "SkikoBenchmarks") {
        return current
    }

    val fromRepoRoot = current.resolve("benchmarks/SkikoBenchmarks")
    if (fromRepoRoot.resolve("build.gradle.kts").exists()) {
        return fromRepoRoot.canonicalFile
    }

    val fromScriptParent = File("benchmarks/SkikoBenchmarks").canonicalFile
    if (fromScriptParent.resolve("build.gradle.kts").exists()) {
        return fromScriptParent
    }

    throw IllegalStateException("Cannot locate benchmarks/SkikoBenchmarks project")
}

fun formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    return "%.1f MB".format(mb)
}
