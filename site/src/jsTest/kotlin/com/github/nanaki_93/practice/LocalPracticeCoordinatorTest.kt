package com.github.nanaki_93.practice

import com.github.nanaki_93.content.BundledContentException
import com.github.nanaki_93.content.BundledContentLoader
import com.github.nanaki_93.content.CatalogLoad
import com.github.nanaki_93.content.ContentTextSource
import com.github.nanaki_93.content.EmptyContentReason
import com.github.nanaki_93.content.ContentHttpException
import com.github.nanaki_93.content.CompletionExercise
import com.github.nanaki_93.content.JapaneseText
import com.github.nanaki_93.content.ProductionExercise
import com.github.nanaki_93.pages.promptAnswer
import com.github.nanaki_93.components.widgets.JapaneseSubmissionGuard
import com.github.nanaki_93.components.widgets.visibleAids
import com.github.nanaki_93.components.widgets.VisibleAids
import com.github.nanaki_93.pages.practiceTopicGroups
import com.github.nanaki_93.pages.saveStatusMessage
import com.github.nanaki_93.pages.selectColorMode
import com.github.nanaki_93.pages.selectStudyAid
import com.github.nanaki_93.pages.StudyAid
import com.github.nanaki_93.pages.reloadSavedAndApplyMode
import com.github.nanaki_93.pages.replaceProtectedAndApplyMode
import com.github.nanaki_93.initialSilkMode
import com.varabyte.kobweb.silk.theme.colors.ColorMode
import com.github.nanaki_93.pages.downloadMessage
import com.github.nanaki_93.pages.replacementMessage
import com.github.nanaki_93.pages.confirmRestoreAndApplyMode
import com.github.nanaki_93.pages.confirmResetAndApplyMode
import com.github.nanaki_93.pages.resetResultMessage
import com.github.nanaki_93.pages.restoreErrorMessage
import com.github.nanaki_93.pages.restoreFailureMessage
import com.github.nanaki_93.storage.BackupFlowCoordinator
import com.github.nanaki_93.storage.BackupFlowState
import com.github.nanaki_93.storage.BackupFileReader
import com.github.nanaki_93.storage.BackupFilePlatform
import com.github.nanaki_93.storage.BackupFileResource
import com.github.nanaki_93.storage.BackupFlowError
import com.github.nanaki_93.storage.BackupReadError
import com.github.nanaki_93.storage.BackupConfirmationError
import com.github.nanaki_93.progress.BackupCodec
import com.github.nanaki_93.progress.BackupProblem
import com.github.nanaki_93.progress.ResetScope
import com.github.nanaki_93.storage.LocalProgressOwner
import com.github.nanaki_93.storage.MemoryProgressStore
import com.github.nanaki_93.storage.ProgressStore
import com.github.nanaki_93.storage.ProgressDownloads
import com.github.nanaki_93.storage.DownloadResult
import com.github.nanaki_93.storage.ProtectedReplacementResult
import com.github.nanaki_93.storage.ReplacementPreparation
import com.github.nanaki_93.storage.ReplacementResult
import com.github.nanaki_93.storage.StoreReadResult
import com.github.nanaki_93.storage.StoreWriteResult
import com.github.nanaki_93.storage.StoreSubscription
import com.github.nanaki_93.storage.StoreFailure
import com.github.nanaki_93.storage.PersistenceStatus
import com.github.nanaki_93.storage.ProgressMutationResult
import com.github.nanaki_93.progress.CheckpointView
import com.github.nanaki_93.progress.SavedColorMode
import com.github.nanaki_93.progress.SavePreferences
import com.github.nanaki_93.progress.SaveProblem
import com.github.nanaki_93.progress.LessonProgress
import com.github.nanaki_93.progress.LessonStage
import com.github.nanaki_93.progress.ProgressUpdate
import com.github.nanaki_93.progress.ReviewItemProgress
import com.github.nanaki_93.progress.ReviewOutcome
import com.github.nanaki_93.progress.SaveCodec
import com.github.nanaki_93.progress.SaveDecodeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CoroutineScope
import com.github.nanaki_93.content.PracticeSet
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

