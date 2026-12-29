package com.reet.reetu2.voice

import java.util.concurrent.atomic.AtomicLong

/**
 * Monotonic, thread-safe cancellation gate for in-flight TTS synthesis requests.
 *
 * [begin] invalidates any previous request and returns a fresh token.
 * [cancel] invalidates the current token so a pending synthesis that was
 * stopped can never start playback afterwards.
 */
class SpeechRequestGate {
    private val generation = AtomicLong(0L)

    fun begin(): Long = generation.incrementAndGet()

    fun cancel() {
        generation.incrementAndGet()
    }

    fun isCurrent(token: Long): Boolean = generation.get() == token
}
