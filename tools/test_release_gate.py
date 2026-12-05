import unittest
from release_gate import assess, REQUIRED

class ReleaseGateTests(unittest.TestCase):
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

if __name__=="__main__":
    unittest.main()
