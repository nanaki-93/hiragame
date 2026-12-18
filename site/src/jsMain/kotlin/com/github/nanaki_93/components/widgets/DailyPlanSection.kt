package com.github.nanaki_93.components.widgets

import androidx.compose.runtime.Composable
import com.github.nanaki_93.content.DailyStudyPlan
import com.github.nanaki_93.content.DailyTask
import com.github.nanaki_93.content.DailyTaskKind
import com.github.nanaki_93.content.DayWindow
import com.github.nanaki_93.content.DocumentKind
import com.github.nanaki_93.content.RoadmapPhaseId
import com.github.nanaki_93.content.ZeroToJapanRoadmap
import com.github.nanaki_93.storage.localCalendarDay
import com.varabyte.kobweb.compose.ui.Modifier
import com.varabyte.kobweb.compose.ui.attrsModifier
import com.varabyte.kobweb.silk.components.navigation.Link
import org.jetbrains.compose.web.dom.*

/** The learner's local day as the browser sees it: [local midnight, next local midnight). */
internal fun todayWindow(nowMs: Long = kotlin.js.Date.now().toLong()): DayWindow {
    val now = kotlin.js.Date(nowMs.toDouble())
    val start = kotlin.js.Date(now.getFullYear(), now.getMonth(), now.getDate())
    val end = kotlin.js.Date(now.getFullYear(), now.getMonth(), now.getDate() + 1)
    return DayWindow(localCalendarDay(nowMs), start.getTime().toLong(), end.getTime().toLong())
}

private val weekdayNames = mapOf(
    "Mon" to "Monday", "Tue" to "Tuesday", "Wed" to "Wednesday", "Thu" to "Thursday",
    "Fri" to "Friday", "Sat" to "Saturday", "Sun" to "Sunday",
)

/** Today's short plan (reviews, then the next units of the path) beside the learner's study rhythm. */
@Composable
internal fun DailyPlanSection(
    plan: DailyStudyPlan,
    roadmap: ZeroToJapanRoadmap,
    onPractice: (setId: String, resumable: Boolean) -> Unit,
) {
    val next = plan.nextTask
    val weekday = plan.week.last().weekday
    Div(attrs = { classes("today-grid") }) {
        Section(attrs = { classes("next-study-card", "daily-plan"); attr("aria-labelledby", "daily-plan-title") }) {
            Div(attrs = { classes("next-study-copy") }) {
                Span(attrs = { classes("eyebrow") }) {
                    Text("Day ${plan.dayNumber} · ${weekdayNames[weekday] ?: weekday}")
                    if (next != null) Text(" · ${next.minutes} min")
                }
                H2(attrs = { id("daily-plan-title") }) {
                    Text(when {
                        plan.allDone -> "Today’s plan is complete"
                        next != null -> next.title
                        else -> "Your path is ready"
                    })
                }
                when {
                    next != null -> {
                        P { Text(when {
                            next.optional -> next.title
                            next.resumable || next.kind != DailyTaskKind.LEARN -> next.detail
                            next.documentKind == DocumentKind.LESSON -> "Read the dialogue and practise your reply."
                            else -> "Learn the signs or words, then practise at your own pace."
                        }) }
                        DailyTaskAction(next, true, onPractice)
                    }
                    plan.allDone -> P { Text("おつかれさまでした！ Come back tomorrow for the next set.") }
                    else -> P { Text("Open your path below to choose what to study.") }
                }
                val others = plan.tasks.filterNot { it === next }
                com.github.nanaki_93.offline.PlanOfflineNotice()
                if (others.isNotEmpty()) Ol(attrs = { classes("daily-tasks"); attr("aria-label", "Also in today’s plan") }) {
                    others.forEachIndexed { i, task -> DailyTaskRow(i + 1, task, onPractice) }
                }
            }
        }
        Section(attrs = { classes("review-summary", "study-rhythm"); attr("aria-labelledby", "study-rhythm-title") }) {
            Div(attrs = { classes("review-summary-top") }) {
                StudyIcon("clock"); Span(attrs = { classes("eyebrow") }) { Text("YOUR RHYTHM") }
            }
            H2(attrs = { id("study-rhythm-title") }) {
                Text(when {
                    plan.streak == 0 -> "Start a streak today"
                    plan.streak == 1 -> "1 day in a row"
                    else -> "${plan.streak} days in a row"
                })
            }
            Ol(attrs = { classes("week-strip"); attr("aria-label", "Study days this week") }) {
                for (cell in plan.week) {
                    Li(attrs = {
                        classes("week-day")
                        if (cell.studied) classes("week-day--studied")
                        if (cell.today) classes("week-day--today")
                        attr("aria-label", "${weekdayNames[cell.weekday]}: ${if (cell.studied) "studied" else "not studied"}${if (cell.today) " (today)" else ""}")
                    }) {
                        Span(attrs = { classes("week-day-dot"); attr("aria-hidden", "true") }) { if (cell.studied) StudyIcon("check") }
                        Span(attrs = { classes("week-day-name"); attr("aria-hidden", "true") }) { Text(cell.weekday.take(2)) }
                    }
                }
            }
            P {
                Text(if (plan.totalStudyDays == 0) "Every day you study is marked here, even a five-minute review."
                else "${plan.totalStudyDays} study ${if (plan.totalStudyDays == 1) "day" else "days"} so far. " +
                    if (!plan.studiedToday && plan.streak > 0) "Study today to keep it going." else "Steady beats fast.")
            }
            val stage = roadmap.phases.firstOrNull { it.id == plan.stage }
            if (stage != null) P(attrs = { classes("muted") }) {
                Text("Now: ${stageName(stage.id)} · ${stage.completedCount} of ${stage.totalCount} done")
            }
        }
    }
}

