package com.github.nanaki_93.components.widgets

import kotlin.test.Test
import kotlin.test.assertEquals

class StudyTimeTest {
    @Test fun wakesForTheFirstFutureReviewOrTheNewLocalDay() {
        assertEquals(10, nextStudyRefresh(100, 200, sequenceOf(90, 100, 150, 110)))
        assertEquals(100, nextStudyRefresh(100, 200, sequenceOf(250)))
        assertEquals(100, nextStudyRefresh(100, 200, emptySequence()))
        assertEquals(1, nextStudyRefresh(100, 100, sequenceOf(100)))
    }
}
