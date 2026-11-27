package com.github.nanaki_93.practice

import com.github.nanaki_93.content.AnswerRepresentation
import com.github.nanaki_93.content.CompletionExercise
import com.github.nanaki_93.content.JapaneseText
import com.github.nanaki_93.content.KanaReadingAnswer
import com.github.nanaki_93.content.ReadingExercise
import com.github.nanaki_93.content.RomajiReadingAnswer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KanaInputTest {
    private fun typeCharByChar(romaji: String, script: KanaScript = KanaScript.HIRAGANA): String {
        var draft = ""
        for (ch in romaji) {
            draft = convertRomajiInput(draft + ch, script)
        }
        return finalizeRomajiInput(draft, script)
    }

    @Test
    fun convertsBasicVoicedAndContractedHiraganaBothCharByCharAndAtOnce() {
        val cases = listOf(
            "a" to "あ", "i" to "い", "u" to "う", "e" to "え", "o" to "お",
            "ka" to "か", "ki" to "き", "ku" to "く", "ke" to "け", "ko" to "こ",
            "sa" to "さ", "shi" to "し", "su" to "す", "se" to "せ", "so" to "そ",
            "ta" to "た", "chi" to "ち", "tsu" to "つ", "te" to "て", "to" to "と",
            "na" to "な", "ni" to "に", "nu" to "ぬ", "ne" to "ね", "no" to "の",
            "ha" to "は", "hi" to "ひ", "fu" to "ふ", "he" to "へ", "ho" to "ほ",
            "ma" to "ま", "mi" to "み", "mu" to "む", "me" to "め", "mo" to "も",
            "ya" to "や", "yu" to "ゆ", "yo" to "よ",
            "ra" to "ら", "ri" to "り", "ru" to "る", "re" to "れ", "ro" to "ろ",
            "wa" to "わ", "wo" to "を", "n" to "ん", "nn" to "ん",
            "ga" to "が", "gi" to "ぎ", "gu" to "ぐ", "ge" to "げ", "go" to "ご",
            "za" to "ざ", "ji" to "じ", "zu" to "ず", "ze" to "ぜ", "zo" to "ぞ",
            "da" to "だ", "di" to "ぢ", "du" to "づ", "de" to "で", "do" to "ど",
            "ba" to "ば", "bi" to "び", "bu" to "ぶ", "be" to "べ", "bo" to "ぼ",
            "pa" to "ぱ", "pi" to "ぴ", "pu" to "ぷ", "pe" to "ぺ", "po" to "ぽ",
            "kya" to "きゃ", "kyu" to "きゅ", "kyo" to "きょ",
            "sha" to "しゃ", "shu" to "しゅ", "sho" to "しょ",
            "cha" to "ちゃ", "chu" to "ちゅ", "cho" to "ちょ",
            "nya" to "にゃ", "nyu" to "にゅ", "nyo" to "にょ",
            "hya" to "ひゃ", "hyu" to "ひゅ", "hyo" to "ひょ",
            "mya" to "みゃ", "myu" to "みゅ", "myo" to "みょ",
            "rya" to "りゃ", "ryu" to "りゅ", "ryo" to "りょ",
            "gya" to "ぎゃ", "gyu" to "ぎゅ", "gyo" to "ぎょ",
            "ja" to "じゃ", "ju" to "じゅ", "jo" to "じょ",
            "bya" to "びゃ", "byu" to "びゅ", "byo" to "びょ",
            "pya" to "ぴゃ", "pyu" to "ぴゅ", "pyo" to "ぴょ",
        )
        for ((romaji, expected) in cases) {
            assertEquals(expected, finalizeRomajiInput(romaji, KanaScript.HIRAGANA), "Whole string failed for $romaji")
            assertEquals(expected, typeCharByChar(romaji, KanaScript.HIRAGANA), "Char-by-char failed for $romaji")
            val expectedKata = toKatakana(expected)
            assertEquals(expectedKata, finalizeRomajiInput(romaji, KanaScript.KATAKANA), "Katakana whole failed for $romaji")
            assertEquals(expectedKata, typeCharByChar(romaji, KanaScript.KATAKANA), "Katakana char-by-char failed for $romaji")
        }
    }

    @Test
    fun convertsCurriculumWordsWithSokuonLongVowelsAndSyllabicN() {
        val hiraganaWords = listOf(
            "koukou" to "こうこう",
            "ookii" to "おおきい",
            "katta" to "かった",
            "shashin" to "しゃしん",
            "kyaku" to "きゃく",
            "kyuu" to "きゅう",
            "kyou" to "きょう",
            "shuusei" to "しゅうせい",
            "jissou" to "じっそう",
            "kankyou" to "かんきょう",
            "settei" to "せってい",
            "soudan" to "そうだん",
            "soudann" to "そうだん",
            "kyouyuu" to "きょうゆう",
            "yakkyoku" to "やっきょく",
            "byouin" to "びょういん",
            "shiyakusho" to "しやくしょ",
            "donna" to "どんな",
            "kinyoubi" to "きんようび",
            "kinnyoubi" to "きんようび",
            "kin'youbi" to "きんようび",
            "goteianarigatougozaimasu" to "ごていあんありがとうございます",
        )
        for ((romaji, expected) in hiraganaWords) {
            assertEquals(expected, finalizeRomajiInput(romaji, KanaScript.HIRAGANA), "Whole failed for $romaji")
            assertEquals(expected, typeCharByChar(romaji, KanaScript.HIRAGANA), "Char-by-char failed for $romaji")
        }

        val katakanaWords = listOf(
            "ko-to" to "コート",
            "ke-ki" to "ケーキ",
            "kappu" to "カップ",
            "shatsu" to "シャツ",
            "kyabetsu" to "キャベツ",
            "kyu-bu" to "キューブ",
            "choko" to "チョコ",
            "apuri" to "アプリ",
        )
        for ((romaji, expected) in katakanaWords) {
            assertEquals(expected, finalizeRomajiInput(romaji, KanaScript.KATAKANA), "Whole failed for $romaji")
            assertEquals(expected, typeCharByChar(romaji, KanaScript.KATAKANA), "Char-by-char failed for $romaji")
        }
    }

    @Test
    fun modifiersToggleDakutenHandakutenSmallKanaAndBackspace() {
        assertEquals("が", toggleDakuten("か"))
        assertEquals("か", toggleDakuten("が"))
        assertEquals("ば", toggleDakuten("は"))
        assertEquals("ぱ", toggleHandakuten("は"))
        assertEquals("ぱ", toggleHandakuten("ば"))
        assertEquals("は", toggleHandakuten("ぱ"))
        assertEquals("ガ", toggleDakuten("カ"))
        assertEquals("パ", toggleHandakuten("ハ"))
        assertEquals("かっ", toggleSmallKana("かつ"))
        assertEquals("かつ", toggleSmallKana("かっ"))
        assertEquals("きゃ", toggleSmallKana("きや"))
        assertEquals("キャ", toggleSmallKana("キヤ"))
        assertEquals("き", backspaceKana("きゃ"))
        assertEquals("", backspaceKana(""))
    }

    @Test
    fun padRowsAndHintsCoverScriptsAndKanjiCandidates() {
        val hiraAll = kanaKeyRows(KanaScript.HIRAGANA, KanaPadTab.ALL).flatMap { it.keys }.toSet()
        val kataAll = kanaKeyRows(KanaScript.KATAKANA, KanaPadTab.ALL).flatMap { it.keys }.toSet()
        assertTrue("あ" in hiraAll && "ん" in hiraAll && "が" in hiraAll && "ぱ" in hiraAll && "きゃ" in hiraAll)
        assertTrue("ア" in kataAll && "ン" in kataAll && "ガ" in kataAll && "パ" in kataAll && "キャ" in kataAll)
        assertTrue("っ" in quickSmallAndMarks(KanaScript.HIRAGANA) && "ー" in quickSmallAndMarks(KanaScript.HIRAGANA))
        assertTrue("ッ" in quickSmallAndMarks(KanaScript.KATAKANA) && "ー" in quickSmallAndMarks(KanaScript.KATAKANA))

        val kataExercise = ReadingExercise(
            "ex-kata", "Recall and type its katakana sign.",
            JapaneseText("a", "a", translation = "cue"), AnswerRepresentation.KANA,
            listOf(KanaReadingAnswer(JapaneseText("ア", "ア", gloss = "a"))), "Explanation",
        )
        val romajiExercise = ReadingExercise(
            "ex-romaji", "Type romaji.",
            JapaneseText("い", "い", gloss = "i"), AnswerRepresentation.ROMAJI,
            listOf(RomajiReadingAnswer("i")), "Explanation",
        )
        val completionExercise = CompletionExercise(
            "ex-comp", "Fill the blank", "{blank}です。",
            listOf(JapaneseText("三時", "さんじ", translation = "3 o'clock")),
            JapaneseText("三時です。", "さんじです。", translation = "It is 3 o'clock."), "Explanation",
        )
        assertEquals(KanaScript.KATAKANA, kanaInputHintFor(kataExercise).defaultScript)
        assertFalse(kanaInputHintFor(kataExercise).allowKanjiSuggestions)
        assertTrue(kanaInputHintFor(romajiExercise).isRomajiTarget)
        assertTrue(kanaInputHintFor(completionExercise).allowKanjiSuggestions)

        val candidates = kanjiCandidatesForDraft("さんじ")
        assertTrue(candidates.any { it.surface == "三時" })
        assertEquals("三時", applyKanjiCandidate("さんじ", candidates.first { it.surface == "三時" }))
    }
}
