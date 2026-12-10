package com.github.nanaki_93.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.github.nanaki_93.components.widgets.PrimaryButton
import com.github.nanaki_93.components.widgets.SecondaryButton
import kotlinx.browser.window
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H4
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

internal data class ShadowingItem(
    val speaker: String?,
    val surface: String,
    val reading: String? = null,
    val translation: String? = null,
)

/** Hands-free listen-and-repeat playlist for AirPods / commute shadowing. */
@Composable
internal fun ShadowingPlaylist(title: String, items: List<ShadowingItem>) {
    if (items.isEmpty()) return

    var speed by remember(title) { mutableStateOf(1.0) }
    var pauseSec by remember(title) { mutableStateOf(4) }
    var repeatTwice by remember(title) { mutableStateOf(true) }
    var running by remember(title) { mutableStateOf(false) }
    var currentIndex by remember(title) { mutableStateOf(0) }
    var pass by remember(title) { mutableStateOf(1) }
    var phase by remember(title) { mutableStateOf("Ready (${items.size} lines).") }

    val identity = remember(title) { Any() }
    val stateHolder = remember(title) {
        object {
            var generation = 0
            var timerId: Int? = null
        }
    }

    fun clearTimer() {
        stateHolder.timerId?.let {
            window.clearTimeout(it)
            stateHolder.timerId = null
        }
    }

    fun stopPlaylist(message: String = "Shadowing stopped.") {
        stateHolder.generation++
        clearTimer()
        running = false
        pass = 1
        phase = message
        if (browserAudioOwner === identity) {
            browserAudio.stop()
            browserAudio.changed = {}
            browserAudioOwner = null
        }
    }

    fun playAt(index: Int, currentPass: Int, gen: Int) {
        if (gen != stateHolder.generation) return
        if (index !in items.indices) {
            stopPlaylist("Playlist complete (${items.size} lines).")
            return
        }
        clearTimer()
        running = true
        currentIndex = index
        pass = currentPass
        val item = items[index]
        val totalPasses = if (repeatTwice) 2 else 1
        phase = "Listening (${index + 1}/${items.size}, take $currentPass/$totalPasses)…"

        browserAudio.stop()
        browserAudioOwner = identity
        browserAudio.changed = {
            if (gen == stateHolder.generation && browserAudioOwner === identity) {
                when (browserAudio.state) {
                    AudioState.PLAYING -> {
                        phase = "Listening (${index + 1}/${items.size}, take $currentPass/$totalPasses)…"
                    }
                    AudioState.ENDED -> {
                        phase = "Your turn — repeat aloud (${pauseSec}s)…"
                        clearTimer()
                        stateHolder.timerId = window.setTimeout({
                            stateHolder.timerId = null
                            if (gen == stateHolder.generation && running) {
                                if (repeatTwice && currentPass == 1) {
                                    playAt(index, 2, gen)
                                } else {
                                    playAt(index + 1, 1, gen)
                                }
                            }
                        }, pauseSec * 1000)
                    }
                    AudioState.UNAVAILABLE -> {
                        stopPlaylist("Japanese device voice unavailable. Keep iPhone Silent Mode off and retry.")
                    }
                    AudioState.ERROR -> {
                        stopPlaylist("Playback failed or was blocked. Tap Start shadowing to retry.")
                    }
                    else -> Unit
                }
            }
        }
        browserAudio.play(AudioSource.Synthetic(item.surface), speed)
    }

    DisposableEffect(title) {
        onDispose { stopPlaylist() }
    }

    Div(attrs = { classes("shadow-playlist") }) {
        P(attrs = { classes("muted") }) {
            Text("$title · ${items.size} lines. Plays each line, pauses so you can repeat aloud, then advances automatically.")
        }
        Div(attrs = { classes("shadow-playlist-controls") }) {
            for (rate in listOf(0.75, 1.0, 1.25)) {
                SecondaryButton("${rate}×${if (speed == rate) " ✓" else ""}", onClick = { speed = rate })
            }
            for (sec in listOf(2, 4, 6)) {
                SecondaryButton("${sec}s pause${if (pauseSec == sec) " ✓" else ""}", onClick = { pauseSec = sec })
            }
            SecondaryButton(if (repeatTwice) "Repeat ×2 ✓" else "Repeat ×1", onClick = { repeatTwice = !repeatTwice })
        }
        Div(attrs = { classes("shadow-playlist-controls") }) {
            if (!running) {
                PrimaryButton("Start shadowing", onClick = {
                    val gen = ++stateHolder.generation
                    playAt(0, 1, gen)
                })
            } else {
                SecondaryButton("Next line", onClick = {
                    val gen = ++stateHolder.generation
                    playAt(currentIndex + 1, 1, gen)
                })
                SecondaryButton("Stop shadowing", onClick = { stopPlaylist() })
            }
        }
        P(attrs = { attr("role", "status") }) { Text(phase) }
        if (running && currentIndex in items.indices) {
            val active = items[currentIndex]
            Div(attrs = { classes("shadow-active-line") }) {
                active.speaker?.let { Span(attrs = { classes("eyebrow") }) { Text(it) } }
                H4(attrs = { attr("lang", "ja"); classes("practice-japanese") }) { Text(active.surface) }
                active.reading?.takeIf { it != active.surface }?.let {
                    P(attrs = { classes("muted") }) { Text(it) }
                }
                active.translation?.let { P { Text(it) } }
            }
        }
    }
}
