package com.github.nanaki_93.practice

import com.github.nanaki_93.content.AnswerRepresentation
import com.github.nanaki_93.content.ChoiceExercise
import com.github.nanaki_93.content.CompletionExercise
import com.github.nanaki_93.content.Exercise
import com.github.nanaki_93.content.KanaReadingAnswer
import com.github.nanaki_93.content.ProductionExercise
import com.github.nanaki_93.content.ReadingExercise

enum class KanaScript { HIRAGANA, KATAKANA }

enum class KanaPadTab { BASIC, VOICED, COMBOS, ALL }

data class KanaKeyRow(val label: String, val keys: List<String>)

data class KanjiCandidate(val kanaSuffix: String, val surface: String, val label: String)

data class KanaInputHint(
    val defaultScript: KanaScript = KanaScript.HIRAGANA,
    val isRomajiTarget: Boolean = false,
    val allowKanjiSuggestions: Boolean = false,
)

fun isKatakanaChar(ch: Char): Boolean = ch in '\u30A1'..'\u30FA' || ch in '\u30FD'..'\u30FF'

fun toKatakana(text: String): String = buildString(text.length) {
    for (ch in text) {
        if (ch in '\u3041'..'\u3096') append((ch.code + 0x60).toChar()) else append(ch)
    }
}

fun toHiragana(text: String): String = buildString(text.length) {
    for (ch in text) {
        if (ch in '\u30A1'..'\u30F6') append((ch.code - 0x60).toChar()) else append(ch)
    }
}

fun kanaInputHintFor(exercise: Exercise?): KanaInputHint = when (exercise) {
    null -> KanaInputHint(defaultScript = KanaScript.HIRAGANA, isRomajiTarget = false, allowKanjiSuggestions = true)
    is ChoiceExercise -> KanaInputHint()
    is ReadingExercise -> {
        val isRomaji = exercise.answerRepresentation == AnswerRepresentation.ROMAJI
        val isKatakana = !isRomaji && (
            exercise.prompt.contains("katakana", ignoreCase = true) ||
                exercise.acceptedAnswers.any { it is KanaReadingAnswer && it.text.surface.any(::isKatakanaChar) }
            )
        KanaInputHint(
            defaultScript = if (isKatakana) KanaScript.KATAKANA else KanaScript.HIRAGANA,
            isRomajiTarget = isRomaji,
            allowKanjiSuggestions = false,
        )
    }
    is CompletionExercise -> {
        val isKatakana = exercise.acceptedAnswers.isNotEmpty() &&
            exercise.acceptedAnswers.all { ans -> ans.surface.isNotEmpty() && ans.surface.all { isKatakanaChar(it) || it == 'ー' } }
        KanaInputHint(
            defaultScript = if (isKatakana) KanaScript.KATAKANA else KanaScript.HIRAGANA,
            isRomajiTarget = false,
            allowKanjiSuggestions = true,
        )
    }
    is ProductionExercise -> KanaInputHint(
        defaultScript = KanaScript.HIRAGANA,
        isRomajiTarget = false,
        allowKanjiSuggestions = true,
    )
}

private val HIRAGANA_BASIC_ROWS = listOf(
    KanaKeyRow("あ行", listOf("あ", "い", "う", "え", "お")),
    KanaKeyRow("か行", listOf("か", "き", "く", "け", "こ")),
    KanaKeyRow("さ行", listOf("さ", "し", "す", "せ", "そ")),
    KanaKeyRow("た行", listOf("た", "ち", "つ", "て", "と")),
    KanaKeyRow("な行", listOf("な", "に", "ぬ", "ね", "の")),
    KanaKeyRow("は行", listOf("は", "ひ", "ふ", "へ", "ほ")),
    KanaKeyRow("ま行", listOf("ま", "み", "む", "め", "も")),
    KanaKeyRow("や行", listOf("や", "ゆ", "よ")),
    KanaKeyRow("ら行", listOf("ら", "り", "る", "れ", "ろ")),
    KanaKeyRow("わ行・ん", listOf("わ", "を", "ん")),
)

