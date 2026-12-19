#!/usr/bin/env bash
# M5 WP1: drives the link probe (the `probe` build, com.claudesk.companion.probe) against tls-echo.py.
#
# ARCHIVED at M5 WP4 Phase 3 (2026-12-19): the probe build type and app/src/probe/ were removed when the product took
# INTERNET, so this driver has no APK to install. Kept as the WP1 record (verdicts: probes.md §M5 WP1) with its
# self-test (stubbed adb, still in the guard suite). To run it again: `git checkout 9ab054a -- app/src/probe`, restore
# the `probe` build type and `probeImplementation` line in app/build.gradle.kts from that commit, `assembleProbe`.
# The link core's own driver is probes/m5wp4/drive-link.sh.
#
#   bash probes/m5wp1/drive-link.sh wifi <out>      # listener on the Mac's LAN address only
#   bash probes/m5wp1/drive-link.sh tailnet <out>   # listener on the Mac's tailnet address only
#   bash probes/m5wp1/drive-link.sh scanner <out>   # Google's code scanner module: available, or install it (no scan)
#   bash probes/m5wp1/drive-link.sh discover <out>  # Bonjour: the Mac advertises _claudesk-link._tcp (dns-sd -R, a
#                                                   # placeholder instance name) for a listener on its Wi-Fi address;
#                                                   # the probe discovers, resolves and connects (leg=bonjour), granted
#                                                   # then denied
#   bash probes/m5wp1/drive-link.sh scan <out>      # OPERATOR: writes <out>/qr.png (a dummy payload), opens the phone's
#                                                   # scanner and waits SCAN_WAIT (180 s) for the operator to scan it
#     env (tailnet): MOBILE_DATA=off turns the phone's mobile data off for the run (`svc data`); at exit it is turned
#                    back on unless it was exactly 0 before (an unknown reading, e.g. empty or null, restores on)
#     env: N=5 (connects per cell), TIMEOUT_MS=5000, CELLS="granted:strongbox granted:tee denied:strongbox denied:tee"
#
# Each run: install the probe APK if it changed (Play Protect timeout as M4 WP2), (re)generate both client
# keys, export their public certificates, start the listener bound to ONE address with those certificates
# pinned, then run the cells {ACCESS_LOCAL_NETWORK granted, denied} x {StrongBox, TEE}. The granted cells run
# first: they are the positive control, per key store: a denied cell runs only if the granted cell of the same
# key store connected in this run (else it is skipped and the run exits 1). The grant state found at the start
# is restored on exit. The saved probe.log keeps this run's lines by their run id (never by clock).
#
# Safety: no `adb shell input` (the probe is driven by intents only), no Mac focus, no typing. Addresses, the
# port and the server pin go to the phone as intent extras and are never printed or logged; results carry the
# leg name, counts and timings only. Raw results: <out>/ (keep it under the gitignored probes/m5wp1/run-*/).
# Exit: 0 done, 1 positive control failed, 2 usage/setup, 3 install blocked, 4 probe never answered,
# 5 phone locked, 6 hygiene check failed (an address or fingerprint in the logs).
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=../lib-link-hygiene.sh
. "$here/../lib-link-hygiene.sh"
root="$(cd "$here/../.." && pwd)"
pkg=com.claudesk.companion.probe
act="$pkg/com.claudesk.companion.linkprobe.LinkProbeActivity"
apk="${APK:-$root/app/build/outputs/apk/probe/app-probe.apk}"
perm=android.permission.ACCESS_LOCAL_NETWORK
N="${N:-5}"
TIMEOUT_MS="${TIMEOUT_MS:-5000}"
CELLS="${CELLS:-granted:strongbox granted:tee denied:strongbox denied:tee}"
INSTALL_TIMEOUT="${INSTALL_TIMEOUT:-45}"
START_WAIT="${START_WAIT:-20}"

mode="${1:-}"; out="${2:-}"
case "$mode" in wifi | tailnet | scanner | discover | scan) ;; *) mode="" ;; esac
[[ -n "$mode" && -n "$out" ]] || { echo "usage: $0 wifi|tailnet|scanner|discover|scan <out>" >&2; exit 2; }
SCANNER_WAIT="${SCANNER_WAIT:-300}"
SCAN_WAIT="${SCAN_WAIT:-180}"
DCELLS="${DCELLS:-granted denied}"
MOBILE_DATA="${MOBILE_DATA:-}"
mkdir -p "$out"

