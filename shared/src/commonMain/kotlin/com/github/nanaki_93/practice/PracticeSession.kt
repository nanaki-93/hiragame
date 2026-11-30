package com.github.nanaki_93.practice

import com.github.nanaki_93.content.ChoiceExercise
import com.github.nanaki_93.content.CompletionExercise
import com.github.nanaki_93.content.Exercise
import com.github.nanaki_93.content.KanaReadingAnswer
import com.github.nanaki_93.content.JapaneseText
import com.github.nanaki_93.content.RomajiReadingAnswer
import com.github.nanaki_93.content.PracticeSet
import com.github.nanaki_93.content.ProductionExercise
import com.github.nanaki_93.content.ReadingExercise

/** One entry per authored exercise, in authored order; no randomization or repeated padding. */
data class PlannedExercise(val id: String, val exercise: Exercise)

sealed interface PracticeOutcome {
    val feedback: AuthoredFeedback

    data class Correct(override val feedback: AuthoredFeedback) : PracticeOutcome
    data class Incorrect(override val feedback: AuthoredFeedback) : PracticeOutcome
    data class SelfAssessed(val assessment: Assessment, val response: String, override val feedback: AuthoredFeedback.Production) : PracticeOutcome
    data class Skipped(override val feedback: AuthoredFeedback) : PracticeOutcome
    data class Revealed(override val feedback: AuthoredFeedback) : PracticeOutcome
}

data class OutcomeCounts(
    val correct: Int = 0,
    val incorrect: Int = 0,
    val skipped: Int = 0,
    val revealed: Int = 0,
    val selfAssessed: Int = 0,
) {
    val completed: Int get() = correct + incorrect + skipped + revealed + selfAssessed
}

/** Wrong, revealed and skipped answers are asked again before a run completes. A self-assessment is not. */
val PracticeOutcome?.isMissed: Boolean
    get() = this is PracticeOutcome.Incorrect || this is PracticeOutcome.Revealed || this is PracticeOutcome.Skipped

sealed interface SessionView {
    /**
     * `again` marks the second look that follows the last question: a missed item is asked once more,
     * and keeps its earlier outcome until the new answer replaces it.
     */
    data class Prompt(val index: Int, val validation: InvalidReason? = null, val again: Boolean = false) : SessionView
    data class Feedback(val index: Int, val again: Boolean = false) : SessionView
    /** A resolved item; returnTo is the unchanged active frontier or completion. */
    data class Review(val index: Int, val returnTo: SessionView) : SessionView
    data object Complete : SessionView
    data object Left : SessionView
}

/** An expected identity and revision are captured with each UI action, not read at dispatch time. */
sealed interface PracticeCommand {
    val sessionId: Long
    val revision: Long

    data class Submit(override val sessionId: Long, override val revision: Long, val answer: PracticeAnswer) : PracticeCommand
    data class Skip(override val sessionId: Long, override val revision: Long) : PracticeCommand
    data class Reveal(override val sessionId: Long, override val revision: Long) : PracticeCommand
    data class Continue(override val sessionId: Long, override val revision: Long) : PracticeCommand
    data class Retry(override val sessionId: Long, override val revision: Long) : PracticeCommand
    data class Previous(override val sessionId: Long, override val revision: Long) : PracticeCommand
    data class Next(override val sessionId: Long, override val revision: Long) : PracticeCommand
    data class Return(override val sessionId: Long, override val revision: Long) : PracticeCommand
    /** IDs must increase across restarts, so no callback from any prior session can match. */
    data class Restart(override val sessionId: Long, override val revision: Long, val newSessionId: Long) : PracticeCommand
    data class Leave(override val sessionId: Long, override val revision: Long) : PracticeCommand
}