private val HIRAGANA_VOICED_ROWS = listOf(
    KanaKeyRow("が行", listOf("が", "ぎ", "ぐ", "げ", "ご")),
    KanaKeyRow("ざ行", listOf("ざ", "じ", "ず", "ぜ", "ぞ")),
    KanaKeyRow("だ行", listOf("だ", "ぢ", "づ", "で", "ど")),
    KanaKeyRow("ば行", listOf("ば", "び", "ぶ", "べ", "ぼ")),
    KanaKeyRow("ぱ行", listOf("ぱ", "ぴ", "ぷ", "ぺ", "ぽ")),
)

private val HIRAGANA_COMBO_ROWS = listOf(
    KanaKeyRow("きゃ・ぎゃ", listOf("きゃ", "きゅ", "きょ", "ぎゃ", "ぎゅ", "ぎょ")),
    KanaKeyRow("しゃ・じゃ", listOf("しゃ", "しゅ", "しょ", "じゃ", "じゅ", "じょ")),
    KanaKeyRow("ちゃ・にゃ", listOf("ちゃ", "ちゅ", "ちょ", "にゃ", "にゅ", "にょ")),
    KanaKeyRow("ひゃ・びゃ・ぴゃ", listOf("ひゃ", "ひゅ", "ひょ", "びゃ", "びゅ", "びょ", "ぴゃ", "ぴゅ", "ぴょ")),
    KanaKeyRow("みゃ・りゃ", listOf("みゃ", "みゅ", "みょ", "りゃ", "りゅ", "りょ")),
)

fun quickSmallAndMarks(script: KanaScript): List<String> {
    val base = listOf("っ", "ゃ", "ゅ", "ょ", "ー", "ぁ", "ぃ", "ぅ", "ぇ", "ぉ")
    return if (script == KanaScript.KATAKANA) base.map(::toKatakana) else base
}

fun kanaKeyRows(script: KanaScript, tab: KanaPadTab): List<KanaKeyRow> {
    val rows = when (tab) {
        KanaPadTab.BASIC -> HIRAGANA_BASIC_ROWS
        KanaPadTab.VOICED -> HIRAGANA_VOICED_ROWS
        KanaPadTab.COMBOS -> HIRAGANA_COMBO_ROWS
        KanaPadTab.ALL -> HIRAGANA_BASIC_ROWS + HIRAGANA_VOICED_ROWS + HIRAGANA_COMBO_ROWS
    }
    return if (script == KanaScript.KATAKANA) {
        rows.map { row -> KanaKeyRow(toKatakana(row.label), row.keys.map(::toKatakana)) }
    } else rows
}

private val DAKUTEN_MAP: Map<Char, Char> = buildMap {
    val pairs = listOf(
        'か' to 'が', 'き' to 'ぎ', 'く' to 'ぐ', 'け' to 'げ', 'こ' to 'ご',
        'さ' to 'ざ', 'し' to 'じ', 'す' to 'ず', 'せ' to 'ぜ', 'そ' to 'ぞ',
        'た' to 'だ', 'ち' to 'ぢ', 'つ' to 'づ', 'て' to 'で', 'と' to 'ど',
        'は' to 'ば', 'ひ' to 'び', 'ふ' to 'ぶ', 'へ' to 'べ', 'ほ' to 'ぼ',
        'う' to 'ゔ',
    )
    for ((plain, voiced) in pairs) {
        put(plain, voiced)
        put(voiced, plain)
        val kataPlain = (plain.code + 0x60).toChar()
        val kataVoiced = (voiced.code + 0x60).toChar()
        put(kataPlain, kataVoiced)
        put(kataVoiced, kataPlain)
    }
    val semiToVoiced = listOf('ぱ' to 'ば', 'ぴ' to 'び', 'ぷ' to 'ぶ', 'ぺ' to 'べ', 'ぽ' to 'ぼ')
    for ((semi, voiced) in semiToVoiced) {
        put(semi, voiced)
        put((semi.code + 0x60).toChar(), (voiced.code + 0x60).toChar())
    }
}

