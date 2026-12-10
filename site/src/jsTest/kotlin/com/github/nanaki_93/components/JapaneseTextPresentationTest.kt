package com.github.nanaki_93.components

import com.github.nanaki_93.components.widgets.hasPeekableReadings
import com.github.nanaki_93.components.widgets.visibleAids
import com.github.nanaki_93.content.JapaneseText
import com.github.nanaki_93.content.TextSegment
import com.github.nanaki_93.progress.SavePreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JapaneseTextPresentationTest {
    private val segmented = JapaneseText(
        surface = "設計書",
        reading = "せっけいしょ",
        translation = "design document",
        segments = listOf(TextSegment("設計書", "せっけいしょ")),
    )

    private val plainKana = JapaneseText(
        surface = "デプロイ",
        reading = "でぷろい",
        translation = "deploy",
        segments = listOf(TextSegment("デプロイ")),
    )

    @Test
    fun peekableReadingsOnlyActivateWhenRubyOffAndSegmentsHaveReadings() {
        assertTrue(hasPeekableReadings(segmented, showRuby = false, peekable = true))
        assertFalse(hasPeekableReadings(segmented, showRuby = true, peekable = true))
        assertFalse(hasPeekableReadings(segmented, showRuby = false, peekable = false))
        assertFalse(hasPeekableReadings(plainKana, showRuby = false, peekable = true))
    }

    @Test
    fun unresolvedAnswerStimuliNeverExposeAids() {
        val prefs = SavePreferences(showReadings = true, showTranslation = true, showRomaji = true)
        val hidden = visibleAids(segmented, prefs, answerHidden = true)
        assertFalse(hidden.ruby)
        assertNull(hidden.reading)
        assertNull(hidden.meaning)
        assertNull(hidden.romaji)

        val shown = visibleAids(segmented, prefs, answerHidden = false)
        assertTrue(shown.ruby)
        assertEquals("せっけいしょ", shown.reading)
    }
}
