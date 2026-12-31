package org.jetbrains.skiko.benchmarks

/**
 * Lazily created benchmark inputs that live across iterations of a [BenchmarkCase].
 *
 * The value is created on the first [get] (usually during warmups, so it is excluded from
 * [BenchmarkMode.SIMPLE] timings and included in [BenchmarkMode.STARTUP]) and released by [close],
 * which should be called from [BenchmarkCase.tearDown]. [close] is idempotent; a subsequent [get]
 * creates a fresh value.
 */
internal class BenchmarkFixture<T : Any>(
    private val create: () -> T,
    private val release: (T) -> Unit,
) {
    private var value: T? = null

    fun get(): T = value ?: create().also { value = it }

    fun close() {
        val current = value ?: return
        value = null
        release(current)
    }
}
