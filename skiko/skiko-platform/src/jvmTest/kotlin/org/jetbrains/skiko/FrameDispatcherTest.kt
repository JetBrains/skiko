package org.jetbrains.skiko

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.Executors

class FrameDispatcherTest {
    private var frameCount = 0

    @Test
    fun shouldNotCallOnFrameAfterTheCreating() = runTest {
        val frameDispatcher = FrameDispatcher(scope = this) {
            frameCount++
        }

        testScheduler.advanceUntilIdle()

        assertEquals(0, frameCount)
        frameDispatcher.cancel()
    }

    @Test
    fun scheduleFrameAfterCreating() = runTest {
        val frameDispatcher = FrameDispatcher(scope = this) {
            frameCount++
        }

        frameDispatcher.scheduleFrame()
        testScheduler.advanceUntilIdle()

        assertEquals(1, frameCount)
        frameDispatcher.cancel()
    }

    @Test
    fun scheduleFrameMultipleTimesAfterCreating() = runTest {
        val frameDispatcher = FrameDispatcher(scope = this) {
            frameCount++
        }

        frameDispatcher.scheduleFrame()
        frameDispatcher.scheduleFrame()
        frameDispatcher.scheduleFrame()
        frameDispatcher.scheduleFrame()
        testScheduler.advanceUntilIdle()

        assertEquals(1, frameCount)
        frameDispatcher.cancel()
    }

    @Test
    fun scheduleFrameSecondTimeAfterFirstOnFrame() = runTest {
        val frameDispatcher = FrameDispatcher(scope = this) {
            frameCount++
        }

        frameDispatcher.scheduleFrame()
        testScheduler.advanceUntilIdle()

        frameDispatcher.scheduleFrame()
        testScheduler.advanceUntilIdle()
        assertEquals(2, frameCount)
        frameDispatcher.cancel()
    }

    @Test
    fun scheduleFrameSecondTimeTwiceAfterFirstOnFrame() = runTest {
        val frameDispatcher = FrameDispatcher(scope = this) {
            frameCount++
        }

        frameDispatcher.scheduleFrame()
        testScheduler.advanceUntilIdle()

        frameDispatcher.scheduleFrame()
        frameDispatcher.scheduleFrame()
        testScheduler.advanceUntilIdle()
        assertEquals(2, frameCount)
        frameDispatcher.cancel()
    }

    @Test
    fun scheduleFrameDuringOnFrame() = runTest {
        lateinit var frameDispatcher: FrameDispatcher
        frameDispatcher = FrameDispatcher(scope = this) {
            frameCount++
            frameDispatcher.scheduleFrame()
        }
        frameDispatcher.scheduleFrame()

        yield()
        assertEquals(1, frameCount)

        yield()
        assertEquals(2, frameCount)

        yield()
        assertEquals(3, frameCount)

        yield()
        assertEquals(4, frameCount)
        frameDispatcher.cancel()
    }

    @Test
    fun scheduleFrameMultipleTimesDuringOnFrame() = runTest {
        lateinit var frameDispatcher: FrameDispatcher
        frameDispatcher = FrameDispatcher(scope = this) {
            frameCount++
            frameDispatcher.scheduleFrame()
            frameDispatcher.scheduleFrame()
            frameDispatcher.scheduleFrame()
        }
        frameDispatcher.scheduleFrame()

        yield()
        assertEquals(1, frameCount)

        yield()
        assertEquals(2, frameCount)

        yield()
        assertEquals(3, frameCount)

        yield()
        assertEquals(4, frameCount)
        frameDispatcher.cancel()
    }

    @Test
    fun cancelCoroutineScope() = runTest {
        lateinit var frameDispatcher: FrameDispatcher
        val scope = CoroutineScope(coroutineContext + Job())
        frameDispatcher = FrameDispatcher(scope) {
            frameCount++
            frameDispatcher.scheduleFrame()
        }
        frameDispatcher.scheduleFrame()

        yield()
        assertEquals(1, frameCount)

        yield()
        assertEquals(2, frameCount)

        yield()
        assertEquals(3, frameCount)

        scope.cancel()
        yield()
        assertEquals(3, frameCount)

        testScheduler.advanceUntilIdle()
        assertEquals(3, frameCount)
    }

    @Test
    fun performTasksScheduledInTheFrameAfterTheFrame() {
        val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val history = mutableListOf<String>()

        runBlocking(dispatcher) {
            val job = launch {
                val scope = this

                lateinit var frameDispatcher: FrameDispatcher
                frameDispatcher = FrameDispatcher(scope = scope) {
                    history.add("frame$frameCount")
                    if (frameCount == 0) {
                        scope.launch {
                            history.add("task")
                        }
                        frameDispatcher.scheduleFrame()
                    }
                    frameCount++
                }
                frameDispatcher.scheduleFrame()
            }

            repeat(20) {
                yield()
            }

            job.cancel()
        }

        assertEquals(listOf("frame0", "task", "frame1"), history)
    }
}
