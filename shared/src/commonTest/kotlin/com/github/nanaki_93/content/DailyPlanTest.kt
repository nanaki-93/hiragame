package com.github.nanaki_93.content

import com.github.nanaki_93.progress.CheckpointExerciseType
import com.github.nanaki_93.progress.CheckpointView
import com.github.nanaki_93.progress.CompactOutcome
import com.github.nanaki_93.progress.LessonProgress
import com.github.nanaki_93.progress.LessonStage
import com.github.nanaki_93.progress.PracticeCheckpoint
import com.github.nanaki_93.progress.ReviewItemProgress
import com.github.nanaki_93.progress.ReviewOutcome
import com.github.nanaki_93.progress.SaveEnvelope
import kotlin.test.*

class DailyPlanTest {
    private val text = JapaneseText("あ", "あ", gloss = "Hiragana a")
    private val review = ReviewMetadata(
        ReviewStatus.REVIEWED, ReviewerType.AGENT, "2026-11-27", "note", "Original",
        RightsStatus.PUBLISHABLE, "Original",
    )
    private val choice = ChoiceExercise(
        "ex-1", "Choose", listOf(ChoiceOption("opt-a", text = text), ChoiceOption("opt-b", label = "No")),
        "opt-a", "Explanation",
    )
    private fun set(id: String, topic: String) = PracticeSet(1, 3, id, topic, "Title $id", "About $id", review = review, exercises = listOf(choice))
    private val kana = (1..4).map { set("practice-h$it", "kana-foundations") }
    private val grammar = (1..3).map { set("practice-g$it", "beginner-grammar") }
    private val lesson = Lesson(
        1, 3, "lesson-transport", "life-transport", "Transport", "At station", "Ask platform",
        AdvisoryDifficulty.BEGINNER, 12, emptyList(),
        Dialogue(listOf(Speaker("s1", "Staff", "Staff")), listOf(DialogueTurn("t1", "s1", text))),
        emptyList(), emptyList(), RolePlayObjective("Ask", listOf("Polite")), emptyList(), review,
        listOf(choice), null,
    )
    private val catalog = ContentCatalog(
        1, 3,
        listOf(
            Topic("kana-foundations", "Hiragana", "Hiragana"),
            Topic("beginner-grammar", "Grammar", "Grammar"),
            Topic("life-transport", "Transport", "Station"),
        ),
        (kana + grammar).map { ContentEntry(it.id, DocumentKind.PRACTICE, it.topicId, "practice/${it.id}.json") } +
            ContentEntry(lesson.id, DocumentKind.LESSON, lesson.topicId, "lessons/transport.json"),
    )
    private val sets = (kana + grammar).associateBy { it.id }
    private val lessons = mapOf(lesson.id to lesson)
    private val day = 86_400_000L
    // 2026-11-27 00:00 UTC; the browser supplies local bounds, UTC is fine for the pure function.
    private val todayStart = 1_795_737_600_000L
    private val today = DayWindow("2026-11-27", todayStart, todayStart + day)
    private val empty = SaveEnvelope(savedAtEpochMs = 1, snapshotId = "s", revision = 0)

    private fun completed(set: PracticeSet, at: Long) = PracticeCheckpoint(
        set.id, 3, at, "run_${set.id}", "t_${set.id}", listOf("ex-1"), listOf(CompactOutcome.CORRECT), 1,
        CheckpointView.COMPLETE, at, listOf(CheckpointExerciseType.CHOICE),
    )

    private fun plan(save: SaveEnvelope, due: Int = 0, fresh: Int = 0) =
        projectDailyPlan(catalog, sets, lessons, save, today, due, fresh)

    @Test fun dayOneIsThreeKanaSetsWithoutReviews() {
        val plan = plan(empty)
        assertEquals(1, plan.dayNumber)
        assertEquals(0, plan.streak)
        assertEquals(RoadmapPhaseId.SCRIPT_FOUNDATIONS, plan.stage)
        assertEquals(listOf("practice-h1", "practice-h2", "practice-h3"), plan.tasks.map { it.documentId })
        assertTrue(plan.tasks.none { it.done || it.optional })
        assertEquals(12, plan.minutes)
        assertEquals("practice-h1", plan.nextTask?.documentId)
        assertEquals(7, plan.week.size)
        assertEquals(StudyDayCell("2026-11-27", "Fri", studied = false, today = true), plan.week.last())
    }