ash() { adb shell "$@" </dev/null; }

front() {
  local w c
  w="$(ash dumpsys window)"
  c="$(grep -m1 mCurrentFocus <<<"$w" | grep -m1 -oE '[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+')" || true
  echo "${c:-unknown}"
}

install_if_changed() {
  local stamp="$here/.installed-probe-apk.sha256" sum
  sum="$(shasum -a 256 "$apk" | cut -d' ' -f1)"
  if [[ -f "$stamp" && "$(cat "$stamp")" == "$sum" && "$(ash pm path "$pkg")" == *package:* ]]; then return 0; fi
  adb install -r "$apk" >/dev/null 2>&1 &
  local pid=$! t=0
  while kill -0 "$pid" 2>/dev/null; do
    if ((t >= INSTALL_TIMEOUT)); then
      local f; f="$(front)"
      kill "$pid" 2>/dev/null
      if [[ "$f" == *PlayProtect* || "$f" == com.android.vending/* ]]; then
        echo "ABORT: Play Protect is asking on the phone ('Send app for a security check?'). Ask the operator to tap 'Don't send', then re-run." >&2
      else
        echo "ABORT: adb install still running after ${INSTALL_TIMEOUT}s (front: $f)" >&2
      fi
      exit 3
    fi
    sleep 2; t=$((t + 2))
  done
  wait "$pid" || { echo "ABORT: adb install failed" >&2; exit 3; }
  echo "$sum" >"$stamp"
}

plog() { ash run-as "$pkg" cat files/probe.log 2>/dev/null || true; }

# This run's probe.log lines (by run id, `run=<base>-…`), timestamp column dropped. Not by clock: the phone's
# clock can lag the Mac's (M5 WP1 review).
run_lines() { plog | awk -v r="run=$1-" 'index($0, " " r) { sub(/^[0-9]+ /, ""); print }'; }

# Waits for a probe.log line matching $1 (extended regex), up to $2 seconds; prints the last match.
wait_line() {
  local pat="$1" limit="$2" t=0 log m
  while ((t < limit)); do
    log="$(plog)"
    m="$(grep -E "$pat" <<<"$log" | tail -1)" || true
    if [[ -n "$m" ]]; then echo "$m"; return 0; fi
    sleep 1; t=$((t + 1))
  done
  return 1
}

# CLEAR_TOP|SINGLE_TOP: reaches onNewIntent if the probe is already in front (CLAUDE.md: am start gotchas).
probe_am() { ash am start -f 0x24000000 -n "$act" "$@" >/dev/null 2>&1; }

# Sends one command; retries once if its intent line never shows (the first intent after an install can be swallowed).
probe_cmd() {
  local run="$1"; shift
  probe_am --es run "$run" "$@"
  if ! wait_line "PROBE intent run=$run probe=" "$START_WAIT" >/dev/null; then
    probe_am --es run "$run" "$@"
    wait_line "PROBE intent run=$run probe=" "$START_WAIT" >/dev/null || { echo "ABORT: the probe never took '$run' (front: $(front))" >&2; exit 4; }
  fi
}

# --- preflight ---
[[ -f "$apk" ]] || { echo "build the probe APK first: zsh -lc './gradlew assembleProbe'" >&2; exit 2; }
kg="$(ash dumpsys window)"
grep -E 'isKeyguardShowing=true|mDreamingLockscreen=true' >/dev/null <<<"$kg" && { echo "ABORT: the phone is locked; ask the operator to unlock it" >&2; exit 5; }
front0="$(front)"
echo "front before the run: $front0"

if [[ "$mode" == scanner ]]; then
  install_if_changed
  base="$(date +%s)"
  probe_cmd "$base-scanner" --es probe scanner-module
  line="$(wait_line "PROBE scanner run=$base-scanner module=(available|installed|failed)" "$SCANNER_WAIT")" || {
    echo "ABORT: no scanner module result after ${SCANNER_WAIT}s" >&2; exit 4; }
  run_lines "$base" >"$out/probe.log"
  grep -E 'PROBE scanner ' "$out/probe.log"
  if [[ "$front0" == *[Ll]auncher* ]]; then ash am start -a android.intent.action.MAIN -c android.intent.category.HOME >/dev/null 2>&1 || true; fi
  grep -F 'module=failed' >/dev/null <<<"$line" && exit 1
  exit 0
fi

if [[ "$mode" == scan ]]; then
  install_if_changed
  # A dummy payload of the pairing QR's rough size; nothing secret. CoreImage writes the PNG, no app opens.
  payload="companion-probe-qr-test-$(date +%s)-0123456789abcdef0123456789abcdef0123456789abcdef"
  swift - "$payload" "$out/qr.png" >/dev/null 2>&1 <<'SWIFT' || { echo "ABORT: couldn't render the QR" >&2; exit 2; }
import CoreImage
import AppKit
let a = CommandLine.arguments
let f = CIFilter(name: "CIQRCodeGenerator")!
f.setValue(a[1].data(using: .utf8), forKey: "inputMessage")
f.setValue("M", forKey: "inputCorrectionLevel")
let code = f.outputImage!.transformed(by: CGAffineTransform(scaleX: 12, y: 12))
// A 4-module white quiet zone around the code: scanners need it.
let m: CGFloat = 48
let moved = code.transformed(by: CGAffineTransform(translationX: m, y: m))
let page = CIImage(color: .white).cropped(to: CGRect(x: 0, y: 0, width: code.extent.width + 2 * m, height: code.extent.height + 2 * m))
let img = moved.composited(over: page)
let rep = NSBitmapImageRep(ciImage: img)
try! rep.representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: a[2]))
SWIFT
  echo "QR written: $out/qr.png (${#payload}-char dummy payload). Open it on any screen, then scan it with the phone."
  base="$(date +%s)"
  probe_cmd "$base-scan" --es probe scan
  line="$(wait_line "PROBE scan run=$base-scan (ok|reason|err)=" "$SCAN_WAIT")" || { echo "no scan result after ${SCAN_WAIT}s" >&2; exit 1; }
  line="$(grep -E "PROBE scan run=$base-scan .*ok=" <<<"$(plog)" | tail -1)"
  run_lines "$base" >"$out/probe.log"
  grep -E 'PROBE scan ' "$out/probe.log"
  len="$(sed -nE 's/.* len=([0-9]+).*/\1/p' <<<"$line")"
  if [[ "$line" == *ok=true* && "$len" == "${#payload}" ]]; then echo "scan: payload length matches"; exit 0; fi
  echo "scan: no match (expected len ${#payload})" >&2
  exit 1
fi

if [[ "$mode" == wifi || "$mode" == discover ]]; then
  # The Mac's Wi-Fi device (the leg under test), not whichever interface is first: on the hotspot only Wi-Fi
  # moves. MAC_IF overrides.
  wifi_if="${MAC_IF:-$(networksetup -listallhardwareports 2>/dev/null | awk '/Hardware Port: Wi-Fi/ { getline; print $2; exit }')}"
  addr="$(ipconfig getifaddr "${wifi_if:-en1}" 2>/dev/null || true)"
else
  ts=/Applications/Tailscale.app/Contents/MacOS/Tailscale
  addr="$({ [[ -x "$ts" ]] && "$ts" ip -4; } 2>/dev/null || tailscale ip -4 2>/dev/null || true)"
  addr="$(head -1 <<<"$addr")"
fi
[[ -n "$addr" ]] || { echo "ABORT: no $mode address on the Mac" >&2; exit 2; }
port=$((20000 + RANDOM % 20000))

install_if_changed
dumped="$(ash dumpsys package "$pkg")"
was_granted=false
grep -E "$perm: granted=true" >/dev/null <<<"$dumped" && was_granted=true

lpid="" dpid="" data_off=0 data_was=""
if [[ "$mode" == tailnet && "$MOBILE_DATA" == off ]]; then
  data_was="$(ash settings get global mobile_data | tr -d '\r')"
  ash svc data disable
  data_off=1
  case "$data_was" in
    0) echo "mobile data: off for this run (it was off; stays off at exit)" ;;
    1) echo "mobile data: off for this run (was on; restored at exit)" ;;
    *) echo "mobile data: off for this run (was unknown, restoring on at exit)" ;;
  esac
