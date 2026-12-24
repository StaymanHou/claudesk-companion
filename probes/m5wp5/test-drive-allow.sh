#!/usr/bin/env bash
# Self-test for probes/m5wp5/drive-allow.sh against a stub `adb` (no phone). It pins the driver's refusals and shape:
#   1. usage: no mode or an unknown mode → exit 2, no adb call;
#   2. two phones without ANDROID_SERIAL → exit 2; a locked phone → exit 5; the release app in front → exit 5;
#      each before any install, permission change or intent;
#   3. (static) the one tap goes through dry_tap (banner + guard), never a bare `input`; the seed carries only
#      TEST-NET addresses (192.0.2.x); the EXIT trap clears the user-fixed flag, restores the grant and holds the
#      link off; HID dry run on every start.
# Exit 0 = all cases pass.
# shellcheck disable=SC2319
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
drv="$here/drive-allow.sh"
pass=0 failn=0
d="$(mktemp -d "${TMPDIR:-/tmp}/m5wp5-drive-allow-test.XXXXXX")"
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
untouched() { if grep -E 'install|am start|pm (revoke|grant|set-permission-flags)' "$d/calls" >/dev/null 2>&1; then return 1; fi; return 0; }

run 2 "usage: no mode → exit 2"
[[ ! -s "$d/calls" ]]; ok "usage: no adb call" $?
run 2 "usage: unknown mode → exit 2" bogus "$d/o"
STUB_DEVICES=2 run 2 "two phones without ANDROID_SERIAL → exit 2" denied "$d/o"
untouched; ok "… before any install, permission change or intent" $?
STUB_LOCKED=1 run 5 "a locked phone → exit 5" denied "$d/o"
untouched; ok "… before any install, permission change or intent" $?
STUB_FRONT=com.claudesk.companion/com.claudesk.companion.MainActivity run 5 "the release app in front → exit 5" denied "$d/o"
untouched; ok "… before any install, permission change or intent" $?

src="$(grep -vE '^[[:space:]]*#' "$drv")"
if grep -E '(^|[^_[:alnum:]])input[[:space:]]+(tap|text|keyevent|swipe|motionevent)' >/dev/null <<<"$src"; then false; else true; fi
ok "static: no bare adb input (the tap is dry_tap's)" $?
[[ "$(grep -c 'dry_tap "\$pkg"' <<<"$src")" == 1 ]]; ok "static: exactly one dry_tap (tap_tag's)" $?
grep -F '[[ "$mode" == allowed && "$grant0" != *granted=true* ]]; then ash pm revoke' "$drv" >/dev/null
ok "static: allowed takes its grant back when there was none before" $?
addrs="$(grep -oE '[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+' <<<"$src" | sort -u | tr '\n' ' ')"
[[ "$addrs" == "192.0.2.1 192.0.2.2 " ]]; ok "static: the seed's only addresses are TEST-NET ($addrs)" $?
restore_fn="$(awk '/^restore\(\)/,/^}/' "$drv")"
grep -F 'clear-permission-flags "$pkg" "$perm" user-fixed' >/dev/null <<<"$restore_fn" &&
  grep -F 'pm grant' >/dev/null <<<"$restore_fn" && grep -F 'linkOff true' >/dev/null <<<"$restore_fn"
ok "static: the EXIT trap clears user-fixed, restores the grant and holds the link off" $?
grep -F 'trap restore EXIT' >/dev/null <<<"$src"; ok "static: … and is installed" $?
starts="$(grep -E 'relaunch "\$pkg"|am start' <<<"$src")"
if grep -vE 'hidDryRun (true|false)' <<<"$starts" | grep -E . >/dev/null; then false; else true; fi
ok "static: every start names the HID dry run" $?

echo "test-drive-allow: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
