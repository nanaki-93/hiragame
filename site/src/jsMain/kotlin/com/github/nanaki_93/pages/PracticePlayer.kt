package com.github.nanaki_93.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.github.nanaki_93.audio.AudioSource
import com.github.nanaki_93.audio.AudioState
import com.github.nanaki_93.audio.browserAudio
import com.github.nanaki_93.audio.browserAudioOwner
import com.github.nanaki_93.components.widgets.AuthoredFeedbackContent
import com.github.nanaki_93.components.widgets.FocusStudyHeading
import com.github.nanaki_93.components.widgets.JapaneseAnswerInput
import com.github.nanaki_93.components.widgets.JapanesePassage
import com.github.nanaki_93.components.widgets.JapaneseResponseArea
import com.github.nanaki_93.components.widgets.JapaneseStudyText
import com.github.nanaki_93.components.widgets.JapaneseSubmissionGuard
import com.github.nanaki_93.components.widgets.LearnFirstContent
import com.github.nanaki_93.components.widgets.LocalKanaInputHint
import com.github.nanaki_93.components.widgets.StudyProgress
import com.github.nanaki_93.components.widgets.visibleAids
import com.github.nanaki_93.content.AnswerRepresentation
import com.github.nanaki_93.content.ChoiceExercise
import com.github.nanaki_93.content.CompletionExercise
import com.github.nanaki_93.content.Exercise
import com.github.nanaki_93.content.JapaneseText
import com.github.nanaki_93.content.KanaReadingAnswer
import com.github.nanaki_93.content.PracticeSet
import com.github.nanaki_93.content.ProductionExercise
import com.github.nanaki_93.content.ReadingExercise
import com.github.nanaki_93.content.isScriptTopic
import com.github.nanaki_93.practice.Assessment
import com.github.nanaki_93.practice.AuthoredFeedback
import com.github.nanaki_93.practice.InvalidReason
import com.github.nanaki_93.practice.NearMiss
import com.github.nanaki_93.practice.PracticeAnswer
import com.github.nanaki_93.practice.PracticeCommand
import com.github.nanaki_93.practice.PracticeOutcome
import com.github.nanaki_93.practice.PracticeSession
import com.github.nanaki_93.practice.ReadingExpectedAnswer
import com.github.nanaki_93.practice.SessionView
import com.github.nanaki_93.practice.StudyCard
import com.github.nanaki_93.practice.kanaInputHintFor
import com.github.nanaki_93.practice.isMissed
import com.github.nanaki_93.practice.nearMiss
import com.github.nanaki_93.practice.studyCards
import com.github.nanaki_93.progress.SavePreferences
import kotlinx.browser.document
import kotlinx.browser.window
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.attributes.disabled
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Fieldset
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.Label
import org.jetbrains.compose.web.dom.Legend
import org.jetbrains.compose.web.dom.Li
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.TagElement
import org.jetbrains.compose.web.dom.Text
import org.jetbrains.compose.web.dom.Ul
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event

/** Keep raw drafts local to the prompt. The evaluator, not the UI, judges blank and authored answers. */
internal fun promptAnswer(
    exercise: Exercise, choiceId: String?, draft: String, assessment: Assessment?, exampleRevealed: Boolean,
): PracticeAnswer? = when (exercise) {
    is ChoiceExercise -> PracticeAnswer.Choice(choiceId ?: "")
    is ReadingExercise, is CompletionExercise -> PracticeAnswer.Text(draft)
    // The session reducer accepts typed self-assessments; the prompt must require a prior example reveal.
    is ProductionExercise -> if (exampleRevealed) assessment?.let { PracticeAnswer.SelfAssessment(draft, it) } else null
}

internal fun promptOf(exercise: Exercise): String = when (exercise) {
    is ChoiceExercise -> exercise.prompt
    is ReadingExercise -> exercise.prompt
    is CompletionExercise -> exercise.prompt
    is ProductionExercise -> exercise.prompt
}

/** The one line shown under an answer: how it is read and what it means, never a guess. */
internal fun answerDetail(text: JapaneseText, showRomaji: Boolean, scriptSet: Boolean): String = listOfNotNull(
    text.reading.takeIf { it != text.surface },
    text.romaji.takeIf { showRomaji },
    // In a kana set a one- or two-sign answer is a sound; its authored note only repeats the question.
    text.translation.takeIf { !scriptSet || text.surface.length > 2 },
).joinToString(" · ")

