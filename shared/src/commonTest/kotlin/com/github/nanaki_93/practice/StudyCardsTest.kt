package com.github.nanaki_93.practice

import com.github.nanaki_93.content.AnswerRepresentation
import com.github.nanaki_93.content.ChoiceExercise
import com.github.nanaki_93.content.ChoiceOption
import com.github.nanaki_93.content.Exercise
import com.github.nanaki_93.content.JapaneseText
import com.github.nanaki_93.content.KanaReadingAnswer
import com.github.nanaki_93.content.PracticeSet
import com.github.nanaki_93.content.ProductionExercise
import com.github.nanaki_93.content.ReadingExercise
import com.github.nanaki_93.content.ReviewMetadata
import com.github.nanaki_93.content.ReviewStatus
import com.github.nanaki_93.content.ReviewerType
import com.github.nanaki_93.content.RightsStatus
import com.github.nanaki_93.content.RomajiReadingAnswer
import kotlin.test.Test
import kotlin.test.assertEquals

class StudyCardsTest {
    private fun kana(surface: String, romaji: String?) =
        if (surface.length == 1) JapaneseText(surface, surface, gloss = "Sign", romaji = romaji)
        else JapaneseText(surface, surface, translation = "meaning of $surface", romaji = romaji)

    private fun set(vararg exercises: Exercise) = PracticeSet(
        1, 1, "set", "kana-foundations", "Set", "Description",
        review = ReviewMetadata(ReviewStatus.REVIEWED, ReviewerType.AGENT, "2026-11-30", "note.md", "Test", RightsStatus.PUBLISHABLE, "Test"),
        exercises = exercises.toList(),
    )

    private fun findSign(id: String, correct: JapaneseText, vararg others: JapaneseText) = ChoiceExercise(
        id, "Which sign?",
        listOf(ChoiceOption("$id-right", text = correct)) + others.mapIndexed { i, text -> ChoiceOption("$id-$i", text = text) },
        "$id-right", "Explanation",
    )

    private fun write(id: String, cue: String, answer: JapaneseText) = ReadingExercise(
        id, "Write it", JapaneseText(cue, cue, translation = "cue"), AnswerRepresentation.KANA,
        listOf(KanaReadingAnswer(answer)), "Explanation",
    )

    @Test fun signsComeFromTheRightOptionsAndTheKanaAnswersInOrderWithoutRepeats() {
        val a = kana("あ", "a"); val i = kana("い", "i"); val kya = kana("きゃ", "kya")
        val cards = studyCards(set(
            findSign("one", a, i), findSign("two", i, a), write("three", "kya", kya), write("four", "a", a),
        ))
        assertEquals(listOf(
            StudyCard("あ", null, "a", null), StudyCard("い", null, "i", null), StudyCard("きゃ", null, "kya", null),
        ), cards)
    }

    @Test fun wordsShowTheirReadingAndMeaningAndSignsNeverGetAnInventedOne() {
        val water = JapaneseText("水", "みず", translation = "water")
        val read = ReadingExercise(
            "read", "Read it", water, AnswerRepresentation.KANA,
            listOf(KanaReadingAnswer(JapaneseText("みず", "みず", translation = "water", romaji = "mizu"))), "Explanation",
        )
        val coat = JapaneseText("コート", "コート", translation = "coat", romaji = "kooto")
        assertEquals(listOf(
            StudyCard("水", "みず", "mizu", "water"), StudyCard("コート", null, "kooto", "coat"),
        ), studyCards(set(read, write("coat", "kooto — coat", coat))))
    }

    private fun sound(id: String, shown: JapaneseText, vararg accepted: String) = ReadingExercise(
        id, "What sound?", shown, AnswerRepresentation.ROMAJI, accepted.map(::RomajiReadingAnswer), "Explanation",
    )

    @Test fun readTheSignSetsShowEachSignWithItsFirstAcceptedSpelling() {
        val cards = studyCards(set(
            sound("one", kana("し", null), "shi", "si"), sound("two", kana("じゃ", null), "ja", "jya", "zya"),
            sound("three", kana("し", null), "shi"),
        ))
        assertEquals(listOf(StudyCard("し", null, "shi", null), StudyCard("じゃ", null, "ja", null)), cards)
    }

    @Test fun exercisesThatTeachNoSignOrWordGiveNoCard() {
        val unlabelled = findSign("plain", kana("あ", null), kana("い", "i")) // no authored romaji: nothing to show
        val labels = ChoiceExercise("labels", "Which?", listOf(ChoiceOption("x", label = "A"), ChoiceOption("y", label = "B")), "x", "E")
        // A word in kanji read in letters: the letters alone are not a reading to put on a card.
        val toRomaji = sound("romaji", JapaneseText("水", "みず", translation = "water"), "mizu")
        val speak = ProductionExercise("say", "Say it", listOf(JapaneseText("はい", "はい", translation = "yes")), listOf("Polite"))
        assertEquals(emptyList(), studyCards(set(unlabelled, labels, toRomaji, speak)))
    }
}
