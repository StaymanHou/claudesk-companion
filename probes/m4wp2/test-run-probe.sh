#!/usr/bin/env bash
# Self-test for probes/m4wp2/run-probe.sh against a stub `adb` (no device), pinning the two
# 2026-12-13 incidents:
#   1. an `adb install` stuck on Play Protect's dialog → exit 3 within the timeout, naming the dialog;
#   2. a probe that never logs its start line → exit 4 fast, naming what's in front;
# plus: an unchanged APK is not re-installed, and a normal run exits 0 and saves only this run's lines.
# Exit 0 = all cases pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
pass=0 failn=0
d="$(mktemp -d "${TMPDIR:-/tmp}/run-probe-test.XXXXXX")"
trap 'rm -rf "$d"' EXIT
mkdir -p "$d/bin" "$d/results"
printf 'apk' >"$d/app.apk"

# The stub: STUB_MODE = protect | nostart | ok. Every call is appended to $d/calls.
cat >"$d/bin/adb" <<'STUB'
#!/usr/bin/env bash
echo "$*" >>"$STUB_DIR/calls"
case "$1" in
  install) [[ "$STUB_MODE" == protect ]] && sleep 30; exit 0 ;;
  push) exit 0 ;;
  shell)
    shift; cmd="$*"
    case "$cmd" in
      *"dumpsys window"*)
        if [[ "$STUB_MODE" == protect ]]; then
          echo "  mCurrentFocus=Window{1 u0 com.android.vending/com.google.android.finsky.protectdialogs.activity.PlayProtectDialogsActivity}"
        else
          echo "  mCurrentFocus=Window{1 u0 com.android.settings/com.android.settings.SubSettings}"
        fi ;;
      "pm path"*) [[ "$STUB_MODE" == protect ]] || echo "package:/data/app/x/base.apk" ;;
      *"cat files/probe.log"*)
        if [[ "$STUB_MODE" == ok ]]; then
          echo "1000 PROBE dictate network=old-run done=1/1"
          echo "9999999999999 PROBE dictate network=t start=1-1"
          echo "9999999999999 PROBE dictate network=t recognizer=ondevice idx=1 err=none text=hello"
          echo "9999999999999 PROBE dictate network=t done=1/1"
        elif [[ "$STUB_MODE" == dl ]]; then
          echo "9999999999999 PROBE speech-download lang=cmn-Hans-CN result=start"
          echo "9999999999999 PROBE speech-download lang=cmn-Hans-CN result=progress pct=50"
          echo "9999999999999 PROBE speech-download lang=cmn-Hans-CN result=success ms=1234"
        fi ;;
    esac
    exit 0 ;;
esac
exit 0
STUB
chmod +x "$d/bin/adb"

run() { # <mode> → exit code; output in $d/out
  : >"$d/calls"
  STUB_MODE="$1" STUB_DIR="$d" PATH="$d/bin:$PATH" APK="$d/app.apk" RESULTS_DIR="$d/results" STAMP="$d/stamp" \
    INSTALL_TIMEOUT=2 START_WAIT=1 bash "$here/run-probe.sh" dictate t ondevice true false false p 1 1 >"$d/out" 2>&1
}
expect() { # <name> <condition-exit>
  if [[ "$2" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1"; sed 's/^/       /' "$d/out"; failn=$((failn + 1)); fi
}

start=$(date +%s); run protect; rc=$?; took=$(($(date +%s) - start))
[[ $rc == 3 ]]; expect "install stuck on Play Protect → exit 3" $?
grep -q "Play Protect is asking on the phone" "$d/out" && grep -q "Don't send" "$d/out"; expect "the abort names the dialog and the tap" $?
((took < 15)); expect "aborts within the install timeout, not after the run (${took}s)" $?
[[ ! -f "$d/stamp" ]]; expect "a blocked install leaves no stamp" $?

rm -f "$d/stamp"; run nostart; rc=$?
[[ $rc == 4 ]]; expect "probe never logs its start line → exit 4" $?
grep -q "never started 't' (front: com.android.settings/com.android.settings.SubSettings)" "$d/out"; expect "the abort names what's in front" $?
[[ -f "$d/stamp" ]]; expect "a finished install writes the stamp" $?

run ok; rc=$?
[[ $rc == 0 ]]; expect "normal run → exit 0" $?
! grep -q '^install' "$d/calls"; expect "unchanged APK (stamp matches, package present) → no reinstall" $?
grep -q 'network=t recognizer=ondevice idx=1' "$d/results/t.log" && ! grep -q 'old-run' "$d/results/t.log"; expect "saves this run's lines only" $?

printf 'apk2' >"$d/app.apk"; run ok
grep -q '^install' "$d/calls"; expect "changed APK → reinstalled" $?

# M4 WP9: formatting defaults to off and passes FORMATTING through to the probe's intent.
run ok
grep -q -- '--es formatting off' "$d/calls"; expect "formatting off by default" $?
: >"$d/calls"
STUB_MODE=ok STUB_DIR="$d" PATH="$d/bin:$PATH" APK="$d/app.apk" RESULTS_DIR="$d/results" STAMP="$d/stamp" \
  INSTALL_TIMEOUT=2 START_WAIT=1 FORMATTING=quality bash "$here/run-probe.sh" dictate t ondevice true false false p 1 1 >"$d/out" 2>&1
grep -q -- '--es formatting quality' "$d/calls"; expect "FORMATTING=quality reaches the probe intent" $?

# M5 WP1: LANG_TAG (default en-US) reaches every probe intent; `download` waits for its result line.
run ok
grep -q -- '--es lang en-US' "$d/calls"; expect "lang en-US by default" $?
lrun() { # <mode> <LANG_TAG> <args…>
  local m="$1" l="$2"; shift 2; : >"$d/calls"
  STUB_MODE="$m" STUB_DIR="$d" PATH="$d/bin:$PATH" APK="$d/app.apk" RESULTS_DIR="$d/results" STAMP="$d/stamp" \
    INSTALL_TIMEOUT=2 START_WAIT=1 DOWNLOAD_WAIT=6 LANG_TAG="$l" bash "$here/run-probe.sh" "$@" >"$d/out" 2>&1
}
lrun ok cmn-Hans-CN dictate t ondevice true false true z 1 1
grep -q -- '--es probe dictate .*--es lang cmn-Hans-CN' "$d/calls"; expect "LANG_TAG=cmn-Hans-CN reaches the dictate intent" $?
lrun ok cmn-Hans-CN caps
grep -q -- '--es probe caps --es lang cmn-Hans-CN' "$d/calls" && [[ -f "$d/results/caps-cmn-Hans-CN.log" ]]; expect "caps with LANG_TAG: the tag reaches the intent, saved as caps-<tag>.log" $?
lrun dl cmn-Hans-CN download; rc=$?
[[ $rc == 0 ]] && grep -q 'result=success ms=1234' "$d/results/download-cmn-Hans-CN.log" && grep -q -- '--es probe download --es lang cmn-Hans-CN' "$d/calls"
expect "download: the tag reaches the intent, exit 0 on its result line, saved as download-<tag>.log" $?
start=$(date +%s); lrun nostart cmn-Hans-CN download; rc=$?; took=$(($(date +%s) - start))
[[ $rc == 4 ]] && grep -q "never started the download" "$d/out" && ((took < 15)); expect "download that never starts → exit 4 fast (${took}s)" $?

echo "test-run-probe: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
