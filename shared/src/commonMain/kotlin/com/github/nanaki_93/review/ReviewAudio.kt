package com.github.nanaki_93.review

import com.github.nanaki_93.content.ChoiceExercise
import com.github.nanaki_93.content.CompletionExercise
import com.github.nanaki_93.content.KanaReadingAnswer
import com.github.nanaki_93.content.ProductionExercise
import com.github.nanaki_93.content.ReadingExercise

/** Extracts the Japanese text to speak for a review card, if any is authored. */
fun reviewCardSpokenJapanese(card: ReviewCard): String? {
    card.phrase?.let { return it.text.surface }
    val raw = when (val exercise = card.exercise) {
        is ChoiceExercise -> exercise.options.firstOrNull { it.id == exercise.correctOptionId }?.text?.surface
        is ReadingExercise -> exercise.acceptedAnswers.filterIsInstance<KanaReadingAnswer>().firstOrNull()?.text?.surface
            ?: exercise.stimulus.surface
        is CompletionExercise -> exercise.expectedCompletedExample.surface
        is ProductionExercise -> exercise.exampleResponses.firstOrNull()?.surface
        null -> null
    }
    return raw?.takeIf { text -> text.any { it.code >= 0x3040 } }
}