private val HANDAKUTEN_MAP: Map<Char, Char> = buildMap {
    val hTriples = listOf(
        Triple('は', 'ば', 'ぱ'),
        Triple('ひ', 'び', 'ぴ'),
        Triple('ふ', 'ぶ', 'ぷ'),
        Triple('へ', 'べ', 'ぺ'),
        Triple('ほ', 'ぼ', 'ぽ'),
    )
    for ((plain, voiced, semi) in hTriples) {
        put(plain, semi)
        put(voiced, semi)
        put(semi, plain)
        val kp = (plain.code + 0x60).toChar()
        val kv = (voiced.code + 0x60).toChar()
        val ks = (semi.code + 0x60).toChar()
        put(kp, ks)
        put(kv, ks)
        put(ks, kp)
    }
}

private val SMALL_KANA_MAP: Map<Char, Char> = buildMap {
    val pairs = listOf(
        'あ' to 'ぁ', 'い' to 'ぃ', 'う' to 'ぅ', 'え' to 'ぇ', 'お' to 'ぉ',
        'つ' to 'っ', 'や' to 'ゃ', 'ゆ' to 'ゅ', 'よ' to 'ょ', 'わ' to 'ゎ',
    )
    for ((large, small) in pairs) {
        put(large, small)
        put(small, large)
        val kl = (large.code + 0x60).toChar()
        val ks = (small.code + 0x60).toChar()
        put(kl, ks)
        put(ks, kl)
    }
    put('カ', 'ヵ'); put('ヵ', 'カ')
    put('ケ', 'ヶ'); put('ヶ', 'ケ')
}

/** Small kana (ぁ, っ, ゃ, …) as their full-size signs; everything else unchanged. */
fun toFullSizeKana(text: String): String = buildString(text.length) {
    for (ch in text) append(if (ch in SMALL_SIGNS) SMALL_KANA_MAP[ch] ?: ch else ch)
}

private val SMALL_SIGNS: Set<Char> = "ぁぃぅぇぉっゃゅょゎァィゥェォッャュョヮヵヶ".toSet()

fun toggleDakuten(draft: String): String {
    if (draft.isEmpty()) return draft
    val last = draft.last()
    val mapped = DAKUTEN_MAP[last] ?: return draft
    return draft.dropLast(1) + mapped
}

fun toggleHandakuten(draft: String): String {
    if (draft.isEmpty()) return draft
    val last = draft.last()
    val mapped = HANDAKUTEN_MAP[last] ?: return draft
    return draft.dropLast(1) + mapped
}

fun toggleSmallKana(draft: String): String {
    if (draft.isEmpty()) return draft
    val last = draft.last()
    val mapped = SMALL_KANA_MAP[last] ?: return draft
    return draft.dropLast(1) + mapped
}

fun backspaceKana(draft: String): String = if (draft.isEmpty()) "" else draft.dropLast(1)

