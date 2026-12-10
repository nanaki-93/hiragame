package com.github.nanaki_93.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BrowserAudioPortTest {
    @Test
    fun returnsNullWhenEmptyOrNoJapaneseVoice() {
        assertNull(selectJapaneseVoiceIndex(emptyList()))
        assertNull(
            selectJapaneseVoiceIndex(
                listOf(
                    SpeechVoiceCandidate(0, "Samantha", "en-US", localService = true, isDefault = true),
                    SpeechVoiceCandidate(1, "Alice", "it-IT", localService = true, isDefault = false),
                ),
            ),
        )
    }

    @Test
    fun acceptsUnderscoreLocaleTags() {
        val index = selectJapaneseVoiceIndex(
            listOf(
                SpeechVoiceCandidate(0, "Samantha", "en_US", localService = true, isDefault = true),
                SpeechVoiceCandidate(1, "Kyoko", "ja_JP", localService = true, isDefault = false),
            ),
        )
        assertEquals(1, index)
    }

    @Test
    fun prefersNaturalLocalJapaneseVoiceOverNoveltyVoices() {
        val index = selectJapaneseVoiceIndex(
            listOf(
                SpeechVoiceCandidate(0, "Eddy (Japanese (Japan))", "ja-JP", localService = true, isDefault = false),
                SpeechVoiceCandidate(1, "Grandma (Japanese (Japan))", "ja-JP", localService = true, isDefault = false),
                SpeechVoiceCandidate(2, "Kyoko", "ja-JP", localService = true, isDefault = false),
            ),
        )
        assertEquals(2, index)
    }

    @Test
    fun prefersLocalAndExactJaJpVoiceOverRemoteOrGeneric() {
        val index = selectJapaneseVoiceIndex(
            listOf(
                SpeechVoiceCandidate(0, "Google 日本語", "ja-JP", localService = false, isDefault = false),
                SpeechVoiceCandidate(1, "Generic Voice", "ja", localService = true, isDefault = false),
                SpeechVoiceCandidate(2, "Hattori", "ja-JP", localService = true, isDefault = false),
            ),
        )
        assertEquals(2, index)
    }
}
