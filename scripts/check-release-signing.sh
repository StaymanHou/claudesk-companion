#!/usr/bin/env bash
# Release-signing guard (read-only). Fails unless the release APK is signed by exactly one
# certificate whose SHA-256 equals the operator's release key, pinned (public value) in
# scripts/release-cert.sha256. A wrong, debug or rotated key fails loudly, because
# Android refuses updates signed with a different key, and the uninstall that follows
# wipes the app's data.
#
# Moved from probes/harness/ at WBS WP5.4 (tag m1-probe-harness).
#
#   scripts/check-release-signing.sh                         # checks the product release APK (build it first)
#   scripts/check-release-signing.sh <apk>                   # checks another APK
#   scripts/check-release-signing.sh --from-output <file>    # checks saved `apksigner verify --print-certs` output (self-test)
#
# Exit codes: 0 ok, 1 wrong/missing signature, 2 usage / missing input.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
want="$(tr -d '[:space:]:' <"$here/release-cert.sha256" | tr '[:upper:]' '[:lower:]')"
[[ ${#want} -eq 64 ]] || { echo "bad pinned fingerprint in release-cert.sha256" >&2; exit 2; }

if [[ "${1:-}" == "--from-output" ]]; then
  [[ -f "${2:-}" ]] || { echo "usage: $0 --from-output <file>" >&2; exit 2; }
  out="$(cat "$2")"; rc=0
  grep -q '^Verifies' <<<"$out" || rc=1
else
  apk="${1:-$here/../app/build/outputs/apk/release/app-release.apk}"
  [[ -f "$apk" ]] || { echo "no APK at $apk (run ./gradlew assembleRelease first)" >&2; exit 2; }
  sdk="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
  apksigner="$(find "$sdk/build-tools" -name apksigner -type f 2>/dev/null | sort -V | tail -1)"
  [[ -x "$apksigner" ]] || { echo "apksigner not found under $sdk/build-tools" >&2; exit 2; }
  out="$("$apksigner" verify --print-certs "$apk" 2>&1)"; rc=$?
fi

[[ $rc -eq 0 ]] || { echo "FAIL: the APK does not verify"; exit 1; }
# One digest line per signer per scheme (e.g. "V2 Signer: certificate SHA-256 digest: …").
signers="$(sed -nE 's/.*[Ss]igner.*certificate SHA-256 digest: ([0-9a-f]+)$/\1/p' <<<"$out" | sort -u)"
n="$(grep -c . <<<"$signers")"
if [[ "$n" -ne 1 ]]; then echo "FAIL: expected exactly 1 signer certificate, found $n"; exit 1; fi
if [[ "$signers" != "$want" ]]; then
  echo "FAIL: signed by a different key (got ${signers:0:12}…, want ${want:0:12}…)"; exit 1
fi
echo "signed by the pinned release key (${want:0:12}…)"
echo "OK"
