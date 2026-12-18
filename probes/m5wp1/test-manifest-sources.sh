#!/usr/bin/env bash
# Self-test for probes/m5wp1/manifest-sources.py on a fixture merger report (shaped like AGP's): a permission
# our probe manifest adds, one a library merges in as well, one our manifest strips (REJECTED → [removed]),
# a library-only CAMERA (must be printed, so a check can catch it), and a non-permission block it must skip.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
d="$(mktemp -d)"; trap 'rm -rf "$d"' EXIT
fail=0
cat >"$d/report.txt" <<'R'
-- Merging decision tree log ---
manifest
ADDED from /x/app/src/main/AndroidManifest.xml:2:1-40:12
uses-permission#android.permission.INTERNET
ADDED from /x/app/src/probe/AndroidManifest.xml:9:5-67
MERGED from [com.google.android.datatransport:transport-backend-cct:2.3.3] /c/t/AndroidManifest.xml:26:5-67
	android:name
		ADDED from /x/app/src/probe/AndroidManifest.xml:9:22-64
uses-permission#android.permission.USE_FINGERPRINT
ADDED from /x/app/src/main/AndroidManifest.xml:21:5-94
REJECTED from [androidx.biometric:biometric:1.4.0] /c/b/AndroidManifest.xml:25:5-74
	tools:node
		ADDED from /x/app/src/main/AndroidManifest.xml:21:72-91
uses-permission#android.permission.CAMERA
ADDED from [com.example:camera-lib:1.0] /c/e/AndroidManifest.xml:5:5-65
activity#com.google.mlkit.vision.codescanner.internal.GmsBarcodeScanningDelegateActivity
ADDED from [com.google.android.gms:play-services-code-scanner:16.1.0] /c/s/AndroidManifest.xml:12:9-17:20
R
out="$(python3 -I "$here/manifest-sources.py" "$d/report.txt")"; rc=$?
check() { if grep -Fx -- "$1" >/dev/null <<<"$out"; then echo "ok   $2"; else echo "FAIL $2"; fail=1; fi; }
[[ $rc == 0 ]] && echo "ok   exit 0" || { echo "FAIL exit $rc"; fail=1; }
check "android.permission.INTERNET <- app/src/probe, com.google.android.datatransport:transport-backend-cct:2.3.3" "our manifest + a merging library, in order"
check "android.permission.USE_FINGERPRINT [removed: tools:node=remove]" "a stripped permission is marked removed"
check "android.permission.CAMERA <- com.example:camera-lib:1.0" "a library-only CAMERA is printed with its source"
n="$(grep -c . <<<"$out")"; [[ "$n" == 3 ]] && echo "ok   only permission blocks (3 lines)" || { echo "FAIL got $n lines"; fail=1; }
python3 -I "$here/manifest-sources.py" >/dev/null 2>&1; [[ $? == 2 ]] && echo "ok   usage exit 2" || { echo "FAIL usage"; fail=1; }
python3 -I "$here/manifest-sources.py" "$d/missing" >/dev/null 2>&1; [[ $? == 2 ]] && echo "ok   missing file exit 2" || { echo "FAIL missing file"; fail=1; }
[[ $fail == 0 ]] && echo "test-manifest-sources: PASS" || echo "test-manifest-sources: FAILED"
exit "$fail"
