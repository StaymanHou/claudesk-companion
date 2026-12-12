#!/usr/bin/env bash
# On-device check of the vault key (M3 WP2): the debug app's `--ez vaultSelfTest true` makes a throwaway
# Keystore key with the vault's flags, logs its properties and whether an unauthenticated use is refused,
# and deletes it. This check runs it and asserts the line: StrongBox, per-use strong biometric,
# invalidated by enrollment, unusable while locked, an unauthenticated use refused (by an authentication
# error, not any exception), the key deleted. Self-test: scripts/test-check-vault-selftest.sh.
# No password is involved and no input is sent anywhere (no taps, nothing to the Mac).
#
# The debug app is launched with `--ez hidDisconnect true` in the same intent, so its HID service never
# starts beside the release app's (CLAUDE.md: one HID service at a time). If the release app had focus
# before, it is brought back to the front afterwards.
#
#   scripts/check-vault-selftest.sh [debug-package]      live: one adb device, unlocked, a debug build installed
#   scripts/check-vault-selftest.sh --check-log <file>   checks a saved `adb logcat -d -s 'Companion:*'` capture
#
# Exit codes: 0 ok, 1 check failed, 2 usage / environment (no device, phone locked, no line logged).
set -uo pipefail

usage() { sed -n '2,16p' "$0" >&2; exit 2; }

EXPECT=(
  'security=STRONGBOX'
  'perUse=true'
  'authType=BIOMETRIC_STRONG'
  'invalidateOnEnroll=true'
  'unlockedDeviceRequired=true'
  'unauthenticatedUse=refused'
  'deleted=true'
)

check_log() { # <logcat text file>
  local lines line fails=0
  lines="$(grep 'vault self-test' "$1")"
  if [[ -z "$lines" ]]; then
    echo "FAIL: no 'vault self-test' line in the log" >&2
    return 2
  fi
  if [[ "$(grep -c 'vault self-test' <<<"$lines")" -ne 1 ]]; then
    echo "FAIL: more than one 'vault self-test' line" >&2
    return 1
  fi
  line="$lines"
  for want in "${EXPECT[@]}"; do
    if grep -q -- " $want" <<<"$line"; then
      echo "ok - $want"
    else
      echo "FAIL: missing $want" >&2
      fails=$((fails + 1))
    fi
  done
  # Only an authentication refusal counts: any other exception at the use (e.g. an init failure) proves
  # nothing about per-use authentication (WP2 review, SURFACE-2026-12-12-QUALITY-VAULT-SELFTEST-REFUSAL-TOO-BROAD).
  if grep -qE ' refusedBy=(IllegalBlockSizeException|UserNotAuthenticatedException)( |$)' <<<"$line"; then
    echo "ok - refusedBy is an authentication refusal"
  else
    echo "FAIL: refusedBy is not IllegalBlockSizeException or UserNotAuthenticatedException" >&2
    fails=$((fails + 1))
  fi
  # The vault never logs a password, a length or bytes: only the self-test and override lines here.
  if grep -E 'Companion' "$1" | grep -vE 'vault self-test|debug hidDisconnect|debug override|IME ' >/dev/null; then
    echo "note: other Companion lines present (not from the self-test):" >&2
    grep -E 'Companion' "$1" | grep -vE 'vault self-test|debug hidDisconnect|debug override|IME ' >&2
  fi
  [[ $fails -eq 0 ]] || return 1
  echo "vault self-test: OK"
}

if [[ "${1:-}" == "--check-log" ]]; then
  [[ $# -eq 2 ]] || usage
  check_log "$2"
  exit $?
fi
[[ $# -le 1 ]] || usage
pkg="${1:-com.claudesk.companion.debug}"
release=com.claudesk.companion

adb get-state </dev/null >/dev/null 2>&1 || { echo "no adb device" >&2; exit 2; }
win="$(adb shell dumpsys window </dev/null)"
if grep -q 'isKeyguardShowing=true' <<<"$win"; then
  echo "phone is locked: unlock it and re-run" >&2
  exit 2
fi
release_had_focus=0
focus="$(grep -E 'mCurrentFocus=' <<<"$win")"
# Exact match on the release package: "com.claudesk.companion/" never matches the debug app's
# "com.claudesk.companion.debug/". (No pipe into grep -q under pipefail: CLAUDE.md.)
grep -q "mCurrentFocus=.* $release/" <<<"$focus" && release_had_focus=1

out="$(mktemp -t vault-selftest.XXXXXX)"
trap 'rm -f "$out"' EXIT
adb logcat -c </dev/null
adb shell am start -n "$pkg/com.claudesk.companion.MainActivity" -f 0x10008000 \
  --ez hidDisconnect true --ez vaultSelfTest true </dev/null >/dev/null
# The app logs the line itself; poll the log for it (a few seconds at most) rather than timing the run.
for _ in 1 2 3 4 5 6 7 8 9 10; do
  adb logcat -d -s 'Companion:*' </dev/null >"$out"
  grep -q 'vault self-test' "$out" && break
  sleep 1
done
if [[ $release_had_focus -eq 1 ]]; then
  adb shell am start -n "$release/.MainActivity" </dev/null >/dev/null
fi
check_log "$out"