// Separate acceptance scenario: compiled with the focused suite, executed at the final gate.
@OptIn(ExperimentalCoroutinesApi::class)
class StudyAidActiveSessionIntegrationTest {
    @Test fun changingAidsDuringPromptPreservesSessionCheckpointAndDoesNotResolveDraft() = runTest {
        val source = object : ContentTextSource {
            override suspend fun readText(relativePath: String): String {
                val fs: dynamic = js("require('fs')")
                val path: dynamic = js("require('path')")
                var root: String = js("process.cwd()") as String
                val contentRoot = "site/src/jsMain/resources/public/content/"
                while (!(fs.existsSync(path.resolve(root, contentRoot, "catalog.json")) as Boolean)) {
                    val parent = path.dirname(root) as String
                    check(parent != root)
                    root = parent
                }
                return fs.readFileSync(path.resolve(root, contentRoot, relativePath), "utf8") as String
            }
        }
        val store = MemoryProgressStore()
        var sequence = 0
        val progress = LocalProgressOwner(store, { 1_000L }, { "snapshot_${++sequence}" })
        val practice = LocalPracticeCoordinator(this, progress, BundledContentLoader(source))
        try {
            practice.load()
            runCurrent()
            practice.start("practice-kana-a-i")
            fun session() = assertIs<LocalPracticeState.Ready>(practice.state.value).session!!
            val initial = session()
            val checkpoint = progress.state.value.snapshot.practiceProgress
            // Drafts live in PracticePrompt's remember(session.id, exercise.id), not in the save.
            assertEquals(ProgressMutationResult.Accepted, selectStudyAid(progress, StudyAid.READINGS, false))
            assertEquals(ProgressMutationResult.Accepted, selectStudyAid(progress, StudyAid.TRANSLATION, false))
            assertEquals(ProgressMutationResult.Accepted, selectStudyAid(progress, StudyAid.ROMAJI, true))
            assertSame(initial, session())
            assertEquals(SessionView.Prompt(0), session().view)
            assertEquals(0, session().counts.completed)
            assertEquals(checkpoint, progress.state.value.snapshot.practiceProgress)
            assertEquals(initial.id, session().id)
            assertEquals(initial.revision, session().revision)
            val decoded = assertIs<SaveDecodeResult.Valid>(SaveCodec.decodeSave(store.backing.raw!!)).snapshot
            assertEquals(progress.state.value.snapshot.preferences, decoded.preferences)
            assertEquals(checkpoint, decoded.practiceProgress)
        } finally {
            practice.dispose()
            progress.dispose()
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LocalPracticeCoordinatorTest {
    /** Node-only fake: reads canonical source files, not a packaged artifact or HTTP endpoint. */
    private val sourceRoot = "site/src/jsMain/resources/public/content/"
    private fun seedSource(): ContentTextSource = object : ContentTextSource {
        override suspend fun readText(relativePath: String): String {
            val fs: dynamic = js("require('fs')")
            val path: dynamic = js("require('path')")
            val cwd: String = js("process.cwd()") as String
            var root = cwd
            while (!(fs.existsSync(path.resolve(root, sourceRoot, "catalog.json")) as Boolean)) {
                val parent = path.dirname(root) as String
                check(parent != root) { "Canonical content source tree not found above $cwd" }
                root = parent
            }
            return fs.readFileSync(path.resolve(root, sourceRoot, relativePath), "utf8") as String
        }
    }

    private var snapshotSequence = 0
    private fun owner(store: ProgressStore = MemoryProgressStore()): LocalProgressOwner =
        LocalProgressOwner(store, { 1_000L }, { "snapshot_${++snapshotSequence}" })

    // Existing reducer tests also run against an isolated fake owner without browser globals.
    private fun coordinator(
        scope: CoroutineScope, load: suspend () -> CatalogLoad,
        progress: LocalProgressOwner = owner(),
        reducer: (PracticeSession, PracticeCommand) -> PracticeSession = ::reduce,
        sessionFactory: (Long, PracticeSet, Int) -> PracticeSession = ::startSession,
    ) = LocalPracticeCoordinator(scope, progress, load, reducer, sessionFactory, now = { 1_000L })

    private fun coordinator(scope: CoroutineScope, loader: BundledContentLoader, progress: LocalProgressOwner = owner()) =
        coordinator(scope, loader::load, progress)

    private class CountingStore(val delegate: MemoryProgressStore = MemoryProgressStore()) : ProgressStore {
        var writes = 0
        override fun read(): StoreReadResult = delegate.read()
        override fun write(expectedRaw: String?, replacementRaw: String): StoreWriteResult {
            writes++
            return delegate.write(expectedRaw, replacementRaw)
        }
        override fun subscribe(onExternalChange: () -> Unit): StoreSubscription = delegate.subscribe(onExternalChange)
    }

    private suspend fun seed(): CatalogLoad.Ready =
        assertIs<CatalogLoad.Ready>(BundledContentLoader(seedSource()).load())

    @Test fun canonicalTwoItemSessionRequiresExplicitContinue() = runTest {
        val coordinator = coordinator(this, BundledContentLoader(seedSource()))
        coordinator.load()
        runCurrent()
        val ready = assertIs<LocalPracticeState.Ready>(coordinator.state.value)
        assertTrue("practice-kana-a-i" in ready.availablePracticeSets)
        assertTrue(ready.availablePracticeSets.size > 1)
        assertTrue("lesson-confirm-meeting-time" in ready.content.lessons)
        coordinator.start("practice-kana-a-i")
        var session = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        assertEquals(listOf("exercise-kana-a-choice", "exercise-kana-i-reading"), session.plan.map { it.id })
        val id = session.id
        coordinator.dispatch(PracticeCommand.Submit(id, session.revision, PracticeAnswer.Choice("missing")))
        session = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        assertEquals(SessionView.Prompt(0, InvalidReason.UNKNOWN_CHOICE), session.view)
        assertEquals(0, session.counts.completed)
        coordinator.dispatch(PracticeCommand.Submit(id, session.revision, PracticeAnswer.Choice("option-kana-a")))
        session = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        assertEquals(SessionView.Feedback(0), session.view)
        assertEquals(1, session.counts.correct)
        coordinator.dispatch(PracticeCommand.Continue(id, session.revision - 1)) // stale callback
        assertSame(session, assertIs<LocalPracticeState.Ready>(coordinator.state.value).session)
        coordinator.dispatch(PracticeCommand.Continue(id, session.revision))
        session = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        assertEquals(SessionView.Prompt(1), session.view)
        coordinator.dispatch(PracticeCommand.Submit(id, session.revision, PracticeAnswer.Text(" i ")))
        session = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        assertEquals(SessionView.Feedback(1), session.view)
        assertEquals(2, session.counts.correct)
        assertTrue(!session.isComplete)
        coordinator.dispatch(PracticeCommand.Continue(id, session.revision))
        session = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        assertEquals(SessionView.Complete, session.view)
        assertEquals(2, session.counts.completed)
        coordinator.dispatch(PracticeCommand.Previous(id, session.revision))
        assertIs<SessionView.Review>(assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!.view)
        coordinator.dispatch(PracticeCommand.Return(id, session.revision + 1))
        assertEquals(SessionView.Complete, assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!.view)
    }

    @Test fun catalogGroupsOfferEveryAvailableSetWithoutProgressGates() = runTest {
        val progress = owner()
        val coordinator = coordinator(this, BundledContentLoader(seedSource()), progress)
        coordinator.load()
        runCurrent()
        val ready = assertIs<LocalPracticeState.Ready>(coordinator.state.value)
        assertTrue(progress.state.value.snapshot.practiceProgress.isEmpty())
        val groups = practiceTopicGroups(ready.content)
        assertEquals(listOf("kana-foundations", "katakana-foundations", "beginner-grammar", "kanji-starter", "foundational-vocabulary", "real-world-reading"),
            groups.map { it.topic.id }) // lesson-only topic has no practice disclosure
        // Every set appears once; within a topic, catalog (path) order is kept even when the path interleaves topics.
        assertEquals(ready.availablePracticeSets.keys, groups.flatMap { it.sets }.map { it.id }.toSet())
        assertEquals(ready.availablePracticeSets.size, groups.sumOf { it.sets.size })
        for (group in groups) assertEquals(
            ready.availablePracticeSets.values.filter { it.topicId == group.topic.id }.map { it.id },
            group.sets.map { it.id },
        )
        assertEquals("practice-kana-a-i", groups.first().sets.first().id)
        assertTrue("Romaji beginner option" in groups.first().sets.first().title)
        assertTrue(groups.flatMap { it.sets }.all { it.exercises.size in 1..10 })
        for (setId in listOf("practice-kana-a-i", "practice-katakana-basic-vowels-k-reading",
            "practice-vocabulary-daily-reading")) {
            coordinator.start(setId)
            val session = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
            assertEquals(setId, session.setId)
            assertEquals(ready.availablePracticeSets.getValue(setId).exercises.map { it.id }, session.plan.map { it.id })
            coordinator.dispatch(PracticeCommand.Leave(session.id, session.revision))
        }
        assertEquals(3, progress.state.value.snapshot.practiceProgress.size)
        assertTrue(coordinator.savedCheckpoints().values.all { it is PracticeCheckpointResolution.Available })
        coordinator.dispose()
    }

    @Test fun promptControlsMapToTypedCoordinatorSubmissionsWithoutConsumingInvalidAnswers() = runTest {
        val content = seed().content
        val original = content.practiceSets.getValue("practice-kana-a-i")
        val fill = JapaneseText("ます", "ます", translation = "polite ending")
        val completed = JapaneseText("読みます", "よみます", translation = "read")
        val set = original.copy(exercises = original.exercises + listOf(
            CompletionExercise("fill-ending", "Complete the sentence", "読み{blank}", listOf(fill), completed, "Polite ending"),
            ProductionExercise("write-response", "Write a reply", listOf(completed), listOf("Use a polite ending")),
        ))
        val coordinator = coordinator(this, { CatalogLoad.Ready(content.copy(practiceSets = mapOf(set.id to set))) })
        coordinator.load()
        runCurrent()
        coordinator.start(set.id)
        fun session() = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        fun submit(choice: String? = null, draft: String = "", rating: Assessment? = null, revealed: Boolean = false) {
            val current = session()
            val exercise = current.plan[(current.view as SessionView.Prompt).index].exercise
            val answer = promptAnswer(exercise, choice, draft, rating, revealed) ?: return
            coordinator.dispatch(PracticeCommand.Submit(current.id, current.revision, answer))
        }
        fun continueSession() {
            val current = session()
            coordinator.dispatch(PracticeCommand.Continue(current.id, current.revision))
        }
        submit()
        assertEquals(SessionView.Prompt(0, InvalidReason.BLANK_INPUT), session().view)
        assertEquals(0, session().counts.completed)
        submit(choice = "option-kana-a")
        assertEquals(1, session().counts.correct)
        continueSession()
        submit(draft = "  ")
        assertEquals(SessionView.Prompt(1, InvalidReason.BLANK_INPUT), session().view)
        assertEquals(1, session().counts.completed)
        submit(draft = " i ")
        assertEquals(2, session().counts.correct)
        continueSession()
        submit(draft = "読みます") // whole sentence is not the authored fill
        assertEquals(1, session().counts.incorrect)
        continueSession()
        val production = session().plan[3].exercise
        assertNull(promptAnswer(production, null, "読みます", Assessment.NEEDS_PRACTICE, exampleRevealed = false))
        submit(draft = "読みます", rating = Assessment.NEEDS_PRACTICE) // cannot submit before reveal, even with a rating
        assertEquals(SessionView.Prompt(3), session().view)
        assertEquals(3, session().counts.completed)
        submit(draft = "読みます", revealed = true) // example visible, but no rating yet
        assertEquals(SessionView.Prompt(3), session().view)
        submit(draft = " ", rating = Assessment.NEEDS_PRACTICE, revealed = true)
        assertEquals(SessionView.Prompt(3, InvalidReason.BLANK_INPUT), session().view)
        assertEquals(3, session().counts.completed)
        submit(draft = " 読みます ", rating = Assessment.NEEDS_PRACTICE, revealed = true)
        assertEquals(1, session().counts.selfAssessed)
        assertEquals(0, session().counts.revealed) // showing an example is not a graded or resolved outcome
        assertEquals(SessionView.Feedback(3), session().view)
    }

    @Test fun imeGuardRequiresDeliberateNonComposingNonRepeatSubmission() {
        val guard = JapaneseSubmissionGuard()
        assertTrue(guard.canSubmit(false))
        assertTrue(guard.canSubmitOnEnter(false, 13, false))
        guard.compositionStarted()
        assertTrue(!guard.canSubmit(false)) // button cannot grade an active composition
        assertTrue(!guard.canSubmitOnEnter(false, 13, false))
        guard.compositionEnded() // end itself does not dispatch anything
        assertTrue(!guard.canSubmit(true)) // native signal also blocks a click
        assertTrue(!guard.canSubmitOnEnter(true, 13, false))
        assertTrue(!guard.canSubmitOnEnter(false, 229, false)) // legacy IME key
        assertTrue(!guard.canSubmitOnEnter(false, 13, true)) // held Enter
        assertTrue(guard.canSubmitOnEnter(false, 13, false)) // later deliberate Enter
        assertTrue(guard.canSubmit(false)) // or later explicit button
    }

    @Test fun homeWiresCompositionGuardToBothSingleLineInputsAndSubmitPath() {
        val fs: dynamic = js("require('fs')")
        val path: dynamic = js("require('path')")
        val file = "site/src/jsMain/kotlin/com/github/nanaki_93/pages/PracticePlayer.kt"
        var root: String = js("process.cwd()") as String
        while (!(fs.existsSync(path.resolve(root, file)) as Boolean)) root = path.dirname(root) as String
        val player = fs.readFileSync(path.resolve(root, file), "utf8") as String
        val inputFile = "site/src/jsMain/kotlin/com/github/nanaki_93/components/widgets/JapaneseResponseInput.kt"
        val controls = fs.readFileSync(path.resolve(root, inputFile), "utf8") as String
        val prompt = player.substringAfter("private fun PracticePrompt(").substringBefore("private fun AnswerLine(")
        assertEquals(2, Regex("JapaneseAnswerInput\\(draft, \\{ draft = it \\}, submissionGuard, ::submitPrompt\\)").findAll(prompt).count())
        for (required in listOf("remember(session.id, exercise.id) { JapaneseSubmissionGuard() }",
            "submissionGuard.canSubmit(nativeComposing)", "submitPrompt()")) {
            assertTrue(required in prompt, "Missing guarded Japanese submission wiring: $required")
        }
        for (required in listOf("guard.canSubmitOnEnter(",
            "native.isComposing == true, (native.keyCode as? Int) ?: 0, native.repeat == true", "event.preventDefault()", "compositionstart",
            "compositionend", "removeEventListener", "onDispose", "if (event.key == \"Enter\"",
            "if (it.nativeEvent.asDynamic().isComposing == true) guard.compositionStarted()")) {
            assertTrue(required in controls, "Missing guarded Japanese input behavior: $required")
        }
        assertTrue("guard.compositionEnded()" in controls && "submit()" !in controls.substringAfter("val ended: (Event)").substringBefore("onDispose"),
            "Composition-end must never submit")
        val textarea = controls.substringAfter("internal fun JapaneseResponseArea(")
        assertTrue("JapaneseResponseArea(draft, { draft = it })" in prompt)
        assertTrue("TextArea(value = draft" in textarea && "onKeyDown" !in textarea)
        assertTrue("Form(" !in prompt && "<form" !in prompt && "Form(" !in controls, "No unguarded form submit route")
        assertTrue("PracticeCommand.Submit(session.id, session.revision, answer)" in player)
    }

    @Test fun answerVisibilityWithholdsEveryIdentifyingAidUntilResolution() {
        val prefs = SavePreferences(showReadings = true, showTranslation = true, showRomaji = true)
        val word = JapaneseText("水", "みず", translation = "water", romaji = "mizu",
            segments = listOf(com.github.nanaki_93.content.TextSegment("水", "みず")))
        val hidden = VisibleAids(false, null, null, null)
        assertEquals(hidden, visibleAids(word, prefs, answerHidden = true))
        assertEquals(hidden, visibleAids(word, SavePreferences(), answerHidden = true))
        assertEquals(VisibleAids(true, "みず", "water", "mizu"), visibleAids(word, prefs, answerHidden = false))
        val off = prefs.copy(showReadings = false, showTranslation = false, showRomaji = false)
        assertEquals(hidden, visibleAids(word, off, answerHidden = false))
        val kana = JapaneseText("あ", "あ", gloss = "basic a", romaji = "a")
        assertEquals(VisibleAids(true, "あ", "basic a", "a"), visibleAids(kana, prefs, answerHidden = false))
        assertNull(visibleAids(word.copy(romaji = null), prefs, answerHidden = false).romaji)
    }

    @Test fun revealAndSkipExposeAuthoredFeedbackWithoutAwardingCorrectOrAdvancing() = runTest {
        val progress = owner()
        val practice = coordinator(this, BundledContentLoader(seedSource()), progress)
        try {
            practice.load()
            runCurrent()
            practice.start("practice-vocabulary-daily-reading")
            fun session() = assertIs<LocalPracticeState.Ready>(practice.state.value).session!!
            val initial = session()
            val stimulus = assertIs<com.github.nanaki_93.content.ReadingExercise>(initial.plan.first().exercise).stimulus
            assertEquals(VisibleAids(false, null, null, null),
                visibleAids(stimulus, progress.state.value.snapshot.preferences, answerHidden = true))
            assertEquals(ProgressMutationResult.Accepted, selectStudyAid(progress, StudyAid.READINGS, false))
            assertEquals(ProgressMutationResult.Accepted, selectStudyAid(progress, StudyAid.TRANSLATION, false))
            assertEquals(ProgressMutationResult.Accepted, selectStudyAid(progress, StudyAid.ROMAJI, true))
            assertSame(initial, session())
            practice.dispatch(PracticeCommand.Reveal(initial.id, initial.revision))
            val revealed = session()
            assertEquals(SessionView.Feedback(0), revealed.view)
            assertEquals(0, revealed.counts.correct)
            assertEquals(1, revealed.counts.revealed)
            val result = assertIs<PracticeOutcome.Revealed>(revealed.outcomes.first())
            val feedback = assertIs<AuthoredFeedback.Reading>(result.feedback)
            assertEquals("みず", feedback.stimulus.reading)
            assertEquals("water", feedback.stimulus.translation)
            assertEquals("みず", assertIs<ReadingExpectedAnswer.Kana>(feedback.acceptedAnswers.first()).text.surface)
            assertTrue(feedback.explanation.isNotBlank())
            practice.dispatch(PracticeCommand.Reveal(initial.id, initial.revision)) // stale render
            assertSame(revealed, session())
            practice.dispatch(PracticeCommand.Continue(revealed.id, revealed.revision))
            val next = session()
            assertEquals(SessionView.Prompt(1), next.view)
            practice.dispatch(PracticeCommand.Skip(next.id, next.revision))
            val skipped = session()
            assertEquals(SessionView.Feedback(1), skipped.view)
            assertEquals(0, skipped.counts.correct)
            assertEquals(1, skipped.counts.skipped)
            assertIs<AuthoredFeedback.Reading>(assertIs<PracticeOutcome.Skipped>(skipped.outcomes[1]).feedback)
            assertEquals(1, assertIs<SessionView.Feedback>(skipped.view).index)
        } finally {
            practice.dispose()
            progress.dispose()
        }
    }

    @Test fun feedbackNavigationIsExplicitGuardedAndReviewIsReadOnly() = runTest {
        val coordinator = coordinator(this, BundledContentLoader(seedSource()))
        coordinator.load()
        runCurrent()
        coordinator.start("practice-kana-a-i")
        fun session() = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        val first = session()
        val skip = PracticeCommand.Skip(first.id, first.revision)
        coordinator.dispatch(skip)
        coordinator.dispatch(skip) // duplicate action from the old render
        assertEquals(SessionView.Feedback(0), session().view)
        assertEquals(1, session().counts.skipped)
        assertEquals(0, session().counts.correct)
        val retry = PracticeCommand.Retry(session().id, session().revision)
        coordinator.dispatch(retry)
        coordinator.dispatch(retry)
        assertEquals(SessionView.Prompt(0), session().view)
        assertEquals(0, session().counts.completed)
        val reveal = PracticeCommand.Reveal(session().id, session().revision)
        coordinator.dispatch(reveal)
        assertEquals(SessionView.Feedback(0), session().view)
        assertEquals(1, session().counts.revealed)
        assertEquals(0, session().counts.correct)
        val advance = PracticeCommand.Continue(session().id, session().revision)
        coordinator.dispatch(advance)
        coordinator.dispatch(advance)
        assertEquals(SessionView.Prompt(1), session().view)
        coordinator.dispatch(PracticeCommand.Previous(session().id, session().revision))
        val review = session()
        assertEquals(SessionView.Review(0, SessionView.Prompt(1)), review.view)
        coordinator.dispatch(PracticeCommand.Submit(review.id, review.revision, PracticeAnswer.Choice("option-kana-a")))
        coordinator.dispatch(PracticeCommand.Retry(review.id, review.revision))
        assertSame(review, session())
        coordinator.dispatch(PracticeCommand.Next(review.id, review.revision))
        assertEquals(SessionView.Prompt(1), session().view)
        coordinator.dispatch(PracticeCommand.Submit(session().id, session().revision, PracticeAnswer.Text("i")))
        assertEquals(SessionView.Feedback(1), session().view)
        coordinator.dispatch(PracticeCommand.Previous(session().id, session().revision))
        coordinator.dispatch(PracticeCommand.Return(session().id, session().revision))
        assertEquals(SessionView.Feedback(1), session().view)
        val finish = PracticeCommand.Continue(session().id, session().revision)
        coordinator.dispatch(finish)
        coordinator.dispatch(finish)
        // The revealed first item is asked again before the run completes, and only moves forward.
        assertEquals(SessionView.Prompt(0, again = true), session().view)
        coordinator.dispatch(PracticeCommand.Previous(session().id, session().revision))
        assertEquals(SessionView.Prompt(0, again = true), session().view)
        coordinator.dispatch(PracticeCommand.Submit(session().id, session().revision, PracticeAnswer.Choice("option-kana-a")))
        assertEquals(SessionView.Feedback(0, again = true), session().view)
        coordinator.dispatch(PracticeCommand.Retry(session().id, session().revision))
        assertEquals(SessionView.Feedback(0, again = true), session().view)
        coordinator.dispatch(PracticeCommand.Continue(session().id, session().revision))
        assertEquals(SessionView.Complete, session().view)
        assertEquals(2, session().counts.completed)
        coordinator.dispatch(PracticeCommand.Previous(session().id, session().revision))
        val lastReview = session()
        assertTrue(lastReview.isComplete)
        assertEquals(SessionView.Review(1, SessionView.Complete), lastReview.view)
        coordinator.dispatch(PracticeCommand.Previous(lastReview.id, lastReview.revision))
        coordinator.dispatch(PracticeCommand.Next(session().id, session().revision))
        coordinator.dispatch(PracticeCommand.Next(session().id, session().revision))
        assertEquals(SessionView.Complete, session().view)
        assertEquals(2, session().counts.completed)
        val old = session()
        val restart = PracticeCommand.Restart(old.id, old.revision, old.id)
        coordinator.dispatch(restart)
        coordinator.dispatch(restart)
        assertTrue(session().id > old.id)
        assertEquals(0, session().counts.completed)
        coordinator.dispatch(PracticeCommand.Leave(old.id, old.revision))
        assertEquals(SessionView.Prompt(0), session().view)
        coordinator.dispatch(PracticeCommand.Leave(session().id, session().revision))
        assertNull(assertIs<LocalPracticeState.Ready>(coordinator.state.value).session)
    }

    @Test fun launcherStartsSelectedReviewedSetWithoutIdentityAndReloadClearsSession() = runTest {
        val seed = seed().content
        val original = seed.practiceSets.getValue("practice-kana-a-i")
        val additional = original.copy(id = "practice-kana-extra", title = "Another reviewed practice")
        val content = seed.copy(practiceSets = seed.practiceSets + (additional.id to additional))
        val coordinator = coordinator(this, { CatalogLoad.Ready(content) })
        coordinator.load()
        coordinator.start(original.id) // no start during loading
        assertIs<LocalPracticeState.Loading>(coordinator.state.value)
        runCurrent()
        val ready = assertIs<LocalPracticeState.Ready>(coordinator.state.value)
        assertEquals(seed.practiceSets.keys.toList() + additional.id, ready.availablePracticeSets.keys.toList())
        coordinator.start(additional.id)
        val session = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        assertEquals(additional.exercises.map { it.id }, session.plan.map { it.id })
        coordinator.start(original.id) // cannot replace an active session
        assertSame(session, assertIs<LocalPracticeState.Ready>(coordinator.state.value).session)
        coordinator.dispatch(PracticeCommand.Leave(session.id, session.revision))
        assertNull(assertIs<LocalPracticeState.Ready>(coordinator.state.value).session)
        coordinator.start(original.id)
        assertTrue(assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!.id > session.id)
        coordinator.load() // a page reload starts from content, not a saved session
        assertIs<LocalPracticeState.Loading>(coordinator.state.value)
        runCurrent()
        assertNull(assertIs<LocalPracticeState.Ready>(coordinator.state.value).session)
    }

    @Test fun studyAidsMutateOnlyExplicitlyChangedFieldsThroughOwner() {
        val store = CountingStore()
        val progress = owner(store)
        val defaults = progress.state.value.snapshot.preferences
        assertTrue(defaults.showReadings && defaults.showTranslation && !defaults.showRomaji)
        assertEquals(ProgressMutationResult.Unchanged, selectStudyAid(progress, StudyAid.READINGS, true))
        assertEquals(0, store.writes)
        assertEquals(ProgressMutationResult.Accepted, selectStudyAid(progress, StudyAid.READINGS, false))
        assertEquals(ProgressMutationResult.Accepted, selectStudyAid(progress, StudyAid.TRANSLATION, false))
        assertEquals(ProgressMutationResult.Accepted, selectStudyAid(progress, StudyAid.ROMAJI, true))
        assertEquals(3, store.writes)
        assertEquals(ProgressMutationResult.Unchanged, selectStudyAid(progress, StudyAid.ROMAJI, true))
        assertEquals(3, store.writes)
        val current = progress.state.value.snapshot.preferences
        assertEquals(defaults.copy(showReadings = false, showTranslation = false, showRomaji = true), current)
        assertEquals(current, assertIs<SaveDecodeResult.Valid>(
            SaveCodec.decodeSave(store.delegate.backing.raw!!)).snapshot.preferences)
        assertIs<PersistenceStatus.Saved>(progress.state.value.status)
        val reset = assertIs<ReplacementPreparation.Ready>(progress.beginReset(ResetScope.FULL_LEARNER_STATE)).token
        assertEquals(ReplacementResult.Replaced, progress.confirmReplacement(reset))
        assertEquals(defaults, progress.state.value.snapshot.preferences)
    }

    @Test fun studyAidWriteFailuresAndProtectedOrConflictedSavesRemainTruthful() {
        val store = CountingStore()
        val progress = owner(store)
        store.delegate.writeFailure = StoreFailure.QUOTA
        assertEquals(ProgressMutationResult.Accepted, selectStudyAid(progress, StudyAid.ROMAJI, true))
        assertEquals(1, store.writes)
        assertNull(store.delegate.backing.raw)
        assertTrue(progress.state.value.snapshot.preferences.showRomaji)
        assertIs<PersistenceStatus.MemoryOnly>(progress.state.value.status)
        assertTrue("Changes only in memory" in saveStatusMessage(progress.state.value))
        assertEquals(ProgressMutationResult.Accepted, selectStudyAid(progress, StudyAid.READINGS, false))
        assertEquals(1, store.writes) // no automatic retry after failure
        store.delegate.writeFailure = null
        progress.retrySaving()
        assertIs<PersistenceStatus.Saved>(progress.state.value.status)
        assertEquals(progress.state.value.snapshot.preferences, assertIs<SaveDecodeResult.Valid>(
            SaveCodec.decodeSave(store.delegate.backing.raw!!)).snapshot.preferences)

        val protectedStore = CountingStore(MemoryProgressStore(
            com.github.nanaki_93.storage.MemoryProgressBacking("unreadable save")))
        val protected = owner(protectedStore)
        assertEquals(ProgressMutationResult.Accepted, selectStudyAid(protected, StudyAid.TRANSLATION, false))
        assertIs<PersistenceStatus.Protected>(protected.state.value.status)
        assertTrue("Saving paused" in saveStatusMessage(protected.state.value))
        assertEquals("unreadable save", protectedStore.delegate.backing.raw)
        assertEquals(0, protectedStore.writes)

        val backing = com.github.nanaki_93.storage.MemoryProgressBacking()
        val conflictedStore = CountingStore(MemoryProgressStore(backing))
        val conflicted = owner(conflictedStore)
        val other = owner(MemoryProgressStore(backing))
        assertEquals(ProgressMutationResult.Accepted, selectStudyAid(other, StudyAid.ROMAJI, true))
        assertIs<PersistenceStatus.Conflict>(conflicted.state.value.status)
        assertEquals(ProgressMutationResult.Accepted, selectStudyAid(conflicted, StudyAid.READINGS, false))
        assertEquals(0, conflictedStore.writes)
        assertTrue("Saving paused" in saveStatusMessage(conflicted.state.value))
        assertTrue(conflicted.state.value.snapshot.preferences.showRomaji.not())
        assertTrue(assertIs<SaveDecodeResult.Valid>(SaveCodec.decodeSave(backing.raw!!)).snapshot.preferences.showRomaji)
        assertTrue(conflicted.reloadSavedState())
        assertTrue(conflicted.state.value.snapshot.preferences.showRomaji)
        assertTrue(conflicted.state.value.snapshot.preferences.showReadings)
    }

    @Test fun colorModeSelectionWritesOnlyChangesAndAppliesAcceptedChoices() {
        val store = CountingStore()
        val progress = owner(store)
        val applied = mutableListOf<SavedColorMode>()
        fun select(mode: SavedColorMode): ProgressMutationResult = selectColorMode(progress, mode) {
            applied += progress.state.value.snapshot.preferences.colorMode
        }
        assertEquals(ProgressMutationResult.Unchanged, select(SavedColorMode.SYSTEM))
        assertEquals(0, store.writes)
        assertTrue(applied.isEmpty())
        assertIs<PersistenceStatus.Fresh>(progress.state.value.status)
        assertEquals(ProgressMutationResult.Accepted, select(SavedColorMode.DARK))
        assertEquals(1, store.writes)
        assertEquals(listOf(SavedColorMode.DARK), applied)
        assertIs<PersistenceStatus.Saved>(progress.state.value.status)
        assertEquals(ProgressMutationResult.Unchanged, select(SavedColorMode.DARK))
        assertEquals(1, store.writes)
        assertEquals(ProgressMutationResult.Accepted, select(SavedColorMode.LIGHT))
        assertEquals(2, store.writes)
        assertEquals(ProgressMutationResult.Accepted, select(SavedColorMode.SYSTEM))
        assertEquals(3, store.writes)
        assertEquals(listOf(SavedColorMode.DARK, SavedColorMode.LIGHT, SavedColorMode.SYSTEM), applied)
        assertEquals(SavedColorMode.SYSTEM,
            assertIs<SaveDecodeResult.Valid>(SaveCodec.decodeSave(store.delegate.backing.raw!!)).snapshot.preferences.colorMode)
    }

    @Test fun colorModeFailureAndRetryNeverClaimPrematureSave() {
        val store = CountingStore()
        val progress = owner(store)
        store.delegate.writeFailure = StoreFailure.QUOTA
        var applied = 0
        assertEquals(ProgressMutationResult.Accepted, selectColorMode(progress, SavedColorMode.DARK) { applied++ })
        assertEquals(1, applied) // the chosen mode works in this view even if storage rejects it
        assertEquals(1, store.writes)
        assertNull(store.delegate.backing.raw)
        assertEquals(SavedColorMode.DARK, progress.state.value.snapshot.preferences.colorMode)
        assertTrue("Changes only in memory" in saveStatusMessage(progress.state.value))
        assertTrue("Saved in this browser" !in saveStatusMessage(progress.state.value))
        assertEquals(ProgressMutationResult.Unchanged, selectColorMode(progress, SavedColorMode.DARK) { applied++ })
        assertEquals(1, store.writes)
        assertEquals(1, applied)
        store.delegate.writeFailure = null
        progress.retrySaving()
        assertEquals(2, store.writes)
        assertIs<PersistenceStatus.Saved>(progress.state.value.status)
        assertTrue("Saved in this browser" in saveStatusMessage(progress.state.value))
        assertTrue("latest change was not retained" in saveStatusMessage(
            progress.state.value.copy(rejectedUpdate = SaveProblem.OVERSIZED)))
        assertEquals(SavedColorMode.DARK,
            assertIs<SaveDecodeResult.Valid>(SaveCodec.decodeSave(store.delegate.backing.raw!!)).snapshot.preferences.colorMode)
    }

    @Test fun protectedAndConflictedSavesDoNotClaimPersistenceForPreferences() {
        val protectedStore = CountingStore(MemoryProgressStore(
            com.github.nanaki_93.storage.MemoryProgressBacking("unreadable save")))
        val protected = owner(protectedStore)
        assertTrue("Saving paused" in saveStatusMessage(protected.state.value))
        assertTrue("unsupported version" in saveStatusMessage(protected.state.value.copy(
            status = PersistenceStatus.Protected(SaveProblem.UNSUPPORTED_VERSION))))
        assertEquals(ProgressMutationResult.Accepted, selectColorMode(protected, SavedColorMode.LIGHT) {})
        assertEquals(0, protectedStore.writes)
        assertEquals("unreadable save", protectedStore.delegate.backing.raw)
        val shared = com.github.nanaki_93.storage.MemoryProgressBacking()
        val store = CountingStore(MemoryProgressStore(shared))
        val first = owner(store)
        val second = owner(MemoryProgressStore(shared))
        second.mutate { com.github.nanaki_93.progress.changePreferences(it, it.preferences.copy(colorMode = SavedColorMode.DARK)) }
        assertIs<PersistenceStatus.Conflict>(first.state.value.status)
        assertTrue("Saving paused" in saveStatusMessage(first.state.value))
        assertEquals(ProgressMutationResult.Accepted, selectColorMode(first, SavedColorMode.LIGHT) {})
        assertEquals(0, store.writes)
        assertEquals(SavedColorMode.DARK,
            assertIs<SaveDecodeResult.Valid>(SaveCodec.decodeSave(shared.raw!!)).snapshot.preferences.colorMode)
    }

    @Test fun homeRecoveryActionsPreserveOriginalUntilExplicitConfirmation() {
        val store = CountingStore(MemoryProgressStore(
            com.github.nanaki_93.storage.MemoryProgressBacking("unreadable save")))
        val progress = owner(store)
        val downloads = mutableListOf<Triple<String, String, String>>()
        val exporter = ProgressDownloads(progress, { filename, type, text ->
            downloads += Triple(filename, type, text)
        }, { 1_000L })
        assertTrue(downloadMessage(exporter.exportCurrent()).contains("Validated progress export"))
        assertEquals("application/json;charset=utf-8", downloads.last().second)
        assertTrue(downloads.last().third != "unreadable save")
        assertTrue(downloadMessage(exporter.downloadProtectedOriginal()).contains("Unvalidated original recovery text"))
        assertEquals("unreadable save", downloads.last().third)
        assertEquals("text/plain;charset=utf-8", downloads.last().second)
        val cancelled = progress.beginProtectedReplacement()!!
        assertTrue(progress.cancelProtectedReplacement(cancelled))
        assertEquals(ProtectedReplacementResult.Stale, progress.confirmProtectedReplacement(cancelled))
        assertEquals(0, store.writes)
        assertEquals("unreadable save", store.delegate.backing.raw)
        val confirmed = progress.beginProtectedReplacement()!!
        assertTrue(replacementMessage(progress.confirmProtectedReplacement(confirmed)).contains("replaced"))
        assertEquals(1, store.writes)
        assertIs<PersistenceStatus.Saved>(progress.state.value.status)
        assertEquals(DownloadResult.OriginalUnavailable, exporter.downloadProtectedOriginal())

        val backing = com.github.nanaki_93.storage.MemoryProgressBacking()
        val staleStore = CountingStore(MemoryProgressStore(backing))
        val stale = owner(staleStore)
        val other = owner(MemoryProgressStore(backing))
        other.mutate { com.github.nanaki_93.progress.changePreferences(it,
            it.preferences.copy(colorMode = SavedColorMode.DARK)) }
        assertIs<PersistenceStatus.Conflict>(stale.state.value.status)
        assertIs<PersistenceStatus.Conflict>(stale.keepThisView())
        assertEquals(0, staleStore.writes)
        assertTrue(stale.reloadSavedState())
        assertEquals(0, staleStore.writes)
        assertEquals(SavedColorMode.DARK, stale.state.value.snapshot.preferences.colorMode)
    }

    @Test fun recoveryAndReloadApplyLoadedColorOnlyAfterSuccess() {
        val protectedStore = MemoryProgressStore(com.github.nanaki_93.storage.MemoryProgressBacking("unreadable save"))
        val protected = owner(protectedStore)
        var silkMode = ColorMode.DARK
        var applied = 0
        val applyProtected = {
            silkMode = initialSilkMode(protected) { ColorMode.LIGHT }
            applied++
            Unit
        }
        val failedToken = protected.beginProtectedReplacement()!!
        protectedStore.writeFailure = StoreFailure.QUOTA
        assertEquals(ProtectedReplacementResult.Failure(StoreFailure.QUOTA),
            replaceProtectedAndApplyMode(protected, failedToken, applyProtected))
        assertEquals(ColorMode.DARK, silkMode)
        assertEquals(0, applied)
        protectedStore.writeFailure = null
        val token = protected.beginProtectedReplacement()!!
        assertEquals(ProtectedReplacementResult.Replaced, replaceProtectedAndApplyMode(protected, token, applyProtected))
        assertEquals(SavedColorMode.SYSTEM, protected.state.value.snapshot.preferences.colorMode)
        assertEquals(ColorMode.LIGHT, silkMode) // system preference after fresh replacement
        assertEquals(1, applied)
        assertEquals(ProtectedReplacementResult.Stale, replaceProtectedAndApplyMode(protected, token, applyProtected))
        assertEquals(1, applied)

        val backing = com.github.nanaki_93.storage.MemoryProgressBacking()
        val staleStore = MemoryProgressStore(backing)
        val stale = owner(staleStore)
        val other = owner(MemoryProgressStore(backing))
        var reloadedMode = ColorMode.LIGHT
        var reloadApplications = 0
        val applyReload = {
            reloadedMode = initialSilkMode(stale) { ColorMode.LIGHT }
            reloadApplications++
            Unit
        }
        other.mutate { com.github.nanaki_93.progress.changePreferences(it,
            it.preferences.copy(colorMode = SavedColorMode.DARK)) }
        assertIs<PersistenceStatus.Conflict>(stale.state.value.status)
        staleStore.readFailure = StoreFailure.DENIED
        assertTrue(!reloadSavedAndApplyMode(stale, applyReload))
        assertEquals(ColorMode.LIGHT, reloadedMode)
        assertEquals(0, reloadApplications)
        staleStore.readFailure = null
        assertTrue(reloadSavedAndApplyMode(stale, applyReload))
        assertEquals(SavedColorMode.DARK, stale.state.value.snapshot.preferences.colorMode)
        assertEquals(ColorMode.DARK, reloadedMode)
        assertEquals(1, reloadApplications)
    }

    @Test fun homeRestoreSelectionAndConfirmationLeaveSessionAndModeUntouchedUntilWriteSucceeds() = runTest {
        val store = CountingStore()
        val progress = owner(store)
        val practice = coordinator(this, BundledContentLoader(seedSource()), progress)
        practice.load()
        runCurrent()
        practice.start("practice-kana-a-i")
        val session = assertIs<LocalPracticeState.Ready>(practice.state.value).session!!
        val previous = progress.state.value.snapshot
        val raw = store.delegate.backing.raw
        val platform = object : BackupFilePlatform {
            var completed: ((Result<ByteArray>) -> Unit)? = null
            override fun byteSize(file: Any) = 100L
            override fun read(file: Any, completed: (Result<ByteArray>) -> Unit): BackupFileResource {
                this.completed = completed
                return BackupFileResource { this.completed = null }
            }
            override fun timeout(delayMs: Int, expired: () -> Unit) = BackupFileResource { }
        }
        val flow = BackupFlowCoordinator(progress, BackupFileReader(platform))
        var applied = 0
        val imported = previous.copy(snapshotId = "imported_id", preferences = previous.preferences.copy(colorMode = SavedColorMode.DARK))
        val json = BackupCodec.encodeBackup(imported, "1.0", 900)
        flow.select(Unit, "same.json")
        platform.completed!!(Result.success(json.encodeToByteArray()))
        assertIs<BackupFlowState.Preview>(flow.state.value)
        assertSame(session, assertIs<LocalPracticeState.Ready>(practice.state.value).session)
        assertEquals(raw, store.delegate.backing.raw)
        assertEquals(0, applied)
        flow.requestConfirmation()
        flow.cancel()
        assertEquals(BackupFlowState.Idle, confirmRestoreAndApplyMode(flow) { applied++ })
        assertEquals(0, applied)
        assertEquals(raw, store.delegate.backing.raw)
        assertSame(session, assertIs<LocalPracticeState.Ready>(practice.state.value).session)
        flow.select(Unit, "same.json")
        platform.completed!!(Result.success(json.encodeToByteArray()))
        flow.requestConfirmation()
        store.delegate.writeFailure = StoreFailure.QUOTA
        assertIs<BackupFlowState.Failure>(confirmRestoreAndApplyMode(flow) { applied++ })
        assertEquals(0, applied)
        assertEquals(raw, store.delegate.backing.raw)
        assertEquals(previous, progress.state.value.snapshot)
        assertSame(session, assertIs<LocalPracticeState.Ready>(practice.state.value).session)
        store.delegate.writeFailure = null
        flow.renewReview()
        flow.requestConfirmation()
        assertIs<BackupFlowState.Success>(confirmRestoreAndApplyMode(flow) { applied++ })
        assertEquals(1, applied)
        assertEquals(SavedColorMode.DARK, progress.state.value.snapshot.preferences.colorMode)
        assertNull(assertIs<LocalPracticeState.Ready>(practice.state.value).session)
        confirmRestoreAndApplyMode(flow) { applied++ }
        assertEquals(1, applied)
        flow.dispose()
        practice.dispose()
    }

    @Test fun homeResetConfirmationCancelFailureAndBothScopesApplyModeOnlyOnSuccess() = runTest {
        val store = CountingStore()
        val progress = owner(store)
        selectColorMode(progress, SavedColorMode.DARK) {}
        val practice = coordinator(this, BundledContentLoader(seedSource()), progress)
        practice.load()
        runCurrent()
        practice.start("practice-kana-a-i")
        val session = assertIs<LocalPracticeState.Ready>(practice.state.value).session!!
        val before = progress.state.value.snapshot
        val raw = store.delegate.backing.raw
        val generation = progress.generation
        var applications = 0
        var visibleMode = SavedColorMode.DARK
        val apply = { applications++; visibleMode = progress.state.value.snapshot.preferences.colorMode; Unit }
        val canceled = assertIs<ReplacementPreparation.Ready>(progress.beginReset(ResetScope.PROGRESS_ONLY)).token
        assertTrue(progress.cancelReplacement(canceled))
        assertEquals(ReplacementResult.Stale, confirmResetAndApplyMode(progress, canceled, apply))
        assertEquals(raw, store.delegate.backing.raw)
        assertEquals(before, progress.state.value.snapshot)
        assertEquals(generation, progress.generation)
        assertSame(session, assertIs<LocalPracticeState.Ready>(practice.state.value).session)
        assertEquals(0, applications)

        val failed = assertIs<ReplacementPreparation.Ready>(progress.beginReset(ResetScope.PROGRESS_ONLY)).token
        store.delegate.writeFailure = StoreFailure.QUOTA
        val failure = confirmResetAndApplyMode(progress, failed, apply)
        assertEquals(ReplacementResult.Failure(StoreFailure.QUOTA), failure)
        assertTrue("Current progress and preferences remain active" in resetResultMessage(ResetScope.PROGRESS_ONLY, failure))
        assertEquals(raw, store.delegate.backing.raw)
        assertEquals(before, progress.state.value.snapshot)
        assertEquals(generation, progress.generation)
        assertSame(session, assertIs<LocalPracticeState.Ready>(practice.state.value).session)
        assertEquals(SavedColorMode.DARK, visibleMode)
        assertEquals(0, applications)
        store.delegate.writeFailure = null

        val progressToken = assertIs<ReplacementPreparation.Ready>(progress.beginReset(ResetScope.PROGRESS_ONLY)).token
        assertEquals(ReplacementResult.Replaced, confirmResetAndApplyMode(progress, progressToken, apply))
        assertTrue("Progress reset saved" in resetResultMessage(ResetScope.PROGRESS_ONLY, ReplacementResult.Replaced))
        assertEquals(1, applications)
        assertEquals(SavedColorMode.DARK, visibleMode)
        assertTrue(progress.state.value.snapshot.lessonProgress.isEmpty())
        assertTrue(progress.state.value.snapshot.practiceProgress.isEmpty())
        assertTrue(progress.state.value.snapshot.reviewItems.isEmpty())
        assertNull(assertIs<LocalPracticeState.Ready>(practice.state.value).session)
        assertEquals(ReplacementResult.Stale, confirmResetAndApplyMode(progress, progressToken, apply))
        assertEquals(1, applications)

        val fullToken = assertIs<ReplacementPreparation.Ready>(progress.beginReset(ResetScope.FULL_LEARNER_STATE)).token
        assertEquals(ReplacementResult.Replaced, confirmResetAndApplyMode(progress, fullToken, apply))
        assertTrue("Full learner reset saved" in resetResultMessage(ResetScope.FULL_LEARNER_STATE, ReplacementResult.Replaced))
        assertEquals(SavedColorMode.SYSTEM, visibleMode)
        assertEquals(2, applications)
        practice.dispose()
    }

    @Test fun homeProtectedResetEligibilityAndFailedFullResetKeepOriginalAndMode() {
        val store = MemoryProgressStore(com.github.nanaki_93.storage.MemoryProgressBacking("unreadable save"))
        val progress = owner(store)
        assertEquals(ReplacementPreparation.Blocked, progress.beginReset(ResetScope.PROGRESS_ONLY))
        val token = assertIs<ReplacementPreparation.Ready>(progress.beginReset(ResetScope.FULL_LEARNER_STATE)).token
        store.writeFailure = StoreFailure.DENIED
        var applied = 0
        assertEquals(ReplacementResult.Failure(StoreFailure.DENIED), confirmResetAndApplyMode(progress, token) { applied++ })
        assertEquals(0, applied)
        assertEquals("unreadable save", store.backing.raw)
        assertEquals("unreadable save", progress.originalProtectedRaw)
        assertIs<PersistenceStatus.Protected>(progress.state.value.status)
    }

    @Test fun restoreMessagesAreFixedAndDoNotContainImportedOrPlatformData() {
        assertTrue("timed out" in restoreErrorMessage(BackupFlowError.Read(BackupReadError.TIMED_OUT)))
        assertTrue("not supported" in restoreErrorMessage(BackupFlowError.Validation(BackupProblem.UNSUPPORTED_FORMAT)))
        assertTrue("blocked" in restoreFailureMessage(BackupConfirmationError.Blocked))
    }

    @Test fun homeWiresLocalLoadAndDisposalWithoutLegacyInitialization() {
        val fs: dynamic = js("require('fs')")
        val path: dynamic = js("require('path')")
        val file = "site/src/jsMain/kotlin/com/github/nanaki_93/pages/Index.kt"
        var root: String = js("process.cwd()") as String
        while (!(fs.existsSync(path.resolve(root, file)) as Boolean)) {
            val parent = path.dirname(root) as String
            check(parent != root) { "Home source not found" }
            root = parent
        }
        val home = fs.readFileSync(path.resolve(root, file), "utf8") as String
        val player = fs.readFileSync(path.resolve(root, "site/src/jsMain/kotlin/com/github/nanaki_93/pages/PracticePlayer.kt"), "utf8") as String
        for (required in listOf("DisposableEffect(coordinator)", "coordinator.load()", "coordinator.dispose()",
            "LocalPracticeState.Loading", "LocalPracticeState.Empty", "LocalPracticeState.Error",
            "LocalPracticeState.Ready", "coordinator::retryLoad", "coordinator.start(set.id)",
            "practiceTopicGroups(current.content)", "set.title")) {
            assertTrue(required in home, "Home missing $required")
        }
        for (obsolete in listOf("ConfigLoader", "AuthService", "GameService", "SessionManager",
            "userId", "login", "GameMode", "LevelListRequest", "GameStatistics", "delay(", "launchSafe")) {
            assertTrue(obsolete !in home && obsolete !in player, "Home still contains $obsolete")
        }
        assertTrue("PracticePlayer(session, current.content.practiceSets[session.setId], studyAids, coordinator::dispatch)" in home,
            "Home hands the active session to the practice player")
        for (required in listOf("promptAnswer(exercise, null, draft, assessment, exampleRevealed)",
            "PracticeCommand.Submit(session.id, session.revision, answer)", "InputType.Radio",
            "JapaneseResponseArea(draft, { draft = it })", "Legend {", "Label(attrs", "Input(type =",
            "JapanesePassage(japanese,", "AuthoredFeedbackContent(feedback, studyAids)", "remember(session.id, exercise.id)")) {
            assertTrue(required in player, "Player missing native prompt feature $required")
        }
        val productionUi = player.substringAfter("is ProductionExercise -> {", "").substringBefore("    val validation = view.validation")
        assertTrue("if (!exampleRevealed)" in productionUi && "Show an example" in productionUi)
        assertTrue("if (exercise is ProductionExercise && exampleRevealed)" in player)
        assertTrue("if (exampleRevealed) assessment?.let" in player)
        assertTrue(productionUi.indexOf("Show an example") < productionUi.indexOf("How did yours compare?"))
        assertTrue("JapaneseStudyText(example, studyAids)" in productionUi, "Revealed example must honor study aids")
        for (unsafe in listOf("innerHTML", "unsafeHTML", "SearchableTextInput", "localStorage")) {
            assertTrue(unsafe !in home && unsafe !in player, "Practice contains unsafe or legacy behavior: $unsafe")
        }
        for (required in listOf("SessionView.Complete ->", "is SessionView.Review ->",
            "PracticeCommand.Reveal(session.id, session.revision)",
            "PracticeCommand.Continue(session.id, session.revision)", "session.missedIndices", "session.askedAgain",
            "PracticeCommand.Return(session.id, session.revision)", "PracticeCommand.Restart(session.id, session.revision, session.id)",
            "PracticeCommand.Leave(session.id, session.revision)", "counts.selfAssessed",
            "Nothing here is graded for you")) {
            assertTrue(required in player, "Player missing feedback/navigation feature $required")
        }
        val promptUi = player.substringAfter("private fun PracticePrompt(").substringBefore("private fun AnswerLine(")
        val widgetFile = "site/src/jsMain/kotlin/com/github/nanaki_93/components/widgets/JapaneseTextPresentation.kt"
        val passageUi = fs.readFileSync(path.resolve(root, widgetFile), "utf8") as String
        val feedbackUi = player.substringAfter("private fun PracticeFeedback(") + passageUi
        val topicsFile = "site/src/jsMain/kotlin/com/github/nanaki_93/pages/Topics.kt"
        val topicsUi = fs.readFileSync(path.resolve(root, topicsFile), "utf8") as String
        assertTrue("PreviewJapaneseText(turn.text, preferences)" in topicsUi && "PreviewJapaneseText(phrase.text, preferences)" in topicsUi)
        val previewUi = passageUi.substringAfter("internal fun PreviewJapaneseText(").substringBefore("/** Shared authored feedback")
        val rendererUi = passageUi.substringAfter("internal fun JapanesePassage(").substringBefore("/** Optional support")
        assertTrue("JapanesePassage(text, aids.ruby, practiceTypography = false)" in previewUi,
            "Catalog previews must retain their original normal text size")
        assertTrue("if (practiceTypography) classes(\"practice-japanese\")" in rendererUi,
            "Only practice passages may opt into large practice typography")
        assertTrue("JapanesePassage(text, aids.ruby)" in passageUi.substringAfter("internal fun JapaneseStudyText(").substringBefore("/** Feedback"),
            "Practice support keeps its established typography")
        for (required in listOf("is AuthoredFeedback.Choice ->", "is AuthoredFeedback.Reading ->",
            "is AuthoredFeedback.Completion ->", "is AuthoredFeedback.Production ->",
            "attr(\"lang\", \"ja\")", "overflow-wrap", "visibleAids(text, preferences, answerHidden = false)")) {
            assertTrue(required in passageUi, "Missing shared Japanese rendering: $required")
        }
        for (required in listOf("ChoiceGrid(exercise, studyAids, chosenId = null, resolved = false)",
            "JapanesePassage(exercise.stimulus, showRuby = visibleAids(exercise.stimulus, studyAids, answerHidden = true).ruby)",
            "JapaneseStudyText(example, studyAids)")) {
            assertTrue(required in promptUi, "Unresolved prompt must not expose an aid: $required")
        }
        assertTrue("JapanesePassage(japanese, showRuby = visibleAids(japanese, studyAids, answerHidden = !resolved).ruby)" in player,
            "A choice shows its reading only once the question is resolved")
        assertTrue("japanese.translation" !in promptUi && "stimulus.reading" !in promptUi && "stimulus.romaji" !in promptUi)
        for (required in listOf("JapaneseFeedbackText(japanese, preferences)", "Reading: ${'$'}{text.reading}",
            "Meaning: ${'$'}it", "Gloss: ${'$'}it", "text.romaji?.takeIf { preferences.showRomaji }",
            "Explanation: ${'$'}{feedback.explanation}", "Authored examples, not a unique correct answer")) {
            assertTrue(required in feedbackUi || required in passageUi, "Feedback missing $required")
        }
        assertTrue("else P { Text(option.label.orEmpty()) }" in feedbackUi,
            "Label-only choices must not invent Japanese readings")
        assertTrue("if (text.segments.isEmpty() || !showRuby) Text(text.surface)" in passageUi)
        assertTrue("if (answerHidden) return VisibleAids(false, null, null, null)" in passageUi)
        assertTrue("TagElement<HTMLElement>(\"rt\"" in passageUi && "Text(segment.surface)" in passageUi)
        val saveUi = home.substringAfter("internal fun SavePreferencesSection(").substringBefore("/** Reset is a separate")
        for (required in listOf("progress.state.collectAsState()", "H2 { Text(\"Save & preferences\") }",
            "saveStatusMessage(saved)", "PersistenceStatus.MemoryOnly", "progress.retrySaving()",
            "Fieldset {", "Legend { Text(\"Color mode\") }", "InputType.Radio", "Label(attrs",
            "SavedColorMode.SYSTEM", "SavedColorMode.LIGHT", "SavedColorMode.DARK",
            "selectColorMode(progress, mode)", "colorModeState.value = initialSilkMode(progress)")) {
            assertTrue(required in saveUi, "Home missing save/preference control: $required")
        }
        // The shared shell lives in the default PageLayout when present; otherwise AppEntry renders it.
        val pageLayoutFile = "site/src/jsMain/kotlin/com/github/nanaki_93/components/layouts/PageLayout.kt"
        val shellFile = if (fs.existsSync(path.resolve(root, pageLayoutFile)) as Boolean) pageLayoutFile
            else "site/src/jsMain/kotlin/com/github/nanaki_93/AppEntry.kt"
        val layout = fs.readFileSync(path.resolve(root, shellFile), "utf8") as String
        val settings = fs.readFileSync(path.resolve(root, "site/src/jsMain/kotlin/com/github/nanaki_93/pages/Settings.kt"), "utf8") as String
        assertTrue("LocalSaveStatus()" in layout, "Save status must render outside content loading states")
        assertTrue("SavePreferencesSection(LocalProgress.current)" in settings, "Settings must retain save controls")
        assertTrue("not saved" !in home && "lost when" !in home, "Home still claims checkpoints are never saved")
        val launchUi = home.substringAfter("val checkpoints = coordinator.savedCheckpoints()").substringBefore("// Commands capture")
        for (required in listOf("PracticeCheckpointResolution.Available", "PracticeCheckpointResolution.Unavailable",
            "CheckpointView.COMPLETE", "coordinator.resume(set.id)", "coordinator.start(set.id)",
            "coordinator.startFreshAfterUnavailable(setId)", "resolution.missingSet", "checkpoint is preserved",
            "TagElement<HTMLElement>(\"details\"", "TagElement<HTMLElement>(\"summary\"",
            "group.topic.title", "group.topic.description", "Goal: ${'$'}{set.description}",
            "minOf(10, set.exercises.size)", "Start ${'$'}{set.title}")) {
            assertTrue(required in launchUi, "Home missing guarded resume/start: $required")
        }
        assertTrue("practiceTopicGroups(current.content)" in launchUi)
        val recoveryUi = home.substringAfter("H2 { Text(\"Local progress actions\") }").substringBefore("Fieldset {")
        for (required in listOf("downloads.exportCurrent()", "downloads.downloadProtectedOriginal()",
            "progress.originalProtectedRaw != null", "progress.beginProtectedReplacement()",
            "progress.cancelProtectedReplacement(it)", "replaceProtectedAndApplyMode(progress, token)",
            "progress.keepThisView()", "reloadSavedAndApplyMode(progress)", "Cancel reload", "Cancel replacement",
            "Confirm discard and reload", "Confirm replace unreadable save", "unvalidated", "unsaved changes and drafts")) {
            assertTrue(required in recoveryUi, "Home missing safe recovery control: $required")
        }
        assertTrue("localStorage" !in recoveryUi && "innerHTML" !in recoveryUi)
        val aidUi = saveUi.substringAfter("Legend { Text(\"Study aids\") }").substringBefore("Legend { Text(\"Color mode\") }")
        for (required in listOf("InputType.Checkbox", "Label(attrs", "saved.snapshot.preferences.showReadings",
            "saved.snapshot.preferences.showTranslation", "saved.snapshot.preferences.showRomaji",
            "selectStudyAid(progress, aid, it.value)", "Some hints stay hidden")) {
            assertTrue(required in aidUi, "Home missing owner-backed study control: $required")
        }
        assertTrue("localStorage" !in aidUi && "coordinator." !in aidUi)
        val restoreUi = home.substringAfter("private fun RestoreSection(").substringBefore("internal fun downloadMessage(")
        for (required in listOf("InputType.File", "Label(attrs", "restore.select(file", "input.value = \"\"",
            "onClick { restore.cancel() }",
            "restore.cancel()", "restore.dispose()", "RestorePreview(details)", "Replace, not merge",
            "Export current progress before restore", "Confirm restore and replace", "Cancel restore",
            "Unavailable (bare save)", "details.migratedFrom", "details.completedLessonCount",
            "details.practiceCheckpointCount", "details.reviewItemCount", "Availability against the current catalog was not checked")) {
            assertTrue(required in home || required in restoreUi, "Home missing restore control: $required")
        }
        assertTrue("innerHTML" !in restoreUi && "localStorage" !in restoreUi)
        assertTrue("Text(\"File: ${'$'}{details.filename}\")" in restoreUi)
        assertTrue("if (wasConfirming && it is BackupFlowState.Success) apply()" in home)
        assertTrue("replaceProtectedAndApplyMode(progress, token) {\n                        colorModeState.value = initialSilkMode(progress)" in recoveryUi)
        val resetUi = home.substringAfter("private fun ResetSection(").substringBefore("private fun utcDate(")
        for (required in listOf("Reset progress…", "Reset all learner data and preferences…",
            "ResetScope.PROGRESS_ONLY", "ResetScope.FULL_LEARNER_STATE", "progress.beginReset(",
            "progress.cancelReplacement(it.token)", "Confirm Reset progress", "Confirm Reset all learner data and preferences",
            "Cancel progress reset", "Cancel full reset", "Export current progress before reset",
            "saved.status !is PersistenceStatus.Protected", "unreadable", "romaji is hidden",
            "browser, device, and site origin", "manually transfer", "Offline content is not cleared",
            "confirmResetAndApplyMode(progress, pending.token, applyMode)")) {
            assertTrue(required in resetUi, "Home missing safe reset control: $required")
        }
        assertTrue("localStorage" !in resetUi && "innerHTML" !in resetUi && "clear()" !in resetUi)
        assertTrue("if (it == ReplacementResult.Replaced) apply()" in home)
        assertTrue("reloadSavedAndApplyMode(progress) { colorModeState.value = initialSilkMode(progress) }" in recoveryUi)
        val navigation = fs.readFileSync(path.resolve(root, "site/src/jsMain/kotlin/com/github/nanaki_93/components/widgets/LearningNavigation.kt"), "utf8") as String
        assertTrue("LearningNavigation()" in layout && "\"/settings\"" in navigation,
            "Recovery controls must be reachable even on content load failure")
        val app = fs.readFileSync(path.resolve(root, "site/src/jsMain/kotlin/com/github/nanaki_93/AppEntry.kt"), "utf8") as String
        val css = fs.readFileSync(path.resolve(root, "site/src/jsMain/resources/public/learning.css"), "utf8") as String
        val tokens = fs.readFileSync(path.resolve(root, ".mockups/design-system/tokens.css"), "utf8") as String
        assertTrue("setAttribute(\"data-theme\", if (mode == ColorMode.DARK) \"dark\" else \"light\")" in app &&
            "[data-theme=\"dark\"]" in tokens && "--surface-elevated: var(--color-bg-secondary)" in css &&
            "background: var(--color-bg-primary)" in css && "background: var(--color-bg-secondary)" in css,
            "The selected theme must reach the page and card surfaces through the canonical CSS tokens")
        val reviewUi = player.substringAfter("is SessionView.Review ->").substringBefore("SessionView.Complete ->")
        assertTrue("PracticeCommand.Return(" in reviewUi)
        for (forbidden in listOf("PracticeCommand.Submit(", "PracticeCommand.Retry(", "PracticeCommand.Continue(", "PracticeCommand.Skip(", "PracticeCommand.Reveal(")) {
            assertTrue(forbidden !in reviewUi, "History must be read-only: $forbidden")
        }
        val styles = fs.readFileSync(path.resolve(root, "site/src/jsMain/kotlin/com/github/nanaki_93/components/styles/JpStyles.kt"), "utf8") as String
        val practiceStyles = styles.substringAfter("registerStyleBase(\".practice-answer\")").substringBefore("registerStyleBase(\".practice-choice\")")
        assertTrue(".outline(" !in practiceStyles, "Native practice fields must retain a visible focus outline")
        val saveStyles = styles.substringAfter("registerStyleBase(\".save-preferences\")").substringBefore("object Colors")
        assertTrue("FlexWrap.Wrap" in saveStyles && ".outline(" !in saveStyles,
            "Native save controls need responsive wrapping and visible focus outlines")
        val buttons = fs.readFileSync(path.resolve(root, "site/src/jsMain/kotlin/com/github/nanaki_93/components/widgets/BaseComponents.kt"), "utf8") as String
        val secondary = buttons.substringAfter("fun SecondaryButton(").substringBefore("// Simplified Action Button")
        assertTrue("Styles.ButtonSecondary.toModifier().then(" in secondary &&
            "ColorMode.current == ColorMode.DARK" in secondary &&
            "Modifier.color(Colors.DarkText).border(2.px, LineStyle.Solid, Colors.DarkBorder)" in secondary &&
            ".outline(" !in secondary,
            "Secondary actions, including Retry saving, need legible text/borders on dark cards without removing focus")
    }

    @Test fun activePagesAreLocalOnlyAndLegacyConfigurationIsRetired() {
        val fs: dynamic = js("require('fs')")
        val path: dynamic = js("require('path')")
        val pages = "site/src/jsMain/kotlin/com/github/nanaki_93/pages/"
        var root: String = js("process.cwd()") as String
        while (!(fs.existsSync(path.resolve(root, pages, "Index.kt")) as Boolean)) {
            val parent = path.dirname(root) as String
            check(parent != root) { "Active page sources not found" }
            root = parent
        }
        val forbiddenImports = Regex("^import\\s+com\\.github\\.nanaki_93\\.(?:config|service|models|util\\.launchSafe)(?:\\.|$)")
        for (page in (fs.readdirSync(path.resolve(root, pages)) as Array<String>).filter { it.endsWith(".kt") }) {
            val source = fs.readFileSync(path.resolve(root, pages, page), "utf8") as String
            for (line in source.lines()) {
                assertTrue(!forbiddenImports.containsMatchIn(line), "$page imports a legacy runtime dependency: $line")
            }
            for (legacy in listOf("ConfigLoader", "AuthService", "GameService", "SessionManager", "launchSafe",
                "AppConfig", "GameMode", "LevelListRequest", "GameStatistics")) {
                assertTrue(legacy !in source, "$page uses $legacy")
            }
        }
        assertTrue(!(fs.existsSync(path.resolve(root, pages, "Login.kt")) as Boolean), "Legacy login route must stay retired")
        for (resource in listOf("config.json", "config.prod.json", "public/config.json", "public/config.prod.json")) {
            assertTrue(!(fs.existsSync(path.resolve(root, "site/src/jsMain/resources", resource)) as Boolean),
                "Obsolete API configuration still exists: $resource")
        }
        assertTrue(!(fs.existsSync(path.resolve(root, "site/src/jsMain/kotlin/com/github/nanaki_93/config/Config.kt")) as Boolean),
            "ConfigLoader still exists")
    }

    @Test fun practiceEmptyStatesAreDerivedFromReadyContentWithoutHidingLessons() = runTest {
        val content = seed().content
        val lessonOnly = content.copy(practiceSets = emptyMap())
        val emptySets = content.copy(practiceSets = content.practiceSets.mapValues { (_, set) ->
            set.copy(exercises = emptyList())
        })
        val usable = content.practiceSets.values.first()
        val mixed = emptySets.copy(practiceSets = emptySets.practiceSets +
            (usable.id to usable))
        for ((bundle, expected) in listOf(
            lessonOnly to EmptyContentReason.NO_PRACTICE,
            emptySets to EmptyContentReason.EMPTY_PRACTICE_SETS,
        )) {
            assertTrue(bundle.lessons.isNotEmpty())
            val progress = owner()
            val practice = coordinator(this, { CatalogLoad.Ready(bundle) }, progress)
            try {
                practice.load()
                runCurrent()
                assertEquals(expected, assertIs<LocalPracticeState.Empty>(practice.state.value).reason)
                assertTrue(progress.state.value.snapshot.practiceProgress.isEmpty())
                practice.start(usable.id) // empty Home cannot start a session
                assertEquals(expected, assertIs<LocalPracticeState.Empty>(practice.state.value).reason)
            } finally {
                practice.dispose()
                progress.dispose()
            }
        }
        val practice = coordinator(this, { CatalogLoad.Ready(mixed) })
        try {
            practice.load()
            runCurrent()
            assertEquals(listOf(usable.id), assertIs<LocalPracticeState.Ready>(practice.state.value)
                .availablePracticeSets.keys.toList())
        } finally {
            practice.dispose()
        }
    }

    @Test fun failedLoadCanRetryAndEmptyCanReload() = runTest {
        val valid = seed()
        var attempts = 0
        val coordinator = coordinator(this, {
            if (++attempts == 1) throw BundledContentException("catalog.json", "untrusted server body")
            valid
        })
        coordinator.load()
        runCurrent()
        val error = assertIs<LocalPracticeState.Error>(coordinator.state.value)
        assertEquals(LoadErrorKind.CONTENT, error.kind)
        assertEquals("catalog.json", error.affectedPath)
        assertTrue(!error.safeMessage.contains("untrusted"))
        coordinator.retryLoad()
        assertIs<LocalPracticeState.Loading>(coordinator.state.value)
        runCurrent()
        assertIs<LocalPracticeState.Ready>(coordinator.state.value)
        assertEquals(2, attempts)
        coordinator.retryLoad() // no accidental reload from ready
        assertEquals(2, attempts)
        var empty = true
        val other = coordinator(this, {
            if (empty) CatalogLoad.Ready(valid.content.copy(practiceSets = emptyMap())) else valid
        })
        other.load()
        runCurrent()
        assertEquals(EmptyContentReason.NO_PRACTICE, assertIs<LocalPracticeState.Empty>(other.state.value).reason)
        empty = false
        other.retryLoad()
        runCurrent()
        assertIs<LocalPracticeState.Ready>(other.state.value)

        var catalogEmpty = true
        val manifestEmpty = coordinator(this, {
            if (catalogEmpty) CatalogLoad.Empty(EmptyContentReason.EMPTY_CATALOG) else valid
        })
        manifestEmpty.load()
        runCurrent()
        assertEquals(EmptyContentReason.EMPTY_CATALOG,
            assertIs<LocalPracticeState.Empty>(manifestEmpty.state.value).reason)
        catalogEmpty = false
        manifestEmpty.retryLoad()
        runCurrent()
        assertIs<LocalPracticeState.Ready>(manifestEmpty.state.value)
        manifestEmpty.dispose()
    }

    @Test fun loadErrorsExposeTypedKindWithoutExaminingDiagnosticText() = runTest {
        val failures = listOf(
            BundledContentException("practice/broken.json", "untrusted", ContentHttpException(503)) to LoadErrorKind.HTTP,
            BundledContentException("practice/broken.json", "untrusted") to LoadErrorKind.CONTENT,
            IllegalStateException("untrusted") to LoadErrorKind.UNEXPECTED,
        )
        for ((failure, expected) in failures) {
            val coordinator = coordinator(this, { throw failure })
            coordinator.load()
            runCurrent()
            val error = assertIs<LocalPracticeState.Error>(coordinator.state.value)
            assertEquals(expected, error.kind)
            assertEquals(if (failure is BundledContentException) "practice/broken.json" else null, error.affectedPath)
            assertTrue(!error.safeMessage.contains("untrusted"))
        }
    }

    @Test fun replacedLoadsAreCancelledAndLateResultsCannotOverwriteSuccessOrFailure() = runTest {
        val valid = seed()
        val release = CompletableDeferred<CatalogLoad>()
        var cancelled = 0
        var attempts = 0
        val coordinator = coordinator(this, {
            if (++attempts == 1) {
                try { withContext(NonCancellable) { release.await() } }
                finally { cancelled++ }
            } else valid
        })
        coordinator.load()
        runCurrent()
        coordinator.load()
        runCurrent()
        assertIs<LocalPracticeState.Ready>(coordinator.state.value)
        release.complete(CatalogLoad.Empty(EmptyContentReason.EMPTY_CATALOG))
        runCurrent()
        assertIs<LocalPracticeState.Ready>(coordinator.state.value)
        assertEquals(1, cancelled)

        val lateFailure = CompletableDeferred<Unit>()
        attempts = 0
        val second = coordinator(this, {
            if (++attempts == 1) {
                withContext(NonCancellable) { lateFailure.await() }
                error("late failure")
            } else valid
        })
        second.load()
        runCurrent()
        second.load()
        runCurrent()
        lateFailure.complete(Unit)
        runCurrent()
        assertIs<LocalPracticeState.Ready>(second.state.value)
    }

    @Test fun disposedLoadCannotPublishEvenIfItsSourceIgnoresCancellation() = runTest {
        val release = CompletableDeferred<Unit>()
        val valid = seed()
        val coordinator = coordinator(this, {
            withContext(NonCancellable) { release.await() }
            valid
        })
        coordinator.load()
        runCurrent()
        coordinator.dispose()
        release.complete(Unit)
        runCurrent()
        assertIs<LocalPracticeState.Loading>(coordinator.state.value)
        coordinator.load()
        assertIs<LocalPracticeState.Loading>(coordinator.state.value)
    }

    @Test fun cancelledPracticeLoadInLiveScopeCanRetry() = runTest {
        val valid = seed()
        var calls = 0
        val coordinator = coordinator(this, {
            if (++calls == 1) throw CancellationException("private cancellation")
            valid
        })
        coordinator.load()
        runCurrent()
        val stopped = assertIs<LocalPracticeState.Error>(coordinator.state.value)
        assertEquals(LoadErrorKind.CANCELLED, stopped.kind)
        assertEquals("Practice loading stopped. Retry the load or open Topics / Learn.", stopped.safeMessage)
        assertNull(stopped.affectedPath)
        assertTrue("private" !in stopped.safeMessage)
        coordinator.retryLoad()
        assertIs<LocalPracticeState.Loading>(coordinator.state.value)
        runCurrent()
        assertIs<LocalPracticeState.Ready>(coordinator.state.value)
        assertEquals(2, calls)
        coordinator.dispose()
    }

    @Test fun alreadyCancelledScopeCannotLeavePracticeLoadStuck() = runTest {
        val parent = Job()
        parent.cancel()
        var calls = 0
        val valid = seed()
        val coordinator = coordinator(CoroutineScope(coroutineContext + parent), {
            calls++
            valid
        })
        coordinator.load()
        runCurrent()
        val error = assertIs<LocalPracticeState.Error>(coordinator.state.value)
        assertEquals(LoadErrorKind.CANCELLED, error.kind)
        assertEquals("Practice loading stopped. Open Topics / Learn or Settings to continue.", error.safeMessage)
        assertNull(error.affectedPath)
        assertEquals(0, calls)
        // A dead parent cannot run a new load; the error and its navigation exits remain.
        coordinator.retryLoad()
        runCurrent()
        assertSame(error, coordinator.state.value)
        assertEquals(0, calls)
        coordinator.dispose()
    }

    @Test fun scopeCancelledDuringPracticeLoadDoesNotPublishLateResult() = runTest {
        val parent = Job()
        val late = CompletableDeferred<CatalogLoad>()
        var calls = 0
        val coordinator = coordinator(CoroutineScope(coroutineContext + parent), {
            calls++
            withContext(NonCancellable) { late.await() }
        })
        coordinator.load()
        runCurrent()
        assertIs<LocalPracticeState.Loading>(coordinator.state.value)
        parent.cancel()
        late.complete(seed())
        runCurrent()
        val cancelled = assertIs<LocalPracticeState.Error>(coordinator.state.value)
        assertEquals(LoadErrorKind.CANCELLED, cancelled.kind)
        assertEquals("Practice loading stopped. Open Topics / Learn or Settings to continue.", cancelled.safeMessage)
        assertNull(cancelled.affectedPath)
        coordinator.retryLoad()
        runCurrent()
        assertSame(cancelled, coordinator.state.value)
        assertEquals(1, calls)
        coordinator.dispose()
    }

    @Test fun supersededOrDisposedCancellationStaysSilent() = runTest {
        val valid = seed()
        val release = CompletableDeferred<Unit>()
        var attempts = 0
        val superseded = coordinator(this, {
            if (++attempts == 1) {
                withContext(NonCancellable) { release.await() }
                throw CancellationException("private superseded cancellation")
            }
            valid
        })
        superseded.load()
        runCurrent()
        superseded.load()
        runCurrent()
        val ready = assertIs<LocalPracticeState.Ready>(superseded.state.value)
        release.complete(Unit)
        runCurrent()
        assertSame(ready, superseded.state.value)
        assertEquals(2, attempts)
        superseded.dispose()

        val disposedRelease = CompletableDeferred<Unit>()
        var disposedCalls = 0
        val disposed = coordinator(this, {
            disposedCalls++
            withContext(NonCancellable) { disposedRelease.await() }
            throw CancellationException("private disposed cancellation")
        })
        disposed.load()
        runCurrent()
        disposed.dispose()
        disposedRelease.complete(Unit)
        runCurrent()
        assertIs<LocalPracticeState.Loading>(disposed.state.value)
        disposed.retryLoad()
        runCurrent()
        assertIs<LocalPracticeState.Loading>(disposed.state.value)
        assertEquals(1, disposedCalls)
    }

    @Test fun invalidActionsAndEvaluatorFailuresRetainSessionWithRetryOrLeave() = runTest {
        val valid = seed()
        var fail = true
        val coordinator = coordinator(this, { valid }, reducer = { state, command ->
            if (fail && command is PracticeCommand.Submit) error("private evaluator diagnostic")
            reduce(state, command)
        })
        coordinator.load()
        runCurrent()
        coordinator.start("practice-kana-a-i")
        val before = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        val command = PracticeCommand.Submit(before.id, before.revision, PracticeAnswer.Choice("option-kana-a"))
        coordinator.dispatch(command)
        val broken = assertIs<LocalPracticeState.Ready>(coordinator.state.value)
        assertSame(before, broken.session)
        assertEquals(0, broken.session!!.counts.completed)
        assertEquals(PracticeOperation.DISPATCH, broken.operationError!!.operation)
        assertTrue(!broken.operationError.safeMessage.contains("private"))
        coordinator.dispatch(command) // only the explicit retry may repeat a failed action
        assertSame(before, assertIs<LocalPracticeState.Ready>(coordinator.state.value).session)
        fail = false
        coordinator.retryOperation(broken.operationError)
        val recovered = assertIs<LocalPracticeState.Ready>(coordinator.state.value)
        assertNull(recovered.operationError)
        assertEquals(SessionView.Feedback(0), recovered.session!!.view)
        coordinator.dispatch(command)
        assertEquals(1, assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!.counts.completed)
        coordinator.dispatch(PracticeCommand.Leave(before.id, recovered.session.revision))
        assertNull(assertIs<LocalPracticeState.Ready>(coordinator.state.value).session)
        coordinator.start("practice-kana-a-i")
        val fresh = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        assertTrue(fresh.id > before.id)
        coordinator.dispatch(command)
        assertSame(fresh, assertIs<LocalPracticeState.Ready>(coordinator.state.value).session)
    }

    @Test fun failedFeedbackNavigationRetainsOutcomeUntilExplicitRetryOrLeave() = runTest {
        val valid = seed()
        var fail = true
        val coordinator = coordinator(this, { valid }, reducer = { state, command ->
            if (fail && command is PracticeCommand.Continue) error("private navigation failure")
            reduce(state, command)
        })
        coordinator.load()
        runCurrent()
        coordinator.start("practice-kana-a-i")
        fun ready() = assertIs<LocalPracticeState.Ready>(coordinator.state.value)
        val first = ready().session!!
        coordinator.dispatch(PracticeCommand.Reveal(first.id, first.revision))
        val feedback = ready().session!!
        val advance = PracticeCommand.Continue(feedback.id, feedback.revision)
        coordinator.dispatch(advance)
        val error = ready().operationError!!
        assertSame(feedback, ready().session)
        assertEquals(1, ready().session!!.counts.revealed)
        coordinator.dispatch(PracticeCommand.Leave(feedback.id, feedback.revision)) // blocked until retry or leave error
        assertSame(feedback, ready().session)
        fail = false
        coordinator.retryOperation(error)
        assertNull(ready().operationError)
        assertEquals(SessionView.Prompt(1), ready().session!!.view)
        coordinator.dispatch(advance) // old feedback action is stale
        assertEquals(SessionView.Prompt(1), ready().session!!.view)
        val next = ready().session!!
        coordinator.dispatch(PracticeCommand.Skip(next.id, next.revision))
        val lastFeedback = ready().session!!
        fail = true
        coordinator.dispatch(PracticeCommand.Continue(lastFeedback.id, lastFeedback.revision))
        val lastError = ready().operationError!!
        assertSame(lastFeedback, ready().session)
        coordinator.leave(lastError)
        assertNull(ready().session)
        assertNull(ready().operationError)
    }

    @Test fun onlyCommittedFrontiersWriteAndRestartPreservesOtherProgress() = runTest {
        val content = seed().content
        val store = CountingStore()
        val progress = owner(store)
        val lesson = LessonProgress("unknown-lesson", 1, 1000, LessonStage.SITUATION)
        val review = ReviewItemProgress("unknown-item", "unknown-document", ReviewOutcome.GOOD, 1000,
            lastActionToken = "review-token")
        assertEquals(com.github.nanaki_93.storage.ProgressMutationResult.Accepted, progress.mutate {
            ProgressUpdate.Applied(it.copy(lessonProgress = listOf(lesson), reviewItems = listOf(review)))
        })
        val coordinator = coordinator(this, { CatalogLoad.Ready(content) }, progress)
        coordinator.load()
        runCurrent()
        val initial = store.writes
        assertEquals(1, initial) // seeded unrelated progress, not content load
        coordinator.start("missing-set")
        assertEquals(initial, store.writes)
        coordinator.start("practice-kana-a-i")
        fun session() = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        fun checkpoint() = progress.state.value.snapshot.practiceProgress.single()
        assertEquals(initial + 1, store.writes)
        assertEquals(CheckpointView.PROMPT, checkpoint().view)
        val first = session()
        coordinator.start(first.setId)
        coordinator.dispatch(PracticeCommand.Submit(first.id, first.revision, PracticeAnswer.Choice("missing")))
        assertEquals(initial + 1, store.writes) // invalid input changes UI validation, not save
        val valid = session()
        val submit = PracticeCommand.Submit(valid.id, valid.revision, PracticeAnswer.Choice("option-kana-a"))
        coordinator.dispatch(submit)
        coordinator.dispatch(submit)
        assertEquals(initial + 2, store.writes)
        assertEquals(CheckpointView.FEEDBACK, checkpoint().view)
        val revision = progress.state.value.snapshot.revision
        coordinator.dispatch(PracticeCommand.Previous(session().id, session().revision)) // first feedback: no history
        assertEquals(revision, progress.state.value.snapshot.revision)
        val retry = PracticeCommand.Retry(session().id, session().revision)
        coordinator.dispatch(retry)
        coordinator.dispatch(retry)
        assertEquals(initial + 3, store.writes)
        assertEquals(emptyList(), checkpoint().outcomes)
        val skip = PracticeCommand.Skip(session().id, session().revision)
        coordinator.dispatch(skip)
        coordinator.dispatch(skip)
        assertEquals(initial + 4, store.writes)
        val advance = PracticeCommand.Continue(session().id, session().revision)
        coordinator.dispatch(advance)
        coordinator.dispatch(advance)
        assertEquals(initial + 5, store.writes)
        assertEquals(CheckpointView.PROMPT, checkpoint().view)
        coordinator.dispatch(PracticeCommand.Previous(session().id, session().revision))
        coordinator.dispatch(PracticeCommand.Next(session().id, session().revision))
        assertEquals(initial + 5, store.writes) // history navigation is not a transition
        val reveal = PracticeCommand.Reveal(session().id, session().revision)
        coordinator.dispatch(reveal)
        assertEquals(initial + 6, store.writes)
        val finish = PracticeCommand.Continue(session().id, session().revision)
        coordinator.dispatch(finish)
        coordinator.dispatch(finish)
        // Both items were missed. The second look opens without a write and saves only what improves.
        assertEquals(SessionView.Prompt(0, again = true), session().view)
        assertEquals(initial + 6, store.writes)
        assertEquals(CheckpointView.FEEDBACK, checkpoint().view)
        assertNull(checkpoint().lastCompletedAtEpochMs)
        coordinator.dispatch(PracticeCommand.Submit(session().id, session().revision, PracticeAnswer.Choice("option-kana-a")))
        assertEquals(initial + 7, store.writes)
        assertEquals(com.github.nanaki_93.progress.CompactOutcome.CORRECT, checkpoint().outcomes[0])
        coordinator.dispatch(PracticeCommand.Continue(session().id, session().revision))
        assertEquals(SessionView.Prompt(1, again = true), session().view)
        coordinator.dispatch(PracticeCommand.Reveal(session().id, session().revision)) // revealed again: nothing new
        coordinator.dispatch(PracticeCommand.Continue(session().id, session().revision))
        assertEquals(SessionView.Prompt(1, again = true), session().view)
        assertEquals(initial + 7, store.writes)
        assertEquals(CheckpointView.FEEDBACK, checkpoint().view)
        coordinator.dispatch(PracticeCommand.Submit(session().id, session().revision, PracticeAnswer.Text("i")))
        assertEquals(initial + 8, store.writes)
        val done = PracticeCommand.Continue(session().id, session().revision)
        coordinator.dispatch(done)
        coordinator.dispatch(done)
        assertEquals(initial + 9, store.writes)
        assertEquals(CheckpointView.COMPLETE, checkpoint().view)
        val completedAt = checkpoint().lastCompletedAtEpochMs
        coordinator.dispatch(PracticeCommand.Previous(session().id, session().revision))
        coordinator.dispatch(PracticeCommand.Return(session().id, session().revision))
        assertEquals(initial + 9, store.writes)
        val old = session()
        val restart = PracticeCommand.Restart(old.id, old.revision, old.id)
        coordinator.dispatch(restart)
        coordinator.dispatch(restart)
        assertEquals(initial + 10, store.writes)
        assertEquals(CheckpointView.PROMPT, checkpoint().view)
        assertEquals(completedAt, checkpoint().lastCompletedAtEpochMs)
        assertEquals(listOf(lesson), progress.state.value.snapshot.lessonProgress)
        assertEquals(listOf(review), progress.state.value.snapshot.reviewItems)
        val latest = checkpoint()
        coordinator.dispatch(PracticeCommand.Leave(session().id, session().revision))
        assertEquals(initial + 10, store.writes)
        assertEquals(latest, checkpoint())
        coordinator.load() // content reload does not erase the stored checkpoint or auto-resume
        runCurrent()
        assertNull(assertIs<LocalPracticeState.Ready>(coordinator.state.value).session)
        assertEquals(latest, checkpoint())
        assertEquals(progress.state.value.snapshot, assertIs<SaveDecodeResult.Valid>(SaveCodec.decodeSave(store.delegate.backing.raw!!)).snapshot)
    }

    @Test fun acceptedActionsRemainInMemoryAfterQuotaFailureWithoutRepeatedWrites() = runTest {
        val content = seed().content
        val store = CountingStore()
        val progress = owner(store)
        val coordinator = coordinator(this, { CatalogLoad.Ready(content) }, progress)
        coordinator.load()
        runCurrent()
        coordinator.start("practice-kana-a-i")
        val storedStart = store.delegate.backing.raw!!
        val revision = progress.state.value.snapshot.revision
        store.delegate.writeFailure = StoreFailure.QUOTA
        var session = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        coordinator.dispatch(PracticeCommand.Skip(session.id, session.revision))
        assertEquals(2, store.writes)
        assertIs<PersistenceStatus.MemoryOnly>(progress.state.value.status)
        session = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        coordinator.dispatch(PracticeCommand.Continue(session.id, session.revision))
        assertEquals(2, store.writes)
        assertEquals(revision, progress.state.value.snapshot.revision)
        assertEquals(storedStart, store.delegate.backing.raw)
        assertEquals(CheckpointView.PROMPT, progress.state.value.snapshot.practiceProgress.single().view)
        store.delegate.writeFailure = null
        progress.retrySaving()
        assertEquals(3, store.writes)
        assertEquals(revision + 1, progress.state.value.snapshot.revision)
        assertEquals(progress.state.value.snapshot,
            assertIs<SaveDecodeResult.Valid>(SaveCodec.decodeSave(store.delegate.backing.raw!!)).snapshot)
    }

    @Test fun startingAndRestartingOneSetDoesNotReplaceOtherSet() = runTest {
        val content = seed().content
        val set = content.practiceSets.getValue("practice-kana-a-i")
        val second = set.copy(id = "practice-kana-extra")
        val store = CountingStore()
        val progress = owner(store)
        val coordinator = coordinator(this, { CatalogLoad.Ready(content.copy(practiceSets = content.practiceSets + (second.id to second))) }, progress)
        coordinator.load()
        runCurrent()
        coordinator.start(second.id)
        val first = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        coordinator.dispatch(PracticeCommand.Skip(first.id, first.revision))
        val otherRecord = progress.state.value.snapshot.practiceProgress.single()
        coordinator.dispatch(PracticeCommand.Leave(first.id, first.revision + 1))
        assertEquals(2, store.writes)
        coordinator.start(set.id)
        var current = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        coordinator.dispatch(PracticeCommand.Restart(current.id, current.revision, current.id))
        current = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        assertEquals(4, store.writes)
        assertEquals(setOf(second.id, set.id), progress.state.value.snapshot.practiceProgress.map { it.setId }.toSet())
        assertEquals(otherRecord, progress.state.value.snapshot.practiceProgress.first { it.setId == second.id })
        assertEquals(0, current.counts.completed)
    }

    @Test fun failedReducerAndProductionDraftsNeverWrite() = runTest {
        val content = seed().content
        val original = content.practiceSets.getValue("practice-kana-a-i")
        val production = ProductionExercise("write-response", "Write", listOf(JapaneseText("はい", "はい", translation = "yes")), listOf("Be polite"))
        val set = original.copy(exercises = listOf(production))
        val store = CountingStore()
        val progress = owner(store)
        var fail = true
        val coordinator = coordinator(this, { CatalogLoad.Ready(content.copy(practiceSets = mapOf(set.id to set))) },
            progress, reducer = { session, command ->
                if (fail && command is PracticeCommand.Submit) error("private failure")
                reduce(session, command)
            })
        coordinator.load()
        runCurrent()
        coordinator.start(set.id)
        assertEquals(1, store.writes)
        val first = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        // Revealing the example in the prompt is UI-local; no reducer command is dispatched.
        assertNull(promptAnswer(production, null, "はい", Assessment.MET_CRITERIA, false))
        assertEquals(1, store.writes)
        val command = PracticeCommand.Submit(first.id, first.revision,
            PracticeAnswer.SelfAssessment("private response", Assessment.MET_CRITERIA))
        coordinator.dispatch(command)
        assertEquals(1, store.writes)
        fail = false
        coordinator.retryOperation(assertIs<LocalPracticeState.Ready>(coordinator.state.value).operationError!!)
        assertEquals(2, store.writes)
        coordinator.dispatch(command)
        assertEquals(2, store.writes)
        assertTrue("private response" !in store.delegate.backing.raw!!)
    }

    @Test fun failedStartCanRetryAndLeaveAndRestartUsesCoordinatorIdentity() = runTest {
        val valid = seed()
        var fail = true
        val coordinator = coordinator(this, { valid }, sessionFactory = { id, set, limit ->
            if (fail) error("private factory diagnostic")
            startSession(id, set, limit)
        })
        coordinator.load()
        runCurrent()
        coordinator.start("practice-kana-a-i")
        val error = assertIs<LocalPracticeState.Ready>(coordinator.state.value)
        assertNull(error.session)
        assertEquals(PracticeOperation.START, error.operationError!!.operation)
        coordinator.leave(error.operationError)
        assertNull(assertIs<LocalPracticeState.Ready>(coordinator.state.value).operationError)
        coordinator.start("practice-kana-a-i")
        val secondError = assertIs<LocalPracticeState.Ready>(coordinator.state.value).operationError!!
        fail = false
        coordinator.retryOperation(error.operationError) // stale error action must not affect a later failure
        assertNull(assertIs<LocalPracticeState.Ready>(coordinator.state.value).session)
        coordinator.leave(error.operationError)
        assertEquals(secondError, assertIs<LocalPracticeState.Ready>(coordinator.state.value).operationError)
        coordinator.retryOperation(secondError)
        var session = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        val oldId = session.id
        coordinator.dispatch(PracticeCommand.Restart(oldId, session.revision, oldId))
        session = assertIs<LocalPracticeState.Ready>(coordinator.state.value).session!!
        assertTrue(session.id > oldId)
        assertEquals(0, session.counts.completed)
        coordinator.dispatch(PracticeCommand.Restart(oldId, 0, Long.MAX_VALUE))
        assertSame(session, assertIs<LocalPracticeState.Ready>(coordinator.state.value).session)
    }

    // Deterministic adversarial reentrancy: injected callbacks replace or dispose state mid-operation.
    // These guard the invalidation contract; they do not claim browser callbacks routinely do this.
    private val adversarialSetId = "practice-kana-a-i"

    @Test fun clockTriggeredOwnerReloadRejectsObsoletePracticeCheckpoint() = runTest {
        val valid = seed()
        val store = CountingStore()
        val progress = owner(store)
        var reloadOnClock = false
        val practice = LocalPracticeCoordinator(this, progress, { valid }, ::reduce, ::startSession, now = {
            if (reloadOnClock) progress.reloadSavedState()
            1_000L
        })
        try {
            practice.load()
            runCurrent()
            practice.start(adversarialSetId)
            val session = assertIs<LocalPracticeState.Ready>(practice.state.value).session!!
            val writes = store.writes
            val before = progress.state.value.snapshot.practiceProgress
            assertEquals(CheckpointView.PROMPT, before.single().view)
            reloadOnClock = true
            val submit = PracticeCommand.Submit(session.id, session.revision, PracticeAnswer.Choice("option-kana-a"))
            practice.dispatch(submit)
            val ready = assertIs<LocalPracticeState.Ready>(practice.state.value)
            assertNull(ready.session)
            assertNull(ready.operationError)
            assertEquals(writes, store.writes)
            assertEquals(before, progress.state.value.snapshot.practiceProgress)
            assertTrue(progress.state.value.snapshot.practiceProgress.none { it.view == CheckpointView.FEEDBACK })
            val generation = progress.generation
            practice.dispatch(submit) // the old command cannot reach the reducer, clock or owner
            assertTrue(ready === practice.state.value, "Old command must not replace the published state")
            assertEquals(writes, store.writes)
            assertEquals(generation, progress.generation)
        } finally {
            practice.dispose()
            progress.dispose()
        }
    }

    @Test fun clockTriggeredResetKeepsReplacementProgressIntact() = runTest {
        val valid = seed()
        val store = CountingStore()
        val progress = owner(store)
        var resetOnClock = false
        var preparation: ReplacementPreparation? = null
        var replacement: ReplacementResult? = null
        val practice = LocalPracticeCoordinator(this, progress, { valid }, ::reduce, ::startSession, now = {
            if (resetOnClock) {
                resetOnClock = false
                val prepared = progress.beginReset(ResetScope.PROGRESS_ONLY)
                preparation = prepared
                if (prepared is ReplacementPreparation.Ready) replacement = progress.confirmReplacement(prepared.token)
            }
            1_000L
        })
        try {
            practice.load()
            runCurrent()
            practice.start(adversarialSetId)
            val session = assertIs<LocalPracticeState.Ready>(practice.state.value).session!!
            val writes = store.writes
            assertEquals(1, progress.state.value.snapshot.practiceProgress.size)
            resetOnClock = true
            practice.dispatch(PracticeCommand.Skip(session.id, session.revision)) // a committed transition
            assertIs<ReplacementPreparation.Ready>(preparation)
            assertEquals(ReplacementResult.Replaced, replacement)
            val ready = assertIs<LocalPracticeState.Ready>(practice.state.value)
            assertNull(ready.session)
            assertNull(ready.operationError)
            assertTrue(progress.state.value.snapshot.practiceProgress.isEmpty())
            assertEquals(writes + 1, store.writes) // only the reset itself wrote
            assertTrue(assertIs<SaveDecodeResult.Valid>(SaveCodec.decodeSave(store.delegate.backing.raw!!))
                .snapshot.practiceProgress.isEmpty())
        } finally {
            practice.dispose()
            progress.dispose()
        }
    }

    @Test fun reducerTriggeredOwnerReloadCannotResurrectSessionOrWrite() = runTest {
        val valid = seed()
        val store = CountingStore()
        val progress = owner(store)
        var reloadInReducer = false
        val practice = coordinator(this, { valid }, progress, reducer = { session, command ->
            if (reloadInReducer) progress.reloadSavedState()
            reduce(session, command)
        })
        try {
            practice.load()
            runCurrent()
            practice.start(adversarialSetId)
            val session = assertIs<LocalPracticeState.Ready>(practice.state.value).session!!
            val writes = store.writes
            val before = progress.state.value.snapshot.practiceProgress
            reloadInReducer = true
            practice.dispatch(PracticeCommand.Submit(session.id, session.revision, PracticeAnswer.Choice("option-kana-a")))
            val ready = assertIs<LocalPracticeState.Ready>(practice.state.value)
            assertNull(ready.session)
            assertNull(ready.operationError)
            assertEquals(writes, store.writes)
            assertEquals(before, progress.state.value.snapshot.practiceProgress)
        } finally {
            practice.dispose()
            progress.dispose()
        }
    }

    @Test fun reducerReloadThenFailureAttachesNoStaleErrorOrRetry() = runTest {
        val valid = seed()
        val store = CountingStore()
        val progress = owner(store)
        var reloadAndFail = false
        val practice = coordinator(this, { valid }, progress, reducer = { session, command ->
            if (reloadAndFail) {
                progress.reloadSavedState()
                error("private reducer diagnostic")
            }
            reduce(session, command)
        })
        try {
            practice.load()
            runCurrent()
            practice.start(adversarialSetId)
            val session = assertIs<LocalPracticeState.Ready>(practice.state.value).session!!
            val writes = store.writes
            reloadAndFail = true
            practice.dispatch(PracticeCommand.Submit(session.id, session.revision, PracticeAnswer.Choice("option-kana-a")))
            val ready = assertIs<LocalPracticeState.Ready>(practice.state.value)
            assertNull(ready.operationError)
            assertNull(ready.session)
            assertEquals(writes, store.writes)
            practice.retryOperation(PracticeOperationError(PracticeOperation.DISPATCH, "stale", 1))
            assertTrue(ready === practice.state.value, "A stale retry must not act on the replacement state")
            assertEquals(writes, store.writes)
            reloadAndFail = false
            practice.start(adversarialSetId) // the replacement state starts normally
            val fresh = assertIs<LocalPracticeState.Ready>(practice.state.value)
            assertNull(fresh.operationError)
            assertEquals(SessionView.Prompt(0), fresh.session!!.view)
            assertTrue(fresh.session.id > session.id)
            assertEquals(writes + 1, store.writes)
        } finally {
            practice.dispose()
            progress.dispose()
        }
    }

    @Test fun sessionFactoryTriggeredReloadPublishesNoStartedSession() = runTest {
        val valid = seed()
        val store = CountingStore()
        val progress = owner(store)
        var reloadInFactory = false
        val practice = coordinator(this, { valid }, progress, sessionFactory = { id, set, limit ->
            if (reloadInFactory) progress.reloadSavedState()
            startSession(id, set, limit)
        })
        try {
            practice.load()
            runCurrent()
            val writes = store.writes
            reloadInFactory = true
            practice.start(adversarialSetId)
            val ready = assertIs<LocalPracticeState.Ready>(practice.state.value)
            assertNull(ready.session)
            assertNull(ready.operationError)
            assertTrue(progress.state.value.snapshot.practiceProgress.isEmpty())
            assertEquals(writes, store.writes)
        } finally {
            practice.dispose()
            progress.dispose()
        }
    }

    @Test fun disposalInsideCallbackWritesAndPublishesNothing() = runTest {
        val valid = seed()
        val store = CountingStore()
        val progress = owner(store)
        lateinit var practice: LocalPracticeCoordinator
        var disposeInReducer = false
        practice = coordinator(this, { valid }, progress, reducer = { session, command ->
            if (disposeInReducer) practice.dispose()
            reduce(session, command)
        })
        try {
            practice.load()
            runCurrent()
            practice.start(adversarialSetId)
            val published = practice.state.value
            val session = assertIs<LocalPracticeState.Ready>(published).session!!
            val writes = store.writes
            val before = progress.state.value.snapshot.practiceProgress
            disposeInReducer = true
            practice.dispatch(PracticeCommand.Submit(session.id, session.revision, PracticeAnswer.Choice("option-kana-a")))
            assertTrue(published === practice.state.value, "A disposed operation must not publish")
            assertEquals(writes, store.writes)
            assertEquals(before, progress.state.value.snapshot.practiceProgress)
        } finally {
            practice.dispose()
        }

        // Disposal from the clock, sampled just before persistence, is rejected the same way.
        lateinit var clocked: LocalPracticeCoordinator
        var disposeOnClock = false
        clocked = LocalPracticeCoordinator(this, progress, { valid }, ::reduce, ::startSession, now = {
            if (disposeOnClock) clocked.dispose()
            1_000L
        })
        try {
            clocked.load()
            runCurrent()
            val published = clocked.state.value
            val writes = store.writes
            val before = progress.state.value.snapshot.practiceProgress
            disposeOnClock = true
            clocked.start("practice-katakana-basic-vowels-k-reading")
            assertTrue(published === clocked.state.value, "A disposed start must not publish")
            assertEquals(writes, store.writes)
            assertEquals(before, progress.state.value.snapshot.practiceProgress)
        } finally {
            clocked.dispose()
            progress.dispose()
        }
    }

    @Test fun preferenceChangeInsideCallbackDoesNotInvalidateOperation() = runTest {
        val valid = seed()
        val store = CountingStore()
        val progress = owner(store)
        var changeAidOnClock = false
        var aidResult: ProgressMutationResult? = null
        val practice = LocalPracticeCoordinator(this, progress, { valid }, ::reduce, ::startSession, now = {
            if (changeAidOnClock) {
                changeAidOnClock = false
                aidResult = selectStudyAid(progress, StudyAid.ROMAJI, true)
            }
            1_000L
        })
        try {
            practice.load()
            runCurrent()
            practice.start(adversarialSetId)
            val session = assertIs<LocalPracticeState.Ready>(practice.state.value).session!!
            val writes = store.writes
            val generation = progress.generation
            assertTrue(!progress.state.value.snapshot.preferences.showRomaji)
            changeAidOnClock = true
            practice.dispatch(PracticeCommand.Submit(session.id, session.revision, PracticeAnswer.Choice("option-kana-a")))
            assertEquals(ProgressMutationResult.Accepted, aidResult)
            assertEquals(generation, progress.generation) // preferences never replace the owner
            val advanced = assertIs<LocalPracticeState.Ready>(practice.state.value)
            assertNull(advanced.operationError)
            assertEquals(session.id, advanced.session!!.id)
            assertEquals(SessionView.Feedback(0), advanced.session.view)
            assertEquals(writes + 2, store.writes) // the preference and the checkpoint
            val snapshot = progress.state.value.snapshot
            assertTrue(snapshot.preferences.showRomaji)
            assertEquals(CheckpointView.FEEDBACK, snapshot.practiceProgress.single().view)
            val decoded = assertIs<SaveDecodeResult.Valid>(SaveCodec.decodeSave(store.delegate.backing.raw!!)).snapshot
            assertTrue(decoded.preferences.showRomaji)
            assertEquals(CheckpointView.FEEDBACK, decoded.practiceProgress.single().view)
        } finally {
            practice.dispose()
            progress.dispose()
        }
    }
}