@Composable
private fun DailyTaskRow(number: Int, task: DailyTask, onPractice: (String, Boolean) -> Unit) {
    Li(attrs = {
        classes("daily-task")
        if (task.done) classes("daily-task--done")
        if (task.optional) classes("daily-task--optional")
    }) {
        Span(attrs = { classes("daily-task-mark"); attr("aria-hidden", "true") }) {
            if (task.done) StudyIcon("check") else Text(if (task.optional) "+" else number.toString())
        }
        Div(attrs = { classes("daily-task-copy") }) {
            Span(attrs = { classes("daily-task-title") }) {
                Text(task.title)
                if (task.done) Span(attrs = { classes("visually-hidden") }) { Text(" (done)") }
            }
            Span(attrs = { classes("daily-task-detail") }) {
                Text(if (task.done || task.kind == DailyTaskKind.LEARN) task.detail else "${task.detail} · about ${task.minutes} min")
            }
        }
        if (!task.done) DailyTaskAction(task, false, onPractice)
    }
}

@Composable
private fun DailyTaskAction(task: DailyTask, primary: Boolean, onPractice: (String, Boolean) -> Unit) {
    val label = when {
        task.resumable -> if (primary) "Resume" else "Continue"
        task.optional && primary -> "Study a little more"
        task.kind == DailyTaskKind.REVIEW -> if (primary) "Start review" else "Review"
        primary && task.kind == DailyTaskKind.LEARN -> if (task.documentKind == DocumentKind.LESSON) "Start lesson" else "Start practice"
        task.kind == DailyTaskKind.REPLAY -> "Replay"
        else -> "Start"
    }
    val linkClass = if (primary) "action-link" else "text-link"
    val documentId = task.documentId
    when {
        task.kind == DailyTaskKind.REVIEW ->
            Link("/review", modifier = Modifier.attrsModifier { classes(linkClass); attr("aria-label", "$label: ${task.title}") }) {
                Text(label); StudyIcon("arrow")
            }
        task.documentKind == DocumentKind.LESSON && documentId != null ->
            Link("/lesson?lessonId=$documentId", modifier = Modifier.attrsModifier {
                classes(linkClass); attr("aria-label", "$label: ${task.title}")
            }) { Text(label); StudyIcon("arrow") }
        task.documentKind == DocumentKind.PRACTICE && documentId != null ->
            Button(attrs = {
                classes(linkClass); attr("type", "button"); attr("aria-label", "$label: ${task.title}")
                onClick { onPractice(documentId, task.resumable) }
            }) { Text(label); StudyIcon("arrow") }
        else -> Unit
    }
}

