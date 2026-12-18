package com.github.nanaki_93.content

import com.github.nanaki_93.progress.SaveEnvelope
import com.github.nanaki_93.progress.StudyCalendar

/**
 * A short, realistic study day for a learner starting from zero: warm up with due reviews,
 * then learn the next few units of the roadmap. Pure projection of the save; it records nothing.
 */
enum class DailyTaskKind { REVIEW, LEARN, REPLAY }

data class DailyTask(
    val kind: DailyTaskKind,
    val title: String,
    val detail: String,
    val minutes: Int,
    val done: Boolean,
    val documentId: String? = null,
    val documentKind: DocumentKind? = null,
    val resumable: Boolean = false,
    /** Extra work after today's goal is met; never needed to finish the day. */
    val optional: Boolean = false,
)

data class StudyDayCell(val day: String, val weekday: String, val studied: Boolean, val today: Boolean)

/** The learner's local day and its [startEpochMs, endEpochMs) bounds, supplied by the browser. */
data class DayWindow(val day: String, val startEpochMs: Long, val endEpochMs: Long) {
    init {
        require(StudyCalendar.isValidDay(day)) { "Invalid day" }
        require(endEpochMs > startEpochMs) { "Empty day window" }
    }
    operator fun contains(epochMs: Long?): Boolean = epochMs != null && epochMs >= startEpochMs && epochMs < endEpochMs
}

data class DailyStudyPlan(
    val today: String,
    /** 1 on the first study day; counts days actually studied, not calendar days. */
    val dayNumber: Int,
    /** Consecutive study days ending today, or yesterday while today is still open. */
    val streak: Int,
    val studiedToday: Boolean,
    val totalStudyDays: Int,
    val week: List<StudyDayCell>,
    val stage: RoadmapPhaseId?,
    val tasks: List<DailyTask>,
) {
    val coreTasks: List<DailyTask> get() = tasks.filterNot { it.optional }
    val minutes: Int get() = coreTasks.sumOf { it.minutes }
    val allDone: Boolean get() = coreTasks.isNotEmpty() && coreTasks.all { it.done }
    val nextTask: DailyTask? get() = coreTasks.firstOrNull { !it.done && it.resumable }
        ?: coreTasks.firstOrNull { !it.done }
        ?: tasks.firstOrNull { !it.done }
}

/** New units per day by stage: kana sets are tiny, lessons are long. About 20–25 minutes in all. */
fun dailyQuota(stage: RoadmapPhaseId): Int = when (stage) {
    RoadmapPhaseId.SCRIPT_FOUNDATIONS -> 3
    RoadmapPhaseId.VOCABULARY_GRAMMAR_BRIDGE -> 2
    RoadmapPhaseId.LIVING_IN_JAPAN, RoadmapPhaseId.WORKING_IN_JAPAN -> 1
}

private data class PathItem(
    val id: String,
    val title: String,
    val kind: DocumentKind,
    val stage: RoadmapPhaseId,
    val minutes: Int,
    val completed: Boolean,
    val completedToday: Boolean,
    val resumable: Boolean,
    val updatedAtEpochMs: Long,
)

private const val SUPPLEMENTAL_LESSON_ID = "lesson-confirm-meeting-time"

