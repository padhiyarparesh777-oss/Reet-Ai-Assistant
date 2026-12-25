package com.reet.reetu2.voice

/**
 * Monotonic cancellation gate for in-flight TTS synthesis requests.
 *
 * [begin] invalidates any previous request and returns a fresh token.
 * [cancel] invalidates the current token so a pending synthesis that was
 * stopped can never start playback afterwards.
 */
class SpeechRequestGate {
    private var generation = 0L

    fun begin(): Long = ++generation

    fun cancel() {
        generation++
    }

    fun isCurrent(token: Long): Boolean = token == generation
}
