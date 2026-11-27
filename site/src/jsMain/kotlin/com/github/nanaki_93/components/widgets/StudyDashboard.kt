package com.github.nanaki_93.components.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import org.jetbrains.compose.web.dom.*
import kotlinx.browser.document
import org.w3c.dom.HTMLElement

/** Move keyboard/screen-reader context only when the study screen changes, never while typing. */
@Composable
internal fun FocusStudyHeading(targetId: String, screenKey: Any?) {
    LaunchedEffect(targetId, screenKey) {
        (document.getElementById(targetId) as? HTMLElement)?.focus()
    }
}

@Composable
internal fun StudyWelcome() {
    Div(attrs = { classes("study-welcome") }) {
        Div(attrs = { classes("welcome-copy") }) {
            Span(attrs = { classes("eyebrow") }) { Text("YOUR JAPANESE JOURNEY") }
            H1 { Text("A little closer to"); Br(); Em { Text("life in Japan.") } }
            P { Text("From your first kana to your next engineering team.\nOne small step, every day.") }
            Div(attrs = { classes("welcome-note") }) {
                StudyIcon("clock"); Text("Make a little space for learning today.")
            }
        }
        Div(attrs = { classes("welcome-art"); attr("aria-hidden", "true") }) {
            Img(src = "/hiragame/images/japan-journey.svg", alt = "", attrs = { attr("width", "640"); attr("height", "330") })
            Span(attrs = { classes("art-caption") }) { Text("THE JOURNEY STARTS WITH あ") }
        }
    }
}

@Composable
internal fun StudyProgress(label: String, completed: Int, total: Int) {
    Div(attrs = {
        classes("progress-track")
        attr("role", "progressbar"); attr("aria-label", label)
        attr("aria-valuemin", "0"); attr("aria-valuemax", total.coerceAtLeast(1).toString())
        attr("aria-valuenow", completed.coerceIn(0, total.coerceAtLeast(1)).toString())
        attr("aria-valuetext", "$completed of $total completed")
    }) {
        Div(attrs = {
            classes("progress-fill")
            style { property("width", "${if (total > 0) (completed.coerceIn(0, total) * 100) / total else 0}%") }
        })
    }
}
