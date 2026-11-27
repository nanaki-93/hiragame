package com.github.nanaki_93.components.widgets

import androidx.compose.runtime.Composable
import com.github.nanaki_93.content.PracticeSet
import com.github.nanaki_93.progress.SavePreferences
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H3
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.TagElement
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.HTMLElement

/**
 * A practice set's authored "learn first" notes: the pattern and examples before the drill.
 * Open while the learner is on the first exercise; afterwards one click away.
 */
@Composable
internal fun LearnFirstNotes(set: PracticeSet, preferences: SavePreferences, open: Boolean) {
    if (set.grammarNotes.isEmpty()) return
    TagElement<HTMLElement>("details", applyAttrs = {
        classes("learn-first")
        if (open) attr("open", "")
    }) {
        TagElement<HTMLElement>("summary", applyAttrs = {}) {
            Span(attrs = { classes("eyebrow") }) { Text("LEARN FIRST") }
            Span(attrs = { classes("learn-first-title") }) { Text(set.title) }
        }
        for (note in set.grammarNotes) {
            Div(attrs = { classes("learn-first-note") }) {
                val paragraphs = note.explanation.split("\n").filter { it.isNotBlank() }
                paragraphs.firstOrNull()?.let { H3 { Text(it) } }
                paragraphs.drop(1).forEach { P { Text(it) } }
                Div(attrs = { classes("learn-first-examples") }) {
                    for (example in note.examples) {
                        Div(attrs = { classes("learn-first-example") }) { PreviewJapaneseText(example, preferences) }
                    }
                }
            }
        }
    }
}
