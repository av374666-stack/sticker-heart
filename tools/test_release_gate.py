import unittest
import json
import subprocess
import sys
import tempfile
from pathlib import Path
from release_gate import assess, REQUIRED

class ReleaseGateTests(unittest.TestCase):
    def test_unreadable_evidence_cli(self):
        with tempfile.TemporaryDirectory() as directory:
            path=Path(directory)/"evidence.json"
            for payload in (None, b'{broken', b'\xff'):
                with self.subTest(payload=payload):
                    if payload is not None:
                        path.write_bytes(payload)
                    result=subprocess.run([sys.executable, str(Path(__file__).with_name("release_gate.py")), str(path)], capture_output=True, text=True)
                    self.assertEqual(result.returncode, 1)
                    self.assertEqual(set(json.loads(result.stdout)["missing"]), set(REQUIRED))
                    self.assertEqual(result.stderr, "")
    def test_empty(self):
        self.assertEqual(set(assess({})["missing"]),set(REQUIRED))
    def test_malformed_manifest_fails_closed(self):
        for evidence in (None, [], [1], True, 42, 'invalid'):
            with self.subTest(evidence=evidence):
                result=assess(evidence)
                self.assertEqual(result['status'], 'development')
                self.assertEqual(set(result['missing']), set(REQUIRED))
    def test_each_required(self):
        evidence={k:{"passed":True,"reference":"synthetic-test-only"} for k in REQUIRED}
        for key in REQUIRED:
            with self.subTest(key=key):
                partial=dict(evidence)
                del partial[key]
                self.assertEqual(assess(partial)["missing"],[key])
                self.assertEqual(assess(partial)["status"],"development")
    def test_invalid(self):
        for value in (None,{},{"passed":1,"reference":"test"},{"passed":True,"reference":" "},{"passed":True,"reference":123}):
            self.assertIn(REQUIRED[0],assess({REQUIRED[0]:value})["missing"])
    def test_complete_is_manual_review_only(self):
        result=assess({k:{"passed":True,"reference":"synthetic-test-only"} for k in REQUIRED})
        self.assertEqual(result["status"],"eligible_for_manual_release_review")
        self.assertEqual(result["missing"],[])

class CreativeEvidenceTests(unittest.TestCase):
    def test_provider_metadata_rejects_invalid_claims(self):
        from creative_engine_contract import Evidence, verified
        from dataclasses import replace
        from datetime import datetime, timezone
        valid = Evidence("generative_imagination", "provider-example", "test-artifact", datetime.now(timezone.utc).isoformat(), "https://example.org/evidence", True)
        self.assertTrue(verified(valid))  # Format only, not actual provider proof.
        for changes in ({"production": 1}, {"production": "true"}, {"provider": None}, {"artifact_id": 123}, {"source_url": []}, {"provider": "mock-provider"}, {"verified_at": "invalid"}, {"source_url": "http://example.org"}, {"source_url": "https://user:pass@example.org"}):
            with self.subTest(changes=changes):
                self.assertFalse(verified(replace(valid, **changes)))
        self.assertFalse(verified({"production": True}))

if __name__=="__main__":
    unittest.main()