private val ROMAJI_TO_HIRAGANA: Map<String, String> = mapOf(
    "xtsu" to "っ", "ltsu" to "っ",
    "kya" to "きゃ", "kyu" to "きゅ", "kyo" to "きょ",
    "sha" to "しゃ", "shu" to "しゅ", "sho" to "しょ",
    "sya" to "しゃ", "syu" to "しゅ", "syo" to "しょ", "shi" to "し",
    "cha" to "ちゃ", "chu" to "ちゅ", "cho" to "ちょ",
    "tya" to "ちゃ", "tyu" to "ちゅ", "tyo" to "ちょ",
    "cya" to "ちゃ", "cyu" to "ちゅ", "cyo" to "ちょ",
    "chi" to "ち", "tsu" to "つ",
    "nya" to "にゃ", "nyu" to "にゅ", "nyo" to "にょ",
    "hya" to "ひゃ", "hyu" to "ひゅ", "hyo" to "ひょ",
    "mya" to "みゃ", "myu" to "みゅ", "myo" to "みょ",
    "rya" to "りゃ", "ryu" to "りゅ", "ryo" to "りょ",
    "gya" to "ぎゃ", "gyu" to "ぎゅ", "gyo" to "ぎょ",
    "jya" to "じゃ", "jyu" to "じゅ", "jyo" to "じょ",
    "zya" to "じゃ", "zyu" to "じゅ", "zyo" to "じょ",
    "dya" to "ぢゃ", "dyu" to "ぢゅ", "dyo" to "ぢょ",
    "bya" to "びゃ", "byu" to "びゅ", "byo" to "びょ",
    "pya" to "ぴゃ", "pyu" to "ぴゅ", "pyo" to "ぴょ",
    "xya" to "ゃ", "xyu" to "ゅ", "xyo" to "ょ",
    "lya" to "ゃ", "lyu" to "ゅ", "lyo" to "ょ",
    "xtu" to "っ", "ltu" to "っ", "xwa" to "ゎ", "lwa" to "ゎ",
    "ka" to "か", "ki" to "き", "ku" to "く", "ke" to "け", "ko" to "こ",
    "sa" to "さ", "si" to "し", "su" to "す", "se" to "せ", "so" to "そ",
    "ta" to "た", "ti" to "ち", "tu" to "つ", "te" to "て", "to" to "と",
    "na" to "な", "ni" to "に", "nu" to "ぬ", "ne" to "ね", "no" to "の",
    "ha" to "は", "hi" to "ひ", "fu" to "ふ", "hu" to "ふ", "he" to "へ", "ho" to "ほ",
    "ma" to "ま", "mi" to "み", "mu" to "む", "me" to "め", "mo" to "も",
    "ya" to "や", "yu" to "ゆ", "yo" to "よ",
    "ra" to "ら", "ri" to "り", "ru" to "る", "re" to "れ", "ro" to "ろ",
    "wa" to "わ", "wo" to "を",
    "ga" to "が", "gi" to "ぎ", "gu" to "ぐ", "ge" to "げ", "go" to "ご",
    "za" to "ざ", "ji" to "じ", "zi" to "じ", "zu" to "ず", "ze" to "ぜ", "zo" to "ぞ",
    "da" to "だ", "di" to "ぢ", "du" to "づ", "de" to "で", "do" to "ど",
    "ba" to "ば", "bi" to "び", "bu" to "ぶ", "be" to "べ", "bo" to "ぼ",
    "pa" to "ぱ", "pi" to "ぴ", "pu" to "ぷ", "pe" to "ぺ", "po" to "ぽ",
    "ja" to "じゃ", "ju" to "じゅ", "jo" to "じょ",
    "xa" to "ぁ", "xi" to "ぃ", "xu" to "ぅ", "xe" to "ぇ", "xo" to "ぉ",
    "la" to "ぁ", "li" to "ぃ", "lu" to "ぅ", "le" to "ぇ", "lo" to "ぉ",
    "vu" to "ゔ",
    "a" to "あ", "i" to "い", "u" to "う", "e" to "え", "o" to "お",
    "-" to "ー",
)

private fun isAsciiVowel(ch: Char): Boolean = ch == 'a' || ch == 'i' || ch == 'u' || ch == 'e' || ch == 'o'
private fun isSokuonConsonant(ch: Char): Boolean = ch in 'b'..'z' && !isAsciiVowel(ch) && ch != 'n'

/**
 * Live Romaji-to-Kana conversion for learners without a system Japanese IME.
 * Single 'n' immediately becomes ん/ン so word-final n works without extra keystrokes,
 * while typing a following vowel or y (e.g. 'n' then 'a' -> な, 'n' then 'ya' -> にゃ)
 * seamlessly merges into the N-row or nya/nyu/nyo syllable.
 */
