import unittest
from pathlib import Path
from batch_preflight import canonical_product, prepare
from batch_bridge import official

class BatchSafetyTests(unittest.TestCase):
    def test_official_draft_url(self):
        self.assertTrue(official("https://creator.line.me/my/123/edit", "123"))
        for url in ("http://creator.line.me/my/123/edit", "https://creator.line.me.evil.example/my/123/edit", "https://creator.line.me@evil.example/my/123/edit", "https://creator.line.me/my/1234/edit", "https://creator.line.me/my/edit?product=123"):
            with self.subTest(url=url):
                self.assertFalse(official(url, "123"))
    def test_canonical(self):
        self.assertEqual(canonical_product(123), "123")
        self.assertEqual(canonical_product("123"), "123")
    def test_invalid(self):
        for value in ("0123", "0", "", "１２３", True, -1, 1.5, None):
            with self.subTest(value=value), self.assertRaises(ValueError):
                canonical_product(value)
    def test_exclusion_required(self):
        with self.assertRaisesRegex(ValueError, "excluded product"):
            prepare({}, Path("."), set())
    def test_invalid_exclusion(self):
        with self.assertRaises(ValueError):
            prepare({}, Path("."), {"0123"})
if __name__ == "__main__":
    unittest.main()
