#!/usr/bin/env bash
# On-device check of HidService (M2 WP3): a debug button on the phone types into a scratch TextEdit
# document on the Mac, and logcat shows the wake.
#
#   scripts/check-hid-hello.sh <package> [hello|cmd-shift-o|cmd-enter] [--expect-wake]
#       live: one adb device, unlocked, the debug app installed, the Mac remembered. Brings a scratch
#       TextEdit document (tmp/hid-scratch.txt) to the FRONT of the Mac (state-changing: takes focus),
#       relaunches <package> fresh, taps the button (default: Type "hello") through `hid_tap`, which
#       checks the Mac's front window and the phone's focus first, then waits up to 6 s.
#       hello: the document must read exactly "hello". cmd-shift-o / cmd-enter: the document must stay
#       empty and logcat must show no send failure.
#       --expect-wake: exactly one "HID connect requested → ready in N ms" line around this tap (a link that was
#       down comes up). Since 2026-12-11 keys are never queued: the button is disabled until the link is ready.
#   scripts/check-hid-hello.sh --check-log <logcat.txt> [--expect-wake]
#       checks a saved `adb logcat -s 'Companion:*'` capture (self-test): no Bluetooth address, no
#       failed connect, no send failure, no refused input, and the ready line when asked for.
#
# The live mode takes the Mac's focus and types on it: it needs the operator's greenlight for the run
# (CLAUDE.md "The Mac is shared") and refuses with exit 4 unless MAC_GREENLIGHT=1 is set.
#
# Exit codes: 0 ok, 1 check failed, 2 usage / environment, 3 aborted: wrong window in front (Mac or phone),
# 4 refused: no greenlight.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/.." && pwd)"
usage() { sed -n '2,23p' "$0" >&2; exit 2; }
[[ $# -ge 1 ]] || usage

check_log() { # <logcat.txt> <expect-wake 0|1>
  python3 -I - "$1" "$2" <<'PY'
import re, sys
path, expect_wake = sys.argv[1], sys.argv[2] == "1"
try:
    lines = [l.rstrip("\n") for l in open(path, encoding="utf-8", errors="replace") if " Companion: " in l]
except OSError as e:
    print(f"cannot read {path}: {e}", file=sys.stderr); sys.exit(2)
fail = 0
mac = re.compile(r"\b([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}\b")
for l in lines:
    if mac.search(l):
        print(f"FAIL: a Bluetooth address in logcat: {mac.sub('<addr>', l)}"); fail = 1
for l in lines:
    if "HID connect failed" in l or "HID send failed" in l or "HID input refused" in l:
        print(f"FAIL: {l.split(' Companion: ', 1)[1]}"); fail = 1
wakes = [l for l in lines if re.search(r"HID connect requested → ready in \d+ ms", l)]
if expect_wake and len(wakes) != 1:
    print(f"FAIL: expected exactly one wake line, saw {len(wakes)}"); fail = 1
for w in wakes:
    print("wake: " + w.split(" Companion: ", 1)[1])
print(f"checked {len(lines)} Companion line(s)")
print("OK" if not fail else "check-hid-hello: FAILED")
sys.exit(fail)
PY
}

if [[ "$1" == "--check-log" ]]; then
  [[ $# -ge 2 && -f "$2" ]] || usage
  ew=0; [[ "${3:-}" == "--expect-wake" ]] && ew=1
  check_log "$2" "$ew"; exit $?
fi
[[ "$1" != -* ]] || usage
pkg="$1"; shift
button=hello expect_wake=0
for a in "$@"; do
  case "$a" in
    hello|cmd-shift-o|cmd-enter) button="$a" ;;
    --expect-wake) expect_wake=1 ;;
    *) usage ;;
  esac
done
case "$button" in
  hello) label='Type "hello"' ;;
  cmd-shift-o) label='⌘⇧O' ;;
  cmd-enter) label='⌘↵' ;;
esac

# shellcheck source=lib-mac-focus.sh
. "$here/lib-mac-focus.sh"  # mac_focus_scratch, mac_guard, mac_scratch_text, hid_tap (+ guard, relaunch)

work="$(mktemp -d "${TMPDIR:-/tmp}/check-hid-hello.XXXXXX")"
trap 'rm -rf "$work"' EXIT

adb shell dumpsys window </dev/null >"$work/window.txt" 2>/dev/null || { echo "adb: no device" >&2; exit 2; }
grep -q 'isKeyguardShowing=true' "$work/window.txt" && { echo "the phone is locked: unlock it first" >&2; exit 2; }

relaunch "$pkg" || { echo "cannot start $pkg" >&2; exit 2; }
target=""
for _ in 1 2 3 4 5; do
  adb shell rm -f /sdcard/check-hid-hello.xml </dev/null >/dev/null 2>&1
  adb shell uiautomator dump /sdcard/check-hid-hello.xml </dev/null >/dev/null 2>&1 \
    && adb pull /sdcard/check-hid-hello.xml "$work/ui.xml" </dev/null >/dev/null 2>&1 \
    && target="$("$here/check-ime-bridge.sh" --find "$work/ui.xml" "$pkg" "$label")" && break
  sleep 1
done
adb shell rm -f /sdcard/check-hid-hello.xml </dev/null >/dev/null 2>&1
[[ -n "$target" ]] || { echo "FAIL: button '$label' not on screen (a debug build?)"; exit 1; }

mac_focus_scratch "$root/tmp/hid-scratch.txt" || exit 2
# One quoted argument: the device shell re-parses `adb shell` arguments (an unquoted space split the
# format, `date` failed, and the log window came back empty: a false OK, verify-self 2026-12-11).
since="$(adb shell "date +'%m-%d %H:%M:%S.000'" </dev/null | tr -d '\r')"
[[ "$since" =~ ^[0-9]{2}-[0-9]{2}\ [0-9:.]+$ ]] || { echo "cannot read the phone's clock ('$since')" >&2; exit 2; }
read -r x y <<<"$target"
hid_tap "$pkg" "$x" "$y"

want=""; [[ "$button" == hello ]] && want="hello"
got=""
for _ in 1 2 3 4 5 6 7 8 9 10 11 12; do
  sleep 0.5
  got="$(mac_scratch_text)"
  [[ -n "$want" && "$got" == "$want" ]] && break
done
fail=0
if [[ "$got" != "$want" ]]; then
  echo "FAIL: the scratch document reads '$got', expected '$want'"; fail=1
else
  echo "scratch document: '$got' (as expected)"
fi
adb logcat -d -T "$since" -s 'Companion:*' </dev/null >"$work/log.txt" 2>/dev/null
check_log "$work/log.txt" "$expect_wake" || fail=1
exit $fail