fun projectDailyPlan(
    catalog: ContentCatalog,
    practiceSets: Map<String, PracticeSet>,
    lessons: Map<String, Lesson>,
    snapshot: SaveEnvelope,
    today: DayWindow,
    dueReviews: Int,
    newReviews: Int,
): DailyStudyPlan {
    val partition = partitionCurriculum(catalog, practiceSets, lessons)
    val practiceRecords = snapshot.practiceProgress.associateBy { it.setId }
    val lessonRecords = snapshot.lessonProgress.associateBy { it.lessonId }

    fun practiceItem(set: PracticeSet, stage: RoadmapPhaseId, minutes: Int): PathItem {
        val record = practiceRecords[set.id]
        return PathItem(
            set.id, set.title, DocumentKind.PRACTICE, stage, minutes,
            completed = isPracticeCompleted(set, snapshot),
            completedToday = record?.lastCompletedAtEpochMs in today,
            resumable = isPracticeResumable(set, snapshot),
            updatedAtEpochMs = record?.updatedAtEpochMs ?: 0,
        )
    }

    fun lessonItem(lesson: Lesson, stage: RoadmapPhaseId): PathItem {
        val record = lessonRecords[lesson.id]
        return PathItem(
            lesson.id, lesson.title, DocumentKind.LESSON, stage, lesson.durationMinutes,
            completed = record?.completedAtEpochMs != null,
            completedToday = record?.completedAtEpochMs in today,
            resumable = record != null && record.completedAtEpochMs == null,
            updatedAtEpochMs = record?.updatedAtEpochMs ?: 0,
        )
    }

    // The supplemental meeting-time seed stays available but comes after the core work lessons.
    val (supplemental, coreWork) = partition.workplaceLessons.partition { it.id == SUPPLEMENTAL_LESSON_ID }
    val path = partition.scriptSets.map { practiceItem(it, RoadmapPhaseId.SCRIPT_FOUNDATIONS, 4) } +
        partition.bridgeSets.map { practiceItem(it, RoadmapPhaseId.VOCABULARY_GRAMMAR_BRIDGE, 7) } +
        partition.lifeLessons.map { lessonItem(it, RoadmapPhaseId.LIVING_IN_JAPAN) } +
        (coreWork + supplemental).map { lessonItem(it, RoadmapPhaseId.WORKING_IN_JAPAN) }

    val doneToday = path.filter { it.completedToday }
    // An unfinished run comes first: finishing beats starting something new.
    val upcoming = path.filter { !it.completed && it.resumable }.sortedByDescending { it.updatedAtEpochMs } +
        path.filter { !it.completed && !it.resumable }
    val stage = (doneToday.firstOrNull() ?: upcoming.firstOrNull())?.stage
        ?: path.lastOrNull()?.stage

    val tasks = mutableListOf<DailyTask>()
    val reviewedToday = snapshot.reviewItems.count { it.lastReviewedAtEpochMs in today }
    if (dueReviews > 0 || newReviews > 0 || reviewedToday > 0) {
        val done = reviewedToday > 0 && dueReviews == 0
        val detail = when {
            dueReviews > 0 && newReviews > 0 -> "$dueReviews due · up to ${minOf(3, newReviews)} new cards"
            dueReviews > 0 -> "$dueReviews ${if (dueReviews == 1) "card is" else "cards are"} due"
            done -> "$reviewedToday ${if (reviewedToday == 1) "card" else "cards"} reviewed today"
            else -> "Meet up to ${minOf(3, newReviews)} new cards from what you learned"
        }
        tasks += DailyTask(
            DailyTaskKind.REVIEW, if (done) "Reviews done" else "Warm up with your reviews", detail,
            minutes = 5, done = done,
        )
    }

    if (stage != null) {
        val quota = dailyQuota(stage)
        for (item in doneToday.take(quota)) tasks += item.toTask(done = true)
        val remaining = (quota - doneToday.size).coerceAtLeast(0)
        for (item in upcoming.take(remaining)) tasks += item.toTask(done = false)
        // Goal met: offer (never require) the next unit for a learner with time left.
        if (remaining == 0) upcoming.firstOrNull()?.let { extra ->
            tasks += extra.toTask(done = false).copy(optional = true, title = "Extra: ${extra.title}")
        }
        if (upcoming.isEmpty()) {
            // Every unit is complete: keep speaking. Replay the lesson visited longest ago.
            val replay = path.filter { it.kind == DocumentKind.LESSON }.minByOrNull { it.updatedAtEpochMs }
            if (replay != null) {
                val replayedToday = snapshot.lessonProgress.any { it.updatedAtEpochMs in today }
                tasks += DailyTask(
                    DailyTaskKind.REPLAY, "Replay: ${replay.title}",
                    "Say the role-play aloud with hints hidden, then compare with the examples.",
                    minutes = replay.minutes, done = replayedToday,
                    documentId = replay.id, documentKind = DocumentKind.LESSON,
                )
            }
        }
    }

    val studied = snapshot.studyDays.toSet()
    val todayIndex = StudyCalendar.epochDay(today.day)
    val studiedToday = today.day in studied
    var cursor = if (studiedToday) todayIndex else todayIndex - 1
    var streak = 0
    while (StudyCalendar.dayOf(cursor) in studied) { streak++; cursor-- }
    val week = (6 downTo 0).map { back ->
        val day = StudyCalendar.dayOf(todayIndex - back)
        StudyDayCell(day, StudyCalendar.weekday(day), day in studied, back == 0)
    }
    return DailyStudyPlan(
        today = today.day,
        dayNumber = snapshot.studyDays.count { it < today.day } + 1,
        streak = streak,
        studiedToday = studiedToday,
        totalStudyDays = snapshot.studyDays.size,
        week = week,
        stage = stage,
        tasks = tasks,
    )
}

private fun PathItem.toTask(done: Boolean): DailyTask = DailyTask(
    kind = DailyTaskKind.LEARN,
    title = title,
    detail = when {
        done -> "Completed today"
        resumable -> "Continue where you stopped"
        kind == DocumentKind.LESSON -> "Lesson · about $minutes min"
        else -> "Practice set · about $minutes min"
    },
    minutes = minutes,
    done = done,
    documentId = id,
    documentKind = kind,
    resumable = resumable && !done,
)