/** Snapshots copy their collections so a caller cannot modify an active plan or outcome slots. */
class PracticeSession private constructor(
    val id: Long,
    val revision: Long,
    val setId: String,
    private val orderedPlan: List<PlannedExercise>,
    private val slots: List<PracticeOutcome?>,
    val view: SessionView,
    /** Items asked a second time in this runtime session. Not saved: a resumed run starts it empty. */
    val askedAgain: Set<Int> = emptySet(),
) {
    val plan: List<PlannedExercise> get() = orderedPlan.map { it.copy(exercise = it.exercise.snapshot()) }
    val outcomes: List<PracticeOutcome?> get() = slots.map { it?.snapshot() }
    /** In plan order. Empty once every graded answer is right, which is what lets the run complete. */
    val missedIndices: List<Int> get() = slots.indices.filter { slots[it].isMissed }
    val isComplete: Boolean get() = view == SessionView.Complete ||
        (view is SessionView.Review && view.returnTo == SessionView.Complete)
    val counts: OutcomeCounts get() {
        var counts = OutcomeCounts()
        for (outcome in slots) counts = when (outcome) {
            is PracticeOutcome.Correct -> counts.copy(correct = counts.correct + 1)
            is PracticeOutcome.Incorrect -> counts.copy(incorrect = counts.incorrect + 1)
            is PracticeOutcome.Skipped -> counts.copy(skipped = counts.skipped + 1)
            is PracticeOutcome.Revealed -> counts.copy(revealed = counts.revealed + 1)
            is PracticeOutcome.SelfAssessed -> counts.copy(selfAssessed = counts.selfAssessed + 1)
            null -> counts
        }
        return counts
    }

    internal fun transition(command: PracticeCommand): PracticeSession {
        if (command.sessionId != id || command.revision != revision || view == SessionView.Left) return this
        if (command is PracticeCommand.Leave) return updated(view = SessionView.Left)
        if (command is PracticeCommand.Restart) return if (command.newSessionId > id) {
            PracticeSession(command.newSessionId, 0, setId, orderedPlan, List(orderedPlan.size) { null }, SessionView.Prompt(0))
        } else this
        return when (val current = view) {
            // The second look only answers and moves on: no retry in place, no looking back.
            is SessionView.Prompt -> if (current.again) when (command) {
                is PracticeCommand.Submit -> when (val result = evaluate(orderedPlan[current.index].exercise, command.answer)) {
                    is EvaluationResult.Invalid -> updated(view = current.copy(validation = result.reason))
                    is EvaluationResult.Objective -> answerAgain(
                        current.index,
                        if (result.correct) PracticeOutcome.Correct(result.feedback) else PracticeOutcome.Incorrect(result.feedback),
                    )
                    is EvaluationResult.SelfAssessed -> answerAgain(
                        current.index, PracticeOutcome.SelfAssessed(result.assessment, result.response, result.feedback),
                    )
                }
                is PracticeCommand.Skip -> answerAgain(current.index, PracticeOutcome.Skipped(authoredFeedback(orderedPlan[current.index].exercise)))
                is PracticeCommand.Reveal -> answerAgain(current.index, PracticeOutcome.Revealed(authoredFeedback(orderedPlan[current.index].exercise)))
                else -> this
            } else when (command) {
                is PracticeCommand.Submit -> when (val result = evaluate(orderedPlan[current.index].exercise, command.answer)) {
                    is EvaluationResult.Invalid -> updated(view = current.copy(validation = result.reason))
                    is EvaluationResult.Objective -> resolve(
                        current.index,
                        if (result.correct) PracticeOutcome.Correct(result.feedback) else PracticeOutcome.Incorrect(result.feedback),
                    )
                    is EvaluationResult.SelfAssessed -> resolve(
                        current.index, PracticeOutcome.SelfAssessed(result.assessment, result.response, result.feedback),
                    )
                }
                is PracticeCommand.Skip -> resolve(current.index, PracticeOutcome.Skipped(authoredFeedback(orderedPlan[current.index].exercise)))
                is PracticeCommand.Reveal -> resolve(current.index, PracticeOutcome.Revealed(authoredFeedback(orderedPlan[current.index].exercise)))
                is PracticeCommand.Previous -> if (current.index > 0) review(current.index - 1, current) else this
                else -> this
            }
            is SessionView.Feedback -> if (current.again) when (command) {
                is PracticeCommand.Continue -> askNextMissed(after = current.index)
                else -> this
            } else when (command) {
                is PracticeCommand.Continue ->
                    if (current.index + 1 < orderedPlan.size) updated(view = SessionView.Prompt(current.index + 1))
                    else askNextMissed(after = null)
                is PracticeCommand.Retry -> updated(
                    slots = slots.toMutableList().also { it[current.index] = null },
                    view = SessionView.Prompt(current.index),
                )
                is PracticeCommand.Previous -> if (current.index > 0) review(current.index - 1, current) else this
                else -> this
            }
            is SessionView.Review -> when (command) {
                is PracticeCommand.Previous -> if (current.index > 0) review(current.index - 1, current.returnTo) else this
                is PracticeCommand.Next -> {
                    val frontier = when (val target = current.returnTo) {
                        is SessionView.Prompt -> target.index
                        is SessionView.Feedback -> target.index
                        SessionView.Complete -> orderedPlan.size
                        else -> error("Review must return to a frontier")
                    }
                    if (current.index + 1 < frontier) review(current.index + 1, current.returnTo)
                    else updated(view = current.returnTo)
                }
                is PracticeCommand.Return -> updated(view = current.returnTo)
                else -> this
            }
            SessionView.Complete -> if (command is PracticeCommand.Previous) review(orderedPlan.lastIndex, SessionView.Complete) else this
            SessionView.Left -> this
        }
    }

    private fun review(index: Int, returnTo: SessionView): PracticeSession {
        check(slots[index] != null) { "Cannot review an unresolved item" }
        return updated(view = SessionView.Review(index, returnTo))
    }

    private fun resolve(index: Int, outcome: PracticeOutcome): PracticeSession {
        check(slots[index] == null) { "Current prompt is already resolved" }
        return updated(slots = slots.toMutableList().also { it[index] = outcome }, view = SessionView.Feedback(index))
    }

    /** After the last question, and after each second look: the next missed item in plan order, else done. */
    private fun askNextMissed(after: Int?): PracticeSession {
        val missed = missedIndices
        val next = (if (after == null) null else missed.firstOrNull { it > after }) ?: missed.firstOrNull()
            ?: return updated(view = SessionView.Complete)
        return updated(view = SessionView.Prompt(next, again = true), askedAgain = askedAgain + next)
    }

    private fun answerAgain(index: Int, outcome: PracticeOutcome): PracticeSession {
        check(slots[index].isMissed) { "Only a missed item is asked again" }
        return updated(slots = slots.toMutableList().also { it[index] = outcome }, view = SessionView.Feedback(index, again = true))
    }

    private fun updated(
        slots: List<PracticeOutcome?> = this.slots, view: SessionView, askedAgain: Set<Int> = this.askedAgain,
    ): PracticeSession = PracticeSession(id, revision + 1, setId, orderedPlan, slots.toList(), view, askedAgain.toSet())

    companion object {
        internal fun create(id: Long, setId: String, exercises: List<Exercise>): PracticeSession = PracticeSession(
            id, 0, setId, exercises.map { PlannedExercise(it.id, it.snapshot()) }, List(exercises.size) { null }, SessionView.Prompt(0),
        )

        /** Called only after checkpoint validation and content compatibility checks. */
        internal fun restore(
            id: Long, setId: String, exercises: List<Exercise>, outcomes: List<PracticeOutcome?>, view: SessionView,
        ): PracticeSession = PracticeSession(
            id, 0, setId, exercises.map { PlannedExercise(it.id, it.snapshot()) },
            outcomes.map { it?.snapshot() }, view,
        )
    }
}

