package com.github.nanaki_93.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.browser.window
import org.w3c.dom.events.Event

/** Per-tab, in-memory view state. Never part of the learner save or a lesson URL. */
internal class LessonBrowser {
    val topicId = mutableStateOf<String?>(null)
    val beginnerPath = mutableStateOf(false)
    val area = mutableStateOf("all")
    val query = mutableStateOf("")
    val preview = mutableStateOf<String?>(null)
    var optionsOpen = false
    var listY = 0.0
    var previewY: Double? = null
}

internal val LocalLessonBrowser = staticCompositionLocalOf<LessonBrowser> {
    error("Lesson browsing needs an app owner")
}

@Composable
internal fun RestoreLessonPosition(browser: LessonBrowser, preview: String?) {
    DisposableEffect(browser, preview) {
        val y = if (preview == null) browser.listY else browser.previewY
        val scroll: (Event) -> Unit = {
            if (window.location.pathname.trimEnd('/').endsWith("/topics")) {
                if (preview == null) browser.listY = window.scrollY
                else browser.previewY = window.scrollY
            }
        }
        // Wait for the loaded cards and the router's initial scroll to the page heading.
        val frame = window.requestAnimationFrame {
            if (y != null) window.scrollTo(0.0, y)
            window.addEventListener("scroll", scroll)
        }
        onDispose {
            window.cancelAnimationFrame(frame)
            window.removeEventListener("scroll", scroll)
        }
    }
}
