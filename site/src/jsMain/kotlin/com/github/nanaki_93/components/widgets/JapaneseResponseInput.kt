package com.github.nanaki_93.components.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import kotlinx.browser.document
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.github.nanaki_93.practice.KanaInputHint
import com.github.nanaki_93.practice.KanaPadTab
import com.github.nanaki_93.practice.KanaScript
import com.github.nanaki_93.practice.applyKanjiCandidate
import com.github.nanaki_93.practice.finalizeRomajiInput
import com.github.nanaki_93.practice.kanaKeyRows
import com.github.nanaki_93.practice.kanjiCandidatesForDraft
import com.github.nanaki_93.practice.quickSmallAndMarks
import com.github.nanaki_93.practice.toggleDakuten
import com.github.nanaki_93.practice.toggleHandakuten
import com.github.nanaki_93.practice.toggleSmallKana
import kotlinx.browser.window
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.attributes.disabled
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.jetbrains.compose.web.dom.TextArea
import org.w3c.dom.events.Event

internal val LocalKanaInputHint = compositionLocalOf { KanaInputHint() }

// On from the start: a learner without a Japanese keyboard types "ka" and gets か.
private var sessionRomajiTypingEnabled by mutableStateOf(true)
private var sessionKanaPadOpen by mutableStateOf<Boolean?>(null)

internal fun defaultKanaPadOpen(viewportWidth: Int): Boolean = viewportWidth > 640

private fun initialKanaPadOpen(): Boolean = try {
    defaultKanaPadOpen(window.innerWidth)
} catch (_: Throwable) {
    true
}

/** Composition events belong to one prompt, never the save or the reducer. */
internal class JapaneseSubmissionGuard {
    private var composing = false

    fun compositionStarted() { composing = true }
    fun compositionEnded() { composing = false } // Never submit here; wait for a deliberate action.

    fun canSubmit(nativeComposing: Boolean) = !composing && !nativeComposing
    fun canSubmitOnEnter(nativeComposing: Boolean, keyCode: Int, repeat: Boolean) =
        canSubmit(nativeComposing) && keyCode != 229 && !repeat
}

@Composable
private fun AnswerActions(inputId: String, padOpen: Boolean, allowPad: Boolean, check: (() -> Unit)? = null) {
    AnswerViewport(inputId, padOpen)
    Div(attrs = { classes("answer-actions") }) {
        if (allowPad) Button(attrs = {
            attr("type", "button")
            classes("kana-mode-btn")
            attr("aria-expanded", "$padOpen")
            attr("aria-controls", "$inputId-helper")
            onClick {
                val field = document.getElementById(inputId)?.asDynamic()
                sessionKanaPadOpen = !padOpen
                if (!padOpen) field?.blur()
                else {
                    field?.removeAttribute("inputmode")
                    field?.focus(js("({ preventScroll: true })"))
                }
            }
        }) { Text(if (padOpen) "Keyboard" else "Kana pad") }
        Button(attrs = {
            attr("type", "button")
            classes("kana-mode-btn", "answer-return")
            onClick {
                if (padOpen) sessionKanaPadOpen = false
                document.activeElement?.asDynamic()?.blur()
            }
        }) { Text(if (padOpen) "Close pad" else "Done typing") }
        if (check != null) Button(attrs = {
            attr("type", "button")
            classes("player-btn", "player-btn--primary")
            onClick { check() }
        }) { Text("Check") }
    }
}

