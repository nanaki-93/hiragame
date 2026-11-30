package com.github.nanaki_93.components.widgets

import androidx.compose.runtime.Composable
import com.github.nanaki_93.content.PracticeSet
import com.github.nanaki_93.progress.SavePreferences
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H3
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Text

/** A practice set's authored "learn first" notes: the pattern and its examples, before the drill. Never graded. */
@Composable
internal fun LearnFirstContent(set: PracticeSet, preferences: SavePreferences) {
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