fun convertRomajiInput(input: String, script: KanaScript = KanaScript.HIRAGANA): String {
    if (input.isEmpty()) return ""
    val nSign = if (script == KanaScript.KATAKANA) 'ン' else 'ん'
    val sokuon = if (script == KanaScript.KATAKANA) 'ッ' else 'っ'

    // Normalize boundary where a previously converted ん/ン is followed by newly typed Latin letters.
    val normalized = buildString(input.length + 2) {
        var idx = 0
        while (idx < input.length) {
            val ch = input[idx]
            if ((ch == 'ん' || ch == 'ン') && idx + 1 < input.length) {
                val next1 = input[idx + 1].lowercaseChar()
                val next2 = if (idx + 2 < input.length) input[idx + 2].lowercaseChar() else '\u0000'
                val next3 = if (idx + 3 < input.length) input[idx + 3].lowercaseChar() else '\u0000'
                when {
                    // Explicit apostrophe separator: ん'a -> んa (keeps ん separate from following vowel/y)
                    next1 == '\'' && (isAsciiVowel(next2) || next2 == 'y') -> {
                        append(ch)
                        idx += 2
                        continue
                    }
                    // Double-n before ya/yu/yo (e.g. kinnyoubi -> きんようび)
                    next1 == 'n' && next2 == 'y' && (next3 == 'a' || next3 == 'u' || next3 == 'o') -> {
                        append(ch)
                        idx += 2
                        continue
                    }
                    // Previously converted ん followed directly by a vowel (user typed 'n' then 'a' -> 'na')
                    isAsciiVowel(next1) -> {
                        append('n')
                        idx += 1
                        continue
                    }
                    // Previously converted ん followed directly by ya/yu/yo (user typed 'n', 'y', 'a' -> 'nya')
                    next1 == 'y' && (next2 == 'a' || next2 == 'u' || next2 == 'o') -> {
                        append('n')
                        idx += 1
                        continue
                    }
                }
            }
            append(ch)
            idx++
        }
    }

    val rawOut = buildString(normalized.length) {
        var i = 0
        val len = normalized.length
        while (i < len) {
            val c0 = normalized[i].lowercaseChar()
            if (c0 == 'n') {
                val c1 = if (i + 1 < len) normalized[i + 1].lowercaseChar() else '\u0000'
                val c2 = if (i + 2 < len) normalized[i + 2].lowercaseChar() else '\u0000'
                val c3 = if (i + 3 < len) normalized[i + 3].lowercaseChar() else '\u0000'
                when {
                    // "n'" -> ん/ン
                    c1 == '\'' -> {
                        append(nSign)
                        i += 2
                        continue
                    }
                    // "nnya" / "nnyu" / "nnyo" -> ん + ya/yu/yo
                    c1 == 'n' && c2 == 'y' && (c3 == 'a' || c3 == 'u' || c3 == 'o') -> {
                        append(nSign)
                        i += 2
                        continue
                    }
                    // "nna" / "nni" / "nnu" / "nne" / "nno" -> ん + na/ni/nu/ne/no
                    c1 == 'n' && isAsciiVowel(c2) -> {
                        append(nSign)
                        i += 1
                        continue
                    }
                    // "nn" at end or before another consonant -> ん/ン
                    c1 == 'n' -> {
                        append(nSign)
                        i += 2
                        continue
                    }
                    // Single 'n' at the very end -> ん/ン immediately, unless preceded by ん/ン (pending nna/nnyo)
                    i == len - 1 -> {
                        if (i > 0 && (normalized[i - 1] == 'ん' || normalized[i - 1] == 'ン')) {
                            append(normalized[i])
                        } else {
                            append(nSign)
                        }
                        i += 1
                        continue
                    }
                    // "ny" at the very end -> んy (unless preceded by ん/ン, where nny stays pending for nnyo -> んよ)
                    c1 == 'y' && i + 1 == len - 1 -> {
                        if (i > 0 && (normalized[i - 1] == 'ん' || normalized[i - 1] == 'ン')) {
                            append(normalized[i])
                            append(normalized[i + 1])
                        } else {
                            append(nSign)
                            append(normalized[i + 1])
                        }
                        i += 2
                        continue
                    }
                    // 'n' before a consonant (not vowel, not y+a/u/o) -> ん/ン
                    !isAsciiVowel(c1) && !(c1 == 'y' && (c2 == 'a' || c2 == 'u' || c2 == 'o')) -> {
                        append(nSign)
                        i += 1
                        continue
                    }
                }
            }

            // "tch" -> っ/ッ + ch
            if (i + 2 < len && normalized.substring(i, i + 3).lowercase() == "tch") {
                append(sokuon)
                i += 1
                continue
            }

            // Doubled consonant (e.g. kk, ss, tt, pp) -> っ/ッ + consonant
            if (i + 1 < len) {
                val c1 = normalized[i + 1].lowercaseChar()
                if (c0 == c1 && isSokuonConsonant(c0)) {
                    append(sokuon)
                    i += 1
                    continue
                }
            }

            var matched = false
            for (size in 4 downTo 1) {
                if (i + size <= len) {
                    val sub = normalized.substring(i, i + size).lowercase()
                    val hira = ROMAJI_TO_HIRAGANA[sub]
                    if (hira != null) {
                        append(if (script == KanaScript.KATAKANA) toKatakana(hira) else hira)
                        i += size
                        matched = true
                        break
                    }
                }
            }
            if (!matched) {
                append(normalized[i])
                i += 1
            }
        }
    }

    return rawOut
        .replace("きにょうび", "きんようび")
        .replace("キニョウビ", "キンヨウビ")
        .replace("ていあなりがとう", "ていあんありがとう")
}