@Composable
private fun KanaInputAssistant(
    draft: String,
    onDraft: (String) -> Unit,
    script: KanaScript,
    onScript: (KanaScript) -> Unit,
    romajiEnabled: Boolean,
    onRomajiEnabled: (Boolean) -> Unit,
    hint: KanaInputHint,
    maxLength: Int,
    inputId: String,
    padOpen: Boolean,
) {
    fun edit(action: (KanaEdit) -> KanaEdit) = editField(inputId, onDraft, edit = action)
    fun modify(change: (String) -> String) = edit { it.modify(change) }
    var activeTab by remember { mutableStateOf(KanaPadTab.BASIC) }

    Div(attrs = { id("$inputId-helper"); classes("kana-assistant"); attr("role", "region"); attr("aria-label", "Japanese kana input helper") }) {
        Div(attrs = { classes("kana-toolbar") }) {
            Div(attrs = { classes("kana-toolbar-group") }) {
                Button(attrs = {
                    attr("type", "button")
                    classes("kana-mode-btn")
                    if (script == KanaScript.HIRAGANA) classes("kana-mode-btn--active")
                    attr("aria-pressed", "${script == KanaScript.HIRAGANA}")
                    onClick { onScript(KanaScript.HIRAGANA) }
                }) { Text("あ Hiragana") }
                Button(attrs = {
                    attr("type", "button")
                    classes("kana-mode-btn")
                    if (script == KanaScript.KATAKANA) classes("kana-mode-btn--active")
                    attr("aria-pressed", "${script == KanaScript.KATAKANA}")
                    onClick { onScript(KanaScript.KATAKANA) }
                }) { Text("ア Katakana") }
            }
            Div(attrs = { classes("kana-toolbar-group") }) {
                Button(attrs = {
                    attr("type", "button")
                    classes("kana-mode-btn")
                    if (romajiEnabled) classes("kana-mode-btn--active")
                    attr("aria-pressed", "$romajiEnabled")
                    onClick { onRomajiEnabled(!romajiEnabled) }
                }) {
                    Text("Romaji: ${if (romajiEnabled) "on" else "off"}")
                }
            }
        }

        P(attrs = { classes("muted", "kana-romaji-hint") }) {
            val sample = if (script == KanaScript.KATAKANA) "カ" else "か"
            Text(if (romajiEnabled) "Type the sound in letters and it turns into kana (ka → $sample), or open the kana pad."
            else "Letters stay as you type them. Open the kana pad, or use your own Japanese keyboard.")
        }

        if (hint.allowKanjiSuggestions) {
            var end by remember { mutableStateOf(draft.length) }
            DisposableEffect(inputId) {
                val field = document.getElementById(inputId)
                val update: (Event) -> Unit = { end = field?.asDynamic()?.selectionEnd as? Int ?: end }
                field?.addEventListener("selectionchange", update)
                field?.addEventListener("input", update)
                onDispose {
                    field?.removeEventListener("selectionchange", update)
                    field?.removeEventListener("input", update)
                }
            }
            val candidates = kanjiCandidatesForDraft(draft.take(end))
            if (candidates.isNotEmpty()) {
                Div(attrs = { classes("kana-kanji-bar") }) {
                    Span(attrs = { classes("kana-kanji-label") }) { Text("漢字 Kanji:") }
                    for (candidate in candidates) {
                        Button(attrs = {
                            attr("type", "button")
                            classes("kana-kanji-chip")
                            onClick { modify { applyKanjiCandidate(it, candidate) } }
                        }) { Text(candidate.label) }
                    }
                }
            }
        }

        if (padOpen) {
            Div(attrs = { classes("kana-pad") }) {
                Div(attrs = { classes("kana-quick-bar") }) {
                    for (right in listOf(false, true)) {
                        Button(attrs = {
                            attr("type", "button")
                            attr("aria-label", if (right) "Move cursor right" else "Move cursor left")
                            classes("kana-action-btn", "kana-cursor")
                            onClick { edit { it.move(right) } }
                        }) { Text(if (right) "→" else "←") }
                    }
                    Button(attrs = {
                        attr("type", "button")
                        classes("kana-action-btn")
                        attr("title", "Toggle voiced mark (゛) before the cursor")
                        if (draft.isEmpty()) disabled()
                        onClick { modify(::toggleDakuten) }
                    }) { Text("゛ Voiced") }
                    Button(attrs = {
                        attr("type", "button")
                        classes("kana-action-btn")
                        attr("title", "Toggle p-sound mark (゜) before the cursor")
                        if (draft.isEmpty()) disabled()
                        onClick { modify(::toggleHandakuten) }
                    }) { Text("゜ P-sound") }
                    Button(attrs = {
                        attr("type", "button")
                        classes("kana-action-btn")
                        attr("title", "Toggle small kana (っ, ゃ, ゅ, ょ) before the cursor")
                        if (draft.isEmpty()) disabled()
                        onClick { modify(::toggleSmallKana) }
                    }) { Text("小 Small") }
                    Button(attrs = {
                        attr("type", "button")
                        classes("kana-action-btn", "kana-delete")
                        if (draft.isEmpty()) disabled()
                        onClick { edit { it.delete() } }
                    }) { Text("⌫ Delete") }
                    Button(attrs = {
                        attr("type", "button")
                        classes("kana-action-btn", "kana-clear")
                        if (draft.isEmpty()) disabled()
                        onClick { edit { KanaEdit("", 0) } }
                    }) { Text("Clear") }
                }

                Div(attrs = { classes("kana-tab-bar") }) {
                    val tabs = listOf(
                        KanaPadTab.BASIC to "Basic",
                        KanaPadTab.VOICED to "Voiced",
                        KanaPadTab.COMBOS to "Combos",
                        KanaPadTab.ALL to "All",
                    )
                    for ((tab, label) in tabs) {
                        Button(attrs = {
                            attr("type", "button")
                            classes("kana-tab-btn")
                            if (activeTab == tab) classes("kana-tab-btn--active")
                            attr("aria-pressed", "${activeTab == tab}")
                            onClick {
                                activeTab = tab
                                document.querySelector("#$inputId-helper .kana-rows-grid")?.asDynamic()?.scrollTop = 0
                            }
                        }) { Text(label) }
                    }
                }

                Div(attrs = { classes("kana-rows-grid") }) {
                    for (row in kanaKeyRows(script, activeTab)) {
                        Div(attrs = { classes("kana-key-group") }) {
                            Span(attrs = { classes("kana-key-group-label"); attr("lang", "ja") }) { Text(row.label) }
                            Div(attrs = {
                                classes("kana-key-row")
                                if (row.keys.size % 3 == 0) classes("kana-key-row--three")
                            }) {
                                for (sign in row.keys) {
                                    Button(attrs = {
                                        attr("type", "button")
                                        attr("lang", "ja")
                                        classes("kana-key-btn")
                                        onClick { edit { it.insert(sign, maxLength) } }
                                    }) { Text(sign) }
                                }
                            }
                        }
                    }
                    // Small signs look like the full-size ones, so they sit apart and say what they are.
                    Div(attrs = { classes("kana-key-group", "kana-key-group--small") }) {
                        Span(attrs = { classes("kana-key-group-label") }) { Text("Small signs") }
                        Div(attrs = { classes("kana-key-row") }) {
                            for (mark in quickSmallAndMarks(script)) {
                                Button(attrs = {
                                    attr("type", "button")
                                    attr("lang", "ja")
                                    attr("title", if (mark == "ー") "Long vowel mark" else "Small $mark, used in combinations")
                                    classes("kana-key-btn", "kana-key-btn--small")
                                    onClick { edit { it.insert(mark, maxLength) } }
                                }) { Text(mark) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Use the same guard for Enter and the caller's submit button. No implicit form submit. */
@Composable
internal fun JapaneseAnswerInput(
    draft: String, onDraft: (String) -> Unit, guard: JapaneseSubmissionGuard, submit: () -> Unit,
    inputId: String = "practice-response",
) {
    val hint = LocalKanaInputHint.current
    var script by remember(hint.defaultScript) { mutableStateOf(hint.defaultScript) }
    val romajiEnabled = !hint.isRomajiTarget && sessionRomajiTypingEnabled
    val padOpen = !hint.isRomajiTarget && (sessionKanaPadOpen ?: initialKanaPadOpen())
    Input(type = InputType.Text, attrs = {
        if (padOpen) attr("inputmode", "none")
        id(inputId)
        classes("practice-answer")
        attr("maxlength", "200")
        attr("autocapitalize", "none")
        attr("autocorrect", "off")
        attr("spellcheck", "false")
        attr("enterkeyhint", "done")
        if (!hint.isRomajiTarget && !romajiEnabled) attr("lang", "ja")
        value(draft)
        onInput {
            if (it.nativeEvent.asDynamic().isComposing == true) guard.compositionStarted()
            if (romajiEnabled && it.nativeEvent.asDynamic().isComposing != true) {
                editField(inputId, onDraft, focus = false) { selection -> selection.convert(script) }
            } else onDraft(it.value)
        }
        ref { input ->
            val started: (Event) -> Unit = { guard.compositionStarted() }
            val ended: (Event) -> Unit = { guard.compositionEnded() }
            input.addEventListener("compositionstart", started)
            input.addEventListener("compositionend", ended)
            onDispose {
                input.removeEventListener("compositionstart", started)
                input.removeEventListener("compositionend", ended)
            }
        }
        onKeyDown { event ->
            val native = event.nativeEvent.asDynamic()
            if (event.key == "Enter" && guard.canSubmitOnEnter(
                    native.isComposing == true, (native.keyCode as? Int) ?: 0, native.repeat == true,
                )) {
                event.preventDefault()
                submit()
            }
        }
    })
    AnswerActions(inputId, padOpen, !hint.isRomajiTarget) { if (guard.canSubmit(false)) submit() }
    if (!hint.isRomajiTarget) {
        KanaInputAssistant(
            draft = draft,
            onDraft = { onDraft(it.take(200)) },
            script = script,
            onScript = { script = it },
            romajiEnabled = romajiEnabled,
            onRomajiEnabled = { enabled ->
                sessionRomajiTypingEnabled = enabled
                if (enabled && draft.isNotEmpty()) onDraft(finalizeRomajiInput(draft, script).take(200))
            },
            hint = hint,
            maxLength = 200,
            inputId = inputId,
            padOpen = padOpen,
        )
    }
}

/** Multiline production input: Enter is a newline, never a submission shortcut. */
@Composable
internal fun JapaneseResponseArea(draft: String, onDraft: (String) -> Unit, inputId: String = "practice-response") {
    val hint = LocalKanaInputHint.current.copy(allowKanjiSuggestions = true)
    var script by remember(hint.defaultScript) { mutableStateOf(hint.defaultScript) }
    val romajiEnabled = sessionRomajiTypingEnabled
    val padOpen = sessionKanaPadOpen ?: initialKanaPadOpen()
    TextArea(value = draft, attrs = {
        if (padOpen) attr("inputmode", "none")
        id(inputId)
        classes("practice-answer")
        attr("maxlength", "1000")
        attr("autocapitalize", "none")
        attr("autocorrect", "off")
        attr("spellcheck", "false")
        if (!romajiEnabled) attr("lang", "ja")
        onInput {
            if (romajiEnabled && it.nativeEvent.asDynamic().isComposing != true) {
                editField(inputId, onDraft, focus = false) { selection -> selection.convert(script) }
            } else onDraft(it.value)
        }
    })
    AnswerActions(inputId, padOpen, allowPad = true)
    KanaInputAssistant(
        draft = draft,
        onDraft = { onDraft(it.take(1000)) },
        script = script,
        onScript = { script = it },
        romajiEnabled = romajiEnabled,
        onRomajiEnabled = { enabled ->
            sessionRomajiTypingEnabled = enabled
            if (enabled && draft.isNotEmpty()) onDraft(finalizeRomajiInput(draft, script).take(1000))
        },
        hint = hint,
        maxLength = 1000,
        inputId = inputId,
        padOpen = padOpen,
    )
}
