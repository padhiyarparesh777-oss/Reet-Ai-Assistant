package com.reet.assistant

import com.reet.assistant.data.AppPreferences
import com.reet.assistant.voice.WakeWordMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WakeWordMatcherTest {
    @Test
    fun matchesHelloReetWithAndWithoutCommand() {
        val solo = WakeWordMatcher.match("Hello Reet", AppPreferences.DEFAULT_WAKE_PHRASES)
        assertNotNull(solo)
        assertEquals("hello reet", solo?.matchedPhrase)
        assertEquals("", solo?.trailingCommand)

        val withCmd = WakeWordMatcher.match(
            "Hello Reet, flashlight on kar do",
            AppPreferences.DEFAULT_WAKE_PHRASES,
        )
        assertNotNull(withCmd)
        assertEquals("hello reet", withCmd?.matchedPhrase)
        assertEquals("flashlight on kar do", withCmd?.trailingCommand)
    }

    @Test
    fun matchesStandaloneReetWithCommand() {
        val result = WakeWordMatcher.match(
            "Reet aaj ka weather batao",
            AppPreferences.DEFAULT_WAKE_PHRASES,
        )
        assertNotNull(result)
        assertEquals("reet", result?.matchedPhrase)
        assertEquals("aaj ka weather batao", result?.trailingCommand)
    }

    @Test
    fun avoidsFalsePositiveInsideWordsAndStandaloneRead() {
        assertNull(
            WakeWordMatcher.match(
                "Good greeting friend I want to read a book",
                AppPreferences.DEFAULT_WAKE_PHRASES,
                smartPhonetic = true,
            )
        )
    }

    @Test
    fun supportsSmartAccentMatchAndNBestAlternatives() {
        val phonetic = WakeWordMatcher.findBestMatch(
            alternatives = listOf("something else", "hello read check my battery"),
            rawPhrases = AppPreferences.DEFAULT_WAKE_PHRASES,
            smartPhonetic = true,
        )
        assertNotNull(phonetic)
        assertEquals("check my battery", phonetic?.trailingCommand)
    }

    @Test
    fun ignoresPhoneticAliasWhenFollowedByOrdinaryWords() {
        // "hello read" is a phonetic alias for "hello reet", but "read the news" is
        // normal speech and must not trigger wake word.
        assertNull(
            WakeWordMatcher.match(
                "Hey read the news",
                AppPreferences.DEFAULT_WAKE_PHRASES,
                smartPhonetic = true,
            )
        )
        assertNull(
            WakeWordMatcher.match(
                "Hello read a book for me",
                AppPreferences.DEFAULT_WAKE_PHRASES,
                smartPhonetic = true,
            )
        )
    }
}
