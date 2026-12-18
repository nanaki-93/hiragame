package com.github.nanaki_93.components.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.events.Event

/** Scroll as little as possible. On short screens the answer takes priority over the last key row. */
internal fun answerScroll(top: Double, bottom: Double, visibleTop: Double, visibleBottom: Double): Double {
    val room = top - visibleTop
    return if (room < 0) room else (bottom - visibleBottom).coerceIn(0.0, room)
}

internal fun visibleHeight(): Double =
    window.asDynamic().visualViewport?.height as? Double ?: window.innerHeight.toDouble()

@Composable
internal fun AnswerViewport(inputId: String, padOpen: Boolean) {
    DisposableEffect(inputId, padOpen) {
        val field = document.getElementById(inputId)
        val viewport = window.asDynamic().visualViewport
        var frame = 0
        fun position() {
            if (field == null || window.innerWidth > 640 || document.asDynamic().hidden == true) return
            if (!padOpen && document.activeElement != field) return
            val offset = viewport?.offsetTop as? Double ?: 0.0
            val controls = field.nextElementSibling ?: return
            val pad = document.getElementById("$inputId-helper")?.querySelector(".kana-rows-grid")
            val bottom = (pad ?: controls).getBoundingClientRect().bottom
            val top = field.getBoundingClientRect().top
            val header = document.querySelector("header")?.getBoundingClientRect()?.bottom ?: 0.0
            val delta = answerScroll(top, bottom, maxOf(offset, header) + 8, offset + visibleHeight() - 12)
            if (kotlin.math.abs(delta) >= 1) window.scrollBy(0.0, delta)
        }
        val schedule: (Event) -> Unit = {
            window.cancelAnimationFrame(frame)
            frame = window.requestAnimationFrame { position() }
        }
        frame = window.requestAnimationFrame { position() }
        field?.addEventListener("focus", schedule)
        viewport?.addEventListener("resize", schedule)
        window.addEventListener("resize", schedule)
        onDispose {
            window.cancelAnimationFrame(frame)
            field?.removeEventListener("focus", schedule)
            viewport?.removeEventListener("resize", schedule)
            window.removeEventListener("resize", schedule)
        }
    }
}
