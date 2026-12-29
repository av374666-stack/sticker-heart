import subprocess
import unittest

from verify_visible_screen import has_expected_screen, verify


PACKAGE = 'tw.stickerheart.verification'
LABELS = ['LINE 官方管理頁', '本機填表／上傳輔助', '核准 ZIP 0/4']


def dump(labels=LABELS, package=PACKAGE):
    return ('<hierarchy>' + ''.join(
        f'<node package="{package}" text="{label}" />' for label in labels
    ) + '</hierarchy>').encode()


class FakeAdb:
    def __init__(self, captures, processes=None):
        self.captures = iter(captures)
        self.processes = iter(processes) if processes is not None else None
        self.current = None
        self.removals = 0
        self.reads = 0

    def __call__(self, *args, **kwargs):
        if args[:2] == ('shell', 'pidof'):
            return next(self.processes) if self.processes is not None else b'123'
        if args[:3] == ('shell', 'rm', '-f'):
            self.current = None
            self.removals += 1
        elif args[:3] == ('shell', 'uiautomator', 'dump'):
            self.current = next(self.captures)
            if isinstance(self.current, Exception):
                raise self.current
        elif args[:2] == ('exec-out', 'cat'):
            self.reads += 1
            if self.current is None:
                raise subprocess.CalledProcessError(1, args)
            return self.current
        return b''


class VerifyVisibleScreenTest(unittest.TestCase):
    def test_null_root_then_full_fresh_dump(self):
        adb = FakeAdb([None, dump()])
        waits = []
        verify(PACKAGE, LABELS, command=adb, pause=waits.append)
        self.assertEqual(waits, [2])
        self.assertEqual(adb.removals, 3)  # before both attempts and final cleanup

    def test_partial_dumps_cannot_be_combined(self):
        adb = FakeAdb([dump(LABELS[:2]), dump(LABELS[2:])])
        with self.assertRaisesRegex(RuntimeError, 'No complete fresh screen'):
            verify(PACKAGE, LABELS, command=adb, pause=lambda _: None, attempts=2)

    def test_wrong_package_or_malformed_xml_rejected(self):
        self.assertFalse(has_expected_screen(dump(package='other.app'), PACKAGE, LABELS))
        self.assertFalse(has_expected_screen(b'<hierarchy><node', PACKAGE, LABELS))

    def test_failed_capture_never_reads_previous_dump(self):
        adb = FakeAdb([subprocess.CalledProcessError(1, 'dump'), dump()])
        verify(PACKAGE, LABELS, command=adb, pause=lambda _: None)
        self.assertEqual(adb.reads, 1)

    def test_process_disappears_no_relaunch(self):
        adb = FakeAdb([None], processes=[b'123', b''])
        with self.assertRaisesRegex(RuntimeError, 'process is not running'):
            verify(PACKAGE, LABELS, command=adb, pause=lambda _: None)
        self.assertEqual(adb.reads, 1)


if __name__ == '__main__':
    unittest.main()
