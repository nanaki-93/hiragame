package com.github.nanaki_93.practice

import com.github.nanaki_93.content.AnswerRepresentation
import com.github.nanaki_93.content.ChoiceExercise
import com.github.nanaki_93.content.ChoiceOption
import com.github.nanaki_93.content.CompletionExercise
import com.github.nanaki_93.content.Exercise
import com.github.nanaki_93.content.JapaneseText
import com.github.nanaki_93.content.KanaReadingAnswer
import com.github.nanaki_93.content.ProductionExercise
import com.github.nanaki_93.content.ReadingExercise
import com.github.nanaki_93.content.RomajiReadingAnswer
import com.github.nanaki_93.text.normalizeNfc

/** Inputs are session-local; only the authored exercise determines what can be graded. */
sealed interface PracticeAnswer {
    data class Choice(val optionId: String) : PracticeAnswer
    data class Text(val value: String) : PracticeAnswer
    data class SelfAssessment(val response: String, val assessment: Assessment) : PracticeAnswer
}

enum class Assessment { MET_CRITERIA, NEEDS_PRACTICE }

enum class InvalidReason { BLANK_INPUT, UNKNOWN_CHOICE, WRONG_ANSWER_TYPE }

sealed interface EvaluationResult {
    data class Objective(val correct: Boolean, val feedback: AuthoredFeedback) : EvaluationResult
    /** A learner's judgment, never an automatic correct/incorrect grade. */
    data class SelfAssessed(val response: String, val assessment: Assessment, val feedback: AuthoredFeedback.Production) : EvaluationResult
    data class Invalid(val reason: InvalidReason) : EvaluationResult
}

/** Authored content retained as structured data (including Japanese reading and meaning). */
sealed interface AuthoredFeedback {
    data class Choice(val correctOption: ChoiceOption, val explanation: String) : AuthoredFeedback
    data class Reading(
        val stimulus: JapaneseText,
        val representation: AnswerRepresentation,
        val acceptedAnswers: List<ReadingExpectedAnswer>,
        val explanation: String,
    ) : AuthoredFeedback
    data class Completion(
        val acceptedFills: List<JapaneseText>,
        val completedExample: JapaneseText,
        val explanation: String,
    ) : AuthoredFeedback
    data class Production(
        val examples: List<LabeledExample>,
        val criteria: List<LabeledCriterion>,
    ) : AuthoredFeedback
}

sealed interface ReadingExpectedAnswer {
    data class Kana(val text: JapaneseText) : ReadingExpectedAnswer
    data class Romaji(val text: String) : ReadingExpectedAnswer
}

data class LabeledExample(val label: String, val text: JapaneseText)
data class LabeledCriterion(val label: String, val text: String)

/** Also used by Skip/Reveal: exposing expected content does not assign a grade. */
fun authoredFeedback(exercise: Exercise): AuthoredFeedback = when (exercise) {
    is ChoiceExercise -> AuthoredFeedback.Choice(
        exercise.options.first { it.id == exercise.correctOptionId }, exercise.explanation,
    )
    is ReadingExercise -> AuthoredFeedback.Reading(
        exercise.stimulus, exercise.answerRepresentation,
        exercise.acceptedAnswers.map {
            when (it) {
                is KanaReadingAnswer -> ReadingExpectedAnswer.Kana(it.text)
                is RomajiReadingAnswer -> ReadingExpectedAnswer.Romaji(it.text)
            }
        }, exercise.explanation,
    )
    is CompletionExercise -> AuthoredFeedback.Completion(
        exercise.acceptedAnswers.toList(), exercise.expectedCompletedExample, exercise.explanation,
    )
    is ProductionExercise -> AuthoredFeedback.Production(
        exercise.exampleResponses.map { LabeledExample("Example response", it) },
        exercise.criteria.map { LabeledCriterion("Self-assessment criterion", it) },
    )
}

/**
 * Reading comparison accepts canonical equivalence, never inferred spellings. Two things a learner
 * without a Japanese keyboard does are not spelling mistakes: romaji answers ignore letter case,
 * and a kana answer may be typed in Latin letters (a -> あ, ka -> か), which the romaji table spells out.
 */
internal enum class AnswerNormalization { KANA_READING, ROMAJI_READING, EXACT_FILL }

internal fun normalizeAnswer(value: String, policy: AnswerNormalization): String = when (policy) {
    AnswerNormalization.KANA_READING -> normalizeNfc(value.trim())
    AnswerNormalization.ROMAJI_READING -> normalizeNfc(value.trim()).lowercase()
    AnswerNormalization.EXACT_FILL -> value.trim()
}

