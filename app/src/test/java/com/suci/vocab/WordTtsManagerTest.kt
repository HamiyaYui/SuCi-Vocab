package com.suci.vocab

import com.suci.vocab.audio.WordTtsManager
import com.suci.vocab.data.prefs.TtsAccent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordTtsManagerTest {

    @Test
    fun buildDictVoiceUrlUsesExpectedAccentTypeAndEncodesSpaces() {
        assertEquals(
            "https://dict.youdao.com/dictvoice?audio=hello&type=2",
            WordTtsManager.buildDictVoiceUrl(" hello ", TtsAccent.US)
        )
        assertEquals(
            "https://dict.youdao.com/dictvoice?audio=hello&type=1",
            WordTtsManager.buildDictVoiceUrl("hello", TtsAccent.UK)
        )
        assertEquals(
            "https://dict.youdao.com/dictvoice?audio=look+up&type=2",
            WordTtsManager.buildDictVoiceUrl("look up", TtsAccent.US)
        )
    }

    @Test
    fun cacheFileNameIsDeterministicAccentSpecificAndPathSafe() {
        val us1 = WordTtsManager.cacheFileName("Resilient", TtsAccent.US)
        val us2 = WordTtsManager.cacheFileName(" resilient ", TtsAccent.US)
        val uk = WordTtsManager.cacheFileName("Resilient", TtsAccent.UK)
        val phrase = WordTtsManager.cacheFileName("a/b:c?d*e \"test\"", TtsAccent.US)

        assertEquals(us1, us2)
        assertNotEquals(us1, uk)
        assertTrue(us1.startsWith("us_resilient_") && us1.endsWith(".mp3"))
        assertTrue(uk.startsWith("uk_resilient_") && uk.endsWith(".mp3"))
        assertFalse(phrase.contains("/"))
        assertFalse(phrase.contains(":"))
        assertFalse(phrase.contains("?"))
        assertFalse(phrase.contains("*"))
        assertFalse(phrase.contains("\""))
        assertTrue(phrase.endsWith(".mp3"))
    }
}
