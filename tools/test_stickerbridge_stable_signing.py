"""Local tests use fake command outputs or temporary synthetic keys, never production secrets."""
import base64, json, pathlib, subprocess, tempfile, unittest
from unittest.mock import patch
from stickerbridge_stable_signing import parse_bundle, pin_value, verify_apk, PACKAGE

class StableSigningTest(unittest.TestCase):
    def test_bundle_requires_keystore_and_password(self):
        data=b"x"*512
        encoded=base64.b64encode(data).decode()
        self.assertEqual(parse_bundle(json.dumps({"pkcs12_b64":encoded,"password":"a"*32})),(data,"a"*32))
        for v in ({},{"pkcs12_b64":encoded,"password":"short"},{"pkcs12_b64":"!","password":"a"*32},
                  {"pkcs12_b64":encoded,"password":"a"*32,"extra":1}):
            with self.assertRaises((ValueError,TypeError,KeyError)):
                parse_bundle(json.dumps(v))
    def test_pin_fails_closed(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d)/"pin";p.write_text("UNPROVISIONED\n")
            with self.assertRaises(ValueError):pin_value(p)
            p.write_text("A"*64+"\n")
            self.assertEqual(pin_value(p),"a"*64)
    def test_package_certificate_debug_and_version_are_required(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d)/"sample.apk";p.write_bytes(b"fixture")
            pin="a"*64
            cert=f"Signer #1 certificate SHA-256 digest: {pin}"
            package=f"package: name='{PACKAGE}' versionCode='102' versionName='3.0.102'\n"
            def output(x):return subprocess.CompletedProcess([],0,x,"")
            with patch("stickerbridge_stable_signing.subprocess.run",side_effect=[output(cert),output(package)]):
                self.assertEqual(verify_apk(p,pathlib.Path(d),pin,102)["package"],PACKAGE)
            for badcert,badpackage in [
                (cert.replace(pin,"b"*64),package),
                (cert+"\nSigner #2 certificate SHA-256 digest: "+pin,package),
                (cert,package.replace(PACKAGE,"tw.stickerheart.verification")),
                (cert,package.replace("'102'","'101'")),
                (cert,package+"application-debuggable\n")]:
                with patch("stickerbridge_stable_signing.subprocess.run",side_effect=[output(badcert),output(badpackage)]):
                    with self.assertRaises(ValueError):verify_apk(p,pathlib.Path(d),pin,102)
if __name__=="__main__":unittest.main()