internal fun nearMissMessage(miss: NearMiss): String = when (miss) {
    NearMiss.SMALL_OR_FULL_SIZE ->
        "Right sound, wrong size. Small signs (ぁ, っ, ゃ) only appear inside combinations; here the size is part of the spelling."
    NearMiss.OTHER_SCRIPT -> "Right sound, but in the other script. Switch between あ Hiragana and ア Katakana above the signs."
}

/**
 * The practice screen. It shows what a set teaches before asking, asks one thing at a time,
 * and answers a choice with one click. Every action is a reducer command captured with the
 * rendered session identity and revision, so a second click from the same render cannot advance.
 */
@Composable
internal fun PracticePlayer(
    session: PracticeSession,
    set: PracticeSet?,
    studyAids: SavePreferences,
    send: (PracticeCommand) -> Unit,
) {
    val scriptSet = set != null && isScriptTopic(set.topicId)
    // In a kana set the Latin spelling is the meaning of the sign, not an optional aid.
    val aids = if (scriptSet) studyAids.copy(showRomaji = true) else studyAids
    val cards = remember(set?.id) { set?.let(::studyCards).orEmpty().takeIf { it.size >= 2 }.orEmpty() }
    val hasNotes = set?.grammarNotes?.isNotEmpty() == true
    val untouched = session.view == SessionView.Prompt(0) && session.counts.completed == 0
    var introOpen by remember(session.id) { mutableStateOf(untouched && (hasNotes || cards.isNotEmpty())) }
    // What the learner last answered, kept only to explain the feedback; never saved.
    val answers = remember(session.id) { mutableStateMapOf<String, PracticeAnswer>() }

    Div(attrs = { classes("player-top") }) {
        Div {
            Span(attrs = { classes("eyebrow") }) { Text(if (introOpen) "BEFORE YOU START" else "PRACTICE") }
            H1(attrs = { classes("player-title") }) { Text(set?.title ?: "Practice") }
        }
        Button(attrs = {
            classes("text-link", "player-leave"); attr("type", "button")
            onClick { send(PracticeCommand.Leave(session.id, session.revision)) }
        }) { Text("Leave") }
    }
    if (introOpen && set != null) {
        PracticeIntro(set, cards, aids, session.plan.size) { introOpen = false }
        return
    }
    val counts = session.counts
    val missedNow = session.missedIndices.size
    // Once every question has been asked, the bar shows what is right: a second look fills it up.
    val secondLook = (session.view as? SessionView.Prompt)?.again == true || (session.view as? SessionView.Feedback)?.again == true
    Div(attrs = { classes("session-progress") }) {
        if (secondLook) StudyProgress("Answers right", session.plan.size - missedNow, session.plan.size)
        else StudyProgress("Questions answered", counts.completed, session.plan.size)
    }
    when (val view = session.view) {
        is SessionView.Prompt -> {
            // Two quick key presses come from one render: only the first is an answer, so the
            // answer remembered for the feedback is always the one that was graded.
            val submitted = remember(session.id, session.revision) { booleanArrayOf(false) }
            PracticePrompt(session, view, aids, send) { answer ->
                if (!submitted[0]) {
                    submitted[0] = true
                    answers[session.plan[view.index].id] = answer
                    send(PracticeCommand.Submit(session.id, session.revision, answer))
                }
            }
        }
        is SessionView.Feedback -> PracticeFeedback(session, view.index, aids, scriptSet, answers[session.plan[view.index].id], view.again) {
            // A missed question is not retried on the spot, where the answer is still on screen:
            // it comes back after the last question, and the set is done once each one is right.
            val lastOfFirstPass = !view.again && view.index == session.plan.lastIndex
            val next = when {
                !view.again && !lastOfFirstPass -> "Next"
                missedNow == 0 -> "Finish"
                lastOfFirstPass -> "Go over the $missedNow I missed"
                else -> "Next"
            }
            PlayerButton(next, primary = true, id = "practice-primary") { send(PracticeCommand.Continue(session.id, session.revision)) }
        }
        // Looking back at an answered question changes nothing.
        is SessionView.Review -> PracticeFeedback(session, view.index, aids, scriptSet, answers[session.plan[view.index].id]) {
            PlayerButton("Back to where I was", primary = true, id = "practice-primary") { send(PracticeCommand.Return(session.id, session.revision)) }
        }
        SessionView.Complete -> PracticeComplete(session, aids, scriptSet, send)
        SessionView.Left -> Unit
    }
    if (set != null && session.view !is SessionView.Complete) {
        if (hasNotes) LearnFirstNotesToggle(set, aids)
        else if (cards.isNotEmpty()) TagElement<HTMLElement>("details", applyAttrs = { classes("learn-first") }) {
            TagElement<HTMLElement>("summary", applyAttrs = {}) { Text(if (scriptSet) "Look at the signs again" else "Look at the words again") }
            StudyCardGrid(cards, scriptSet)
        }
    }
}

