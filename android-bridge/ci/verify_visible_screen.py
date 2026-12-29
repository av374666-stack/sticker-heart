#!/usr/bin/env python3
"""Require one fresh, package-scoped Android UI dump; tolerate boot/render latency only."""
import argparse
import subprocess
import time
import uuid
import xml.etree.ElementTree as ET


def adb(*args, timeout=10):
    return subprocess.run(['adb', *args], check=True, capture_output=True, timeout=timeout).stdout


def has_expected_screen(xml, package, labels):
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return False
    if root.tag != 'hierarchy':
        return False
    # Do not accept text belonging to another application or split across dumps.
    values = [node.get(key, '') for node in root.iter('node')
              if node.get('package') == package for key in ('text', 'content-desc')]
    return all(any(label in value for value in values) for label in labels)


def verify(package, labels, *, command=adb, pause=time.sleep, attempts=6):
    remote = '/sdcard/stickerbridge-ci-' + uuid.uuid4().hex + '.xml'
    capture_error = (subprocess.CalledProcessError, subprocess.TimeoutExpired)
    try:
        for attempt in range(1, attempts + 1):
            # A crashed/missing app is a failure, not a reason to relaunch it.
            if not command('shell', 'pidof', package).strip():
                raise RuntimeError('Expected Android process is not running')
            try:
                command('shell', 'rm', '-f', remote)
                command('shell', 'uiautomator', 'dump', remote, timeout=12)
                xml = command('exec-out', 'cat', remote)
                if has_expected_screen(xml, package, labels):
                    print(f'Fresh package-scoped screen verified ({attempt}/{attempts})')
                    return
                print(f'Screen not ready ({attempt}/{attempts}): required labels missing')
            except capture_error as exc:
                # A null root may still return status zero; the missing file then fails cat.
                print(f'Screen capture not ready ({attempt}/{attempts}): {type(exc).__name__}')
            if attempt < attempts:
                pause(2)
        raise RuntimeError('No complete fresh screen after bounded capture attempts')
    finally:
        try:
            command('shell', 'rm', '-f', remote)
        except capture_error:
            pass


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('package')
    parser.add_argument('labels', nargs='+')
    args = parser.parse_args()
    verify(args.package, args.labels)