fi
cleanup() {
  [[ -n "$lpid" ]] && kill "$lpid" 2>/dev/null
  [[ -n "$dpid" ]] && kill "$dpid" 2>/dev/null
  # Back on unless it was exactly 0 before: a phone-wide setting is never left off on an unknown reading.
  [[ $data_off -eq 1 && "$data_was" != 0 ]] && ash svc data enable
  if $was_granted; then ash pm grant "$pkg" "$perm" 2>/dev/null; else ash pm revoke "$pkg" "$perm" 2>/dev/null; fi
}
trap cleanup EXIT

base="$(date +%s)"
mark="$(ash "date +'%m-%d %H:%M:%S.%N'" | cut -c1-18)"

# --- client keys + certificates ---
for ks in strongbox tee; do
  probe_cmd "$base-key-$ks" --es probe key --es ks "$ks"
  line="$(wait_line "PROBE key run=$base-key-$ks " 60)" || { echo "ABORT: key $ks never finished" >&2; exit 4; }
  echo "$line"
  probe_cmd "$base-exp-$ks" --es probe export --es ks "$ks"
  wait_line "PROBE export run=$base-exp-$ks " 30 >/dev/null || { echo "ABORT: export $ks never finished" >&2; exit 4; }
  pem="$(ash run-as "$pkg" cat "files/link-probe-$ks.pem")"
  grep -F 'BEGIN CERTIFICATE' >/dev/null <<<"$pem" || { echo "ABORT: no certificate exported for $ks" >&2; exit 4; }
  printf '%s\n' "$pem" >"$out/phone-$ks.pem"