/** A plain button with an id, so the next step can take focus and Enter moves on. */
@Composable
private fun PlayerButton(text: String, primary: Boolean, id: String? = null, onClick: () -> Unit) {
    val elementId = id
    Button(attrs = {
        attr("type", "button")
        classes("player-btn", if (primary) "player-btn--primary" else "player-btn--quiet")
        if (elementId != null) id(elementId)
        onClick { onClick() }
    }) { Text(text) }
}

@Composable
private fun FocusPrimaryAction(key: Any?) {
    LaunchedEffect(key) { focusKeepingQuestionInView("practice-primary") }
}

/** Moves focus without letting the browser jump the page: the question stays at the top of the view. */
private fun focusKeepingQuestionInView(elementId: String) {
    val target = document.getElementById(elementId) ?: return
    target.asDynamic().focus(js("({ preventScroll: true })"))
    val question = document.querySelector(".exercise-count") ?: document.getElementById("exercise-heading") ?: return
    val top = question.getBoundingClientRect().top
    if (top < 80 || top > window.innerHeight * 0.5) question.asDynamic().scrollIntoView(js("({ block: 'start' })"))
}

@Composable
private fun LearnFirstNotesToggle(set: PracticeSet, studyAids: SavePreferences) {
    TagElement<HTMLElement>("details", applyAttrs = { classes("learn-first") }) {
        TagElement<HTMLElement>("summary", applyAttrs = {}) { Text("Read the notes again") }
        LearnFirstContent(set, studyAids)
    }
}

/** Nothing is asked before it has been shown: the set's signs, words or notes come first. */
@Composable
private fun PracticeIntro(set: PracticeSet, cards: List<StudyCard>, studyAids: SavePreferences, questions: Int, onStart: () -> Unit) {
    FocusStudyHeading("exercise-heading", "intro-${set.id}")
    val scriptSet = isScriptTopic(set.topicId)
    if (set.grammarNotes.isNotEmpty()) {
        H2(attrs = { id("exercise-heading"); attr("tabindex", "-1") }) { Text("Read this first") }
        P { Text("Take two minutes with the notes. The $questions questions that follow only use what is on this page, and the notes stay one click away.") }
        LearnFirstContent(set, studyAids)
    } else {
        H2(attrs = { id("exercise-heading"); attr("tabindex", "-1") }) {
            Text(if (scriptSet) "Meet the ${cards.size} signs" else "Meet the ${cards.size} words")
        }
        P {
            Text(if (scriptSet) "Look at each sign and say its sound out loud. The letters under a sign are how it sounds. Press a card to hear it."
            else "Look at each word, how it is read and what it means. Press a card to hear it.")
        }
        StudyCardGrid(cards, scriptSet)
        P(attrs = { classes("muted") }) {
            Text("No need to memorise them now: the $questions questions that follow do that, and you can look at this page again at any time.")
        }
    }
    Div(attrs = { classes("player-actions") }) {
        PlayerButton("Start the questions", primary = true, id = "practice-primary", onClick = onStart)
    }
}

private val studyCardVoice = Any()

/** Says a sign or word with the device's Japanese voice; [missing] hears whether the device has none. */
private fun sayJapanese(text: String, missing: (Boolean) -> Unit) {
    browserAudio.stop()
    browserAudio.changed = { missing(browserAudio.state == AudioState.UNAVAILABLE || browserAudio.state == AudioState.ERROR) }
    browserAudioOwner = studyCardVoice
    browserAudio.play(AudioSource.Synthetic(text))
}

private fun releaseVoice() {
    if (browserAudioOwner === studyCardVoice) { browserAudio.stop(); browserAudio.changed = {}; browserAudioOwner = null }
}

