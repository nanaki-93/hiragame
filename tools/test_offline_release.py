import contextlib
import io
import json
import tempfile
import unittest
from pathlib import Path
import build_offline
import validate_release

class OfflineReleaseTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(); self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name); self.owned = self.root / 'hiragame'; self.owned.mkdir()
        (self.root / 'index.html').write_text('<html><head></head><body><script src="/hiragame/hiragame.js"></script></body></html>')
        (self.owned / 'hiragame.js').write_text('/* fixture */')
        public = build_offline.ROOT / 'site/src/jsMain/resources/public'
        for name in ['offline.js','manifest.webmanifest','icons/icon-192.png','icons/icon-512.png']:
            target = self.owned / name; target.parent.mkdir(exist_ok=True); target.write_bytes((public / name).read_bytes())
        (self.owned / 'content/lessons').mkdir(parents=True)
        (self.owned / 'content/lessons/nested.json').write_text('{"fixture":true}')
    def build(self):
        with contextlib.redirect_stdout(io.StringIO()): return build_offline.build(self.root)
    def test_recursive_owned_assets_deterministic_build(self):
        first = self.build(); second = self.build()
        self.assertEqual(first, second)
        urls = [a['url'] for a in first['assets']]
        self.assertIn('/hiragame/study-pack.json', urls)
        self.assertNotIn('/hiragame/content/lessons/nested.json', urls)
        docs = json.loads((self.owned / 'study-pack.json').read_text())
        self.assertEqual({'lessons/nested.json': '{"fixture":true}'}, docs)
        self.assertEqual([], validate_release.validate(self.root, build_offline.ROOT / 'firebase.json'))
    def test_pack_compacts_formatting_but_preserves_whitespace_in_text_and_rejects_duplicates(self):
        source = self.owned / 'content/lessons/nested.json'
        source.write_text('{\n  "word": "  あ  ア ", "id": 3\n}', encoding='utf-8')
        self.build()
        docs = json.loads((self.owned / 'study-pack.json').read_text(encoding='utf-8'))
        self.assertEqual('{"word":"  あ  ア ","id":3}', docs['lessons/nested.json'])
        source.write_text('{"id":1, "id":2}')
        with self.assertRaisesRegex(ValueError, 'duplicate JSON key'):
            self.build()

    def test_no_development_status_or_debug_maps_in_production(self):
        (self.owned / 'hiragame.js').write_text('new EventSource("/api/kobweb-status")\n//# sourceMappingURL=hiragame.js.map')
        (self.owned / 'hiragame.js.map').write_text('{}')
        self.build()
        errors = validate_release.validate(self.root)
        self.assertIn('Development status connection in production script', errors)
        self.assertIn('Source map in Hosting output', errors)
        self.assertIn('Source map reference in production script', errors)

    def test_packed_text_verified_even_if_source_changes(self):
        self.build()
        (self.owned / 'content/lessons/nested.json').write_text('{}')
        self.assertIn('Study pack mismatch with published documents', validate_release.validate(self.root))

    def test_tampering_and_missing_assets_fail(self):
        self.build(); (self.owned / 'hiragame.js').write_text('changed')
        self.assertTrue(any('mismatch' in error for error in validate_release.validate(self.root)))
        (self.owned / 'icons/icon-192.png').unlink()
        self.assertTrue(validate_release.validate(self.root))
    def test_foreign_and_traversal_manifest_paths_fail(self):
        self.build(); path = self.owned / 'precache.json'; data = json.loads(path.read_text())
        data['assets'][0]['url'] = 'https://third.party/file.js'; path.write_text(json.dumps(data))
        self.assertIn('Unsafe precache URL', validate_release.validate(self.root))
    def test_viewport_fit_cover_is_added_idempotently(self):
        (self.root / 'index.html').write_text(
            '<html><head><meta content="width=device-width, initial-scale=1" name="viewport"></head>'
            '<body><script src="/hiragame/hiragame.js"></script></body></html>'
        )
        first = self.build()
        shell = (self.owned / 'index.html').read_text()
        self.assertIn('content="width=device-width, initial-scale=1, viewport-fit=cover"', shell)
        second = self.build()
        self.assertEqual(first, second)
        self.assertEqual(shell, (self.owned / 'index.html').read_text())
        self.assertEqual(1, shell.count('viewport-fit=cover'))
