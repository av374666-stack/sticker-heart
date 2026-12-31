#!/usr/bin/env bash
set -euo pipefail
D="$RUNNER_TEMP/local-signer"
V="${1:?version code required}"
[[ "$V" =~ ^[0-9]+$ ]]
adb install android-local-signer/app/build/outputs/apk/debug/app-debug.apk
adb install android-local-signer/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell run-as tw.stickerheart.localsigner.rescue mkdir -p files
adb shell -T "run-as tw.stickerheart.localsigner.rescue sh -c 'cat > files/fixture0.apk'" < "$D/fixture0.apk"
adb shell -T "run-as tw.stickerheart.localsigner.rescue sh -c 'cat > files/fixture1.apk'" < "$D/fixture1.apk"
adb shell -T "run-as tw.stickerheart.localsigner.rescue sh -c 'cat > files/bridge-fixture-test.apk'" < "$D/bridge-fixture-test.apk"
adb shell am instrument -w -e class 'tw.stickerheart.localsigner.LocalSigningTest#stageBeforeExternalPickerProcessDeath' tw.stickerheart.localsigner.rescue.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/draft.txt"
grep -q 'OK (1 test)' "$D/draft.txt"
adb shell am force-stop tw.stickerheart.localsigner.rescue
adb shell am instrument -w -e fixtureVersion "$V" -e class 'tw.stickerheart.localsigner.LocalSigningTest#signSameRecoverableIdentityTwice,tw.stickerheart.localsigner.LocalSigningTest#releaseFeedRejectsUntrustedOrMissingDigest' tw.stickerheart.localsigner.rescue.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/test.txt"
grep -q 'OK (2 tests)' "$D/test.txt"
for i in 0 1; do
  adb exec-out run-as tw.stickerheart.localsigner.rescue cat "cache/signed$i.apk" > "$D/signed$i.apk"
  "$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose --print-certs "$D/signed$i.apk" > "$D/cert$i.txt"
  grep -q 'Verified using v2 scheme.*true' "$D/cert$i.txt"
  grep 'Signer #1 certificate SHA-256 digest:' "$D/cert$i.txt" > "$D/pin$i.txt"