done

# --- the listener, on one address ---
rm -f "$out/ready"
python3 -I "$here/tls-echo.py" --bind "$addr" --port "$port" --dir "$out/server" \
  --client-pem "$out/phone-strongbox.pem" --client-pem "$out/phone-tee.pem" --ready-file "$out/ready" \
  >"$out/listener.out" 2>&1 &
lpid=$!
for _ in $(seq 1 50); do [[ -f "$out/ready" ]] && break; sleep 0.1; done
[[ -f "$out/ready" ]] || { echo "ABORT: listener didn't start"; cat "$out/listener.out"; exit 2; }
lsof -nP -a -p "$lpid" -iTCP -sTCP:LISTEN 2>/dev/null | awk 'NR>1 { sub(/:[0-9]+$/, "", $9); print ($9 ~ /^\*/ ? "LISTEN wildcard" : "LISTEN one-address") }' >"$out/listen-check.txt"
pin="$(cat "$out/server/server.sha256")"

control_ok=0
if [[ "$mode" == discover ]]; then
  # The advertisement names a placeholder instance; the SRV target is the Mac's own .local host, as any Bonjour
  # service. Its output (which names the host) is discarded.
  dns-sd -R companion-probe _claudesk-link._tcp local "$port" >/dev/null 2>&1 &
  dpid=$!
  sleep 2
  for p in $DCELLS; do
    if [[ "$p" == denied && $control_ok -eq 0 ]]; then
      echo "ABORT: discovery never connected with the grant, so a denied run can't be read as a block" >&2
      break
    fi
    if [[ "$p" == granted ]]; then ash pm grant "$pkg" "$perm"; else ash pm revoke "$pkg" "$perm"; fi
    run="$base-discover-$p"
    probe_cmd "$run" --es probe discover --ez connect true --es ks strongbox --es pin "$pin" --ei n 3 --ei timeoutMs 15000
    d="$(wait_line "PROBE discover run=$run .*ok=" 40)" || { echo "ABORT: discover $p never finished" >&2; exit 4; }
    echo "discover $p: $(sed -E 's/.*(ok=[a-z]+).*(found=[0-9]+).*(resolve_ms=[0-9a-z]+).*(err=[A-Za-z0-9_-]+).*/\1 \2 \3 \4/' <<<"$d")"
    if [[ "$d" == *ok=true* ]]; then
      c="$(wait_line "PROBE connect run=$run .*done=" 60)" || { echo "ABORT: connect after discover never finished" >&2; exit 4; }
      okc="$(sed -nE 's/.*ok_count=([0-9]+).*/\1/p' <<<"$c")"
      echo "  connect to the resolved service: ok $okc/3"
      [[ "$p" == granted && "${okc:-0}" -gt 0 ]] && control_ok=1
    fi
  done
  CELLS=""
fi

