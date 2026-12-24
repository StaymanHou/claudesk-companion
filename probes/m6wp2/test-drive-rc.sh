#!/usr/bin/env bash
# Self-test for probes/m6wp2/drive-rc.sh against a stub `adb` (no phone, no stand-in). It pins:
#   1. usage, Claudesk's own ports, and `real` without the operator's OK or an ID file → exit 2, before any adb call;
#   2. two phones → 2, a locked phone or the release app in front → 5, each before any install or intent;
#   3. (static) `all` never runs `real`; every mode but `real` records the open; every relaunch keeps the HID link off and
#      the dry run on; the only other start is the home screen; the exit trap turns the recording off;
#   4. (static) the notices it expects are the app's and the stand-in's own words;
#   5. the caption reader finds "RC" and "RC…" in the key, not a neighbour's text;
#   6. the log check finds a session ID, also on a line with the app's own word `session_restore`.
# The shared library's own cases are in probes/m5wp6/test-drive-companion-link.sh. Exit 0 = all cases pass.
# shellcheck disable=SC2319
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
drv="$here/drive-rc.sh"
pass=0 failn=0
d="$(mktemp -d "${TMPDIR:-/tmp}/m6wp2-test.XXXXXX")"
trap 'rm -rf "$d"' EXIT
mkdir -p "$d/bin"
printf 'apk' >"$d/app.apk"; echo cse_X1 >"$d/id"
cat >"$d/bin/adb" <<'STUB'
#!/usr/bin/env bash
echo "$*" >>"$STUB_DIR/calls"
case "$1" in
  devices)
    echo "List of devices attached"
    for ((i = 1; i <= ${STUB_DEVICES:-1}; i++)); do printf 'SERIAL%s\tdevice\n' "$i"; done ;;
  shell)
    if [[ "$*" == "shell dumpsys window" ]]; then
      echo "  mCurrentFocus=Window{1 u0 ${STUB_FRONT:-com.google.android.apps.nexuslauncher/.Home}}"
      echo "    isKeyguardShowing=${STUB_LOCKED:-false}"
    fi ;;
esac
exit 0
STUB
chmod +x "$d/bin/adb"
ok() { if [[ "$2" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1"; failn=$((failn + 1)); fi; }
run() { # <expected exit> <name> <args…>
  local want="$1" name="$2" got; shift 2
  rm -f "$d/calls"
  PATH="$d/bin:$PATH" STUB_DIR="$d" APK="$d/app.apk" STAMP="$d/stamp" bash "$drv" "$@" >"$d/out" 2>&1
  got=$?
  [[ "$got" == "$want" ]]; ok "$name (exit $got)" $?
}
no_call() { [[ ! -s "$d/calls" ]]; ok "… before any adb call" $?; }
untouched() { local n; n="$(grep -cE 'install|am start' "$d/calls" 2>/dev/null || true)"; [[ "${n:-0}" == 0 ]]; ok "… before any install or intent" $?; }

run 2 "no mode → usage"; no_call
run 2 "unknown mode → usage" bogus "$d/o"; no_call
PORT=47823 run 2 "Claudesk's own port refused" look "$d/o"; no_call
PORT=47824 run 2 "Claudesk dev's port refused" look "$d/o"; no_call
SESSION_ID_FILE="$d/id" run 2 "real without ALLOW_OPEN=1 refused" real "$d/o"; no_call
ALLOW_OPEN=1 run 2 "real without an ID file refused" real "$d/o"; no_call
STUB_DEVICES=2 run 2 "two phones refused" look "$d/o"; untouched
STUB_LOCKED=true run 5 "a locked phone refused" look "$d/o"; untouched
STUB_FRONT=com.claudesk.companion/.MainActivity run 5 "the release app in front refused" look "$d/o"; untouched

src="$(grep -vE '^[[:space:]]*#' "$drv")"
modes="$(sed -n 's/^MODES="\(.*\)"$/\1/p' "$drv")"
[[ -n "$modes" && " $modes " != *" real "* ]]; ok "static: all never runs real" $?
miss=""; for m in $modes real; do grep -E "^mode_$m\(\)" "$drv" >/dev/null || miss="$miss $m"; done
[[ -z "$miss" ]]; ok "static: every mode has its function (missing:${miss:- none})" $?
grep -F 'record=true; [[ "$mode" == real ]] && record=false' <<<"$src" >/dev/null &&
  grep -F 'CL_UP_ARGS=(--ez rcRecordOpen "$record")' <<<"$src" >/dev/null &&
  grep -F 'CL_EXIT_ARGS=(--ez rcRecordOpen false)' <<<"$src" >/dev/null
ok "static: the open is recorded in every mode but real, and the exit trap turns that off" $?
rel="$(grep -E 'relaunch "\$pkg"' <<<"$src")"
[[ -n "$rel" ]] && ! grep -vE 'hidDisconnect true.*hidDryRun true.*rcRecordOpen true' <<<"$rel" >/dev/null
ok "static: its relaunch keeps the HID link off, the dry run on and the open recorded" $?
[[ "$(grep 'am start' <<<"$src")" == *category.HOME* && "$(grep -c 'am start' <<<"$src")" == 1 ]]
ok "static: the only other start is the home screen" $?

words=0
app="$root/app/src/main/java/com/claudesk/companion/companion/SessionHandoff.kt"
while IFS= read -r w; do
  grep -F "\"$w\"" "$app" "$root/probes/m5wp3/fake-claudesk.py" >/dev/null || { words=1; echo "       not in the app or the stand-in: $w"; }
done < <(sed -nE 's/^  one [a-z-]+ [a-z_]+ "(.*)" [0-9]+$/\1/p' "$drv")
[[ $words == 0 && "$(sed -nE 's/^  one [a-z-]+ [a-z_]+ "(.*)" [0-9]+$/\1/p' "$drv" | wc -l | tr -d ' ')" == 5 ]]
ok "static: the five notices it expects are the app's or the stand-in's words" $?

eval "$(sed -n '/^cap() {/,/^}/p' "$drv")"
# shellcheck disable=SC2034 # read by cap
out="$d"
for c in RC RC…; do
  cat >"$d/ui.xml" <<XML
<hierarchy><node bounds="[0,0][1080,2400]"><node text="Restore" bounds="[500,310][640,350]"/>
<node clickable="true" bounds="[660,300][790,420]"><node content-desc="Command RC" bounds="[660,300][790,420]"><node text="$c" bounds="[700,340][750,380]"/></node></node>
<node text="terminal → a" bounds="[810,310][1000,350]"/></node></hierarchy>
XML
  got="$(cap)"; [[ "$got" == "$c" ]]; ok "the caption reads \"$got\"" $?
done
echo '<hierarchy/>' >"$d/ui.xml"; [[ -z "$(cap)" ]]; ok "no key → no caption" $?

eval "$(sed -n '/^has_id() {/,/^}/p' "$drv")"
echo 'I Companion: count key=session_restore n=1' >"$d/log"; has_id "$d/log"; [[ $? == 1 ]]; ok "session_restore alone is no session ID" $?
for l in 'open cse_A1' 'session_restore cse_A1' 'session_restore session_01X' 'x session_restoreX1' 'not/a session'; do
  echo "$l" >"$d/log"; has_id "$d/log"; ok "a session ID is found in \"$l\"" $?
done

echo "test-drive-rc: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
