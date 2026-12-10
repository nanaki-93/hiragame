package com.github.nanaki_93.review

import com.github.nanaki_93.content.AnswerRepresentation
import com.github.nanaki_93.content.ChoiceExercise
import com.github.nanaki_93.content.ChoiceOption
import com.github.nanaki_93.content.CompletionExercise
import com.github.nanaki_93.content.JapaneseText
import com.github.nanaki_93.content.KanaReadingAnswer
import com.github.nanaki_93.content.Phrase
import com.github.nanaki_93.content.ProductionExercise
import com.github.nanaki_93.content.ReadingExercise
import com.github.nanaki_93.content.ReviewItem
import com.github.nanaki_93.content.ReviewTargetKind
import com.github.nanaki_93.content.RomajiReadingAnswer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReviewAudioTest {
    private fun jp(surface: String, reading: String = surface, translation: String = "meaning") =
        JapaneseText(surface = surface, reading = reading, translation = translation)

    private fun card(
        kind: ReviewTargetKind = ReviewTargetKind.EXERCISE,
        phrase: Phrase? = null,
        exercise: com.github.nanaki_93.content.Exercise? = null,
    ) = ReviewCard(
        item = ReviewItem("rev-1", kind, "target-1", "Skill", "dir"),
        documentId = "doc-1",
        context = "Context",
        cue = "Cue",
        phrase = phrase,
        exercise = exercise,
    )

    @Test
    fun extractsSpokenJapaneseForAllCardTypes() {
        val phraseCard = card(
            kind = ReviewTargetKind.PHRASE,
            phrase = Phrase("ph-1", jp("確認します。"), "Confirm", "polite"),
        )
        assertEquals("確認します。", reviewCardSpokenJapanese(phraseCard))

        val choiceCard = card(
            exercise = ChoiceExercise(
                id = "ex-1",
                prompt = "Pick",
                options = listOf(
                    ChoiceOption("a", text = jp("はい")),
                    ChoiceOption("b", text = jp("いいえ")),
                ),
                correctOptionId = "b",
                explanation = "No",
            ),
        )
        assertEquals("いいえ", reviewCardSpokenJapanese(choiceCard))

        val readingKanaCard = card(
            exercise = ReadingExercise(
                id = "ex-2",
                prompt = "Read",
                stimulus = jp("設計", "せっけい"),
                answerRepresentation = AnswerRepresentation.KANA,
                acceptedAnswers = listOf(KanaReadingAnswer(jp("せっけい"))),
                explanation = "Design",
            ),
        )
        assertEquals("せっけい", reviewCardSpokenJapanese(readingKanaCard))

        val readingRomajiCard = card(
            exercise = ReadingExercise(
                id = "ex-3",
                prompt = "Read",
                stimulus = jp("あ"),
                answerRepresentation = AnswerRepresentation.ROMAJI,
                acceptedAnswers = listOf(RomajiReadingAnswer("a")),
                explanation = "Vowel a",
            ),
        )
        assertEquals("あ", reviewCardSpokenJapanese(readingRomajiCard))

        val completionCard = card(
            exercise = CompletionExercise(
                id = "ex-4",
                prompt = "Fill",
                template = "{blank}お願いします。",
                acceptedAnswers = listOf(jp("確認")),
                expectedCompletedExample = jp("確認お願いします。"),
                explanation = "Ask politely",
            ),
        )
        assertEquals("確認お願いします。", reviewCardSpokenJapanese(completionCard))

        val productionCard = card(
            exercise = ProductionExercise(
                id = "ex-5",
                prompt = "Say it",
                exampleResponses = listOf(jp("はじめまして。")),
                criteria = listOf("Polite"),
            ),
        )
        assertEquals("はじめまして。", reviewCardSpokenJapanese(productionCard))
    }

    @Test
    fun returnsNullWhenCorrectOptionHasOnlyEnglishLabel() {
        val labelOnly = card(
            exercise = ChoiceExercise(
                id = "ex-6",
                prompt = "Meaning?",
                options = listOf(ChoiceOption("a", label = "Yes"), ChoiceOption("b", label = "No")),
                correctOptionId = "a",
                explanation = "Yes",
            ),
        )
        assertNull(reviewCardSpokenJapanese(labelOnly))
    }
}