/** A single sign to read is the whole question, so it is shown large; a word or a cue in letters keeps its size. */
internal fun stimulusClasses(exercise: ReadingExercise): List<String> {
    val shown = exercise.stimulus.surface
    val oneSign = shown.length <= 2 && shown.all { it.code >= 0x3040 }
    return if (oneSign) listOf("exercise-stimulus", "exercise-stimulus--sign") else listOf("exercise-stimulus")
}

/** The sign or word a kana question was about, to say out loud once it is answered. */
internal fun spokenAnswer(exercise: Exercise): String? = when (exercise) {
    is ChoiceExercise -> exercise.options.firstOrNull { it.id == exercise.correctOptionId }?.text?.surface
    is ReadingExercise -> exercise.acceptedAnswers.filterIsInstance<KanaReadingAnswer>().firstOrNull()?.text?.surface
        ?: exercise.stimulus.surface
    else -> null
}?.takeIf { text -> text.any { it.code >= 0x3040 } }

@Composable
private fun HearButton(japanese: String) {
    var voiceMissing by remember(japanese) { mutableStateOf(false) }
    LaunchedEffect(Unit) { js("window.speechSynthesis && window.speechSynthesis.getVoices()") }
    DisposableEffect(japanese) { onDispose { releaseVoice() } }
    Button(attrs = {
        attr("type", "button"); classes("hear-btn")
        attr("aria-label", "Hear $japanese")
        onClick { sayJapanese(japanese) { voiceMissing = it } }
    }) { Text("▶ Hear it") }
    if (voiceMissing) P(attrs = { classes("muted"); attr("role", "status") }) {
        Text("This device has no Japanese voice to play. Everything else works without sound.")
    }
}

/** The cards a learner looks at before and during a set. Pressing one says it with the device's Japanese voice. */
@Composable
private fun StudyCardGrid(cards: List<StudyCard>, scriptSet: Boolean) {
    var voiceMissing by remember { mutableStateOf(false) }
    // Browsers load their voices in the background; asking once makes the first press work.
    LaunchedEffect(Unit) { js("window.speechSynthesis && window.speechSynthesis.getVoices()") }
    DisposableEffect(Unit) { onDispose { releaseVoice() } }
    Div(attrs = { classes("study-cards", if (scriptSet) "study-cards--signs" else "study-cards--words") }) {
        for (card in cards) {
            Button(attrs = {
                attr("type", "button"); classes("study-card")
                attr("aria-label", listOfNotNull(card.japanese, card.reading, card.romaji, card.meaning).joinToString(", ") + ". Press to hear it.")
                onClick { sayJapanese(card.reading ?: card.japanese) { voiceMissing = it } }
            }) {
                Span(attrs = { classes("study-card-sign"); attr("lang", "ja") }) { Text(card.japanese) }
                card.reading?.let { Span(attrs = { classes("study-card-reading"); attr("lang", "ja") }) { Text(it) } }
                card.romaji?.let { Span(attrs = { classes("study-card-romaji") }) { Text(it) } }
                card.meaning?.let { Span(attrs = { classes("study-card-meaning") }) { Text(it) } }
            }
        }
    }
    if (voiceMissing) P(attrs = { classes("muted"); attr("role", "status") }) {
        Text("This device has no Japanese voice to play. Everything else works without sound.")
    }
}

/** The answers of a choice question. Before an answer they are buttons; after it they show what was right. */
@Composable
private fun ChoiceGrid(
    exercise: ChoiceExercise, studyAids: SavePreferences, chosenId: String?, resolved: Boolean, choose: (String) -> Unit,
) {
    val signs = exercise.options.all { (it.text?.surface ?: it.label.orEmpty()).length <= 4 }
    Div(attrs = {
        classes("choice-grid", if (signs) "choice-grid--signs" else "choice-grid--lines")
        attr("role", "group"); attr("aria-label", if (resolved) "The answers" else "Choose an answer")
    }) {
        exercise.options.forEachIndexed { index, option ->
            val right = option.id == exercise.correctOptionId
            Button(attrs = {
                attr("type", "button"); classes("choice-btn")
                if (resolved) {
                    disabled()
                    classes(when {
                        right -> "choice-btn--right"
                        option.id == chosenId -> "choice-btn--wrong"
                        else -> "choice-btn--other"
                    })
                }
                onClick { if (!resolved) choose(option.id) }
            }) {
                Span(attrs = { classes("choice-key"); attr("aria-hidden", "true") }) {
                    Text(if (resolved && right) "✓" else if (resolved && option.id == chosenId) "✗" else "${index + 1}")
                }
                val japanese = option.text
                // Even a checked "show readings" preference cannot identify a choice before resolution.
                if (japanese != null) JapanesePassage(japanese, showRuby = visibleAids(japanese, studyAids, answerHidden = !resolved).ruby)
                else Span { Text(option.label.orEmpty()) }
                if (resolved) Span(attrs = { classes("visually-hidden") }) {
                    Text(if (right) " (right answer)" else if (option.id == chosenId) " (your answer)" else "")
                }
            }
        }
    }
    if (!resolved) ChoiceKeys(exercise.options.size, exercise.id) { index -> choose(exercise.options[index].id) }
}

