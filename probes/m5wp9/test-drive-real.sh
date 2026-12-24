#!/usr/bin/env bash
# Self-test for probes/m5wp9/drive-real.sh with a stub `adb` (no phone, no Claudesk). It drives a REAL Claude Code
# session, so this pins what must stop it: bad usage before any adb call; two phones, adb over Wi-Fi, a locked phone and
# the release app in front, each before any intent, push or Wi-Fi switch; and (static) the order of its own checks.
# shellcheck disable=SC2319
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
drv="$here/drive-real.sh"
d="$(mktemp -d "${TMPDIR:-/tmp}/drive-real-test.XXXXXX")"
trap 'rm -rf "$d"' EXIT
pass=0 failn=0
ok() { if [[ "$2" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1"; failn=$((failn + 1)); fi; }
mkdir -p "$d/bin"
cat >"$d/bin/adb" <<'STUB'
#!/usr/bin/env bash
echo "$*" >>"$STUB/calls"
case "$*" in
  devices) echo "List of devices attached"; for s in $SERIALS; do printf '%s\tdevice\n' "$s"; done ;;
  "shell dumpsys window") echo "    isKeyguardShowing=${LOCKED:-false}"; echo "  mCurrentFocus=Window{1 u0 ${FRONT:-com.google.android.apps.nexuslauncher/x.Y}}" ;;
esac
STUB
chmod +x "$d/bin/adb"
export PATH="$d/bin:$PATH" STUB="$d"
refused() { # <name> <want exit> <args…>: that exit, and nothing done to the phone
  local name="$1" want="$2" got; shift 2
  : >"$d/calls"
  bash "$drv" "$@" >"$d/out" 2>&1; got=$?
  [[ $got == "$want" ]]; ok "$name → exit $want (got $got)" $?
  if grep -E 'am |svc |push|input|run-as|pm ' "$d/calls" >/dev/null; then false; else true; fi
  ok "  nothing done to the phone" $?
}
export SERIALS=S1
refused "no arguments" 2
refused "an unknown leg" 2 bluetooth "$d/run"
refused "no run folder" 2 wifi
[[ ! -s "$d/calls" ]]; ok "bad usage makes no adb call" $?
SERIALS="S1 S2" refused "two phones" 2 wifi "$d/run"
SERIALS="192.0.2.7:5555" refused "adb over Wi-Fi" 2 tailnet "$d/run"
LOCKED=true refused "a locked phone" 5 wifi "$d/run"
LOCKED=true refused "a locked phone (moved)" 5 moved "$d/run"
FRONT=com.claudesk.companion/com.claudesk.companion.MainActivity refused "the release app in front" 5 wifi "$d/run"

line() { grep -nF -- "$1" "$drv" | sed -n 1p | cut -d: -f1; }
dev="$(line "ABORT: not Claudesk's dev build")" scratch="$(line "isn't a scratch one")" dict="$(line 'tap Dictate ||')"
[[ -n "$dev" && -n "$scratch" && -n "$dict" && $dev -lt $dict && $scratch -lt $dict ]]
ok "static: the dev build and a scratch center stage are checked before Dictate is tapped" $?
code="$(grep -vE '^[[:space:]]*#' "$drv")"
if grep -E 'linkSeed|linkForget|pairPayload|linkPinsSave|adb shell input' <<<"$code" >/dev/null; then false; else true; fi
ok "static: it never seeds, pairs or forgets, and touches only through the guard's helpers" $?
grep -F '"ABORT: Tailscale is on' <<<"$code" >/dev/null; ok "static: moved refuses to run with Tailscale on" $?
n="$(grep -c 'relaunch "\$pkg"' <<<"$code")"; m="$(grep 'relaunch "\$pkg"' <<<"$code" | grep -c 'hidDisconnect true')"
[[ "$n" -ge 2 && "$n" == "$m" ]]; ok "static: every start keeps the Bluetooth keyboard off ($m of $n)" $?
grep -F 'svc wifi enable' <<<"$(sed -n '/^cleanup() {/,/^}/p' "$drv")" >/dev/null; ok "static: the exit trap switches Wi-Fi on again" $?
echo "$pass passed, $failn failed"
[[ $failn == 0 ]]
