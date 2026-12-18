#!/usr/bin/env bash
# Self-test for probes/m5wp1/drive-link.sh against a stub `adb` and `ipconfig` (no phone, no network):
# the real tls-echo.py listener runs on 127.0.0.1 with real certificates. It pins:
#   1. a normal run: 4 cells summarised, exit 0, the listener on one address and gone afterwards;
#   2. the positive control: with no granted cell connecting, exit 1 and NO denied cell is run;
#   3. the grant state found at the start is restored on exit (denied -> revoke last; granted -> grant last);
#   4. a locked phone aborts (exit 5) before any install or intent;
#   5. an address in the probe's lines fails the hygiene check (exit 6);
#   6. `scanner` mode: available → exit 0, missing → installed → exit 0, failed → exit 1; no listener, no grant change.
# Exit 0 = all cases pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
pass=0 failn=0
d="$(mktemp -d "${TMPDIR:-/tmp}/drive-link-test.XXXXXX")"
cleanup() { pkill -f "$d/" 2>/dev/null; rm -rf "$d"; }
trap cleanup EXIT
mkdir -p "$d/bin"
printf 'apk' >"$d/app.apk"
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -keyout "$d/phone.key" -out "$d/phone.pem" \
  -days 1 -subj "/CN=phone" >/dev/null 2>&1

cat >"$d/bin/ipconfig" <<'STUB'
#!/usr/bin/env bash
echo 127.0.0.1
STUB

# STUB_MODE = ok | nocontrol | leak; STUB_LOCKED=1; the grant lives in $STUB_DIR/grant (true|false).
cat >"$d/bin/adb" <<'STUB'
#!/usr/bin/env bash
echo "$*" >>"$STUB_DIR/calls"
T=9999999999999
[[ "$1" == shell ]] || exit 0
shift
case "$*" in
  "dumpsys window")
    echo "  mCurrentFocus=Window{1 u0 com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity}"
    [[ "${STUB_LOCKED:-0}" == 1 ]] && echo "    isKeyguardShowing=true" || echo "    isKeyguardShowing=false" ;;
  "dumpsys package"*) echo "      android.permission.ACCESS_LOCAL_NETWORK: granted=$(cat "$STUB_DIR/grant")" ;;
  "pm path"*) echo "package:/data/app/x/base.apk" ;;
  "pm grant"*) echo true >"$STUB_DIR/grant" ;;
  "pm revoke"*) echo false >"$STUB_DIR/grant" ;;
  date*) echo "12-18 10:00:00.000000" ;;
  "run-as "*" cat files/probe.log") cat "$STUB_DIR/plog" 2>/dev/null ;;
  "run-as "*" cat files/link-probe-"*) cat "$STUB_DIR/phone.pem" ;;
  "am start"*)
    run="" probe="" ks="" leg="" n=1
    while [[ $# -gt 0 ]]; do
      case "$1" in
        run|probe|ks|leg) ;;
      esac
      if [[ "$1" == --es || "$1" == --ei ]]; then
        case "$2" in run) run="$3" ;; probe) probe="$3" ;; ks) ks="$3" ;; leg) leg="$3" ;; n) n="$3" ;; esac
        shift 3; continue
      fi
      shift
    done
    [[ -z "$probe" ]] && exit 0
    echo "$T PROBE intent run=$run probe=$probe" >>"$STUB_DIR/plog"
    case "$probe" in
      key) echo "$T PROBE key run=$run ks=$ks ok=true level=$ks gen_ms=1 sign_ms=1" >>"$STUB_DIR/plog" ;;
      export) echo "$T PROBE export run=$run ks=$ks ok=true level=$ks" >>"$STUB_DIR/plog" ;;
      scanner-module)
        if [[ "$STUB_MODE" == scanfail ]]; then
          echo "$T PROBE scanner run=$run module=failed phase=check err=ApiException" >>"$STUB_DIR/plog"
        elif [[ "$STUB_MODE" == scanmissing ]]; then
          echo "$T PROBE scanner run=$run module=missing ms=5" >>"$STUB_DIR/plog"
          echo "$T PROBE scanner run=$run install_state=4 ms=900" >>"$STUB_DIR/plog"
          echo "$T PROBE scanner run=$run module=installed ms=901" >>"$STUB_DIR/plog"
        else
          echo "$T PROBE scanner run=$run module=available ms=46" >>"$STUB_DIR/plog"
        fi ;;
      connect)
        g="$(cat "$STUB_DIR/grant")"; perm=denied; [[ "$g" == true ]] && perm=granted
        ok=false; [[ "$STUB_MODE" != nocontrol && "$perm" == granted ]] && ok=true
        c=0
        for ((i = 1; i <= n; i++)); do
          extra=""; [[ "$STUB_MODE" == leak && $i == 1 ]] && extra=" host=10.1.2.3"
          echo "$T PROBE connect run=$run leg=$leg perm=$perm net=wifi ks=$ks i=$i ok=$ok phase=done tcp_ms=1 tls_ms=2 rtt_ms=3 err=null errno=null$extra" >>"$STUB_DIR/plog"
          [[ "$ok" == true ]] && c=$((c + 1))
        done
        echo "$T PROBE connect run=$run leg=$leg perm=$perm net=wifi ks=$ks done=$n ok_count=$c" >>"$STUB_DIR/plog" ;;
    esac ;;