/** Keys 1, 2, 3… pick an answer, unless the learner is typing in a field. */
@Composable
private fun ChoiceKeys(count: Int, key: Any, choose: (Int) -> Unit) {
    val current by rememberUpdatedState(choose)
    DisposableEffect(key, count) {
        val listener: (Event) -> Unit = listener@{ event ->
            val native = event.asDynamic()
            val tag = (native.target?.tagName as? String)?.lowercase()
            if (tag == "input" || tag == "textarea" || tag == "select") return@listener
            if (native.ctrlKey == true || native.metaKey == true || native.altKey == true || native.repeat == true) return@listener
            val number = (native.key as? String)?.toIntOrNull() ?: return@listener
            if (number in 1..count) { event.preventDefault(); current(number - 1) }
        }
        document.addEventListener("keydown", listener)
        onDispose { document.removeEventListener("keydown", listener) }
    }
}

@Composable
private fun QuestionHeading(session: PracticeSession, index: Int, exercise: Exercise, again: Boolean = false) {
    P(attrs = { classes("exercise-count") }) {
        val left = session.missedIndices.size
        Text(when {
            !again -> "Question ${index + 1} of ${session.plan.size}"
            left == 0 -> "Second look · all right now"
            else -> "Second look · $left left to get right"
        })
    }
    H2(attrs = { id("exercise-heading"); attr("tabindex", "-1"); classes("exercise-prompt") }) { Text(promptOf(exercise)) }
}

@Composable
private fun CompletionTemplate(exercise: CompletionExercise) {
    val parts = exercise.template.split("{blank}")
    P { Span(attrs = { attr("lang", "ja"); classes("practice-japanese"); style { property("overflow-wrap", "anywhere") } }) {
        Text(parts[0]); Text("＿＿＿"); Text(parts[1])
    } }
}

