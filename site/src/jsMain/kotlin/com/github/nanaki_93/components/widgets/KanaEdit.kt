package com.github.nanaki_93.components.widgets

import com.github.nanaki_93.practice.KanaScript
import com.github.nanaki_93.practice.convertRomajiInput
import kotlinx.browser.document

/** Browser selections use UTF-16 offsets. Keep the part after a mid-sentence edit untouched. */
internal data class KanaEdit(val text: String, val start: Int, val end: Int = start) {
    private fun previous() = when {
        start == 0 -> 0
        start >= 2 && text[start - 1].isLowSurrogate() && text[start - 2].isHighSurrogate() -> start - 2
        else -> start - 1
    }

    fun move(right: Boolean): KanaEdit {
        val caret = when {
            start != end -> if (right) end else start
            !right -> previous()
            end >= text.length -> text.length
            end + 1 < text.length && text[end].isHighSurrogate() && text[end + 1].isLowSurrogate() -> end + 2
            else -> end + 1
        }
        return KanaEdit(text, caret)
    }

    fun insert(sign: String, limit: Int): KanaEdit {
        if (text.length - (end - start) + sign.length > limit) return this
        return KanaEdit(text.replaceRange(start, end, sign), start + sign.length)
    }

    fun delete(): KanaEdit {
        val from = if (start == end) previous() else start
        return KanaEdit(text.removeRange(from, end), from)
    }

    fun modify(change: (String) -> String): KanaEdit {
        val before = text.take(end)
        val updated = change(before)
        return if (updated == before) this else KanaEdit(updated + text.drop(end), updated.length)
    }

    fun convert(script: KanaScript): KanaEdit {
        val value = convertRomajiInput(text, script)
        if (value == text) return this
        val left = convertRomajiInput(text.take(start), script).length.coerceAtMost(value.length)
        return KanaEdit(value, left, if (start == end) left else
            convertRomajiInput(text.take(end), script).length.coerceIn(left, value.length))
    }
}

internal fun editField(id: String, onDraft: (String) -> Unit, focus: Boolean = true, edit: (KanaEdit) -> KanaEdit) {
    val node = document.getElementById(id)?.asDynamic() ?: return
    val value = node.value as String
    val start = (node.selectionStart as? Int ?: value.length).coerceIn(0, value.length)
    val end = (node.selectionEnd as? Int ?: start).coerceIn(start, value.length)
    val next = edit(KanaEdit(value, start, end))
    if (next.text != value) node.value = next.text
    onDraft(next.text)
    if (focus) node.focus(js("({ preventScroll: true })"))
    node.setSelectionRange(next.start, next.end)
}
