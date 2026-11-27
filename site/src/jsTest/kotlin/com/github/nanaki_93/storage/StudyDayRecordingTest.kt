package com.github.nanaki_93.storage

import com.github.nanaki_93.progress.LessonStage
import com.github.nanaki_93.progress.SaveCodec
import com.github.nanaki_93.progress.SaveDecodeResult
import com.github.nanaki_93.progress.SavedColorMode
import com.github.nanaki_93.progress.changePreferences
import com.github.nanaki_93.progress.visitLesson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class StudyDayRecordingTest {
    @Test fun learningMarksTheLocalDayOncePreferencesDoNot() {
        val backing = MemoryProgressBacking()
        var now = 1_000L
        var id = 0
        val owner = LocalProgressOwner(MemoryProgressStore(backing), { now }, { "id_${++id}" }, { null }) { ms ->
            if (ms < 2_000L) "2026-11-26" else "2026-11-27"
        }
        assertEquals(ProgressMutationResult.Accepted, owner.mutate {
            changePreferences(it, it.preferences.copy(colorMode = SavedColorMode.DARK))
        })
        assertTrue(owner.state.value.snapshot.studyDays.isEmpty())

        assertEquals(ProgressMutationResult.Accepted, owner.mutate {
            visitLesson(it, "lesson-a", 1, LessonStage.DIALOGUE, null, now)
        })
        assertEquals(listOf("2026-11-26"), owner.state.value.snapshot.studyDays)
        assertEquals(ProgressMutationResult.Accepted, owner.mutate {
            visitLesson(it, "lesson-a", 1, LessonStage.SUMMARY, null, now + 1)
        })
        assertEquals(listOf("2026-11-26"), owner.state.value.snapshot.studyDays)

        now = 5_000L
        assertEquals(ProgressMutationResult.Accepted, owner.mutate {
            visitLesson(it, "lesson-b", 1, LessonStage.SITUATION, null, now)
        })
        assertEquals(listOf("2026-11-26", "2026-11-27"), owner.state.value.snapshot.studyDays)
        // The recorded days are part of the persisted save, not only the in-memory view.
        val stored = assertIs<SaveDecodeResult.Valid>(SaveCodec.decodeSave(backing.raw!!)).snapshot
        assertEquals(listOf("2026-11-26", "2026-11-27"), stored.studyDays)
    }

    @Test fun anUnusableClockNeverBlocksLearning() {
        val owner = LocalProgressOwner(MemoryProgressStore(MemoryProgressBacking()), { 10L }, { "id_1" }, { null }) { "not-a-day" }
        assertEquals(ProgressMutationResult.Accepted, owner.mutate {
            visitLesson(it, "lesson-a", 1, LessonStage.DIALOGUE, null, 10L)
        })
        assertTrue(owner.state.value.snapshot.studyDays.isEmpty())
    }

    @Test fun browserCalendarDayIsIsoShaped() {
        assertTrue(Regex("""\d{4}-\d{2}-\d{2}""").matches(localCalendarDay(1_795_000_000_000L)))
    }
}