@Composable
private fun PracticePrompt(
    session: PracticeSession, view: SessionView.Prompt, studyAids: SavePreferences,
    send: (PracticeCommand) -> Unit, submit: (PracticeAnswer) -> Unit,
) {
    val exercise = session.plan[view.index].exercise
    val typed = exercise is ReadingExercise || exercise is CompletionExercise
    // A typed question puts the cursor in its field; a choice only moves reading focus to the question.
    if (typed) LaunchedEffect(session.id, exercise.id) { focusKeepingQuestionInView("practice-response") }
    else FocusStudyHeading("exercise-heading", session.id to view.index)
    // This composable leaves composition on feedback; retry or another exercise gets fresh drafts.
    var draft by remember(session.id, exercise.id) { mutableStateOf("") }
    var assessment by remember(session.id, exercise.id) { mutableStateOf<Assessment?>(null) }
    var missingAssessment by remember(session.id, exercise.id) { mutableStateOf(false) }
    var exampleRevealed by remember(session.id, exercise.id) { mutableStateOf(false) }
    val submissionGuard = remember(session.id, exercise.id) { JapaneseSubmissionGuard() }
    // No form surrounds these controls: Enter has only this guarded path; it cannot
    // trigger an implicit form submission. Textareas are intentionally not wired to Enter.
    fun submitPrompt(nativeComposing: Boolean = false) {
        if (typed && !submissionGuard.canSubmit(nativeComposing)) return
        val answer = promptAnswer(exercise, null, draft, assessment, exampleRevealed)
        if (answer == null) missingAssessment = true else submit(answer)
    }

    QuestionHeading(session, view.index, exercise, view.again)
    when (exercise) {
        is ChoiceExercise -> ChoiceGrid(exercise, studyAids, chosenId = null, resolved = false) { optionId ->
            submit(PracticeAnswer.Choice(optionId))
        }
        is ReadingExercise -> CompositionLocalProvider(LocalKanaInputHint provides kanaInputHintFor(exercise)) {
            // Stimulus reading, ruby, meaning and romaji can all give away the typed answer.
            P(attrs = { classes(stimulusClasses(exercise)) }) {
                JapanesePassage(exercise.stimulus, showRuby = visibleAids(exercise.stimulus, studyAids, answerHidden = true).ruby)
            }
            Label(attrs = { attr("for", "practice-response") }) {
                Text(if (exercise.answerRepresentation == AnswerRepresentation.KANA) "Your answer in kana" else "Your answer in letters")
            }
            JapaneseAnswerInput(draft, { draft = it }, submissionGuard, ::submitPrompt)
        }
        is CompletionExercise -> CompositionLocalProvider(LocalKanaInputHint provides kanaInputHintFor(exercise)) {
            CompletionTemplate(exercise)
            Label(attrs = { attr("for", "practice-response") }) { Text("The missing part, in Japanese") }
            JapaneseAnswerInput(draft, { draft = it }, submissionGuard, ::submitPrompt)
        }
        is ProductionExercise -> {
            Label(attrs = { attr("for", "practice-response") }) { Text("Your answer in Japanese") }
            JapaneseResponseArea(draft, { draft = it })
            if (!exampleRevealed) {
                P { Text("Write or say your answer, then compare it with an example. Nothing here is graded for you.") }
                PlayerButton("Show an example", primary = true) { exampleRevealed = true }
            } else {
                // A prompt-local reveal leaves the response available for self-assessment. The reducer's
                // Reveal command resolves an item as revealed instead, so it cannot serve this step.
                for ((index, example) in exercise.exampleResponses.withIndex()) {
                    P { Text("Example ${index + 1} (one good answer, not the only one):") }
                    JapaneseStudyText(example, studyAids)
                }
                P { Text("A good answer does this:") }
                Ul { for (criterion in exercise.criteria) Li { Text(criterion) } }
                Fieldset {
                    Legend { Text("How did yours compare?") }
                    for ((rating, label) in listOf(Assessment.MET_CRITERIA to "Mine does that", Assessment.NEEDS_PRACTICE to "I need more practice")) {
                        Label(attrs = { classes("practice-choice") }) {
                            Input(type = InputType.Radio, attrs = {
                                attr("name", "assessment-${session.id}-${exercise.id}")
                                checked(assessment == rating)
                                onChange { assessment = rating; missingAssessment = false }
                            })
                            Text(label)
                        }
                    }
                }
            }
        }
    }
    val validation = view.validation
    if (validation != null) P(attrs = { attr("role", "alert") }) {
        Text(when (validation) {
            InvalidReason.BLANK_INPUT -> "Write an answer first. If you have no idea, press “I don't know”."
            InvalidReason.UNKNOWN_CHOICE -> "Choose one of the answers shown."
            InvalidReason.WRONG_ANSWER_TYPE -> "That answer does not fit this question."
        })
    }
    if (missingAssessment) P(attrs = { attr("role", "alert") }) { Text("Choose how your answer compared before going on.") }
    Div(attrs = { classes("player-actions") }) {
        if (typed) PlayerButton("Check", primary = true) { submitPrompt() }
        if (exercise is ProductionExercise && exampleRevealed) PlayerButton("Done", primary = true) { submitPrompt() }
        if (exercise !is ProductionExercise) PlayerButton("I don't know", primary = false) {
            send(PracticeCommand.Reveal(session.id, session.revision))
        }
    }
    if (exercise is ChoiceExercise) P(attrs = { classes("muted", "player-hint") }) { Text("Click an answer, or press its number.") }
}

@Composable
private fun AnswerLine(text: JapaneseText, studyAids: SavePreferences, scriptSet: Boolean) {
    Div(attrs = { classes("answer-line") }) {
        JapanesePassage(text, showRuby = studyAids.showReadings)
        val detail = answerDetail(text, studyAids.showRomaji, scriptSet)
        if (detail.isNotEmpty()) Span(attrs = { classes("answer-detail") }) { Text(detail) }
    }
}

