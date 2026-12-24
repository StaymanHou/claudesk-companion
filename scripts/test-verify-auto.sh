#!/usr/bin/env bash
# Structural self-test for the verify-auto gate and the repo's build-security posture (M2 WP1).
# Reads files only: no Gradle, no APK, no device. Exit 0 = all cases pass.
# The guard's own logic is covered by test-check-manifest-permissions.sh; this pins that the gate
# still RUNS it, and that the posture the gate can't see from an APK stays in place.
set -uo pipefail
# Never pipe a stream into `grep -q` here (CLAUDE.md): under pipefail the writer's SIGPIPE fails the
# pipeline, and a negated pin (`! … | grep -q`) then PASSES when the forbidden text is present
# (M4 WP2 review CRITICAL: 8/8 false passes on a 109 KB input). Capture to a variable, grep a here-string.

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root" || exit 2
pass=0 failn=0
ok() { # <name> <exit-of-check>
  if [[ "$2" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1"; failn=$((failn + 1)); fi
}

gate=scripts/verify-auto.sh
grep -q '^set -euo pipefail' "$gate"; ok "gate: set -euo pipefail (a failing step stops it)" $?
grep -Eq '^\./gradlew .*ktlintCheck lintDebug testDebugUnitTest assembleDebug' "$gate"; ok "gate: runs ktlintCheck lintDebug testDebugUnitTest assembleDebug" $?
grep -Eq '^\./scripts/check-manifest-permissions\.sh app/build/outputs/apk/debug/app-debug\.apk' "$gate"; ok "gate: runs the permission guard on the debug APK" $?
grep -Eq '^\./scripts/check-adb-input-safety\.sh$' "$gate"; ok "gate: runs the input-safety pins" $?
for s in check-lost-status check-early-exit-pipes run-self-tests; do
  grep -Eq "^\./scripts/$s\.sh\$" "$gate"; ok "gate: runs $s.sh" $?
done
[[ -x "$gate" ]]; ok "gate: executable" $?

for f in x.p12 x.pfx x.jks x.keystore; do
  git check-ignore -q "$f"; ok "gitignore: signing key $f is ignored" $?
done

m=app/src/main/AndroidManifest.xml
grep -q 'android:allowBackup="false"' "$m"; ok "manifest: allowBackup=false" $?
grep -q 'android:dataExtractionRules="@xml/data_extraction_rules"' "$m"; ok "manifest: dataExtractionRules set" $?
# M5 WP4: the Claudesk link's three permissions are declared; CAMERA never is (the QR scanner runs in Play services).
for perm in INTERNET ACCESS_NETWORK_STATE ACCESS_LOCAL_NETWORK; do
  grep -F "android.permission.$perm\"" "$m" >/dev/null; ok "manifest: $perm declared (M5 WP4)" $?
done
if grep -F 'android.permission.CAMERA' "$m" >/dev/null; then false; else true; fi; ok "manifest: no CAMERA in the source manifest" $?
for d in cloud-backup device-transfer; do
  block="$(awk "/<$d>/,/<\/$d>/" app/src/main/res/xml/data_extraction_rules.xml)"
  grep -q '<exclude domain="root" path="\."' <<<"$block"
  ok "data_extraction_rules: $d excludes root" $?
done

! grep -Eq '"[^"]*(\+|latest)[^"]*"' gradle/libs.versions.toml; ok "catalog: exact pins only (no + / latest)" $?

# Dark only (CLAUDE.md): no light scheme and no system-theme branching outside comments.
src=app/src/main/java
code="$(grep -rhv '^\s*//' "$src")"
! grep -Eq 'isSystemInDarkTheme|lightColorScheme' <<<"$code"; ok "theme: dark only (no light scheme / isSystemInDarkTheme)" $?
grep -rq 'enableEdgeToEdge()' "$src/com/claudesk/companion/MainActivity.kt"; ok "shell: MainActivity enables edge-to-edge" $?
grep -rq 'contentWindowInsets = WindowInsets.safeDrawing' "$src"; ok "shell: Scaffold content uses the safe-drawing insets" $?

b=app/build.gradle.kts
grep -q 'warningsAsErrors = true' "$b"; ok "lint: warningsAsErrors" $?
grep -q 'signingConfig = signingConfigs.getByName("release")' "$b"; ok "release: always uses the release signing config" $?
for k in STORE_FILE STORE_PASSWORD KEY_ALIAS KEY_PASSWORD; do
  grep -q "providers.gradleProperty(\"CLAUDESK_RELEASE_$k\")" "$b"; ok "release: $k comes from a Gradle property" $?
done
! grep -Eq 'storePassword *= *"' "$b"; ok "release: no literal password in the build file" $?
! grep -Eq '^[^#]*CLAUDESK_RELEASE' gradle.properties; ok "release: no CLAUDESK_RELEASE_* setting in the repo's gradle.properties" $?

# M4 WP2: the debug speech probe stays isolated, and the recognizer stays visible. Scoped to the speech probe's
# own files: since M4 WP1, src/debug also holds the HID probe (HidProbeActivity, ProbeChordSpec), which sends
# HID input on purpose, only from probes/m4wp1/drive-focus.sh.
dbg=app/src/debug/java/com/claudesk/companion/debugprobe
# Everything under debugprobe/ except the HID probe's own files, so a new speech-probe file is covered by default.
dbgcode="$(find "$dbg" -name '*.kt' ! -name 'HidProbe*' ! -name 'ProbeChordSpec*' -exec cat {} + | grep -vE '^\s*(//|/?\*)')"
[[ -n "$dbgcode" ]] && ! grep -Eq 'companion\.hid|HidHub|HidService' <<<"$dbgcode"; ok "debug speech probe: no HID code (a speech probe run never touches the Mac link)" $?
grep -q 'HidProbeActivity' app/src/debug/AndroidManifest.xml && ! grep -q 'HidProbe' "$m"; ok "debug HID probe (M4 WP1): declared in the debug manifest only" $?
python3 -I - app/src/debug/AndroidManifest.xml <<'PY'; ok "debug probes: every exported activity requires android.permission.DUMP (the adb shell has it, a third-party app can't)" $?
import sys, xml.etree.ElementTree as ET
A = "{http://schemas.android.com/apk/res/android}"
acts = list(ET.parse(sys.argv[1]).iter("activity"))
bad = [a.get(A + "name") for a in acts if a.get(A + "exported") == "true" and a.get(A + "permission") != "android.permission.DUMP"]
sys.exit(0 if acts and not bad else 1)
PY
# DebugHooks (WP8 of the 2026-12 paydown): src/main reads the debug switches and never sets one; the hooks aren't in it.
sets="$(grep -rnE 'DebugHooks\.[A-Za-z]+ *=[^=]' app/src/main || true)"
[[ -z "$sets" ]]; ok "debug switches: nothing in src/main sets one${sets:+ ($sets)}" $?
grep -q 'DebugHooks\.dryRun' app/src/main/java/com/claudesk/companion/hid/HidHub.kt; ok "debug switches: the pin above looks at the real names" $?
left="$(grep -rlE 'FLAG_DEBUGGABLE|ProbeClip|DebugOverrides\b.*handle|VaultSelfTest' app/src/main || true)"
[[ -z "$left" ]]; ok "debug hooks: none left in src/main${left:+ ($left)}" $?
! grep -rq 'debugprobe' app/src/main; ok "debug probe: nothing in src/main references it (release never ships it)" $?
grep -q 'SpeechProbeActivity' app/src/debug/AndroidManifest.xml && ! grep -q 'SpeechProbe' "$m"; ok "debug probe: declared in the debug manifest only" $?
queries="$(awk '/<queries>/,/<\/queries>/' "$m")"
grep -q 'android.speech.RecognitionService' <<<"$queries"; ok "manifest: <queries> RecognitionService (else the on-device recognizer reads unavailable)" $?

echo "$pass passed, $failn failed"
[[ $failn -eq 0 ]]