/** Finalizes any trailing apostrophe or duplicate n after ん/ン before submission. */
fun finalizeRomajiInput(input: String, script: KanaScript = KanaScript.HIRAGANA): String {
    val converted = convertRomajiInput(input, script)
    return converted
        .replace(Regex("([んン])[nN']+$"), "$1")
}

private val CURRICULUM_KANJI_CANDIDATES: List<KanjiCandidate> = listOf(
    KanjiCandidate("ごていあんありがとうございます", "ご提案ありがとうございます", "ご提案ありがとうございます (Thank you for the suggestion)"),
    KanjiCandidate("ていあんありがとうございます", "提案ありがとうございます", "提案ありがとうございます (Thank you for the suggestion)"),
    KanjiCandidate("じっさいには", "実際には", "実際には (in fact)"),
    KanjiCandidate("じっさいにわ", "実際には", "実際には (in fact)"),
    KanjiCandidate("じっさいは", "実際は", "実際は (in reality)"),
    KanjiCandidate("じっさいわ", "実際は", "実際は (in reality)"),
    KanjiCandidate("つくっています", "作っています", "作っています (build / am building)"),
    KanjiCandidate("ごていあん", "ご提案", "ご提案 (suggestion)"),
    KanjiCandidate("ていあん", "提案", "提案 (suggestion)"),
    KanjiCandidate("じっさい", "実際", "実際 (actual / in fact)"),
    KanjiCandidate("きんようび", "金曜日", "金曜日 (Friday)"),
    KanjiCandidate("しんじゅく", "新宿", "新宿 (Shinjuku)"),
    KanjiCandidate("しゅうせい", "修正", "修正 (fix / revision)"),
    KanjiCandidate("かくにん", "確認", "確認 (confirm)"),
    KanjiCandidate("へんこう", "変更", "変更 (change)"),
    KanjiCandidate("ひつよう", "必要", "必要 (necessary)"),
    KanjiCandidate("かんたん", "簡単", "簡単 (simple)"),
    KanjiCandidate("じゅうじ", "十時", "十時 (10 o'clock)"),
    KanjiCandidate("さんじ", "三時", "三時 (3 o'clock)"),
    KanjiCandidate("いたい", "痛い", "痛い (painful / hurts)"),
    KanjiCandidate("ふくろ", "袋", "袋 (bag)"),
    KanjiCandidate("へや", "部屋", "部屋 (room)"),
    KanjiCandidate("だれ", "誰", "誰 (who)"),
    KanjiCandidate("つく", "作", "作 (make / build)"),
)

/** Returns optional Kanji replacements matching the end of the current kana draft. */
fun kanjiCandidatesForDraft(draft: String): List<KanjiCandidate> {
    val trimmed = draft.trimEnd()
    if (trimmed.isEmpty()) return emptyList()
    return CURRICULUM_KANJI_CANDIDATES.filter { trimmed.endsWith(it.kanaSuffix) }
}

fun applyKanjiCandidate(draft: String, candidate: KanjiCandidate): String {
    val idx = draft.lastIndexOf(candidate.kanaSuffix)
    if (idx < 0) return draft
    return draft.substring(0, idx) + candidate.surface + draft.substring(idx + candidate.kanaSuffix.length)
}