/** What happened, the right answer, and one short reason. The stored outcome is read-only here. */
@Composable
private fun PracticeFeedback(
    session: PracticeSession, index: Int, studyAids: SavePreferences, scriptSet: Boolean,
    answer: PracticeAnswer?, again: Boolean = false, actions: @Composable () -> Unit,
) {
    val outcome = session.outcomes[index] ?: return
    val exercise = session.plan[index].exercise
    FocusPrimaryAction(session.id to session.revision)
    QuestionHeading(session, index, exercise, again)
    if (exercise is CompletionExercise) CompletionTemplate(exercise)
    if (exercise is ReadingExercise) P(attrs = { classes(stimulusClasses(exercise)) }) {
        JapanesePassage(exercise.stimulus, showRuby = studyAids.showReadings)
    }
    if (exercise is ChoiceExercise) ChoiceGrid(
        exercise, studyAids, chosenId = (answer as? PracticeAnswer.Choice)?.optionId, resolved = true,
    ) {}
    P(attrs = {
        classes("feedback-result", if (outcome is PracticeOutcome.Correct) "feedback-result--correct" else "feedback-result--retry")
        attr("role", "status")
    }) {
        Text(when (outcome) {
            is PracticeOutcome.Correct -> "Correct!"
            is PracticeOutcome.Incorrect -> "Not quite."
            is PracticeOutcome.Skipped, is PracticeOutcome.Revealed -> "Here is the answer."
            is PracticeOutcome.SelfAssessed -> when (outcome.assessment) {
                Assessment.MET_CRITERIA -> "You said yours does the job."
                Assessment.NEEDS_PRACTICE -> "You said you need more practice. It will come back in Review."
            }
        })
    }
    when (val feedback = outcome.feedback) {
        is AuthoredFeedback.Choice -> {
            val japanese = feedback.correctOption.text
            if (japanese != null) AnswerLine(japanese, studyAids, scriptSet) else P { Text(feedback.correctOption.label.orEmpty()) }
            if (scriptSet) spokenAnswer(exercise)?.let { HearButton(it) }
            P { Text(feedback.explanation) }
        }
        is AuthoredFeedback.Reading -> {
            val typed = (answer as? PracticeAnswer.Text)?.value?.trim().orEmpty()
            if (outcome is PracticeOutcome.Incorrect && typed.isNotEmpty()) {
                P(attrs = { classes("your-answer") }) { Text("You wrote: "); Span(attrs = { attr("lang", "ja") }) { Text(typed) } }
                nearMiss(exercise, typed)?.let { P(attrs = { classes("near-miss") }) { Text(nearMissMessage(it)) } }
            }
            val letters = feedback.acceptedAnswers.filterIsInstance<ReadingExpectedAnswer.Romaji>().map { it.text }
            if (letters.size == feedback.acceptedAnswers.size) {
                // One sound, sometimes spelled more than one way: the usual spelling large, the others on one quiet line.
                Div(attrs = { classes("answer-line") }) { Span(attrs = { classes("practice-japanese") }) { Text(letters.first()) } }
                if (letters.size > 1) P(attrs = { classes("muted") }) { Text("Also right: ${letters.drop(1).joinToString(", ")}") }
            } else feedback.acceptedAnswers.forEachIndexed { number, accepted ->
                if (number == 1) P(attrs = { classes("muted") }) { Text("Also right:") }
                when (accepted) {
                    is ReadingExpectedAnswer.Kana -> AnswerLine(accepted.text, studyAids, scriptSet)
                    is ReadingExpectedAnswer.Romaji -> Div(attrs = { classes("answer-line") }) { Span(attrs = { classes("practice-japanese") }) { Text(accepted.text) } }
                }
            }
            if (scriptSet) spokenAnswer(exercise)?.let { HearButton(it) }
            P { Text(feedback.explanation) }
        }
        is AuthoredFeedback.Completion -> {
            val typed = (answer as? PracticeAnswer.Text)?.value?.trim().orEmpty()
            if (outcome is PracticeOutcome.Incorrect && typed.isNotEmpty()) {
                P(attrs = { classes("your-answer") }) { Text("You wrote: "); Span(attrs = { attr("lang", "ja") }) { Text(typed) } }
                nearMiss(exercise, typed)?.let { P(attrs = { classes("near-miss") }) { Text(nearMissMessage(it)) } }
            }
            AnswerLine(feedback.completedExample, studyAids, scriptSet)
            if (feedback.acceptedFills.size > 1) P(attrs = { classes("muted") }) {
                Text("Any of these fits: "); Span(attrs = { attr("lang", "ja") }) { Text(feedback.acceptedFills.joinToString("、") { it.surface }) }
            }
            P { Text(feedback.explanation) }
        }
        is AuthoredFeedback.Production -> AuthoredFeedbackContent(feedback, studyAids)
    }
    // Only where the outcome is live: looking back at an old answer promises nothing.
    if (outcome.isMissed && session.view is SessionView.Feedback) P(attrs = { classes("muted", "comes-back") }) {
        Text(if (again) "Look at it once more: it comes back again in a moment." else "No problem: this one comes back at the end of the set.")
    }
    Div(attrs = { classes("player-actions") }) { actions() }
}