    @Test fun workDoneTodayIsCheckedAndTheGoalOffersAnOptionalExtra() {
        val save = empty.copy(
            practiceProgress = kana.take(3).map { completed(it, todayStart + 1_000) },
            studyDays = listOf("2026-11-25", "2026-11-26", "2026-11-27"),
        )
        val plan = plan(save)
        assertEquals(3, plan.dayNumber)
        assertEquals(3, plan.streak)
        assertTrue(plan.allDone)
        assertEquals(listOf(true, true, true), plan.coreTasks.map { it.done })
        val extra = plan.tasks.last()
        assertTrue(extra.optional)
        assertEquals("practice-h4", extra.documentId)
        assertNull(plan.coreTasks.firstOrNull { !it.done })
    }

    @Test fun earlierCompletionsMoveThePathAndReviewsComeFirst() {
        val yesterday = todayStart - day / 2
        val save = empty.copy(
            practiceProgress = kana.map { completed(it, yesterday) },
            studyDays = listOf("2026-11-20", "2026-11-26"),
        )
        val plan = plan(save, due = 4, fresh = 2)
        assertEquals(3, plan.dayNumber)
        assertEquals(1, plan.streak) // yesterday still counts until today ends
        assertFalse(plan.studiedToday)
        assertEquals(RoadmapPhaseId.VOCABULARY_GRAMMAR_BRIDGE, plan.stage)
        assertEquals(DailyTaskKind.REVIEW, plan.tasks.first().kind)
        assertEquals("4 due · up to 2 new cards", plan.tasks.first().detail)
        assertEquals(listOf("practice-g1", "practice-g2"), plan.tasks.drop(1).map { it.documentId })
        assertEquals(listOf(false, false, false, false, false, true, false), plan.week.map { it.studied })
    }

    @Test fun reviewIsDoneOnlyWhenNothingIsDueAfterReviewingToday() {
        val record = ReviewItemProgress(
            "review-1", "practice-h1", ReviewOutcome.GOOD, todayStart + 5, todayStart + day * 3, day * 3, 2, 2, 0, "tok",
        )
        val save = empty.copy(reviewItems = listOf(record), practiceProgress = listOf(completed(kana[0], todayStart - day)))
        val done = plan(save, due = 0, fresh = 1).tasks.first()
        assertEquals(DailyTaskKind.REVIEW, done.kind)
        assertTrue(done.done)
        assertFalse(plan(save, due = 2).tasks.first().done)
        assertTrue(plan(empty.copy(practiceProgress = listOf(completed(kana[0], todayStart - day)))).tasks.none { it.kind == DailyTaskKind.REVIEW })
    }

    @Test fun anUnfinishedRunComesBeforeTheNextNewUnit() {
        val running = PracticeCheckpoint(
            "practice-g2", 3, todayStart - 10, "run", "t", listOf("ex-1"), emptyList(), 0,
            CheckpointView.PROMPT, null, listOf(CheckpointExerciseType.CHOICE),
        )
        val save = empty.copy(practiceProgress = kana.map { completed(it, todayStart - day) } + running)
        val tasks = plan(save).tasks
        assertEquals(listOf("practice-g2", "practice-g1"), tasks.map { it.documentId })
        assertTrue(tasks.first().resumable)
        val withReview = plan(save, due = 3)
        assertEquals("practice-g2", withReview.nextTask?.documentId)
        assertEquals(DailyTaskKind.REVIEW, withReview.tasks.first().kind)
        assertEquals(DailyTaskKind.REVIEW, plan(empty, due = 1).nextTask?.kind)
    }

    @Test fun lessonStagesTakeOneLessonAndAFinishedPathReplaysRolePlays() {
        val allSets = (kana + grammar).map { completed(it, todayStart - day) }
        val lessonDay = plan(empty.copy(practiceProgress = allSets))
        assertEquals(RoadmapPhaseId.LIVING_IN_JAPAN, lessonDay.stage)
        assertEquals(listOf("lesson-transport"), lessonDay.tasks.map { it.documentId })
        assertEquals(12, lessonDay.minutes)

        val finished = empty.copy(
            practiceProgress = allSets,
            lessonProgress = listOf(LessonProgress("lesson-transport", 3, todayStart - day, LessonStage.SUMMARY, null, todayStart - day)),
        )
        val replay = plan(finished).tasks.single()
        assertEquals(DailyTaskKind.REPLAY, replay.kind)
        assertFalse(replay.done)
        assertEquals("lesson-transport", replay.documentId)
    }

    @Test fun aStreakBreaksAfterAMissedDay() {
        val plan = plan(empty.copy(studyDays = listOf("2026-11-23", "2026-11-24", "2026-11-25")))
        assertEquals(0, plan.streak)
        assertEquals(4, plan.dayNumber)
        assertEquals(3, plan.totalStudyDays)
    }
}
