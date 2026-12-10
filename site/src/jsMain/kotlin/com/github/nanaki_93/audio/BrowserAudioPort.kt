package com.github.nanaki_93.audio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.browser.window
import kotlin.js.Date

internal data class SpeechVoiceCandidate(
    val index: Int,
    val name: String,
    val lang: String,
    val localService: Boolean,
    val isDefault: Boolean,
)

private val NOVELTY_VOICE_PREFIXES = listOf(
    "eddy", "flo", "grandma", "grandpa", "reed", "rocko", "sandy", "shelley",
    "albert", "bad news", "bahh", "bells", "boing", "bubbles", "cellos",
    "good news", "jester", "organ", "superstar", "trinoids", "whisper", "wobble", "zarvox",
)

private val NATURAL_JA_VOICE_HINTS = listOf(
    "kyoko", "o-ren", "hattori", "siri", "nanami", "haruka", "google 日本語",
)

internal fun selectJapaneseVoiceIndex(voices: List<SpeechVoiceCandidate>): Int? {
    val japanese = voices.filter { candidate ->
        val normalized = candidate.lang.replace('_', '-').lowercase()
        normalized == "ja" || normalized.startsWith("ja-")
    }
    if (japanese.isEmpty()) return null
    return japanese.minWith(
        compareBy<SpeechVoiceCandidate>(
            { candidate ->
                val lower = candidate.name.trim().lowercase()
                if (NOVELTY_VOICE_PREFIXES.any { lower.startsWith(it) }) 1 else 0
            },
            { candidate -> if (candidate.lang.replace('_', '-').lowercase() == "ja-jp") 0 else 1 },
            { candidate -> if (candidate.localService) 0 else 1 },
            { candidate ->
                val lower = candidate.name.lowercase()
                if (NATURAL_JA_VOICE_HINTS.any { it in lower }) 0 else 1
            },
            { candidate -> if (candidate.isDefault) 0 else 1 },
            { candidate -> candidate.index },
        ),
    ).index
}

private fun configurePlaybackAudioSession() {
    try {
        js("if (typeof navigator !== 'undefined' && navigator.audioSession && navigator.audioSession.type !== 'playback') { navigator.audioSession.type = 'playback'; }")
    } catch (_: Throwable) {
        // Browsers without navigator.audioSession keep default routing.
    }
}

/** Browser objects are created only in response to explicit playback controls. */
class BrowserAudioPort : AudioPort {
    private var media: dynamic = null
    private var speech: dynamic = null
    private var utterance: dynamic = null
    private var failure: ((Boolean) -> Unit)? = null
    private var speakTimer: Int? = null
    private var lastCancelMs: Double = 0.0

    override fun start(source: AudioSource, speed: Double, started: () -> Unit, ended: () -> Unit, failed: (Boolean) -> Unit) {
        failure = failed
        configurePlaybackAudioSession()
        when (source) {
            is AudioSource.Recording, is AudioSource.LocalRecording -> {
                val audio = js("new Audio()")
                media = audio
                audio.preload = "none"
                audio.src = when (source) {
                    is AudioSource.Recording -> "/hiragame/content/${source.path}"
                    is AudioSource.LocalRecording -> source.objectUrl
                    else -> error("Unsupported recording")
                }
                audio.playbackRate = speed
                audio.onplaying = { started() }
                audio.onended = { ended() }
                audio.onerror = { failed(false) }
                audio.play().catch { _: dynamic -> failed(false) }
            }
            is AudioSource.Synthetic -> {
                val synth = js("typeof window !== 'undefined' ? window.speechSynthesis : null")
                val hasUtterance = js("typeof SpeechSynthesisUtterance !== 'undefined'") as Boolean
                if (synth == null || !hasUtterance) {
                    failed(true)
                    return
                }
                val rawVoices = try {
                    synth.getVoices()
                } catch (_: Throwable) {
                    null
                }
                val voiceCount = (rawVoices?.length as? Int) ?: 0
                val candidates = buildList {
                    for (i in 0 until voiceCount) {
                        val v = rawVoices[i]
                        add(
                            SpeechVoiceCandidate(
                                index = i,
                                name = (v?.name as? String).orEmpty(),
                                lang = (v?.lang as? String).orEmpty(),
                                localService = v?.localService == true,
                                isDefault = v?.default == true,
                            ),
                        )
                    }
                }
                val voiceIdx = selectJapaneseVoiceIndex(candidates)
                val text = js("new SpeechSynthesisUtterance()")
                speech = synth
                utterance = text
                text.text = source.transcript
                text.lang = "ja-JP"
                if (voiceIdx != null) {
                    text.voice = rawVoices[voiceIdx]
                }
                text.rate = speed
                text.pitch = 1.0
                text.volume = 1.0
                text.onstart = { started() }
                text.onend = { ended() }
                text.onerror = { e: dynamic ->
                    val err = e?.error as? String
                    if (err != "canceled" && err != "interrupted") {
                        failed(false)
                    }
                }
                if (synth.paused == true) {
                    try {
                        synth.resume()
                    } catch (_: Throwable) {
                    }
                }
                val now = Date.now()
                val recentlyCancelled = lastCancelMs > 0.0 && (now - lastCancelMs) < 250.0
                if (!recentlyCancelled) {
                    synth.speak(text)
                } else {
                    lastCancelMs = 0.0
                    speakTimer = window.setTimeout({
                        speakTimer = null
                        if (utterance === text) {
                            if (synth.paused == true) {
                                try {
                                    synth.resume()
                                } catch (_: Throwable) {
                                }
                            }
                            synth.speak(text)
                        }
                    }, 60)
                }
            }
        }
    }

    override fun pause() {
        media?.pause()
        speech?.pause()
    }

    override fun resume() {
        media?.play()?.catch { _: dynamic -> failure?.invoke(false) }
        speech?.resume()
    }

    override fun stop() {
        speakTimer?.let {
            window.clearTimeout(it)
            speakTimer = null
        }
        if (media != null) {
            media.onplaying = null
            media.onended = null
            media.onerror = null
            media.pause()
            media.removeAttribute("src")
            media.load()
        }
        if (utterance != null) {
            utterance.onstart = null
            utterance.onend = null
            utterance.onerror = null
        }
        if (speech != null && (speech.speaking == true || speech.pending == true || speech.paused == true)) {
            speech.cancel()
            lastCancelMs = Date.now()
        }
        media = null
        speech = null
        utterance = null
        failure = null
    }
}

/** Shared across all turn/phrase controls, so one activity always stops another. */
internal val browserAudio by lazy { AudioController(BrowserAudioPort()) }

internal var browserAudioOwner by mutableStateOf<Any?>(null)
