"""Checks of the "read the sign" kana sets: a sign is shown, its sound is typed in Latin letters."""
import json
import re
import unittest
from pathlib import Path

from test_f05_content import BASIC, CUES

ROOT = Path(__file__).resolve().parents[1]
CONTENT = ROOT / 'site/src/jsMain/resources/public/content'
NOTE = ROOT / 'content-source/review-notes/kana-read-the-sign.md'
GROUPS = ('basic-vowels-k', 'basic-s-t', 'basic-n-h', 'basic-m-y', 'basic-r-w-n',
          'voiced-g-z', 'voiced-d-b', 'voiced-p',
          'contracted-k-s-t', 'contracted-n-h-m', 'contracted-r-g-j', 'contracted-b-p')
# Written here by hand, not read from the shipped files: the sound of the four signs whose
# writing cue is a spelling (di, du), and every second spelling a learner may type.
SAME_SOUND = {'ぢ': 'ji', 'づ': 'zu', 'ヂ': 'ji', 'ヅ': 'zu'}
OTHER_SPELLINGS = {
    'し': ['si'], 'ち': ['ti'], 'つ': ['tu'], 'ふ': ['hu'], 'を': ['o'], 'じ': ['zi'], 'ぢ': ['di', 'zi'], 'づ': ['du'],
    'しゃ': ['sya'], 'しゅ': ['syu'], 'しょ': ['syo'], 'ちゃ': ['tya'], 'ちゅ': ['tyu'], 'ちょ': ['tyo'],
    'じゃ': ['jya', 'zya'], 'じゅ': ['jyu', 'zyu'], 'じょ': ['jyo', 'zyo'],
}


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def hiragana(text):
    return ''.join(chr(ord(c) - 0x60) if 'ァ' <= c <= 'ヶ' else c for c in text)


class ReadTheSignContentTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.catalog = read(CONTENT / 'catalog.json')
        cls.ids = [entry['id'] for entry in cls.catalog['entries']]
        cls.docs = {entry['id']: read(CONTENT / entry['path']) for entry in cls.catalog['entries']
                    if entry['id'].endswith('-sound')}

    def test_every_row_group_of_both_scripts_has_one_between_finding_and_writing(self):
        expected = [f'practice-{script}-{group}-sound' for script in ('hiragana', 'katakana') for group in GROUPS]
        self.assertEqual(expected, [doc_id for doc_id in self.ids if doc_id.endswith('-sound')])
        for doc_id in expected:
            with self.subTest(document=doc_id):
                stem = doc_id.removesuffix('-sound')
                at = self.ids.index(doc_id)
                # Meet the sign, read it, then write it.
                self.assertEqual([f'{stem}-recognition', doc_id, f'{stem}-reading'], self.ids[at - 1:at + 2])
                entry = self.catalog['entries'][at]
                self.assertEqual(f'practice/{stem.removeprefix("practice-")}-sound.json', entry['path'])
                self.assertEqual(('practice', self.docs[doc_id]['topicId']), (entry['kind'], entry['topicId']))
        # Whole-word spelling sets ask for words, not for the sound of one sign.
        self.assertFalse([doc_id for doc_id in self.docs if 'spelling-examples' in doc_id])

    def test_each_set_asks_the_signs_of_its_writing_set_in_the_same_order(self):
        seen_exercises, seen_reviews = set(), set()
        for doc_id, doc in self.docs.items():
            writing = read(CONTENT / f'practice/{doc_id.removeprefix("practice-").removesuffix("-sound")}-reading.json')
            with self.subTest(document=doc_id):
                self.assertEqual((writing['formatVersion'], writing['contentVersion'], writing['topicId']),
                                 (doc['formatVersion'], doc['contentVersion'], doc['topicId']))
                self.assertEqual(writing['title'].rsplit(' — ', 1)[0] + ' — read the sign', doc['title'])
                self.assertIn('Latin letters', doc['description'])
                self.assertEqual(len(writing['exercises']), len(doc['exercises']))
                self.assertLessEqual(len(doc['exercises']), 10)
                for ex, source, item in zip(doc['exercises'], writing['exercises'], doc['reviewItems'], strict=True):
                    with self.subTest(exercise=ex['id']):
                        answer = source['acceptedAnswers'][0]['text']
                        sign = answer['surface']
                        self.assertEqual(source['id'].replace('-reading-', '-sound-'), ex['id'])
                        self.assertEqual(('reading', 'romaji'), (ex['type'], ex['answerRepresentation']))
                        self.assertEqual((sign, answer['reading']), (ex['stimulus']['surface'], ex['stimulus']['reading']))
                        # Nothing shown with the question spells the sound out.
                        self.assertNotIn('romaji', ex['stimulus'])
                        self.assertNotIn('segments', ex['stimulus'])
                        self.assertEqual('What sound is this sign? Type it in letters.', ex['prompt'])
                        accepted = [a['text'] for a in ex['acceptedAnswers']]
                        self.assertEqual({'romaji'}, {a['type'] for a in ex['acceptedAnswers']})
                        self.assertEqual(SAME_SOUND.get(sign, answer['romaji']), accepted[0])
                        self.assertEqual(OTHER_SPELLINGS.get(hiragana(sign), []), accepted[1:])
                        self.assertEqual(len(accepted), len(set(accepted)))
                        for value in accepted:
                            self.assertRegex(value, r'^[a-z]{1,3}$')
                        self.assertTrue(ex['explanation'].startswith(f'{sign} is “{accepted[0]}”'), ex['explanation'])
                        if sign in SAME_SOUND:  # the keyboard spelling the writing set cues is not lost
                            self.assertIn(answer['romaji'], accepted)
                            self.assertIn(f'write {answer["romaji"]}', ex['explanation'])
                        self.assertEqual(
                            {'id': 'review-' + ex['id'].removeprefix('exercise-'), 'targetKind': 'exercise',
                             'targetId': ex['id'], 'direction': 'sign-to-romaji'},
                            {key: value for key, value in item.items() if key != 'skill'})
                        self.assertIn(sign, item['skill'])
                        self.assertNotIn(ex['id'], seen_exercises)
                        self.assertNotIn(item['id'], seen_reviews)
                        seen_exercises.add(ex['id'])
                        seen_reviews.add(item['id'])

    def test_no_two_signs_of_a_set_with_different_sounds_share_an_accepted_spelling(self):
        for doc_id, doc in self.docs.items():
            owners = {}
            for ex in doc['exercises']:
                for answer in ex['acceptedAnswers']:
                    owners.setdefault(answer['text'], []).append((ex['stimulus']['surface'], ex['acceptedAnswers'][0]['text']))
            for spelling, signs in owners.items():
                with self.subTest(document=doc_id, spelling=spelling):
                    # じ and ぢ (ず and づ) are one sound, so they may share; nothing else may.
                    self.assertEqual(1, len({sound for _, sound in signs}), signs)

    def test_basic_hiragana_sounds_match_the_independent_chart(self):
        chart = dict(zip(BASIC, CUES))
        found = {ex['stimulus']['surface']: ex['acceptedAnswers'][0]['text']
                 for doc_id, doc in self.docs.items() if doc_id.startswith('practice-hiragana-basic-')
                 for ex in doc['exercises']}
        self.assertEqual(chart, found)
        katakana = {hiragana(ex['stimulus']['surface']): ex['acceptedAnswers'][0]['text']
                    for doc_id, doc in self.docs.items() if doc_id.startswith('practice-katakana-basic-')
                    for ex in doc['exercises']}
        self.assertEqual(chart, katakana)

    def test_review_note_covers_every_set_and_item(self):
        note = NOTE.read_text(encoding='utf-8')
        for doc_id, doc in self.docs.items():
            with self.subTest(document=doc_id):
                review = doc['review']
                self.assertEqual(('reviewed', 'agent', '2026-11-30', 'publishable', NOTE.name),
                                 (review['status'], review['reviewerType'], review['reviewDate'],
                                  review['rights'], review['reviewNote']))
                self.assertIn(f'## {doc["title"]}', note)
                self.assertIn(f'Scope: document `{doc_id}`', note)
                for ex, item in zip(doc['exercises'], doc['reviewItems'], strict=True):
                    self.assertEqual(1, len(re.findall(rf'^\| `{re.escape(ex["id"])}`, `{re.escape(item["id"])}` \|', note, re.M)))


if __name__ == '__main__':
    unittest.main()