/** The end of a run: how it went, what to look at again, and the way back to the day's plan. */
@Composable
private fun PracticeComplete(session: PracticeSession, studyAids: SavePreferences, scriptSet: Boolean, send: (PracticeCommand) -> Unit) {
    FocusPrimaryAction("complete-${session.id}")
    val counts = session.counts
    val graded = session.plan.size - counts.selfAssessed
    // A run now completes only with every answer right. A set finished before that rule can still
    // hold misses; those are listed as they always were.
    val missed = session.missedIndices
    val secondLook = session.askedAgain.sorted()
    val listed = missed.ifEmpty { secondLook }
    H2(attrs = { id("exercise-heading"); attr("tabindex", "-1") }) {
        Text(if (missed.isEmpty()) "Set complete. Well done!" else "Set complete")
    }
    if (graded > 0) P(attrs = { classes("score-line"); attr("role", "status") }) {
        Span(attrs = { classes("score-value") }) { Text("${counts.correct} / $graded") }
        Text(when {
            missed.isNotEmpty() -> " right."
            secondLook.isEmpty() -> " right. Every one."
            // No count: a run resumed part-way only knows the second looks of this sitting.
            else -> " right, with a second look."
        })
    }
    if (listed.isNotEmpty()) {
        P { Text(if (missed.isNotEmpty()) "Worth another look:" else "These came back for a second look, so they are the ones to watch:") }
        Ul(attrs = { classes("missed-list") }) {
            for (index in listed) Li {
                when (val feedback = session.outcomes[index]?.feedback) {
                    is AuthoredFeedback.Choice -> {
                        val japanese = feedback.correctOption.text
                        if (japanese != null) AnswerLine(japanese, studyAids, scriptSet) else Text(feedback.correctOption.label.orEmpty())
                    }
                    is AuthoredFeedback.Reading -> when (val accepted = feedback.acceptedAnswers.first()) {
                        is ReadingExpectedAnswer.Kana -> {
                            if (feedback.stimulus.surface.any { it.code >= 0x3040 }) AnswerLine(feedback.stimulus, studyAids, scriptSet)
                            else AnswerLine(accepted.text, studyAids, scriptSet)
                        }
                        is ReadingExpectedAnswer.Romaji -> { AnswerLine(feedback.stimulus, studyAids, scriptSet); Text(" = ${accepted.text}") }
                    }
                    is AuthoredFeedback.Completion -> AnswerLine(feedback.completedExample, studyAids, scriptSet)
                    else -> Text(promptOf(session.plan[index].exercise))
                }
            }
        }
    }
    P(attrs = { classes("muted") }) {
        Text("What you practised here comes back in Review over the next days, so it stays. Your typed answers are not kept.")
    }
    Div(attrs = { classes("player-actions") }) {
        if (missed.isEmpty()) {
            PlayerButton("Back to today's plan", primary = true, id = "practice-primary") { send(PracticeCommand.Leave(session.id, session.revision)) }
            PlayerButton("Do this set again", primary = false) { send(PracticeCommand.Restart(session.id, session.revision, session.id)) }
        } else {
            PlayerButton("Do this set again", primary = true, id = "practice-primary") { send(PracticeCommand.Restart(session.id, session.revision, session.id)) }
            PlayerButton("Back to today's plan", primary = false) { send(PracticeCommand.Leave(session.id, session.revision)) }
        }
    }
}