# --- the cells ---
# The positive control is per key store: `ctl` lists the stores whose granted cell connected in this run.
ctl=" " skipped=0
for cell in $CELLS; do
  p="${cell%%:*}"; ks="${cell##*:}"
  if [[ "$p" == denied && "$ctl" != *" $ks "* ]]; then
    if [[ "$ctl" == " " ]]; then
      echo "ABORT: no granted cell connected, so a denied cell's failure can't be read as a block" >&2
      skipped=1; break
    fi
    echo "SKIP: denied:$ks — granted:$ks didn't connect, so its failure couldn't be read as a block" >&2
    skipped=1; continue
  fi
  if [[ "$p" == granted ]]; then ash pm grant "$pkg" "$perm"; else ash pm revoke "$pkg" "$perm"; fi
  run="$base-$mode-$p-$ks"
  probe_cmd "$run" --es probe connect --es ks "$ks" --es host "$addr" --ei port "$port" --es pin "$pin" \
    --es leg "$mode" --ei n "$N" --ei timeoutMs "$TIMEOUT_MS"
  limit=$((N * TIMEOUT_MS * 3 / 1000 + 30))
  done_line="$(wait_line "PROBE connect run=$run .*done=" "$limit")" || { echo "ABORT: cell $cell never finished" >&2; exit 4; }
  okc="$(sed -nE 's/.*ok_count=([0-9]+).*/\1/p' <<<"$done_line")"
  echo "cell $mode $p $ks: ok $okc/$N"
  [[ "$p" == granted && "${okc:-0}" -gt 0 ]] && ctl="$ctl$ks " && control_ok=1
done
[[ $skipped -eq 1 ]] && control_ok=0

# --- save + hygiene ---
run_lines "$base" >"$out/probe.log"
adb logcat -d -s 'Companion:*' -T "$mark" >"$out/logcat.txt" 2>/dev/null </dev/null || true
cp "$out/listener.out" "$out/listener.log" 2>/dev/null || true
python3 -I - "$out/probe.log" >"$out/summary.txt" <<'PY'
import re, statistics, sys
cells = {}
for line in open(sys.argv[1]):
    if not line.startswith("PROBE connect") or " i=" not in line:
        continue
    f = dict(kv.split("=", 1) for kv in line.split()[2:] if "=" in kv)
    key = (f["leg"], f["perm"], f["ks"], f["net"])
    cells.setdefault(key, []).append(f)
for (leg, perm, ks, net), rows in cells.items():
    ok = [r for r in rows if r["ok"] == "true"]
    def med(k):
        v = [int(r[k]) for r in ok if r.get(k, "null") != "null"]
        return statistics.median(v) if v else "-"
    fails = sorted({f'{r["phase"]}/{r["err"]}/{r["errno"]}' for r in rows if r["ok"] != "true"})
    print(f"leg={leg} perm={perm} ks={ks} net={net} ok={len(ok)}/{len(rows)} tcp_ms={med('tcp_ms')} tls_ms={med('tls_ms')} rtt_ms={med('rtt_ms')} fails={','.join(fails) or '-'}")
for line in open(sys.argv[1]):
    if line.startswith("PROBE key") or (line.startswith("PROBE discover") and " ok=" in line):
        print(line.strip())
PY
cat "$out/summary.txt"
cat "$out/listen-check.txt"

hyg=0
# Required files must exist and hold something (a never-written log isn't clean); logcat may be quiet.
link_hygiene "$out/probe.log" "$out/listener.log" "$out/summary.txt" --allow-empty "$out/logcat.txt" || hyg=1
# Exactly one listening socket, on one named address: an empty or missing check is a failure, not a pass.
lc="$(cat "$out/listen-check.txt" 2>/dev/null || true)"
if [[ "$lc" != "LISTEN one-address" ]]; then
  echo "HYGIENE: the listener check didn't find exactly one socket on one address ($(grep -c . <<<"$lc") line(s))" >&2; hyg=1
fi
[[ $hyg -eq 0 ]] && echo "hygiene: clean"

# Leave the probe's screen if the run started from the home screen; otherwise say what was in front.
if [[ "$front0" == *[Ll]auncher* ]]; then
  ash am start -a android.intent.action.MAIN -c android.intent.category.HOME >/dev/null 2>&1 || true
else
  echo "note: $front0 was in front before the run; the probe's screen is still up"
fi

[[ $hyg -ne 0 ]] && exit 6
[[ $control_ok -eq 1 ]] || exit 1
exit 0