esac
exit 0
STUB
chmod +x "$d/bin/adb" "$d/bin/ipconfig"
cp "$d/phone.pem" "$d/phone.pem.src"

srun() { # <stub mode> → exit code of `drive-link.sh scanner`; output in $d/out
  rm -f "$d/plog" "$d/calls"; : >"$d/calls"; echo false >"$d/grant"; rm -rf "$d/out-dir"; mkdir -p "$d/out-dir"
  STUB_MODE="$1" STUB_DIR="$d" PATH="$d/bin:$PATH" APK="$d/app.apk" START_WAIT=2 INSTALL_TIMEOUT=5 SCANNER_WAIT=5 \
    bash "$here/drive-link.sh" scanner "$d/out-dir" >"$d/out" 2>&1
}
run() { # <mode> <initial grant> [locked] → exit code; output in $d/out
  rm -f "$d/plog" "$d/calls"; : >"$d/calls"
  echo "$2" >"$d/grant"
  rm -rf "$d/out-dir"
  STUB_MODE="$1" STUB_LOCKED="${3:-0}" STUB_DIR="$d" PATH="$d/bin:$PATH" APK="$d/app.apk" N=2 TIMEOUT_MS=500 \
    START_WAIT=2 INSTALL_TIMEOUT=5 bash "$here/drive-link.sh" wifi "$d/out-dir" >"$d/out" 2>&1
}
expect() { # <name> <condition-exit>
  if [[ "$2" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1"; sed 's/^/       /' "$d/out"; failn=$((failn + 1)); fi
}
# The installed-APK stamp lives beside the driver; keep the real one untouched.
stamp="$here/.installed-probe-apk.sha256"
saved=""; [[ -f "$stamp" ]] && saved="$(cat "$stamp")"
restore_stamp() { if [[ -n "$saved" ]]; then echo "$saved" >"$stamp"; else rm -f "$stamp"; fi; }

# 1. A normal run.
run ok false; rc=$?
[[ $rc == 0 ]]; expect "normal run exits 0 (got $rc)" $?
n="$(grep -c '^leg=wifi' "$d/out-dir/summary.txt" 2>/dev/null || true)"
[[ "$n" == 4 ]]; expect "summary has 4 cells (got $n)" $?
grep -F 'perm=granted ks=strongbox net=wifi ok=2/2' "$d/out-dir/summary.txt" >/dev/null; expect "granted cell counted 2/2" $?
grep -Fx 'LISTEN one-address' "$d/out-dir/listen-check.txt" >/dev/null; expect "listener on one address" $?
sleep 0.3
if pgrep -f "$d/out-dir/server" >/dev/null; then false; else true; fi; expect "listener gone after the run" $?
last="$(grep -E 'pm (grant|revoke)' "$d/calls" | tail -1)"
[[ "$last" == *"pm revoke"* && "$(cat "$d/grant")" == false ]]; expect "grant restored to denied" $?
grep -F 'hygiene: clean' "$d/out" >/dev/null; expect "hygiene clean" $?

# 2. The positive control fails: no denied cell may run.
run nocontrol false; rc=$?
[[ $rc == 1 ]]; expect "no granted cell connected → exit 1 (got $rc)" $?
grep -F "no granted cell connected" "$d/out" >/dev/null; expect "the abort names the failed control" $?
denied_runs="$(grep -c 'PROBE intent run=[0-9]*-wifi-denied' "$d/plog" || true)"
[[ "$denied_runs" == 0 ]]; expect "no denied cell run without a control (ran $denied_runs)" $?

# 3. Granted at the start → granted at the end.
run ok true; rc=$?
last="$(grep -E 'pm (grant|revoke)' "$d/calls" | tail -1)"
[[ $rc == 0 && "$last" == *"pm grant"* && "$(cat "$d/grant")" == true ]]; expect "grant restored to granted" $?

# 4. A locked phone: no install, no intent.
run ok false 1; rc=$?
[[ $rc == 5 ]]; expect "locked phone → exit 5 (got $rc)" $?
if grep -E '^install|am start' "$d/calls" >/dev/null; then false; else true; fi; expect "nothing installed or started while locked" $?

# 5. An address in a probe line.
run leak false; rc=$?
[[ $rc == 6 ]]; expect "an address in probe.log → exit 6 (got $rc)" $?
if grep -E '([0-9]{1,3}\.){3}[0-9]{1,3}' "$d/out" >/dev/null; then false; else true; fi; expect "the hygiene report doesn't print the address" $?

# 6. Scanner mode.
srun ok; rc=$?
[[ $rc == 0 ]] && grep -F 'module=available' "$d/out-dir/probe.log" >/dev/null; expect "scanner: module available → exit 0, saved (got $rc)" $?
if grep -E 'pm (grant|revoke)' "$d/calls" >/dev/null || pgrep -f "$d/out-dir/server" >/dev/null; then false; else true; fi
expect "scanner: no grant change, no listener" $?
srun scanmissing; rc=$?
[[ $rc == 0 ]] && grep -F 'module=installed' "$d/out-dir/probe.log" >/dev/null; expect "scanner: missing → installed → exit 0 (got $rc)" $?
srun scanfail; rc=$?
[[ $rc == 1 ]]; expect "scanner: module failed → exit 1 (got $rc)" $?

restore_stamp
echo "test-drive-link: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