private fun isKana(ch: Char): Boolean = ch in '\u3041'..'\u3096' || isKatakanaChar(ch) || ch == 'ー'
private fun isLatinLetter(ch: Char): Boolean = ch in 'a'..'z' || ch in 'A'..'Z'

/** The submitted Latin letters spell exactly this kana answer, in the answer's own script. */
internal fun spellsKanaInLatin(submitted: String, authoredKana: String): Boolean {
    val typed = submitted.trim()
    if (typed.none(::isLatinLetter) || authoredKana.isEmpty() || !authoredKana.all(::isKana)) return false
    val script = if (authoredKana.any(::isKatakanaChar)) KanaScript.KATAKANA else KanaScript.HIRAGANA
    return finalizeRomajiInput(typed, script) == authoredKana
}

/** Why a typed kana answer was wrong when the learner had the right sound. Never changes the grade. */
enum class NearMiss { SMALL_OR_FULL_SIZE, OTHER_SCRIPT }

fun nearMiss(exercise: Exercise, typed: String): NearMiss? {
    val expected = when (exercise) {
        is ReadingExercise -> exercise.acceptedAnswers.filterIsInstance<KanaReadingAnswer>().map { it.text.surface }
        is CompletionExercise -> exercise.acceptedAnswers.map { it.surface }
        else -> emptyList()
    }.map(::normalizeNfc)
    val answer = normalizeNfc(typed.trim())
    if (answer.isEmpty() || answer in expected) return null
    return when {
        expected.any { toFullSizeKana(it) == toFullSizeKana(answer) } -> NearMiss.SMALL_OR_FULL_SIZE
        expected.any { toHiragana(it) == toHiragana(answer) } -> NearMiss.OTHER_SCRIPT
        else -> null
    }
}

fun evaluate(exercise: Exercise, answer: PracticeAnswer): EvaluationResult = when (exercise) {
    is ChoiceExercise -> when (answer) {
        is PracticeAnswer.Choice -> when {
            answer.optionId.isBlank() -> EvaluationResult.Invalid(InvalidReason.BLANK_INPUT)
            exercise.options.none { it.id == answer.optionId } -> EvaluationResult.Invalid(InvalidReason.UNKNOWN_CHOICE)
            else -> EvaluationResult.Objective(answer.optionId == exercise.correctOptionId, authoredFeedback(exercise))
        }
        else -> EvaluationResult.Invalid(InvalidReason.WRONG_ANSWER_TYPE)
    }
    is ReadingExercise -> when (answer) {
        is PracticeAnswer.Text -> when {
            answer.value.isBlank() -> EvaluationResult.Invalid(InvalidReason.BLANK_INPUT)
            else -> {
                val policy = when (exercise.answerRepresentation) {
                    AnswerRepresentation.KANA -> AnswerNormalization.KANA_READING
                    AnswerRepresentation.ROMAJI -> AnswerNormalization.ROMAJI_READING
                }
                val submitted = normalizeAnswer(answer.value, policy)
                EvaluationResult.Objective(exercise.acceptedAnswers.any {
                    val authored = when (it) {
                        is KanaReadingAnswer -> it.text.surface
                        is RomajiReadingAnswer -> it.text
                    }
                    val expected = normalizeAnswer(authored, policy)
                    expected == submitted ||
                        (policy == AnswerNormalization.KANA_READING && spellsKanaInLatin(submitted, expected))
                }, authoredFeedback(exercise))
            }
        }
        else -> EvaluationResult.Invalid(InvalidReason.WRONG_ANSWER_TYPE)
    }
    is CompletionExercise -> when (answer) {
        is PracticeAnswer.Text -> when {
            answer.value.isBlank() -> EvaluationResult.Invalid(InvalidReason.BLANK_INPUT)
            else -> EvaluationResult.Objective(
                exercise.acceptedAnswers.any {
                    val expected = normalizeAnswer(it.surface, AnswerNormalization.EXACT_FILL)
                    val submitted = normalizeAnswer(answer.value, AnswerNormalization.EXACT_FILL)
                    expected == submitted || spellsKanaInLatin(submitted, expected)
                }, authoredFeedback(exercise),
            )
        }
        else -> EvaluationResult.Invalid(InvalidReason.WRONG_ANSWER_TYPE)
    }
    is ProductionExercise -> when (answer) {
        is PracticeAnswer.SelfAssessment -> when {
            answer.response.isBlank() -> EvaluationResult.Invalid(InvalidReason.BLANK_INPUT)
            else -> EvaluationResult.SelfAssessed(
                answer.response.trim(), answer.assessment, authoredFeedback(exercise) as AuthoredFeedback.Production,
            )
        }
        else -> EvaluationResult.Invalid(InvalidReason.WRONG_ANSWER_TYPE)
    }
}