/** Never expose feedback that aliases a stored exercise or a stored outcome. */
private fun JapaneseText.snapshot(): JapaneseText = copy(segments = segments.toList())

private fun AuthoredFeedback.snapshot(): AuthoredFeedback = when (this) {
    is AuthoredFeedback.Choice -> copy(correctOption = correctOption.copy(text = correctOption.text?.snapshot()))
    is AuthoredFeedback.Reading -> copy(
        stimulus = stimulus.snapshot(),
        acceptedAnswers = acceptedAnswers.map {
            when (it) {
                is ReadingExpectedAnswer.Kana -> it.copy(text = it.text.snapshot())
                is ReadingExpectedAnswer.Romaji -> it.copy()
            }
        },
    )
    is AuthoredFeedback.Completion -> copy(
        acceptedFills = acceptedFills.map { it.snapshot() },
        completedExample = completedExample.snapshot(),
    )
    is AuthoredFeedback.Production -> copy(
        examples = examples.map { it.copy(text = it.text.snapshot()) },
        criteria = criteria.map { it.copy() },
    )
}

private fun PracticeOutcome.snapshot(): PracticeOutcome = when (this) {
    is PracticeOutcome.Correct -> copy(feedback = feedback.snapshot())
    is PracticeOutcome.Incorrect -> copy(feedback = feedback.snapshot())
    is PracticeOutcome.Skipped -> copy(feedback = feedback.snapshot())
    is PracticeOutcome.Revealed -> copy(feedback = feedback.snapshot())
    is PracticeOutcome.SelfAssessed -> copy(feedback = feedback.snapshot() as AuthoredFeedback.Production)
}

/** Detach the authored exercise collections from the catalog's list instances. */
private fun Exercise.snapshot(): Exercise = when (this) {
    is ChoiceExercise -> copy(options = options.map { it.copy(text = it.text?.copy(segments = it.text.segments.toList())) })
    is ReadingExercise -> copy(
        stimulus = stimulus.copy(segments = stimulus.segments.toList()),
        acceptedAnswers = acceptedAnswers.map {
            when (it) {
                is KanaReadingAnswer -> it.copy(text = it.text.copy(segments = it.text.segments.toList()))
                is RomajiReadingAnswer -> it.copy()
            }
        },
    )
    is CompletionExercise -> copy(
        acceptedAnswers = acceptedAnswers.map { it.copy(segments = it.segments.toList()) },
        expectedCompletedExample = expectedCompletedExample.copy(segments = expectedCompletedExample.segments.toList()),
    )
    is ProductionExercise -> copy(exampleResponses = exampleResponses.map { it.copy(segments = it.segments.toList()) }, criteria = criteria.toList())
}

fun startSession(sessionId: Long, practiceSet: PracticeSet, limit: Int = 10): PracticeSession {
    require(limit in 1..10) { "Session limit must be 1 through 10" }
    val exercises = practiceSet.exercises.toList()
    require(exercises.isNotEmpty()) { "Cannot start an empty practice set" }
    require(exercises.map { it.id }.toSet().size == exercises.size) { "Duplicate exercise IDs in practice set" }
    return PracticeSession.create(sessionId, practiceSet.id, exercises.take(limit))
}

fun reduce(state: PracticeSession, command: PracticeCommand): PracticeSession = state.transition(command)