done
cmp "$D/pin0.txt" "$D/pin1.txt"
adb exec-out run-as tw.stickerheart.localsigner.rescue cat cache/bridge-fixture-signed-test.apk > "$D/bridge-fixture-signed-test.apk"
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --print-certs "$D/bridge-fixture-signed-test.apk" > "$D/test-cert.txt"
grep 'Signer #1 certificate SHA-256 digest:' "$D/test-cert.txt" > "$D/test-pin.txt"
cmp "$D/pin0.txt" "$D/test-pin.txt"
adb install "$D/legacy.apk"
adb shell "run-as tw.stickerheart.verification sh -c 'mkdir -p files; echo legacy-data > files/local-signing-marker'"
adb install "$D/signed0.apk"
adb install "$D/bridge-fixture-signed-test.apk"
adb shell am instrument -w -e class 'tw.stickerheart.verification.StableUpgradeTest#writeBeforeUpdate' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/before.txt"
grep -q 'OK (1 test)' "$D/before.txt"
adb shell dumpsys package tw.stickerheart.verification.stable > "$D/package0.txt"
grep -q "versionCode=$V" "$D/package0.txt"
adb install -r "$D/signed1.apk"
adb shell am instrument -w -e class 'tw.stickerheart.verification.StableUpgradeTest#readAfterUpdate' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/after.txt"
grep -q 'OK (1 test)' "$D/after.txt"
# Repeated production-button clicks must preserve the active consent instead
# of disarming/reopening a manager tab. The test uses no real LINE account.
adb shell am instrument -w -e class 'tw.stickerheart.verification.StableUpgradeTest#activeSaleTapPreservesConsentAndNeverBuildsNewTab' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/active-sale-resume.txt"
grep -q 'OK (1 test)' "$D/active-sale-resume.txt"
# Synthetic Android accessibility write/interruption/readback; no real LINE page.
adb shell am instrument -w -e class 'tw.stickerheart.verification.FormContinuationDeviceTest#acceptedWriteSurvivesForegroundInterruptionAndIndependentReadback' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/form-continuation.txt"
grep -q 'OK (1 test)' "$D/form-continuation.txt"
# Same-window replacement and four-pack independent readback using native fixture nodes.
adb shell am instrument -w -e class 'tw.stickerheart.verification.FormContinuationDeviceTest#sameWindowReplacementCannotCompleteFourPackReadback' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/scoped-readback.txt"
grep -q 'OK (1 test)' "$D/scoped-readback.txt"
# Real Android marker invalidation, new row read, exact live input and one write/readback.
adb shell am instrument -w -e class 'tw.stickerheart.verification.FormContinuationDeviceTest#replacedNonTargetMarkerRequiresFreshRowAndLiveInput' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/native-row-reproof.txt"
grep -q 'OK (1 test)' "$D/native-row-reproof.txt"
# Official manager composite/fragmented titles are deny-only in the native fixture.
# Required explicit test: compilation and unrelated instrumented tests do not count.
adb shell am instrument -w -e class 'tw.stickerheart.verification.FormContinuationDeviceTest#fragmentedExistingCardsDenyInitialSmartEntry' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/existing-card-deny.txt"
grep -q 'OK (1 test)' "$D/existing-card-deny.txt"
# Full synthetic PNG ZIP validation, private vault recovery, actual read-only SAF provider and persistent checkpoint.
adb shell am instrument -w -e class 'tw.stickerheart.verification.HandoffIntegrationDeviceTest' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/handoff-integration.txt"
grep -q 'OK (2 tests)' "$D/handoff-integration.txt"
# Actual bundled OCR and non-overwriting text merge in the signed native creative screen.
adb shell am instrument -w -e class 'tw.stickerheart.verification.CreativeInputDeviceTest' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/creative-input.txt"
grep -q 'OK (6 tests)' "$D/creative-input.txt"
# Encode real H.264/AAC with private voice and animation frames, validate both tracks and preserved source.
adb shell am instrument -w -e class 'tw.stickerheart.verification.CreativeMotionMovieDeviceTest' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/creative-motion-movie.txt"
grep -q 'OK (1 test)' "$D/creative-motion-movie.txt"
# Original image/audio files are preserved, previewed, verified and removed in a private case.
adb shell am instrument -w -e class 'tw.stickerheart.verification.CreativeAssetDeviceTest' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/creative-assets.txt"
grep -q 'OK (2 tests)' "$D/creative-assets.txt"
# Native touch capture plus immutable coordinate storage, rendering and editing.
adb shell am instrument -w -e class 'tw.stickerheart.verification.CreativeInkDeviceTest' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/creative-ink.txt"
grep -q 'OK (2 tests)' "$D/creative-ink.txt"
# Grant microphone permission only to the disposable CI emulator. Native app uses runtime consent.
adb shell am instrument -w -e class 'tw.stickerheart.verification.CreativeVoiceDeviceTest#denialAndLosslessWav' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/voice-denied.txt"
grep -q 'OK (1 test)' "$D/voice-denied.txt"
adb shell pm grant tw.stickerheart.verification.stable android.permission.RECORD_AUDIO
adb shell am instrument -w -e class 'tw.stickerheart.verification.CreativeVoiceDeviceTest#realMicCaptureAndExplicitCaseSave' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/voice-capture.txt"
grep -q 'OK (1 test)' "$D/voice-capture.txt"
adb shell pm revoke tw.stickerheart.verification.stable android.permission.RECORD_AUDIO
# Real Android FileProvider URI, full-size JPEG bytes, private staging and case readback.
adb shell am instrument -w -e class 'tw.stickerheart.verification.CreativePhotoDeviceTest' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/creative-photo.txt"
grep -q 'OK (2 tests)' "$D/creative-photo.txt"
# Installed-only dictation policy and actual Android UI; no simulated speech success or remote fallback.
adb shell am instrument -w -e class 'tw.stickerheart.verification.CreativeDictationDeviceTest' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/creative-dictation.txt"
grep -q 'OK (2 tests)' "$D/creative-dictation.txt"
# Real rasterized PNGs and APNG motion, ZIP contents, digest and native preview UI.
adb shell am instrument -w -e class 'tw.stickerheart.verification.CreativeStaticPackDeviceTest' tw.stickerheart.verification.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "$D/creative-static-pack.txt"
grep -q 'OK (8 tests)' "$D/creative-static-pack.txt"
adb shell dumpsys package tw.stickerheart.verification.stable > "$D/package1.txt"
grep -q "versionCode=$((V+1))" "$D/package1.txt"
adb shell run-as tw.stickerheart.verification cat files/local-signing-marker > "$D/legacy-marker.txt"
grep -q legacy-data "$D/legacy-marker.txt"
adb shell am start -W -n tw.stickerheart.verification.stable/tw.stickerheart.verification.MainActivity
python3 android-bridge/ci/verify_visible_screen.py tw.stickerheart.verification.stable '一鍵智慧販售' '本機填表／上傳輔助' 'LINE 官方管理頁'
# Only the test custodian is removed on this disposable CI emulator.
adb uninstall tw.stickerheart.localsigner.rescue
adb install deliver/StickerBridge_Secure_Updater_bootstrap.apk
adb shell am start -W -n tw.stickerheart.localsigner.rescue/tw.stickerheart.localsigner.MainActivity
python3 android-bridge/ci/verify_visible_screen.py tw.stickerheart.localsigner.rescue '建立固定簽章'


