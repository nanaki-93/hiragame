# Kana sets: prompts and explanations in plain words

Wording pass of 2026-11-30 by an AI agent over the 52 kana practice sets (`practice/hiragana-*.json`,
`practice/katakana-*.json`). A beginner could not read the old questions ("Which hiragana sign has the
basic reading conventionally written sa in romaji?") or the old feedback ("Only this authored kana
spelling is accepted; this is not a pronunciation-equivalence test.").

## What changed

Only the `prompt` and `explanation` strings of the exercises: 860 strings in 52 documents.

| Kind of exercise | Prompt now | Explanation now |
| --- | --- | --- |
| Basic and voiced rows, find the sign | Which hiragana is “sa”? | さ is “sa”. |
| Basic and voiced rows, write in kana | Write this sound in hiragana. | “sa” is written さ. |
| Voiced and semi-voiced signs | as above (p row: "Look for the small circle (゜).") | が is “ga”: か with the voiced mark ゛. / ぱ is “pa”: は with the small circle ゜. |
| じ・ぢ, ず・づ (and ジ・ヂ, ズ・ヅ) | Which hiragana is the chi sign with the voiced mark (゛)? Two signs share this sound, so go by the spelling. | ぢ is ち with the voiced mark ゛. じ sounds the same but is built on し. |
| Particles は, へ, を and ん, ヲ | Which hiragana writes the topic particle? It is said “wa” there, but it is not the usual wa sign. | As the topic particle, は is written ha but said wa. |
| Combined sounds (きゃ…), find and write | Which hiragana is “kya”? It is ki with a small ya. | きゃ is “kya”: き with a small ゃ. きや, with a full-size や, is two separate sounds. |
| Spelling examples (real words) | unchanged | closing "The contrast X is not accepted." removed; "Not X." kept where X was named nowhere else |

## What did not change

Exercise, option and review-item IDs; options and their order; cues (`stimulus`); accepted answers;
readings and romaji; review items; `contentVersion` (still 13, so a set in progress resumes as before).
The same question is asked of the same sign, with the same answer.

## Facts stated in the new explanations, and how they were checked

- The base of a voiced or semi-voiced sign (が = か + ゛, ぱ = は + ゜) is its Unicode canonical
  decomposition, not a guess.
- じ and ぢ, ず and づ are pronounced alike in standard Japanese and differ in spelling; the old text
  said the same ("spelling is not inferred from sound alone").
- A full-size や, ゆ or よ after a sign is read as its own sound (きや is ki-ya), which is why the small
  sign matters; the old text said the two "are not interchangeable".
- は, へ and を as particles and ん as the sound without a vowel restate the old explanations.

No new word, reading or meaning was introduced. `tools/test_f05_content.py` still checks that every
target sign is absent from its own typed prompt, that the romaji cue is in the choice prompts, and
that the particle and same-sound questions name what they ask for.
