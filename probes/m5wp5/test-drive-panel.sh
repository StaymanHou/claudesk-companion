#!/usr/bin/env bash
# Self-test for probes/m5wp5/drive-panel.sh against a stub `adb` (no phone). It pins:
#   1. usage → exit 2, no adb call; PORT 47823/47824 → exit 2;
#   2. two phones → exit 2; a locked phone → exit 5; the release app in front → exit 5; before any install or intent;
#   3. (static) taps only through dry_tap (no bare `input`), starts only through relaunch with --ez hidDisconnect true,
#      the dry run on for the checks and off at exit, and no screenshot while the scanner (camera) is in front.
# Exit 0 = all cases pass.
# shellcheck disable=SC2319
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
drv="$here/drive-panel.sh"
pass=0 failn=0
d="$(mktemp -d "${TMPDIR:-/tmp}/m5wp5-drive-panel-test.XXXXXX")"
trap 'rm -rf "$d"' EXIT
mkdir -p "$d/bin"
printf 'apk' >"$d/app.apk"
cat >"$d/bin/adb" <<'STUB'
#!/usr/bin/env bash
echo "$*" >>"$STUB_DIR/calls"
case "$1" in
  devices)
    echo "List of devices attached"
    for ((i = 1; i <= ${STUB_DEVICES:-1}; i++)); do printf 'SERIAL%s\tdevice\n' "$i"; done
    exit 0 ;;
  shell) shift ;;
  *) exit 0 ;;
esac
case "$*" in
  "dumpsys window")
    echo "  mCurrentFocus=Window{1 u0 ${STUB_FRONT:-com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity}}"
    [[ "${STUB_LOCKED:-0}" == 1 ]] && echo "    isKeyguardShowing=true" || echo "    isKeyguardShowing=false" ;;
esac
exit 0
STUB
chmod +x "$d/bin/adb"

run() { # <expected exit> <name> <args…>
  local want="$1" name="$2"; shift 2
  rm -f "$d/calls"
  PATH="$d/bin:$PATH" STUB_DIR="$d" APK="$d/app.apk" STAMP="$d/stamp" bash "$drv" "$@" >"$d/out" 2>&1
  local got=$?
  if [[ "$got" == "$want" ]]; then echo "ok   - $name"; pass=$((pass + 1)); else
    echo "FAIL - $name (want exit $want, got $got)"; sed -n 's/^/       /;1,15p' "$d/out"; failn=$((failn + 1)); fi
}
ok() { if [[ "$2" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1"; failn=$((failn + 1)); fi; }
untouched() { if grep -E 'install|am start' "$d/calls" >/dev/null 2>&1; then return 1; fi; return 0; }

run 2 "usage: no mode → exit 2"
[[ ! -s "$d/calls" ]]; ok "usage: no adb call" $?
run 2 "usage: unknown mode → exit 2" bogus "$d/o"
PORT=47824 run 2 "PORT 47824 (Claudesk dev) → exit 2" panel "$d/o"
export ALLOW_REPAIR=1
STUB_DEVICES=2 run 2 "two phones without ANDROID_SERIAL → exit 2" panel "$d/o"
untouched; ok "… before any install or intent" $?
STUB_LOCKED=1 run 5 "a locked phone → exit 5" panel "$d/o"
untouched; ok "… before any install or intent" $?
STUB_FRONT=com.claudesk.companion/com.claudesk.companion.MainActivity run 5 "the release app in front → exit 5" panel "$d/o"
untouched; ok "… before any install or intent" $?

# M5 WP7: the real pairing is set aside before the first pairing and put back at exit; modes that delete the link key ask.
unset ALLOW_REPAIR
run 2 "panel without ALLOW_REPAIR → exit 2" panel "$d/o"
[[ ! -s "$d/calls" ]]; ok "… before any adb call" $?
[[ -n "$(grep -E '^link_pins_save ' "$drv")" && -n "$(grep -E '^ +link_pins_restore ' "$drv")" ]]; ok "static: the real pairing is saved and restored at exit" $?
grep -F 'confirm.go" # ends' "$drv" >/dev/null; ok "static: the exit trap ends the background Confirm loop" $?
src="$(grep -vE '^[[:space:]]*#' "$drv")"
if grep -E '(^|[^_[:alnum:]])input[[:space:]]+(tap|text|keyevent|swipe|motionevent)' >/dev/null <<<"$src"; then false; else true; fi
ok "static: no bare adb input (taps are dry_tap's)" $?
if grep -E 'am start' >/dev/null <<<"$src"; then false; else true; fi
ok "static: no direct am start (relaunch only)" $?
starts="$(grep -E 'relaunch "\$pkg"' <<<"$src")"
[[ -n "$starts" ]] && ! grep -vF -- '--ez hidDisconnect true' <<<"$starts" >/dev/null
ok "static: every relaunch carries --ez hidDisconnect true" $?
cleanup_fn="$(awk '/^cleanup\(\)/,/^}/' "$drv")"
grep -F 'hidDryRun false' >/dev/null <<<"$cleanup_fn" && grep -F 'linkOff true' >/dev/null <<<"$cleanup_fn"
ok "static: the exit trap turns the dry run off and holds the link off" $?
scan_block="$(awk '/# 2\. Pair opens/,/# 3\. paired/' "$drv" | grep -vE '^[[:space:]]*#')"
if grep -E '(^|[^_])shot ' >/dev/null <<<"$scan_block"; then false; else true; fi
ok "static: no screenshot while the scanner (the camera) is in front" $?
# M5 WP6 Phase 1: the first pairing's Confirm is held back until the panel was read mid-pairing (else the check is vacuous).
grep -F -- '--confirm stdin' "$drv" >/dev/null && ! grep -F -- '--confirm yes' "$drv" >/dev/null
ok "static: the panel's stand-in confirms from stdin (held back), never --confirm yes" $?
read_at="$(grep -n 'first pairing: the panel reads' "$drv" | head -1 | cut -d: -f1)"
go_at="$(grep -n 'touch "\$out/confirm.go"' "$drv" | head -1 | cut -d: -f1)"
[[ -n "$read_at" && -n "$go_at" && "$read_at" -lt "$go_at" ]]
ok "static: the Confirm is released only after the mid-pairing panel check (lines $read_at < $go_at)" $?

echo "test-drive-panel: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
