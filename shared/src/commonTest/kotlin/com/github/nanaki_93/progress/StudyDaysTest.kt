package com.github.nanaki_93.progress

import kotlin.test.*

class StudyDaysTest {
    private val initial = SaveEnvelope(savedAtEpochMs = 1, snapshotId = "days", revision = 0)

    @Test fun calendarRoundTripsAndKnowsWeekdays() {
        assertEquals(0L, StudyCalendar.epochDay("1970-01-01"))
        assertEquals("Thu", StudyCalendar.weekday("1970-01-01"))
        assertEquals("Fri", StudyCalendar.weekday("2026-11-27"))
        assertEquals("2024-02-29", StudyCalendar.dayOf(StudyCalendar.epochDay("2024-02-28") + 1))
        assertEquals("2025-01-01", StudyCalendar.dayOf(StudyCalendar.epochDay("2024-12-31") + 1))
        for (day in listOf("2026-11-27", "2000-02-29", "2099-12-31", "1970-01-01")) {
            assertEquals(day, StudyCalendar.dayOf(StudyCalendar.epochDay(day)))
        }
        for (bad in listOf("2026-13-01", "2026-02-29", "2026-1-01", "26-01-01", "2026-04-31", "", "2026-11-27T00")) {
            assertFalse(StudyCalendar.isValidDay(bad), bad)
        }
    }

    @Test fun recordingIsIdempotentOrderedAndBounded() {
        val one = recordStudyDay(initial, "2026-11-27")
        assertEquals(listOf("2026-11-27"), one.studyDays)
        assertSame(one, recordStudyDay(one, "2026-11-27"))
        val earlier = recordStudyDay(one, "2026-11-20")
        assertEquals(listOf("2026-11-20", "2026-11-27"), earlier.studyDays)
        assertFailsWith<IllegalArgumentException> { recordStudyDay(initial, "yesterday") }
        val full = initial.copy(studyDays = (0L until SaveBounds.MAX_STUDY_DAYS.toLong()).map { StudyCalendar.dayOf(20_000 + it) })
        val next = recordStudyDay(full, StudyCalendar.dayOf(20_000L + SaveBounds.MAX_STUDY_DAYS))
        assertEquals(SaveBounds.MAX_STUDY_DAYS, next.studyDays.size)
        assertEquals(StudyCalendar.dayOf(20_001), next.studyDays.first())
    }

    @Test fun oldSavesLoadAndStudyDaysSurviveSaveBackupAndAreValidated() {
        val old = """{"schemaVersion":1,"savedAtEpochMs":1,"snapshotId":"days","revision":0}"""
        assertEquals(initial, assertIs<SaveDecodeResult.Valid>(decodeSave(old)).snapshot)
        val saved = recordStudyDay(recordStudyDay(initial, "2026-11-26"), "2026-11-27")
        assertEquals(saved, assertIs<SaveDecodeResult.Valid>(decodeSave(encodeSave(saved))).snapshot)
        assertEquals(saved, assertIs<BackupDecodeResult.Valid>(decodeBackup(encodeBackup(saved, "1.0", 2))).backup.snapshot)
        for (bad in listOf(listOf("2026-11-27", "2026-11-26"), listOf("2026-11-27", "2026-11-27"), listOf("2026-02-30"))) {
            assertFailsWith<SaveEncodeException> { encodeSave(initial.copy(studyDays = bad)) }
        }
        assertIs<SaveDecodeResult.Protected>(decodeSave(encodeSave(saved).replace("\"2026-11-26\"", "20261126")))
    }

    @Test fun onlyLearningRecordsCountAsStudyAndResetClearsHistory() {
        assertFalse(studiedBetween(initial, initial.copy(preferences = initial.preferences.copy(showRomaji = true))))
        assertFalse(studiedBetween(initial, initial.copy(personalGlossary = listOf(GlossaryEntry("g", "要件", "", "requirement")))))
        assertTrue(studiedBetween(initial, initial.copy(lessonProgress = listOf(
            LessonProgress("lesson-a", 1, 5, LessonStage.SITUATION),
        ))))
        val saved = recordStudyDay(initial, "2026-11-27")
        assertTrue(resetLearnerState(saved, ResetScope.PROGRESS_ONLY).studyDays.isEmpty())
        assertTrue(resetLearnerState(saved, ResetScope.FULL_LEARNER_STATE).studyDays.isEmpty())
    }
}
