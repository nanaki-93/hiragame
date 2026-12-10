package com.github.nanaki_93.content

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PocketPhrasebookTest {
    @Test
    fun phrasebookCoversEveryCategoryWithUniqueIdsAndFields() {
        val phrases = PocketPhrasebook.phrases
        assertTrue(phrases.size >= 30)
        assertEquals(phrases.size, phrases.map { it.id }.toSet().size)
        for (category in PocketCategory.entries) {
            assertTrue(phrases.any { it.category == category }, "Missing category: $category")
        }
        for (phrase in phrases) {
            assertTrue(phrase.surface.isNotBlank())
            assertTrue(phrase.reading.isNotBlank())
            assertTrue(phrase.romaji.isNotBlank())
            assertTrue(phrase.meaning.isNotBlank())
            assertTrue(phrase.tip.isNotBlank())
        }
    }

    @Test
    fun filterMatchesCategoryAndSearchQueryAcrossJapaneseRomajiAndEnglish() {
        val slack = PocketPhrasebook.filter(PocketCategory.SLACK_PR, "")
        assertTrue(slack.isNotEmpty())
        assertTrue(slack.all { it.category == PocketCategory.SLACK_PR })

        val suica = PocketPhrasebook.filter(null, "suica")
        assertTrue(suica.any { it.id == "pk-konbini-ic-card" })

        val japanese = PocketPhrasebook.filter(null, "乗り換え")
        assertTrue(japanese.any { it.id == "pk-train-transfer" })
    }
}
