package com.github.nanaki_93.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.github.nanaki_93.audio.AudioSource
import com.github.nanaki_93.audio.AudioState
import com.github.nanaki_93.audio.browserAudio
import com.github.nanaki_93.audio.browserAudioOwner
import com.github.nanaki_93.components.widgets.SecondaryButton
import com.github.nanaki_93.content.PocketCategory
import com.github.nanaki_93.content.PocketPhrasebook
import com.varabyte.kobweb.core.Page
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Article
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.Label
import org.jetbrains.compose.web.dom.Main
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

@Page("/pocket")
@Composable
fun PocketPage() {
    var selectedCategory by remember { mutableStateOf<PocketCategory?>(null) }
    var query by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var audioState by remember { mutableStateOf(AudioState.IDLE) }
    val pocketIdentity = remember { Any() }

    LaunchedEffect(Unit) { js("window.speechSynthesis && window.speechSynthesis.getVoices()") }
    DisposableEffect(Unit) {
        onDispose {
            if (browserAudioOwner === pocketIdentity) {
                browserAudio.stop()
                browserAudio.changed = {}
                browserAudioOwner = null
            }
        }
    }

    fun speak(text: String, speed: Double) {
        browserAudio.stop()
        browserAudio.changed = { audioState = browserAudio.state }
        browserAudioOwner = pocketIdentity
        browserAudio.play(AudioSource.Synthetic(text), speed)
    }

    val filtered = remember(selectedCategory, query) {
        PocketPhrasebook.filter(selectedCategory, query)
    }

    Main(attrs = { classes("learning-page", "pocket-page") }) {
        Span(attrs = { classes("eyebrow") }) { Text("RIGHT WHEN YOU NEED IT") }
        H1 { Text("Pocket phrasebook") }
        P { Text("Tap to hear or enlarge a phrase for konbini, trains, clinics, standups, and Slack/PRs. Works offline.") }

        Div(attrs = { classes("pocket-search") }) {
            Label(attrs = { attr("for", "pocket-query"); classes("visually-hidden") }) { Text("Search phrases") }
            Input(InputType.Search, attrs = {
                id("pocket-query")
                attr("placeholder", "Search konbini, Suica, PR, fever, やまのて…")
                value(query)
                onInput { query = it.value }
            })
        }

        Div(attrs = { classes("pocket-filters"); attr("role", "group"); attr("aria-label", "Situations") }) {
            Button(attrs = {
                attr("type", "button")
                classes("kana-mode-btn")
                if (selectedCategory == null) classes("kana-mode-btn--active")
                attr("aria-pressed", "${selectedCategory == null}")
                onClick { selectedCategory = null }
            }) { Text("All (${PocketPhrasebook.phrases.size})") }
            for (category in PocketCategory.entries) {
                val active = selectedCategory == category
                Button(attrs = {
                    attr("type", "button")
                    classes("kana-mode-btn")
                    if (active) classes("kana-mode-btn--active")
                    attr("aria-pressed", "$active")
                    onClick { selectedCategory = category }
                }) { Text(category.label) }
            }
        }

        if (browserAudioOwner === pocketIdentity && (audioState == AudioState.UNAVAILABLE || audioState == AudioState.ERROR)) {
            P(attrs = { classes("muted"); attr("role", "status") }) {
                Text("Device voice unavailable (keep iPhone Silent Mode off). You can still read or show the card.")
            }
        }

        P(attrs = { classes("muted") }) {
            Text("${filtered.size} ${if (filtered.size == 1) "phrase" else "phrases"}")
        }

        if (filtered.isEmpty()) {
            P { Text("No matching phrases. Try clearing your search.") }
        } else {
            Div(attrs = { classes("pocket-list") }) {
                for (phrase in filtered) {
                    val big = expandedId == phrase.id
                    Article(attrs = {
                        classes("pocket-card")
                        if (big) classes("pocket-card--big")
                    }) {
                        Div(attrs = { classes("badge-row") }) {
                            Span(attrs = { classes("stage-badge") }) { Text(phrase.category.label) }
                            Span(attrs = { classes("stage-badge") }) { Text(phrase.register) }
                        }
                        P(attrs = { attr("lang", "ja"); classes(if (big) "pocket-japanese--big" else "pocket-japanese") }) {
                            Text(phrase.surface)
                        }
                        P(attrs = { classes("pocket-reading") }) { Text("${phrase.reading} · ${phrase.romaji}") }
                        P(attrs = { classes("pocket-meaning") }) { Text(phrase.meaning) }
                        phrase.casualVariant?.let { casual ->
                            P(attrs = { classes("muted") }) {
                                Text("Casual teammate: ")
                                Span(attrs = { attr("lang", "ja") }) { Text(casual) }
                            }
                        }
                        P(attrs = { classes("muted") }) { Text(phrase.tip) }
                        Div(attrs = { classes("pocket-actions") }) {
                            Button(attrs = {
                                attr("type", "button")
                                classes("hear-btn")
                                attr("aria-label", "Speak ${phrase.surface}")
                                onClick { speak(phrase.surface, 1.0) }
                            }) { Text("▶ Speak") }
                            SecondaryButton("0.75× Slow", onClick = { speak(phrase.surface, 0.75) })
                            SecondaryButton(if (big) "Normal size" else "Show big", onClick = {
                                expandedId = if (big) null else phrase.id
                            })
                        }
                    }
                }
            }
        }
    }
}
