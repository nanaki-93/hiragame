package com.github.nanaki_93.progress

/**
 * Pure calendar arithmetic for study days. A study day is the learner's *local* date
 * (`YYYY-MM-DD`); the browser supplies it, so this code never needs a time zone.
 */
object StudyCalendar {
    private val pattern = Regex("""(\d{4})-(\d{2})-(\d{2})""")
    private val weekdays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    fun isValidDay(day: String): Boolean {
        val match = pattern.matchEntire(day) ?: return false
        val (y, m, d) = match.destructured
        val year = y.toInt()
        val month = m.toInt()
        val dayOfMonth = d.toInt()
        return year in 1970..9999 && month in 1..12 && dayOfMonth in 1..daysInMonth(year, month)
    }

    private fun isLeap(year: Int) = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

    private fun daysInMonth(year: Int, month: Int) = when (month) {
        2 -> if (isLeap(year)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    /** Days since 1970-01-01 (Howard Hinnant's days-from-civil). */
    fun epochDay(day: String): Long {
        require(isValidDay(day)) { "Invalid study day" }
        val (y, m, d) = pattern.matchEntire(day)!!.destructured
        var year = y.toLong()
        val month = m.toLong()
        if (month <= 2) year -= 1
        val era = (if (year >= 0) year else year - 399) / 400
        val yearOfEra = year - era * 400
        val dayOfYear = (153 * (if (month > 2) month - 3 else month + 9) + 2) / 5 + d.toLong() - 1
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era * 146_097 + dayOfEra - 719_468
    }

    /** Inverse of [epochDay]. */
    fun dayOf(epochDay: Long): String {
        val z = epochDay + 719_468
        val era = (if (z >= 0) z else z - 146_096) / 146_097
        val dayOfEra = z - era * 146_097
        val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
        val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
        val mp = (5 * dayOfYear + 2) / 153
        val dayOfMonth = dayOfYear - (153 * mp + 2) / 5 + 1
        val month = if (mp < 10) mp + 3 else mp - 9
        val year = yearOfEra + era * 400 + if (month <= 2) 1 else 0
        return "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${dayOfMonth.toString().padStart(2, '0')}"
    }

    /** Short English weekday name; 1970-01-01 was a Thursday. */
    fun weekday(day: String): String = weekdays[(((epochDay(day) + 3) % 7 + 7) % 7).toInt()]
}

/** Adds [day] once, keeping the list ascending and bounded. Never rewrites other learner data. */
fun recordStudyDay(snapshot: SaveEnvelope, day: String): SaveEnvelope {
    require(StudyCalendar.isValidDay(day)) { "Invalid study day" }
    if (day in snapshot.studyDays) return snapshot
    val days = (snapshot.studyDays + day).sorted().takeLast(SaveBounds.MAX_STUDY_DAYS)
    return snapshot.copy(studyDays = days)
}

/** True when lesson, practice or review records changed: preferences and personal notes are not study. */
fun studiedBetween(before: SaveEnvelope, after: SaveEnvelope): Boolean =
    before.lessonProgress != after.lessonProgress ||
        before.practiceProgress != after.practiceProgress ||
        before.reviewItems != after.reviewItems
