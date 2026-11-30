package com.github.nanaki_93.practice

import com.github.nanaki_93.content.ChoiceExercise
import com.github.nanaki_93.content.JapaneseText
import com.github.nanaki_93.content.KanaReadingAnswer
import com.github.nanaki_93.content.PracticeSet
import com.github.nanaki_93.content.ReadingExercise
import com.github.nanaki_93.content.RomajiReadingAnswer

/**
 * What a practice set teaches, shown before its first question so nothing is asked that was never
 * shown. Read from the set's own answers: no sign, reading or meaning is invented here.
 */
data class StudyCard(val japanese: String, val reading: String?, val romaji: String?, val meaning: String?)

private fun isKanaOnly(text: String): Boolean =
    text.isNotEmpty() && text.all { it in 'ぁ'..'ゖ' || isKatakanaChar(it) || it == 'ー' }

private fun hasJapanese(text: String): Boolean = text.any { it.code >= 0x3040 }

/** One or two signs are a sound; from three on it is a word and its meaning is worth showing. */
private fun wordMeaning(text: JapaneseText): String? = text.translation?.takeIf { text.surface.length > 2 }

fun studyCards(set: PracticeSet): List<StudyCard> = set.exercises.mapNotNull { exercise ->
    when (exercise) {
        // "Which sign is ka?": the right option is the sign to meet.
        is ChoiceExercise -> exercise.options.firstOrNull { it.id == exercise.correctOptionId }?.text
            ?.takeIf { it.romaji != null && isKanaOnly(it.surface) }
            ?.let { StudyCard(it.surface, null, it.romaji, wordMeaning(it)) }
        is ReadingExercise -> {
            val answer = exercise.acceptedAnswers.filterIsInstance<KanaReadingAnswer>().firstOrNull()?.text
            val shown = exercise.stimulus
            when {
                // "What sound is か?": the sign is the question, its first accepted spelling the sound.
                answer == null -> exercise.acceptedAnswers.filterIsInstance<RomajiReadingAnswer>().firstOrNull()
                    ?.takeIf { isKanaOnly(shown.surface) }
                    ?.let { StudyCard(shown.surface, null, it.text, wordMeaning(shown)) }
                // "Read 水": the word on the card, with the reading the set accepts.
                hasJapanese(shown.surface) -> StudyCard(
                    shown.surface, answer.surface.takeIf { it != shown.surface }, answer.romaji,
                    shown.translation ?: answer.translation,
                )
                // "Write ka in kana": the cue is in Latin letters, the sign is the answer.
                answer.romaji != null && isKanaOnly(answer.surface) ->
                    StudyCard(answer.surface, null, answer.romaji, wordMeaning(answer))
                else -> null
            }
        }
        else -> null
    }
}.distinctBy { it.japanese }