private fun stageName(id: RoadmapPhaseId) = when (id) {
    RoadmapPhaseId.SCRIPT_FOUNDATIONS -> "Stage 1, the kana"
    RoadmapPhaseId.VOCABULARY_GRAMMAR_BRIDGE -> "Stage 2, foundations"
    RoadmapPhaseId.LIVING_IN_JAPAN -> "Stage 3, living in Japan"
    RoadmapPhaseId.WORKING_IN_JAPAN -> "Stage 4, working in Japan"
}

private data class YearStep(
    val stage: RoadmapPhaseId?,
    val time: String,
    val title: String,
    val goal: String,
    val inApp: String,
    val outside: String,
)

private val yearPlan = listOf(
    YearStep(
        RoadmapPhaseId.SCRIPT_FOUNDATIONS, "Weeks 1–4", "Read the kana",
        "Read any word written in hiragana or katakana.",
        "Stage 1: about three short kana sets a day, plus reviews.",
        "Write each kana row by hand once; say every sound out loud.",
    ),
    YearStep(
        RoadmapPhaseId.VOCABULARY_GRAMMAR_BRIDGE, "Months 2–3", "Build the foundation (JLPT N5 range)",
        "Introduce yourself, ask where, when and how much, and talk about your day in polite です / ます Japanese.",
        "Stage 2: twelve grammar units and six first-kanji sets, one or two a day.",
        "Pick one beginner textbook for more words and listening, and add about ten new words a day to a flashcard deck.",
    ),
    YearStep(
        RoadmapPhaseId.LIVING_IN_JAPAN, "Months 4–6", "Handle daily life (toward N4)",
        "Get through the station, the konbini, city hall, the clinic and a flat viewing.",
        "Stage 3: one situation lesson a day; replay each role-play with fewer hints.",
        "Listen to slow Japanese every day, and book a weekly 30-minute conversation with a tutor or exchange partner.",
    ),
    YearStep(
        RoadmapPhaseId.WORKING_IN_JAPAN, "Months 7–12", "Find your work voice (N4 → N3)",
        "Give a standup update, report a bug, ask for a code review, discuss estimates and handle an interview, politely.",
        "Stage 4: the workplace lessons, then daily replays and reviews.",
        "Take the JLPT N4 (usually held in July and December; some countries hold it once a year) and read short Japanese tech articles.",
    ),
    YearStep(
        null, "Year 2", "Join a Japanese-speaking team",
        "Move from N3 toward N2. Many Japanese-speaking companies ask for N2 or \"business level\"; English-friendly tech companies often hire with less.",
        "Keep the daily review habit and replay the workplace lessons.",
        "Use Japanese at work every day, and keep a personal glossary of your team's words (Settings ▸ Personal glossary).",
    ),
)

/** A realistic long-range map from zero to working in Japan; the app is one part of it. */
@Composable
internal fun RoadToJapanPlan(current: RoadmapPhaseId?) {
    Section(attrs = { classes("year-plan"); attr("aria-labelledby", "year-plan-title") }) {
        Div(attrs = { classes("section-heading") }) {
            Div {
                Span(attrs = { classes("eyebrow") }) { Text("ZERO TO A JOB IN JAPAN") }
                H2(attrs = { id("year-plan-title") }) { Text("Your first year, month by month") }
            }
            Span(attrs = { classes("muted") }) { Text("About 20–30 minutes a day") }
        }
        Ol(attrs = { classes("year-steps") }) {
            for (step in yearPlan) {
                Li(attrs = {
                    classes("year-step")
                    if (step.stage != null && step.stage == current) classes("year-step--current")
                }) {
                    Span(attrs = { classes("year-step-time") }) { Text(step.time) }
                    Div(attrs = { classes("year-step-copy") }) {
                        H3 { Text(step.title); if (step.stage != null && step.stage == current) Span(attrs = { classes("stage-badge", "stage-badge--done") }) { Text("You are here") } }
                        P { Text(step.goal) }
                        P(attrs = { classes("year-step-detail") }) { B { Text("In Hiragame: ") }; Text(step.inApp) }
                        P(attrs = { classes("year-step-detail") }) { B { Text("Outside: ") }; Text(step.outside) }
                    }
                }
            }
        }
        P(attrs = { classes("roadmap-note") }) {
            Text("Timings are a guide for about half an hour a day, not a promise. The app covers the core; textbooks, listening and real conversations do the rest.")
        }
    }
}
