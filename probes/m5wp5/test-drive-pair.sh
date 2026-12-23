#!/usr/bin/env bash
# Self-test for probes/m5wp5/drive-pair.sh against a stub `adb` (no phone, no stand-in). It pins:
#   1. usage: no mode or an unknown mode → exit 2, no adb call; PORT 47823/47824 (Claudesk's own) → exit 2;
#   2. two phones without ANDROID_SERIAL → exit 2; a locked phone → exit 5; the release app in front → exit 5;
#      each before any install or intent;
#   3. (static) no `adb shell input` of any kind; every app start carries `--ez hidDisconnect true`; the pairing URI
#      reaches the phone only inside the `pairPayload` extra and is never echoed; `all` runs every listed mode.
# Exit 0 = all cases pass.
# shellcheck disable=SC2319
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
drv="$here/drive-pair.sh"
pass=0 failn=0
d="$(mktemp -d "${TMPDIR:-/tmp}/m5wp5-drive-pair-test.XXXXXX")"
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
PORT=47823 run 2 "PORT 47823 (Claudesk prod) → exit 2" ok "$d/o"
PORT=47824 run 2 "PORT 47824 (Claudesk dev) → exit 2" ok "$d/o"
[[ ! -s "$d/calls" ]]; ok "… before any adb call" $?
STUB_DEVICES=2 run 2 "two phones without ANDROID_SERIAL → exit 2" ok "$d/o"
untouched; ok "… before any install or intent" $?
STUB_LOCKED=1 run 5 "a locked phone → exit 5" ok "$d/o"
untouched; ok "… before any install or intent" $?
STUB_FRONT=com.claudesk.companion/com.claudesk.companion.MainActivity run 5 "the release app in front → exit 5" ok "$d/o"
untouched; ok "… before any install or intent" $?

# M5 WP7: the real pairing is set aside before the first pairing and put back at exit; modes that delete the link key ask.
for m in unpair all; do
  run 2 "$m without ALLOW_REPAIR → exit 2" "$m" "$d/o"
  [[ ! -s "$d/calls" ]]; ok "… before any adb call" $?
done
[[ -n "$(grep -E '^link_pins_save ' "$drv")" && -n "$(grep -E '^ +link_pins_restore ' "$drv")" ]]; ok "static: the real pairing is saved and restored at exit" $?

src="$(grep -vE '^[[:space:]]*#' "$drv")"
if grep -E '(^|[^_[:alnum:]])input[[:space:]]+(tap|text|keyevent|swipe|motionevent)' >/dev/null <<<"$src"; then false; else true; fi
ok "static: no adb input of any kind" $?
starts="$(grep -E 'am start' <<<"$src")"
[[ -n "$starts" ]] && ! grep -vF -- '--ez hidDisconnect true' <<<"$starts" >/dev/null
ok "static: every app start carries --ez hidDisconnect true" $?
if grep -E 'echo[^|]*(\$u|\$\(payload)' >/dev/null <<<"$src"; then false; else true; fi
ok "static: the pairing URI is never echoed" $?
# lan-only (M5 WP6) grants ACCESS_LOCAL_NETWORK: the exit trap must revoke it again when it wasn't granted before.
grep -E 'grant0.*granted=false.*pm revoke' "$drv" >/dev/null; ok "static: the exit trap restores a missing local-network grant" $?
grep -E 'BIND="\$lan" standin lanonly --pair --confirm yes --lan-only' "$drv" >/dev/null
ok "static: lan-only binds the stand-in to the Wi-Fi address only, with a Wi-Fi-only code" $?
modes="$(sed -n 's/^MODES="\(.*\)"$/\1/p' "$drv")"
missing=""; for m in $modes; do grep -E "^mode_${m//-/_}\(\)" "$drv" >/dev/null || missing="$missing $m"; done
[[ -n "$modes" && -z "$missing" ]]; ok "static: every listed mode has its function (missing:${missing:- none})" $?

echo "test-drive-pair: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
