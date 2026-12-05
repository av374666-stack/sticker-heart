import unittest
import io, zipfile
from PIL import Image
from zip_preflight import validate
from pathlib import Path
from batch_preflight import canonical_product, prepare
from batch_bridge import official

class BatchSafetyTests(unittest.TestCase):
    def test_official_draft_url(self):
        self.assertTrue(official("https://creator.line.me/my/123/edit", "123"))
        for url in ("http://creator.line.me/my/123/edit", "https://creator.line.me.evil.example/my/123/edit", "https://creator.line.me@evil.example/my/123/edit", "https://creator.line.me/my/1234/edit", "https://creator.line.me/my/edit?product=123"):
            with self.subTest(url=url):
                self.assertFalse(official(url, "123"))
    def test_ambiguous_official_paths(self):
        for url in ("https://creator.line.me/my/123/../456/edit",
                    "https://creator.line.me/my/123/%2e%2e/456/edit",
                    "https://creator.line.me/my/123/./edit",
                    "https://creator.line.me/my/123/\\\\../456/edit",
                    "https://creator.line.me/my/123/ed\nit",
                    "https://[invalid", None):
            with self.subTest(url=url):
                self.assertFalse(official(url, "123"))
        self.assertFalse(official("https://creator.line.me/my/0123/edit", "0123"))
    def test_static_zip_rejects_animated_png(self):
        def png(size, animated=False):
            buf=io.BytesIO()
            im=Image.new("RGBA",size,(255,0,0,255))
            if animated:
                im.save(buf,format="PNG",save_all=True,append_images=[Image.new("RGBA",size,(0,0,255,255))],duration=100,loop=0)
            else:
                im.save(buf,format="PNG")
            return buf.getvalue()
        def archive(animated):
            buf=io.BytesIO()
            with zipfile.ZipFile(buf,"w") as z:
                z.writestr("main.png",png((240,240)))
                z.writestr("tab.png",png((96,74)))
                for i in range(1,9):
                    z.writestr(f"{i:02}.png",png((100,100),animated and i==1))
            return buf.getvalue()
        self.assertEqual(len(validate(archive(False),8)),64)
        with self.assertRaisesRegex(ValueError,"static PNG required"):
            validate(archive(True),8)
    def test_private_paths_reject_absolute_and_parent_traversal(self):
        from tempfile import TemporaryDirectory
        from batch_preflight import EXPECTED
        with TemporaryDirectory() as directory:
            root = Path(directory)
            for invalid in (str(root / "private.zip"), "../private.zip", "nested/../private.zip"):
                manifest = {key: {"zip": "valid.zip", "product_id": str(i+100)}
                            for i, key in enumerate(EXPECTED)}
                manifest["traffic"]["zip"] = invalid
                with self.subTest(path=invalid), self.assertRaisesRegex(ValueError, "relative"):
                    prepare(manifest, root, {"999"})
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
