package com.github.nanaki_93.components.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.github.nanaki_93.progress.SaveEnvelope
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.events.Event
import kotlin.js.Date

internal fun nextStudyRefresh(now: Long, midnight: Long, due: Sequence<Long>): Int {
    val next = due.filter { it > now }.minOrNull() ?: midnight
    return (minOf(next, midnight) - now).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
}

/** Recompute projections at the next deadline or on return, without reloading the content or progress. */
@Composable
internal fun studyTime(save: SaveEnvelope): Long {
    var now by remember { mutableStateOf(Date.now().toLong()) }
    DisposableEffect(save.reviewItems) {
        var timer = 0
        fun refresh() {
            window.clearTimeout(timer)
            if (document.asDynamic().hidden == true) return
            now = Date.now().toLong()
            val due = save.reviewItems.asSequence().map { it.dueAtEpochMs ?: it.lastReviewedAtEpochMs }
            val delay = nextStudyRefresh(now, todayWindow(now).endEpochMs, due)
            timer = window.setTimeout({ refresh() }, delay)
        }
        val changed: (Event) -> Unit = { refresh() }
        document.addEventListener("visibilitychange", changed)
        window.addEventListener("pageshow", changed)
        refresh()
        onDispose {
            document.removeEventListener("visibilitychange", changed)
            window.removeEventListener("pageshow", changed)
            window.clearTimeout(timer)
        }
    }
    return now
}
