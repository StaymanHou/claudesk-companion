#!/usr/bin/env bash
# Self-test for probes/m5wp4/drive-link.sh against a stub `adb` (no phone, no network, no stand-in). It pins the
# driver's safety refusals and its `export` checks:
#   1. usage: no mode or an unknown mode → exit 2, no adb call;
#   2. PORT=47823 or 47824 (Claudesk's own) → exit 2, no adb call;
#   3. two phones attached without ANDROID_SERIAL → exit 2, before any install or intent;
#   4. a locked phone → exit 5, before any install or intent;
#   5. the release app in front (the operator may be dictating) → exit 5, before any install or intent;
#   6. `export`: a StrongBox, unlocked-required key and a P-256 certificate → exit 0; a TEE key, a key without the
#      unlocked requirement, or a certificate that isn't P-256 → exit 1;
#   7. `export`: an address or a fingerprint in the app's link lines fails the hygiene check → exit 6;
#   8. the debug app is only ever started with `--ez hidDisconnect true` (nothing reaches the Mac), and the driver
#      never sends `adb shell input`;
#   9. (static, the driver's source) the one place that starts the HID service, `idle`'s fgs pass
#      (`hidDisconnect false`), also sets the debug fake Mac and the HID dry run, and the pass clears both again.
#  11. (static) `all` runs `strip` last (it deletes the link key the stand-ins pin) and includes `many` and `reset`.
#  10. (static) the driver never sends input (`adb shell input …`, any kind): its screen modes (`strip`,
#      `local-network`) read uiautomator dumps and pick the mode with the debug `uiMode` extra, never a tap.
# Exit 0 = all cases pass.
# SC2319: `[[ … ]]; ok "…" $?` passes the test's own result on purpose.
# shellcheck disable=SC2319
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
drv="$here/drive-link.sh"
pass=0 failn=0
d="$(mktemp -d "${TMPDIR:-/tmp}/m5wp4-drive-link-test.XXXXXX")"
trap 'rm -rf "$d"' EXIT
mkdir -p "$d/bin"
printf 'apk' >"$d/app.apk"
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -keyout "$d/p256.key" -out "$d/p256.pem" \
  -days 1 -subj "/CN=phone" >/dev/null 2>&1
openssl req -x509 -newkey rsa:2048 -nodes -keyout "$d/rsa.key" -out "$d/rsa.pem" -days 1 -subj "/CN=rsa" >/dev/null 2>&1

# STUB_FRONT (the focused window), STUB_LOCKED=1, STUB_DEVICES (count), STUB_KEYLINE (the app's key line),
# STUB_EXTRA (one more app line), STUB_PEM (the exported certificate). Every call is logged to $STUB_DIR/calls.
cat >"$d/bin/adb" <<'STUB'
#!/usr/bin/env bash
echo "$*" >>"$STUB_DIR/calls"
case "$1" in
  devices)
    echo "List of devices attached"
    for ((i = 1; i <= ${STUB_DEVICES:-1}; i++)); do printf 'SERIAL%s\tdevice\n' "$i"; done
    exit 0 ;;
  install) exit 0 ;;
  logcat)
    echo "12-19 10:00:01.000  1  2 I Companion: ${STUB_KEYLINE:-link: key level=strongbox gen_ms=100 unlocked_required=true}"
    echo "12-19 10:00:01.100  1  2 I Companion: link: cert exported"
    [[ -n "${STUB_EXTRA:-}" ]] && echo "12-19 10:00:01.200  1  2 I Companion: $STUB_EXTRA"
    exit 0 ;;
  exec-out) cat "$STUB_PEM"; exit 0 ;;
  shell) shift ;;
  *) exit 0 ;;
esac
case "$*" in
  "dumpsys window")
    echo "  mCurrentFocus=Window{1 u0 ${STUB_FRONT:-com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity}}"
    [[ "${STUB_LOCKED:-0}" == 1 ]] && echo "    isKeyguardShowing=true" || echo "    isKeyguardShowing=false" ;;
  "pm path"*) echo "package:/data/app/x/base.apk" ;;
  date*) echo "12-19 10:00:00.000000" ;;
