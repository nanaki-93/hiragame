package com.github.nanaki_93.practice

import com.github.nanaki_93.components.widgets.defaultKanaPadOpen
import com.github.nanaki_93.components.widgets.KanaEdit
import kotlin.test.assertEquals
import com.github.nanaki_93.components.widgets.answerScroll
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KanaInputMobileTest {
    @Test fun keyboardResizeKeepsTheAnswerAboveTheVisibleKeys() {
        assertEquals(0.0, answerScroll(100.0, 450.0, 68.0, 700.0))
        assertEquals(200.0, answerScroll(300.0, 600.0, 68.0, 400.0))
        assertEquals(232.0, answerScroll(300.0, 950.0, 68.0, 400.0))
        assertEquals(-42.0, answerScroll(26.0, 340.0, 68.0, 400.0))
    }

    @Test fun insertsAtTheCaretAndReplacesOnlyTheSelectedText() {
        assertEquals(KanaEdit("かきこ", 2), KanaEdit("かこ", 1).insert("き", 200))
        assertEquals(KanaEdit("あきゃこ", 3), KanaEdit("あいこ", 1, 2).insert("きゃ", 4))
        val full = KanaEdit("あこ", 1)
        assertEquals(full, full.insert("きゃ", 3), "Do not truncate the suffix or split a compound sign")
        assertEquals(KanaEdit("かこ", 1), KanaEdit("かきくこ", 1, 3).delete())
        assertEquals(KanaEdit("かこ", 1), KanaEdit("かきこ", 2).delete())
        assertEquals(KanaEdit("あ", 0), KanaEdit("あ", 0).delete())
    }

    @Test fun caretMovementAndDeletionKeepSupplementaryCharactersIntact() {
        val emoji = KanaEdit("あ🙂い", 1)
        assertEquals(emoji.copy(start = 3, end = 3), emoji.move(true))
        assertEquals(emoji, emoji.move(true).move(false))
        assertEquals(KanaEdit("あい", 1), emoji.move(true).delete())
        assertEquals(KanaEdit("かい", 0), KanaEdit("かい", 0, 1).move(false))
    }

    @Test fun transformsAndRomajiPreserveTheSuffixAndCaret() {
        assertEquals(KanaEdit("がこ", 1), KanaEdit("かこ", 1).modify(::toggleDakuten))
        assertEquals(KanaEdit("かきこ", 2), KanaEdit("かkiこ", 3).convert(KanaScript.HIRAGANA))
        assertEquals(KanaEdit("カ\nコ", 1), KanaEdit("ka\nコ", 2).convert(KanaScript.KATAKANA))
    }

    @Test
    fun kanaPadCollapsesOnPhoneWidthsAndOpensOnDesktop() {
        assertFalse(defaultKanaPadOpen(390))
        assertFalse(defaultKanaPadOpen(640))
        assertTrue(defaultKanaPadOpen(641))
        assertTrue(defaultKanaPadOpen(1024))
    }
}