esac
exit 0
STUB
chmod +x "$d/bin/adb"

run() { # <expected exit> <name> <args…>; env passes through
  local want="$1" name="$2"; shift 2
  rm -f "$d/calls" "$d/stamp"
  PATH="$d/bin:$PATH" STUB_DIR="$d" APK="$d/app.apk" STAMP="$d/stamp" STUB_PEM="${STUB_PEM:-$d/p256.pem}" \
    bash "$drv" "$@" >"$d/out" 2>&1
  local got=$?
  if [[ "$got" == "$want" ]]; then echo "ok   - $name"; pass=$((pass + 1)); else
    echo "FAIL - $name (want exit $want, got $got)"; sed -n 's/^/       /;1,15p' "$d/out"; failn=$((failn + 1)); fi
}
ok() { if [[ "$2" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1"; failn=$((failn + 1)); fi; }
no_launch() { if grep -E 'install|am start' "$d/calls" >/dev/null 2>&1; then return 1; fi; return 0; }

# 1. usage
run 2 "usage: no mode → exit 2"
[[ ! -s "$d/calls" ]]; ok "usage: no adb call" $?
run 2 "usage: unknown mode → exit 2" bogus "$d/o"
[[ ! -s "$d/calls" ]]; ok "usage: unknown mode, no adb call" $?
# 2. Claudesk's own ports
for p in 47823 47824; do
  PORT=$p run 2 "PORT=$p refused → exit 2" tailnet "$d/o"
  [[ ! -s "$d/calls" ]]; ok "PORT=$p: no adb call" $?
done
# 3. two phones
STUB_DEVICES=2 run 2 "two phones without ANDROID_SERIAL → exit 2" export "$d/o"
no_launch; ok "two phones: no install, no intent" $?
# 4. locked
STUB_LOCKED=1 run 5 "locked phone → exit 5" export "$d/o"
no_launch; ok "locked phone: no install, no intent" $?
# 5. the release app in front
STUB_FRONT="com.claudesk.companion/com.claudesk.companion.MainActivity" run 5 "release app in front → exit 5" export "$d/o"
no_launch; ok "release app in front: no install, no intent" $?
grep -F 'operator may be using it' "$d/out" >/dev/null; ok "release app in front: the refusal says why" $?
# 6. export
run 0 "export: StrongBox, unlocked-required, P-256 → exit 0" export "$d/o"
grep -F 'am start' "$d/calls" >"$d/starts" 2>/dev/null
[[ -s "$d/starts" ]] && ! grep -vF -- '--ez hidDisconnect true' "$d/starts" >/dev/null
ok "export: every app start carries --ez hidDisconnect true" $?
if grep -E 'shell input' "$d/calls" >/dev/null; then false; else true; fi; ok "export: no adb shell input" $?
STUB_KEYLINE="link: key level=tee gen_ms=100 unlocked_required=true" run 1 "export: a TEE key → exit 1" export "$d/o"
STUB_KEYLINE="link: key level=strongbox gen_ms=100 unlocked_required=false" run 1 "export: no unlocked requirement → exit 1" export "$d/o"
STUB_PEM="$d/rsa.pem" run 1 "export: an RSA certificate → exit 1" export "$d/o"
# 7. hygiene
STUB_EXTRA="link: connecting to 100.64.0.7:47830" run 6 "export: an address in a link line → exit 6 (hygiene)" export "$d/o"
STUB_EXTRA="link: pin $(printf 'ab%.0s' $(seq 1 32))" run 6 "export: a fingerprint in a link line → exit 6 (hygiene)" export "$d/o"
# 9. HidService only against the fake Mac, in dry run (P4 F9b: idle's fgs pass)
drv="$here/drive-link.sh"
starts="$(grep -F 'hidDisconnect false' "$drv" | grep -v '^[[:space:]]*#' || true)"
[[ -n "$starts" ]] && ! grep -vE 'fakePairedMac 00:00:00:00:00:01 .*hidDryRun true' <<<"$starts" >/dev/null
ok "static: every hidDisconnect false start also sets the fake Mac and the dry run" $?
grep -E "hidDisconnect true --es fakePairedMac '' --ez hidDryRun false" "$drv" >/dev/null
ok "static: the fgs pass clears the fake Mac and the dry run (with the HID service stopped)" $?
if grep -E 'hidConnect true' "$drv" >/dev/null; then false; else true; fi
ok "static: the driver never asks for hidConnect (a connect to the remembered, real Mac)" $?
# 11. (M5 WP5 Phase 1 F9b) `all` runs `strip` last: its final state (not paired) deletes the phone's link key, and every
#     stand-in pins the certificate exported at the start, so a mode after it is refused (pair_again) on every run.
allmodes="$(grep -E '^[[:space:]]*all\) for f in ' "$drv" | sed -E 's/.*for f in ([^;]*);.*/\1/')"
[[ -n "$allmodes" && "${allmodes##* }" == strip ]]; ok "static: all runs strip last (got: ${allmodes##* })" $?
for m in many reset slow; do grep -E " $m( |$)" <<<"$allmodes" >/dev/null; ok "static: all includes $m" $?; done
# M5 WP6 Phase 4: both and lan-learn run the stand-in with Claudesk's one-connection rule, so a phone that races two
# legs again shows up as a replaced connection / a flapping link instead of passing against a lenient stand-in.
for m in both lan_learn; do
  body="$(sed -n "/^mode_${m}() {/,/^}/p" "$drv")"
  grep -F -- '--one-connection' <<<"$body" >/dev/null; ok "static: $m runs the stand-in with --one-connection" $?
done
grep -F "! grep -F 'link: connecting leg=tailnet'" <<<"$(sed -n '/^mode_both() {/,/^}/p' "$drv")" >/dev/null; ok "static: both fails on any tailnet attempt beside the Wi-Fi one" $?
# M5 WP7: strip deletes the link key, so it (and all) needs the operator's OK; the real pairing is set aside and put back.
for m in strip all; do
  run 2 "$m without ALLOW_REPAIR → exit 2" "$m" "$d/o"
  [[ ! -s "$d/calls" ]]; ok "… before any adb call" $?
done
save_at="$(grep -nE '^link_pins_save ' "$drv" | cut -d: -f1)"; seed_at="$(grep -nE '^  seed "' "$drv" | sed -n 1p | cut -d: -f1)"
[[ -n "$save_at" && -n "$seed_at" && "$save_at" -lt "$seed_at" ]] && grep -F 'link_pins_restore app_am --ez hidDisconnect true' "$drv" >/dev/null
ok "static: the real pairing is saved before the first seed and restored at exit" $?
# slow (M5 WP6) asks the debug app for kind focus-ws1x3: the app must still offer it, three requests back to back.
dbg="$here/../../app/src/debug/java/com/claudesk/companion/CompanionDebugExtras.kt"
grep -F -- '--es linkRequest focus-ws1x3' "$drv" >/dev/null && grep -E '"focus-ws1x3" -> repeat\(3\)' "$dbg" >/dev/null
ok "static: slow's focus-ws1x3 request kind exists in the debug app (three back to back)" $?
grep -E -- '--fault slow=4' "$drv" >/dev/null; ok "static: slow runs the stand-in 4 s per answer (3 queued > the phone's 10 s per-send clock)" $?
# 10. no input of any kind (P5.3: the strip is read, never tapped)
if grep -v '^[[:space:]]*#' "$drv" | grep -E '(^|[^a-zA-Z_])input[[:space:]]+(tap|swipe|text|keyevent|motionevent|press|roll|draganddrop|keycombination)' >/dev/null; then false; else true; fi
ok "static: the driver sends no adb input (taps, keys, text, touch streams)" $?
grep -E -- '--es uiMode \$1' "$drv" >/dev/null; ok "static: the screen modes pick the mode with the uiMode extra" $?

echo "test-drive-link (m5wp4): $pass passed, $failn failed"
[[ $failn -eq 0 ]]
