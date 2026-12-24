#!/usr/bin/env bash
# Self-test for probes/m5wp3/fake-claudesk.py, entirely on 127.0.0.1 with link-client.py (no phone, no network, no
# Mac input). It pins, for protocol v1 as Claudesk adopted it (M21):
#   1. a wildcard, empty or host-name --bind, or no --port, exits 2 and listens on nothing;
#   2. the handshake: no certificate, an unpinned P-256 one, a pinned RSA one (skipped as a pin) and a TLS 1.2-only
#      client are refused; a pinned P-256 client gets hello → workspaces → focus; the listener is on one address;
#   3. hello's fields (protocol 1, identity, lan only with --lan), the workspaces items' fields, focus;
#   4. every error code the requests can earn, the size limits (keys 64 / token 8 / 16 KiB of bytes), scroll clamped
#      to ±500, malformed lines, the 64 KiB line limit;
#   5. the key target (focus_workspace → terminal, deliver_text → prompt, also for a background workspace) and
#      arrival-order results;
#   6. ping/pong; a silent client dropped after --ping-timeout; an answering one kept;
#   7. the fixture timeline (open, reorder, rename, close, awaiting_input, Claudesk not in front, Restore leaving
#      and rejoining, a restart renumbering the ids from ws-1 so a kept id names another workspace);
#   8. faults: drop-after, no-pong, version, reject, rotate-key, reset-before-hello, slow (M5 WP6), remote-session (M6 WP2); --one-connection
#      (Claudesk's one live connection per phone, M5 WP6); slot null from
#      the 10th tile;
#   9. unpair: answered, closed, the pin removed and the server key replaced;
#  10. the logs (stdout + requests.jsonl) carry no address, fingerprint or delivered text (lib-link-hygiene);
#  11. pairing (Claudesk §D): the QR (PNG decodes to payload.uri, mode 600; v, ts, lan only with --lan, fp, a
#      26-char Crockford code), never on stdout; the right code + Confirm pins the phone and the same connection
#      carries on (hello, workspaces, focus); a wrong code spends it and closes with no result; a non-pair first
#      message or no pair in time closes; an expired code and a declined Confirm → pairing_declined; the Confirm by
#      a stdin line (no label in the log); a new pairing replaces the old pin and drops the old phone; `pair` on a
#      paired connection → not_in_pairing_mode; an RSA certificate is refused in pairing mode; --qr-terminal draws
#      the code as blocks, never as text; --lan-only (M5 WP6) writes a Wi-Fi-only QR (lan=, no ts=) that pairs, with
#      hello.lan = the bound address, and refuses a second --bind, a --lan or no --pair.
#  12. robustness (M5 WP4 Phase 1): a malformed picker action of any shape → bad_request and the connection lives on;
#      a handler bug → internal (type only in the log); hello → workspaces → focus first on 50 connects during a
#      broadcasting timeline; link-client's reconnect keeps per-connection reader state; two --bind listeners (one
#      key, listener=1|2 in the log) and their refusals; a main-thread failure prints the type only; start() retries a
#      taken port and names a server that never comes up.
#  13. the app's golden request lines (app/src/test/resources/link/phone-requests.jsonl, which LinkProtocolTest
#      byte-compares the encoder against) are each answered ok:true, so the two can't drift apart (M5 WP4 Phase 2).
# Exit 0 = all cases pass. KEEP=1 keeps the temp dir (servers, client outputs) for a failing case's post-mortem.
# SC2319: `[[ … ]]; check "…" $?` passes the test's own result on purpose. SC2154: pid_<name>/port_<name> are
# set by start() through eval. SC2030/SC2031: section 12 runs start() in a subshell on purpose, so its expected
# "never became ready" FAIL doesn't count against the suite.
# shellcheck disable=SC2319,SC2154,SC2030,SC2031
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=../lib-link-hygiene.sh
. "$here/../lib-link-hygiene.sh"
srv="$here/fake-claudesk.py"
cli="$here/link-client.py"
d="$(mktemp -d "${TMPDIR:-/tmp}/fake-claudesk-test.XXXXXX")"
pids=()
cleanup() { for p in "${pids[@]:-}"; do [[ -n "$p" ]] && kill "$p" 2>/dev/null; done; rm -rf "$d"; }
trap cleanup EXIT; [[ -n "${KEEP:-}" ]] && trap - EXIT
pass=0 failn=0
ok() { echo "ok   - $1"; pass=$((pass + 1)); }
bad() { echo "FAIL - $1"; [[ -n "${2:-}" && -f "$2" ]] && sed -n 's/^/       /;1,30p' "$2"
  # The server's side too: a client that only saw `closed reason=eof` can't say why (the pairing flake, 2026-12-24).
  [[ -n "${last_srv:-}" && -f "$d/$last_srv.server.log" ]] && tail -6 "$d/$last_srv.server.log" | sed "s/^/       server $last_srv: /"
  failn=$((failn + 1)); }
check() { if [[ "$2" == 0 ]]; then ok "$1"; else bad "$1" "${3:-}"; fi; }

mkcert() { openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -keyout "$d/$1.key" -out "$d/$1.pem" -days 1 -subj "/CN=$1" >/dev/null 2>&1; }
mkcert phone
mkcert stranger
openssl req -x509 -newkey rsa:2048 -nodes -keyout "$d/rsa.key" -out "$d/rsa.pem" -days 1 -subj "/CN=rsa" >/dev/null 2>&1

# Each group has its own range, so groups never meet. Not $RANDOM: its seed in a $(…) can repeat.
newport() { echo $((port_base + $(od -An -N2 -tu2 /dev/urandom) % 4000)); }
port_base=20000
# start <name> <args…>: starts a server with its run dir $d/<name> on 127.0.0.1, waits until ready; sets $port,
# pid_<name>, port_<name>. If the server dies or isn't ready in 4 s (a taken port, most likely) it retries once on
# another port; if that fails too it records a FAIL ("server never became ready") and returns 1, so a broken start
# is named where it happens instead of as unrelated failures further down. force_port=<p> pins the first try.
start() {
  local name="$1"; shift
  local try pid ready
  last_srv="$name"
  mkdir -p "$d/$name/pins"
  for try in 1 2; do
    if [[ $try == 1 && -n "${force_port:-}" ]]; then port="$force_port"; else port="$(newport)"; fi
    rm -f "$d/$name.ready"
    python3 -I "$srv" --bind 127.0.0.1 --port "$port" --dir "$d/$name" --ready-file "$d/$name.ready" "$@" \
      >>"$d/$name.server.log" 2>&1 &
    pid=$!
    pids+=("$pid")
    ready=0
    for _ in $(seq 1 80); do
      [[ -f "$d/$name.ready" ]] && { ready=1; break; }
      kill -0 "$pid" 2>/dev/null || break
      sleep 0.05
    done
    rm -f "$d/$name.ready"
    if [[ $ready == 1 ]]; then
      eval "pid_$name=$pid"
      eval "port_$name=$port"
      return 0
    fi
    kill "$pid" 2>/dev/null
    echo "start $name: not ready on try $try, retrying on another port" >>"$d/$name.server.log"
  done
  bad "start $name: server never became ready" "$d/$name.server.log"
  return 1
}
# client <name> <out> [client args…] < script — uses the server's current pin unless --pin-file is given.
client() {
  local name="$1" out="$2"; shift 2
  local p; eval "p=\${port_$name:-1}"  # a server whose start failed: port 1 refuses, and its cases fail visibly
  local pf="$d/$name/server.sha256"
  python3 -I "$cli" --port "$p" --pin-file "$pf" "$@" >"$d/$out" 2>&1
}
# until_out <file> <text>: wait (up to 10 s) for a background client's line, instead of guessing with a sleep.
until_out() { local _; for _ in $(seq 1 200); do grep -F "$2" "$d/$1" >/dev/null 2>&1 && return 0; sleep 0.05; done; return 1; }
phone=(--cert "$d/phone.pem" --key "$d/phone.key")

group_core() {
# ---------- 1. bind refusals ----------
p="$(newport)"
for b in 0.0.0.0 :: "" "*" localhost; do
  python3 -I "$srv" --bind "$b" --port "$p" --dir "$d/refuse" >/dev/null 2>&1
  rc=$?; [[ $rc == 2 ]]; check "bind '$b' refused (exit $rc)" $?
done
python3 -I "$srv" --port "$p" --dir "$d/refuse" >/dev/null 2>&1; rc=$?
[[ $rc == 2 ]]; check "no --bind refused (exit $rc)" $?
python3 -I "$srv" --bind 127.0.0.1 --dir "$d/refuse" >"$d/noport.out" 2>&1; rc=$?
[[ $rc == 2 ]] && grep -F 'give --port' "$d/noport.out" >/dev/null; check "no --port refused (exit $rc)" $?
[[ -z "$(lsof -nP -iTCP:"$p" -sTCP:LISTEN 2>/dev/null || true)" ]]; check "nothing listening after the refusals" $?

# ---------- 2. handshake ----------
mkdir -p "$d/a/pins"
cp "$d/phone.pem" "$d/a/pins/phone.pem"
cp "$d/rsa.pem" "$d/a/pins/rsa.pem"
start a --fixture "$here/fixtures/static.json"
listen="$(lsof -nP -a -p "$pid_a" -iTCP -sTCP:LISTEN 2>/dev/null | awk 'NR>1 {print $9}')"
[[ "$listen" == "127.0.0.1:$port_a" ]]; check "listening on 127.0.0.1 only" $?
grep -F 'pin skipped reason=not_p256_certificate' "$d/a.server.log" >/dev/null && grep -F 'pins=1' "$d/a.server.log" >/dev/null
check "a pinned RSA certificate is skipped (pins=1)" $?
echo "expect hello" | client a no-cert.out; rc=$?
[[ $rc == 3 ]] && grep -E '^refused' "$d/no-cert.out" >/dev/null; check "no client certificate → refused, no hello (exit $rc)" $? "$d/no-cert.out"
echo "expect hello" | client a stranger.out --cert "$d/stranger.pem" --key "$d/stranger.key"; rc=$?
[[ $rc == 3 ]]; check "unpinned P-256 certificate → refused (exit $rc)" $? "$d/stranger.out"
echo "expect hello" | client a rsa.out --cert "$d/rsa.pem" --key "$d/rsa.key"; rc=$?
[[ $rc == 3 ]]; check "RSA certificate (even in the pins dir) → refused (exit $rc)" $? "$d/rsa.out"
echo "expect hello" | client a tls12.out "${phone[@]}" --tls12; rc=$?
[[ $rc == 3 ]]; check "TLS 1.2-only client → refused (exit $rc)" $? "$d/tls12.out"
echo "0000000000000000000000000000000000000000000000000000000000000000" >"$d/wrong.sha256"
echo "expect hello" | python3 -I "$cli" --port "$port_a" --pin-file "$d/wrong.sha256" "${phone[@]}" >"$d/wrongpin.out" 2>&1; rc=$?
[[ $rc == 4 ]]; check "the client refuses a server whose pin doesn't match (exit $rc)" $? "$d/wrongpin.out"
nref="$(grep -c '^conn refused' "$d/a.server.log" || true)"
[[ "$nref" -ge 4 ]]; check "the stand-in logged the refusals ($nref)" $?

# ---------- 3–5. session, requests, limits, key target, order ----------
client a main.out "${phone[@]}" <<'EOF'
expect hello
expect workspaces
expect focus
req focus_workspace {"workspace_id":"ws-9"}
req focus_workspace {"workspace_id":"ws-2"}
expect focus
req keys {"workspace_id":"ws-2","keys":["down","enter"]}
req-text ws-2 a 16384
req-text ws-2 a 16385
req-text ws-2 中 5462
expect-where focus panel="prompt"
req keys {"workspace_id":"ws-2","keys":["1"]}
req-text ws-3 b 3
req keys {"workspace_id":"ws-3","keys":["A"]}
req deliver_text {"workspace_id":"ws-1","text":""}
req keys {"workspace_id":"ws-1","keys":["up","down","left","right","enter","esc","tab","backspace","yes"]}
req keys {"workspace_id":"ws-1","keys":["abcdefghi"]}
req keys {"workspace_id":"ws-1","keys":["1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1","1"]}
req keys {"workspace_id":"ws-1","keys":[]}
req run_command {"workspace_id":"ws-1","command":"session_restore"}
req run_command {"workspace_id":"ws-2","command":"session_restore"}
req run_command {"workspace_id":"ws-3","command":"clear"}
req run_command {"workspace_id":"ws-1","command":"reboot"}
req scroll {"workspace_id":"ws-1","panel":"left","lines":900}
req scroll {"workspace_id":"ws-1","panel":"middle","lines":3}
req send_prompt {"workspace_id":"ws-2"}
req activate
req picker {"action":"down"}
req new_workspace
expect-where focus panel="picker"
req picker {"action":"down"}
req picker {"action":"cancel"}
req launch_rockets {}
send this is not json
send {"type":"keys","workspace_id":"ws-1","keys":["1"]}
expect result
pipeline 2 {"type":"deliver_text","workspace_id":"ws-1","text":"hello"} {"type":"keys","workspace_id":"ws-1","keys":["1"]}
send {"type":"ping","req_id":"p1"}
expect pong
EOF
rc=$?
[[ $rc == 0 ]]; check "main session script ran (exit $rc)" $? "$d/main.out"
m="$d/main.out"
got() { grep -F -- "$1" "$m" >/dev/null; }
got 'got hello {"claudesk_version":"0.0.0-stand-in","identity":"dev","protocol":1,"type":"hello"}'
check "hello: protocol 1, identity dev, no lan without --lan" $? "$m"
got '"items":[{"agent":"claude","commands":["clear","session_restore"],"display_state":"idle","name":"alpha","remote":false,"slot":1,"workspace_id":"ws-1"}'
check "workspaces items carry slot, workspace_id, name, display_state, remote, agent, commands" $? "$m"
got '{"agent":"agy","commands":[],"display_state":"idle","name":"gamma","remote":true,"slot":3,"workspace_id":"ws-3"}'
check "an agy workspace with commands []" $? "$m"
got 'got focus {"claudesk_active":true,"panel":"terminal","type":"focus","workspace_id":"ws-1"}'
check "focus: center stage, panel terminal, Claudesk in front" $? "$m"
expect_seq() { # <name> <expected result lines in order>
  local name="$1"; shift
  local actual; actual="$(grep -E '^result ' "$m")"
  local want; want="$(printf '%s\n' "$@")"
  [[ "$actual" == "$want" ]]; check "$name" $? "$m"
}
expect_seq "every request's result in order (codes as adopted)" \
  "result focus_workspace ok=false code=unknown_workspace" \
  "result focus_workspace ok=true" \
  "result keys ok=true" \
  "result deliver_text ok=true" \
  "result deliver_text ok=false code=too_large" \
  "result deliver_text ok=false code=too_large" \
  "result keys ok=true" \
  "result deliver_text ok=true" \
  "result keys ok=true" \
  "result deliver_text ok=true" \
  "result keys ok=true" \
  "result keys ok=false code=too_large" \
  "result keys ok=false code=too_large" \
  "result keys ok=false code=bad_request" \
  "result run_command ok=true" \
  "result run_command ok=false code=surface_absent" \
  "result run_command ok=false code=surface_absent" \
  "result run_command ok=false code=bad_request" \
  "result scroll ok=true" \
  "result scroll ok=false code=bad_request" \
  "result send_prompt ok=true" \
  "result activate ok=true" \
  "result picker ok=false code=surface_absent" \
  "result new_workspace ok=true" \
  "result picker ok=true" \
  "result picker ok=true" \
  "result launch_rockets ok=false code=bad_request"
got 'got focus {"claudesk_active":true,"panel":"picker","type":"focus","workspace_id":"ws-2"}'
check "new_workspace opens the picker: focus.panel = picker" $? "$m"
got 'got focus {"claudesk_active":true,"panel":"prompt","type":"focus","workspace_id":"ws-2"}'
check "deliver_text to the center stage: focus.panel = prompt" $? "$m"
got 'order deliver_text,keys'; check "back-to-back deliver_text then keys: results in arrival order" $? "$m"
got 'got pong {"req_id":"p1","type":"pong"}'; check "ping → pong with its req_id" $? "$m"
rl="$d/a/requests.jsonl"
jq_line() { python3 -I -c 'import json,sys
want=json.loads(sys.argv[2])
for l in open(sys.argv[1]):
    r=json.loads(l)
    if all(r.get(k)==v for k,v in want.items()): sys.exit(0)
sys.exit(1)' "$rl" "$1"; }
jq_line '{"type":"keys","ws":"ws-2","target":"terminal","n":2}'; check "keys after focus_workspace → target terminal" $?
jq_line '{"type":"keys","ws":"ws-2","target":"prompt","n":1}'; check "keys after deliver_text → target prompt" $?
jq_line '{"type":"keys","ws":"ws-3","target":"prompt"}'; check "a background workspace's key target follows deliver_text too" $?
# M5 WP6: the keys themselves are logged (named keys and single characters as is), a longer token by its length only.
jq_line '{"type":"keys","ws":"ws-2","keys":["down","enter"]}'; check "keys: the named keys logged as sent" $?
jq_line '{"type":"keys","ws":"ws-3","keys":["A"]}'; check "keys: a one-character token logged as is" $?
jq_line '{"type":"keys","keys":["up","down","left","right","enter","esc","tab","backspace","<3>"]}'; check "keys: a longer token (yes) logged by its length only" $?
jq_line '{"type":"deliver_text","text_bytes":16386,"ok":false,"code":"too_large"}'; check "16 386 bytes (中 × 5462) → too_large, counted in bytes" $?
jq_line '{"type":"deliver_text","text_bytes":16384,"ok":true}'; check "16 384 bytes → ok" $?
jq_line '{"type":"deliver_text","text_bytes":16385,"ok":false,"code":"too_large"}'; check "16 385 bytes (one over) → too_large" $?
jq_line '{"type":"deliver_text","text_bytes":0,"ok":true}'; check "empty deliver_text → ok (no-op)" $?
jq_line '{"type":"scroll","lines":500,"clamped":true,"ok":true}'; check "scroll 900 → clamped to 500" $?
jq_line '{"type":null,"ok":false,"code":"bad_request"}'; check "a line that isn't JSON → bad_request" $?
jq_line '{"type":"keys","req_id":null,"ok":false,"code":"bad_request"}'; check "a request without req_id → bad_request" $?
grep -F '"text"' "$rl" >/dev/null; [[ $? == 1 ]]; check "requests.jsonl never holds delivered text" $?

# 64 KiB line limit.
printf 'expect hello\nsendbytes 70000\nexpect-close 5\n' | client a long.out "${phone[@]}"; rc=$?
[[ $rc == 0 ]] && grep -F 'conn closed reason=line_too_long' "$d/a.server.log" >/dev/null
check "a line over 64 KiB closes the connection (exit $rc)" $? "$d/long.out"

# ---------- 9. unpair ----------
old_pin="$(cat "$d/a/server.sha256")"
cp "$d/a/server.sha256" "$d/a-old.sha256"
printf 'expect hello\nreq unpair\nexpect-close 3\n' | client a unpair.out "${phone[@]}"; rc=$?
[[ $rc == 0 ]] && grep -F 'result unpair ok=true' "$d/unpair.out" >/dev/null; check "unpair → result ok, then closed (exit $rc)" $? "$d/unpair.out"
sleep 0.3
[[ ! -f "$d/a/pins/phone.pem" && "$(cat "$d/a/server.sha256")" != "$old_pin" ]]; check "unpair removed the pin and replaced the server key" $?
echo "expect hello" | client a after-unpair.out "${phone[@]}"; rc=$?
[[ $rc == 3 ]]; check "the unpaired phone is refused on the next connect (exit $rc)" $? "$d/after-unpair.out"
}

group_time() {
# ---------- 6. heartbeat ----------
mkdir -p "$d/hb/pins"; cp "$d/phone.pem" "$d/hb/pins/"
start hb --fixture "$here/fixtures/static.json" --ping-interval 1 --ping-timeout 2
printf 'expect hello\nexpect ping 3\nexpect-close 6\n' | client hb silent.out "${phone[@]}" --no-auto-pong; rc=$?
secs="$(sed -nE 's/^closed after=([0-9.]+).*/\1/p' "$d/silent.out")"
[[ $rc == 0 ]] && awk -v s="${secs:-99}" 'BEGIN { exit !(s >= 1.5 && s <= 4.5) }' && grep -F 'reason=silent' "$d/hb.server.log" >/dev/null
check "a silent client is dropped after --ping-timeout (closed after ${secs:-?}s)" $? "$d/silent.out"
printf 'expect hello\nwait 4\nsend {"type":"ping","req_id":"k"}\nexpect pong 2\n' | client hb kept.out "${phone[@]}"; rc=$?
[[ $rc == 0 ]]; check "a client that answers pings is kept past the timeout (exit $rc)" $? "$d/kept.out"

# ---------- 7. timeline ----------
mkdir -p "$d/day/pins"; cp "$d/phone.pem" "$d/day/pins/"
start day --fixture "$here/fixtures/day.json"
client day day.out "${phone[@]}" <<'EOF'
expect hello
expect workspaces
expect focus
expect workspaces 3
expect workspaces 3
expect workspaces 3
expect workspaces 3
expect status 3
expect-where focus claudesk_active=false
expect workspaces 3
expect workspaces 3
expect-close 3
reconnect
expect hello
expect workspaces
req focus_workspace {"workspace_id":"ws-4"}
req focus_workspace {"workspace_id":"ws-1"}
EOF
rc=$?
[[ $rc == 0 ]]; check "the day timeline played to the restart and the client reconnected (exit $rc)" $? "$d/day.out"
wsl() { sed -n "${1}p" <(grep '^got workspaces ' "$d/day.out"); }
names() { python3 -I -c 'import json,sys; m=json.loads(sys.argv[1].split(" ",2)[2]); print(",".join(i["name"]+"="+i["workspace_id"] for i in m["items"]))' "$1"; }
[[ "$(names "$(wsl 2)")" == "alpha=ws-1,beta=ws-2,gamma=ws-3,delta=ws-4" ]]; check "open: delta joins as ws-4" $? "$d/day.out"
[[ "$(names "$(wsl 3)")" == "beta=ws-2,alpha=ws-1,delta=ws-4,gamma=ws-3" ]]; check "reorder keeps ids, changes slots" $? "$d/day.out"
[[ "$(names "$(wsl 4)")" == "beta=ws-2,alpha=ws-1,delta-2=ws-4,gamma=ws-3" ]]; check "rename keeps the id" $? "$d/day.out"
[[ "$(names "$(wsl 5)")" == "beta=ws-2,alpha=ws-1,delta-2=ws-4" ]]; check "close removes the workspace" $? "$d/day.out"
grep -F 'got status {"display_state":"awaiting_input","type":"status","workspace_id":"ws-2"}' "$d/day.out" >/dev/null
check "a verify-human pause arrives as status awaiting_input" $? "$d/day.out"
grep -F '"claudesk_active":false' "$d/day.out" >/dev/null; check "Claudesk not in front: focus.claudesk_active false" $? "$d/day.out"
grep -F '"commands":["clear"],"display_state":"idle","name":"alpha"' <<<"$(wsl 6)" >/dev/null && \
  grep -F '"commands":["clear","session_restore"],"display_state":"idle","name":"alpha"' <<<"$(wsl 7)" >/dev/null
check "Restore leaves alpha's commands, then rejoins" $? "$d/day.out"
[[ "$(names "$(wsl 8)")" == "delta-2=ws-1,alpha=ws-2,beta=ws-3" ]]
check "after a restart the ids restart at ws-1 in another order (ws-1 now names another workspace)" $? "$d/day.out"
grep -F 'conn closed reason=claudesk_restart' "$d/day.server.log" >/dev/null
check "the restart dropped the connection" $?
[[ "$(grep -E '^result focus_workspace' "$d/day.out")" == "$(printf 'result focus_workspace ok=false code=unknown_workspace\nresult focus_workspace ok=true')" ]]
check "after the restart the kept id ws-4 → unknown_workspace, and ws-1 (now another workspace) is accepted" $? "$d/day.out"
}

group_faults() {
# ---------- 8. faults ----------
mkdir -p "$d/f1/pins"; cp "$d/phone.pem" "$d/f1/pins/"
start f1 --fixture "$here/fixtures/static.json" --fault drop-after=2 --fault version=2 --fault reject=keys:timeout --lan 192.0.2.7:47830
client f1 f1.out "${phone[@]}" <<'EOF'
expect hello
req keys {"workspace_id":"ws-1","keys":["1"]}
req activate
expect-close 3
EOF
rc=$?
[[ $rc == 0 ]]; check "fault run completed (exit $rc)" $? "$d/f1.out"
grep -F '"protocol":2' "$d/f1.out" >/dev/null; check "--fault version=2 → hello.protocol 2" $? "$d/f1.out"
grep -F '"lan":"192.0.2.7:47830"' "$d/f1.out" >/dev/null; check "--lan → hello.lan" $? "$d/f1.out"
grep -F 'result keys ok=false code=timeout' "$d/f1.out" >/dev/null; check "--fault reject=keys:timeout → keys answered timeout" $? "$d/f1.out"
grep -F 'reason=fault_drop_after lines=2' "$d/f1.server.log" >/dev/null; check "--fault drop-after=2 → closed after 2 lines" $? "$d/f1.out"
mkdir -p "$d/f2/pins"; cp "$d/phone.pem" "$d/f2/pins/"
start f2 --fixture "$here/fixtures/static.json" --fault no-pong --ping-interval 1
printf 'expect hello\nsend {"type":"ping","req_id":"x"}\nexpect pong 2\n' | client f2 f2.out "${phone[@]}" --no-auto-pong; rc=$?
[[ $rc == 5 ]] && grep -F 'timeout waiting for pong' "$d/f2.out" >/dev/null; check "--fault no-pong → no pong, no server ping (exit $rc)" $? "$d/f2.out"
# --one-connection (M5 WP6, Claudesk §B): a second authenticated connection closes the first.
mkdir -p "$d/o1/pins"; cp "$d/phone.pem" "$d/o1/pins/"
start o1 --fixture "$here/fixtures/static.json" --one-connection
printf 'expect hello\nexpect-close 8\n' | client o1 o1-first.out "${phone[@]}" &
o1pid=$!
until_out o1-first.out 'got hello'
printf 'expect hello\nwait 1\n' | client o1 o1-second.out "${phone[@]}"; rc=$?
wait "$o1pid"; rc1=$?
[[ $rc == 0 && $rc1 == 0 ]] && grep -F 'closed after=' "$d/o1-first.out" >/dev/null &&
  grep -F 'conn closed reason=replaced_by_new_connection' "$d/o1.server.log" >/dev/null
check "--one-connection → a second authenticated connection closes the first (exits $rc1/$rc)" $? "$d/o1-first.out"
# --text-out (M5 WP8): the delivered text, UTF-8, in a mode-600 file; without it, only byte counts anywhere.
mkdir -p "$d/t1/pins"; cp "$d/phone.pem" "$d/t1/pins/"
start t1 --fixture "$here/fixtures/static.json" --text-out "$d/heard.txt"
printf '%s\n' 'expect hello' 'pipeline 2 {"type":"deliver_text","workspace_id":"ws-1","text":"你好"} {"type":"deliver_text","workspace_id":"ws-1","text":" zebra"}' |
  client t1 t1.out "${phone[@]}"; rc=$?
[[ $rc == 0 && "$(cat "$d/heard.txt")" == "你好 zebra" && "$(stat -f %Lp "$d/heard.txt" 2>/dev/null || stat -c %a "$d/heard.txt")" == 600 ]] &&
  ! grep -F zebra "$d/t1.server.log" "$d/t1/requests.jsonl" >/dev/null
check "--text-out → the delivered text in a mode-600 file, never in the logs (exit $rc)" $? "$d/t1.out"
# slow (M5 WP6): requests are answered <s> late, one at a time, in arrival order (Claudesk's serial queue).
mkdir -p "$d/f5/pins"; cp "$d/phone.pem" "$d/f5/pins/"
start f5 --fixture "$here/fixtures/static.json" --fault slow=1
t0=$SECONDS
printf '%s\n' 'expect hello' \
  'pipeline 3 {"type":"activate"} {"type":"new_workspace"} {"type":"focus_workspace","workspace_id":"ws-1"}' |
  client f5 f5.out "${phone[@]}"
rc=$?; el=$((SECONDS - t0))
[[ $rc == 0 && $el -ge 3 ]] && grep -F 'order activate,new_workspace,focus_workspace' "$d/f5.out" >/dev/null
check "--fault slow=1 → 3 pipelined requests answered in order, one at a time (${el}s, exit $rc)" $? "$d/f5.out"
# scroll-room (M5 WP7): down 5 of 8 lines, down past the end (moves 3), then nothing moves; back up it does.
mkdir -p "$d/f6/pins"; cp "$d/phone.pem" "$d/f6/pins/"
start f6 --fixture "$here/fixtures/static.json" --fault scroll-room=8
sc() { printf ' {"type":"scroll","workspace_id":"ws-1","panel":"right","lines":%s}' "$1"; }
printf '%s\n' 'expect hello' "pipeline 5$(sc -1)$(sc 5)$(sc 9)$(sc 1)$(sc -2)" \
  'send {"type":"scroll","req_id":"end1","workspace_id":"ws-1","panel":"left","lines":-1}' 'expect result' | client f6 f6.out "${phone[@]}"; rc=$?
got="$(python3 -I -c 'import json,sys; print(",".join("ok" if json.loads(l)["ok"] else "end" for l in open(sys.argv[1]) if json.loads(l)["type"] == "scroll"))' "$d/f6/requests.jsonl")"
[[ $rc == 0 && "$got" == "end,ok,ok,end,ok,end" ]] && grep -F 'Nothing to scroll in that direction.' "$d/f6.out" >/dev/null
check "--fault scroll-room=8 → a scroll that moves nothing is refused in Claudesk's words ($got, exit $rc)" $? "$d/f6.out"
# remote-session (M6 WP2): the ok comes first, then the one push; waiting is refused; silent pushes nothing. Side by side.
remote_case() { # <name> <outcome[:s]> <client script lines…>
  local n="$1" o="$2"; shift 2
  mkdir -p "$d/$n/pins"; cp "$d/phone.pem" "$d/$n/pins/"
  start "$n" --fixture "$here/fixtures/companion-rc.json" --fault "remote-session=$o"
  { printf '%s\n' 'expect hello' 'req run_command {"workspace_id":"ws-1","command":"remote_session"}' "$@" |
    client "$n" "$n.out" "${phone[@]}"; echo $? >"$d/$n.rc"; } &
  rpids+=("$!")
}
rpids=()
remote_case rc_on on 'expect remote_session'
remote_case rc_slow slow:1 'expect remote_session'
remote_case rc_failed failed:0.2 'expect remote_session'
remote_case rc_late late:1.5 'expect remote_session'
remote_case rc_bad bad-id 'expect remote_session'
remote_case rc_silent silent 'expect remote_session 2'
remote_case rc_waiting waiting 'expect remote_session 1'
wait "${rpids[@]}"
for c in on:session_StandIn slow:session_StandIn late:session_StandIn bad:not/a failed:'"state":"failed"'; do
  n="rc_${c%%:*}"; want="${c#*:}"
  [[ "$(cat "$d/$n.rc")" == 0 ]] && grep -E '^result run_command ok=true' "$d/$n.out" >/dev/null &&
    grep -E '^got remote_session' "$d/$n.out" | grep -F "$want" | grep -E '"req_id": ?"[^"]+"' >/dev/null
  check "--fault remote-session: ${n#rc_} → ok, then its push, with a req_id" $? "$d/$n.out"
done
[[ "$(cat "$d/rc_silent.rc")" == 5 ]] && grep -E '^result run_command ok=true' "$d/rc_silent.out" >/dev/null
check "--fault remote-session=silent → ok, and no push" $? "$d/rc_silent.out"
[[ "$(cat "$d/rc_waiting.rc")" == 5 ]] && grep -E '^result run_command ok=false code=waiting_for_answer' "$d/rc_waiting.out" >/dev/null
check "--fault remote-session=waiting → refused with waiting_for_answer, and no push" $? "$d/rc_waiting.out"
mkdir -p "$d/rc_list/pins"; cp "$d/phone.pem" "$d/rc_list/pins/"
start rc_list --fixture "$here/fixtures/companion-rc.json" --fault remote-session=waiting,failed:0,on
rcreq='req run_command {"workspace_id":"ws-1","command":"remote_session"}'
printf '%s\n' 'expect hello' "$rcreq" "$rcreq" 'expect remote_session' "$rcreq" 'expect remote_session' "$rcreq" 'expect remote_session' |
  client rc_list rc_list.out "${phone[@]}"; rc=$?
got="$(grep -oE 'code=waiting_for_answer|"state":"[a-z]+"' "$d/rc_list.out" | tr '\n' ' ')"
[[ $rc == 0 && "$got" == 'code=waiting_for_answer "state":"failed" "state":"on" "state":"on" ' ]]
check "--fault remote-session=<list> → one outcome per request, the last repeats ($got, exit $rc)" $? "$d/rc_list.out"
echo session_FromFile1 >"$d/session-id"; mkdir -p "$d/rc_file/pins"; cp "$d/phone.pem" "$d/rc_file/pins/"
start rc_file --fixture "$here/fixtures/companion-rc.json" --session-id-file "$d/session-id"
printf '%s\n' 'expect hello' 'req run_command {"workspace_id":"ws-2","command":"remote_session"}' 'expect remote_session' |
  client rc_file rc_file.out "${phone[@]}"; rc=$?
[[ $rc == 0 ]] && grep -E '^got remote_session' "$d/rc_file.out" | grep -F 'session_FromFile1' | grep -F '"workspace_id":"ws-2"' >/dev/null &&
  ! grep -F FromFile1 "$d/rc_file/requests.jsonl" "$d/rc_file.server.log" >/dev/null
check "--session-id-file → that ID is pushed for the workspace asked about, and not logged (exit $rc)" $? "$d/rc_file.out"
python3 -I "$srv" --bind 127.0.0.1 --port "$(newport)" --dir "$d/refuse" --fault remote-session=maybe >/dev/null 2>&1; rc=$?
[[ $rc == 2 ]]; check "--fault remote-session=maybe → usage error (exit $rc)" $?
[[ -s "$d/rc_on/requests.jsonl" ]] && ! grep -hE 'cse_|not/a' "$d"/rc_*/requests.jsonl "$d"/rc_*.server.log >/dev/null
check "no session ID in the stand-in's logs" $?
# rotate-key: a phone pinned to the key from before is refused by its own pin check.
mkdir -p "$d/f3/pins"; cp "$d/phone.pem" "$d/f3/pins/"
start f3 --fixture "$here/fixtures/static.json"
cp "$d/f3/server.sha256" "$d/f3-old.sha256"
kill "$pid_f3" 2>/dev/null; sleep 0.3
start f3 --fixture "$here/fixtures/static.json" --fault rotate-key
cmp -s "$d/f3-old.sha256" "$d/f3/server.sha256"; [[ $? == 1 ]]; check "--fault rotate-key → a new server key" $?
echo "expect hello" | python3 -I "$cli" --port "$port_f3" --pin-file "$d/f3-old.sha256" "${phone[@]}" >"$d/f3.out" 2>&1; rc=$?
[[ $rc == 4 ]]; check "a phone pinned to the old key fails (pin mismatch, exit $rc)" $? "$d/f3.out"
sleep 0.3
# That client hangs up right after the handshake: the stand-in must close quietly (no traceback, no path) and serve on.
if grep -E 'Traceback|/Users/|/home/' "$d/f3.server.log" >/dev/null; then false; else true; fi
check "a client hanging up after the handshake leaves no traceback or path in the log" $? "$d/f3.server.log"
echo "expect hello" | client f3 f3-new.out "${phone[@]}"; rc=$?
[[ $rc == 0 ]]; check "the stand-in still serves after that (new-pin client connects, exit $rc)" $? "$d/f3-new.out"
# reset-before-hello (M5 WP5 Phase 1): a TCP RST right after the TLS handshake, before hello (a Claudesk dying mid-hello).
mkdir -p "$d/f4/pins"; cp "$d/phone.pem" "$d/f4/pins/"
start f4 --fixture "$here/fixtures/static.json" --fault reset-before-hello
echo "expect hello 3" | client f4 f4.out "${phone[@]}"; rc=$?
[[ $rc == 3 ]] && ! grep -F 'got hello' "$d/f4.out" >/dev/null && grep -F 'conn reset reason=fault_reset_before_hello' "$d/f4.server.log" >/dev/null
check "--fault reset-before-hello → reset after the handshake, no hello (exit $rc)" $? "$d/f4.out"
echo "expect hello 3" | client f4 f4b.out "${phone[@]}"; rc=$?
nreset="$(grep -c 'conn reset reason=fault_reset_before_hello' "$d/f4.server.log" || true)"
[[ $rc == 3 && "$nreset" == 2 ]]; check "… and it serves (and resets) the next connection too ($nreset)" $? "$d/f4.server.log"

# slot null from the 10th tile on (M5 WP5 Phase 1; Claudesk M21 WP3 as built): fixture many.json, 11 workspaces.
mkdir -p "$d/many/pins"; cp "$d/phone.pem" "$d/many/pins/"
start many --fixture "$here/fixtures/many.json"
printf 'expect hello\nexpect workspaces\n' | client many many.out "${phone[@]}"; rc=$?
slots="$(sed -n 's/^got workspaces //p' "$d/many.out" | python3 -I -c 'import json,sys; print(",".join(str(i["slot"]) for i in json.load(sys.stdin)["items"]))')"
[[ $rc == 0 && "$slots" == "1,2,3,4,5,6,7,8,9,None,None" ]]; check "workspaces slots 1–9 then null (got $slots)" $? "$d/many.out"
}

group_pairing() {
# ---------- 11. pairing ----------
qrs="$here/qr.swift"
mkcert phone2
mkcert phone3
pclient() { # <server name> <out> [cert name] < script — a pairing client using the server's payload.uri
  local name="$1" out="$2" cert="${3:-phone}"
  python3 -I "$cli" --payload "$d/$name/payload.uri" --pairing --cert "$d/$cert.pem" --key "$d/$cert.key" >"$d/$out" 2>&1
}
start p1 --fixture "$here/fixtures/static.json" --pair --confirm yes
uri="$(cat "$d/p1/payload.uri")"
[[ "$(stat -f '%Lp' "$d/p1/payload.uri")" == 600 && "$(stat -f '%Lp' "$d/p1/qr.png")" == 600 ]]
check "pairing: payload.uri and qr.png (both carry the code) are mode 600" $?
[[ "$(swift "$qrs" decode "$d/p1/qr.png" 2>/dev/null)" == "$uri" ]]; check "pairing: qr.png decodes to exactly payload.uri" $?
code="$(sed -nE 's/.*[?&]code=([0-9A-Z]+).*/\1/p' <<<"$uri")"
fp="$(sed -nE 's/.*[?&]fp=([0-9a-f]+).*/\1/p' <<<"$uri")"
[[ "$uri" == "claudesk-companion://pair?v=1&ts=127.0.0.1:$port_p1&fp=$fp&code=$code" && "$fp" == "$(cat "$d/p1/server.sha256")" ]]
check "pairing: URI = v=1, ts=<bound host:port>, fp=server.sha256, code (no lan without --lan)" $?
[[ ${#code} == 26 && "$code" =~ ^[0-9ABCDEFGHJKMNPQRSTVWXYZ]+$ ]]; check "pairing: a 26-character Crockford base32 code (128 bits)" $?
grep -F -e "$code" -e "$fp" "$d/p1.server.log" >/dev/null; [[ $? == 1 ]]; check "pairing: neither the code nor the fingerprint reaches stdout" $?
printf 'pair\nexpect hello\nexpect workspaces\nexpect focus\nreq activate\n' | pclient p1 pair-ok.out; rc=$?
[[ $rc == 0 && "$(grep -c '^result pair ok=true' "$d/pair-ok.out")" == 1 ]] && grep -F 'got focus' "$d/pair-ok.out" >/dev/null && grep -F 'result activate ok=true' "$d/pair-ok.out" >/dev/null
check "pairing: right code + Confirm → ok, then hello/workspaces/focus and requests on the same connection" $? "$d/pair-ok.out"
[[ "$(ls "$d/p1/pins" | wc -l | tr -d ' ')" == 1 ]]; check "pairing: the phone's certificate is pinned" $?
echo "expect hello" | client p1 pair-after.out "${phone[@]}"; rc=$?
[[ $rc == 0 ]]; check "pairing: the paired phone connects normally afterwards (exit $rc)" $? "$d/pair-after.out"
printf 'expect hello\nreq pair {"code":"X","phone_label":"x"}\n' | client p1 pair-again.out "${phone[@]}"
grep -F 'result pair ok=false code=not_in_pairing_mode' "$d/pair-again.out" >/dev/null; check "pairing: pair on a paired connection → not_in_pairing_mode" $? "$d/pair-again.out"
echo "expect hello" | pclient p1 pair-late.out phone2; rc=$?
[[ $rc == 3 ]]; check "pairing: once the code is spent, an unpinned phone is refused at the handshake (exit $rc)" $? "$d/pair-late.out"
kill "$pid_p1" 2>/dev/null; sleep 0.3
start p1 --fixture "$here/fixtures/static.json"
echo "expect hello" | client p1 pair-restart.out "${phone[@]}"; rc=$?
[[ $rc == 0 ]]; check "pairing: the paired phone survives a restart without --pair (its pin in pins/)" $? "$d/pair-restart.out"

# --lan-only (M5 WP6, Claudesk M21 WP5): a Wi-Fi-only QR, no ts=; it pairs on the address in lan=.
start p3 --fixture "$here/fixtures/static.json" --pair --confirm yes --lan-only
uri3="$(cat "$d/p3/payload.uri")"
[[ "$uri3" == "claudesk-companion://pair?v=1&lan=127.0.0.1:$port_p3&fp="* && "$uri3" != *"ts="* ]]
check "pairing: --lan-only → lan=<bound host:port> and no ts= in the URI" $?
printf 'pair\nexpect hello\n' | pclient p3 pair-lan-only.out phone3; rc=$?
[[ $rc == 0 ]] && grep -F 'result pair ok=true' "$d/pair-lan-only.out" >/dev/null &&
  grep -F "\"lan\":\"127.0.0.1:$port_p3\"" "$d/pair-lan-only.out" >/dev/null
check "pairing: a Wi-Fi-only code pairs, and hello.lan is the bound address (exit $rc)" $? "$d/pair-lan-only.out"
for bad in "--lan-only" "--pair --lan-only --lan 192.0.2.9:1" "--pair --lan-only --bind 127.0.0.2"; do
  # shellcheck disable=SC2086
  python3 -I "$srv" --bind 127.0.0.1 --port "$(newport)" --dir "$d/refuse-lan" $bad >/dev/null 2>&1; rc=$?
  [[ $rc == 2 ]]; check "--lan-only refuses '$bad' (exit $rc)" $?
done

start p2 --fixture "$here/fixtures/static.json" --pair --confirm yes --lan 192.0.2.8:47830
grep -F '&lan=192.0.2.8:47830&' "$d/p2/payload.uri" >/dev/null; check "pairing: --lan → lan= in the URI" $?
printf 'pair ZZZZZZZZZZZZZZZZZZZZZZZZZZ\n' | pclient p2 pair-wrong.out; rc=$?
grep -F 'closed reason=' "$d/pair-wrong.out" | grep -F '(no result)' >/dev/null && ! grep -F 'result pair' "$d/pair-wrong.out" >/dev/null
check "pairing: a wrong code closes with no result" $? "$d/pair-wrong.out"
printf 'pair\n' | pclient p2 pair-after-wrong.out
grep -E '^closed reason=TLSV1_ALERT_UNKNOWN_CA \(no result\)' "$d/pair-after-wrong.out" >/dev/null && grep -F 'conn refused reason=CERTIFICATE_VERIFY_FAILED' "$d/p2.server.log" >/dev/null
check "pairing: the wrong attempt spent the code (the right one is refused at the handshake)" $? "$d/pair-after-wrong.out"

start p3 --fixture "$here/fixtures/static.json" --pair --confirm yes --pair-wait 3  # 1 s was too short for the honest client on a busy Mac
printf 'send {"type":"activate","req_id":"a1"}\nexpect-close 3\n' | pclient p3 pair-notpair.out; rc=$?
[[ $rc == 0 ]] && grep -F 'reason=pairing_not_pair' "$d/p3.server.log" >/dev/null; check "pairing: a first message other than pair closes" $? "$d/pair-notpair.out"
printf 'expect-close 10\n' | pclient p3 pair-silent.out; rc=$?
[[ $rc == 0 ]] && grep -F 'reason=pairing_no_pair' "$d/p3.server.log" >/dev/null; check "pairing: no pair within --pair-wait closes" $? "$d/pair-silent.out"
printf 'pair\n' | python3 -I "$cli" --payload "$d/p3/payload.uri" --pairing --cert "$d/rsa.pem" --key "$d/rsa.key" >"$d/pair-rsa.out" 2>&1
grep -F 'conn refused reason=not_p256_certificate' "$d/p3.server.log" >/dev/null; check "pairing: an RSA certificate is refused in pairing mode (code still live)" $? "$d/pair-rsa.out"
printf 'pair\n' | pclient p3 pair-still.out; grep -F 'result pair ok=true' "$d/pair-still.out" >/dev/null
check "pairing: neither of those spent the code (the right one still pairs)" $? "$d/pair-still.out"

start p4 --fixture "$here/fixtures/static.json" --pair --confirm yes --code-ttl 2 --pair-wait 5
printf 'wait 2.5\npair\n' | pclient p4 pair-expired.out
grep -F 'result pair ok=false code=pairing_declined' "$d/pair-expired.out" >/dev/null; check "pairing: a code that ran out → pairing_declined" $? "$d/pair-expired.out"
echo "pair" | pclient p4 pair-after-ttl.out phone2
grep -E '^closed reason=TLSV1_ALERT_UNKNOWN_CA \(no result\)' "$d/pair-after-ttl.out" >/dev/null
check "pairing: after the code ran out an unpinned phone is refused at the handshake" $? "$d/pair-after-ttl.out"

start p5 --fixture "$here/fixtures/static.json" --pair --confirm no
printf 'pair\n' | pclient p5 pair-no.out
grep -F 'result pair ok=false code=pairing_declined' "$d/pair-no.out" >/dev/null && [[ -z "$(ls "$d/p5/pins")" ]]
check "pairing: a declined Confirm → pairing_declined, nothing pinned" $? "$d/pair-no.out"

# The Confirm from stdin: one line, and the phone's label never reaches the log.
port="$(newport)"; mkdir -p "$d/p6/pins"; eval "port_p6=$port"
{ sleep 2; echo y; } | python3 -I "$srv" --bind 127.0.0.1 --port "$port" --dir "$d/p6" --ready-file "$d/p6.ready" \
  --fixture "$here/fixtures/static.json" --pair >"$d/p6.server.log" 2>&1 &
pids+=($!)
for _ in $(seq 1 80); do [[ -f "$d/p6.ready" ]] && break; sleep 0.05; done
printf 'pair - Pixel-of-a-secret-name\nexpect hello\n' | pclient p6 pair-stdin.out
grep -F 'result pair ok=true' "$d/pair-stdin.out" >/dev/null && grep -F 'Pair this phone? (its label has 22 characters) [y/n]' "$d/p6.server.log" >/dev/null && \
  ! grep -F 'secret-name' "$d/p6.server.log" >/dev/null
check "pairing: the Confirm reads a y line from stdin; the label is counted, never printed" $? "$d/p6.server.log"

# A stdin "n" declines.
port="$(newport)"; mkdir -p "$d/p9/pins"; eval "port_p9=$port"
{ sleep 2; echo n; } | python3 -I "$srv" --bind 127.0.0.1 --port "$port" --dir "$d/p9" --ready-file "$d/p9.ready" \
  --fixture "$here/fixtures/static.json" --pair >"$d/p9.server.log" 2>&1 &
pids+=($!)
for _ in $(seq 1 80); do [[ -f "$d/p9.ready" ]] && break; sleep 0.05; done
printf 'pair\n' | pclient p9 pair-stdin-n.out
grep -F 'result pair ok=false code=pairing_declined' "$d/pair-stdin-n.out" >/dev/null && [[ -z "$(ls "$d/p9/pins")" ]]
check "pairing: a stdin n declines (pairing_declined, nothing pinned)" $? "$d/pair-stdin-n.out"

# A new pairing replaces the old pin and drops the old phone.
mkdir -p "$d/p7/pins"; cp "$d/phone.pem" "$d/p7/pins/phone.pem"
start p7 --fixture "$here/fixtures/static.json" --pair --confirm yes
printf 'expect hello\nexpect-close 10\n' | client p7 old-phone.out "${phone[@]}" &
oldc=$!
until_out old-phone.out 'got hello'
printf 'pair\nexpect hello\n' | pclient p7 new-phone.out phone3
wait "$oldc"
grep -F 'result pair ok=true' "$d/new-phone.out" >/dev/null && grep -F 'reason=replaced_by_new_pairing' "$d/p7.server.log" >/dev/null && \
  [[ ! -f "$d/p7/pins/phone.pem" && "$(ls "$d/p7/pins" | wc -l | tr -d ' ')" == 1 ]]
check "pairing: a new pairing replaces the old pin and drops the old phone's connection" $? "$d/p7.server.log"
echo "expect hello" | client p7 old-after.out "${phone[@]}"; rc=$?
[[ $rc == 3 ]]; check "pairing: the replaced phone is refused afterwards (exit $rc)" $? "$d/old-after.out"

start p8 --fixture "$here/fixtures/static.json" --pair --confirm yes --qr-terminal
c8="$(sed -nE 's/.*[?&]code=([0-9A-Z]+).*/\1/p' "$d/p8/payload.uri")"
[[ "$(grep -c '█' "$d/p8.server.log")" -ge 15 ]] && ! grep -F "$c8" "$d/p8.server.log" >/dev/null
check "pairing: --qr-terminal draws the QR as blocks, never the code as text" $? "$d/p8.server.log"
}

group_robust() {
# ---------- 12. robustness (M5 WP4 Phase 1: the WP3 review's findings) + a second listener ----------
# A malformed picker action of any shape gets bad_request at once, and the connection carries on. (A fresh server:
# section 9's unpair removed the phone's pin from server a.)
mkdir -p "$d/rb/pins"; cp "$d/phone.pem" "$d/rb/pins/phone.pem"
start rb --fixture "$here/fixtures/static.json"
client rb picker-bad.out "${phone[@]}" <<'EOF'
expect hello
req picker {"action":[]}
req picker {"action":{}}
req picker {"action":7}
send {"type":"ping"}
expect pong 2
req activate {}
EOF
[[ "$(grep -c 'result picker ok=false code=bad_request' "$d/picker-bad.out")" == 3 ]] && \
  grep -E '^got pong' "$d/picker-bad.out" >/dev/null && grep -F 'result activate ok=true' "$d/picker-bad.out" >/dev/null
check "picker: a list, an object or a number as the action → bad_request; the connection still answers a ping and a request" $? "$d/picker-bad.out"
# A handler bug (crash fault) answers internal, logs the exception type only, and the reader lives on.
start crash --fixture "$here/fixtures/static.json" --fault crash=activate
cp "$d/phone.pem" "$d/crash/pins/phone.pem"
client crash crash.out "${phone[@]}" <<'EOF'
expect hello
req activate {}
req focus_workspace {"workspace_id":"ws-1"}
EOF
grep -F 'result activate ok=false code=internal' "$d/crash.out" >/dev/null && \
  grep -F 'result focus_workspace ok=true' "$d/crash.out" >/dev/null && \
  grep -F '"exc": "RuntimeError"' "$d/crash/requests.jsonl" >/dev/null && \
  ! grep -E 'Traceback|/Users/|\.py' "$d/crash.server.log" "$d/crash/requests.jsonl" >/dev/null
check "a handler bug → internal (type only in the log, no traceback or path), the next request still answered" $? "$d/crash.server.log"
# hello is always first, even while a fast timeline broadcasts: 50 connects during ~3000 status changes.
python3 -I - "$d/race.json" <<'PY'
import json, sys
ops = [{"at_ms": 2 * i, "op": "status", "name": "alpha", "display_state": ("running", "idle")[i % 2]} for i in range(3000)]
json.dump({"workspaces": [{"name": "alpha"}, {"name": "beta"}], "timeline": ops}, open(sys.argv[1], "w"))
PY
start race --fixture "$d/race.json"
cp "$d/phone.pem" "$d/race/pins/phone.pem"
{ echo "first 3"; for _ in $(seq 1 49); do echo reconnect; echo "first 3"; done; } | client race race.out "${phone[@]}"
nfirst="$(grep -c '^first ' "$d/race.out" || true)"
nhello="$(grep -c '^first hello,workspaces,focus$' "$d/race.out" || true)"
[[ "$nfirst" == 50 && "$nhello" == 50 ]] && grep -F 'timeline op=status' "$d/race.server.log" >/dev/null
check "hello → workspaces → focus first on all 50 connects during a broadcasting timeline ($nhello/$nfirst)" $? "$d/race.out"
# reconnect on a live connection: the old reader can't close the new connection or eat its messages.
client rb reconn.out "${phone[@]}" <<'EOF'
expect hello
reconnect
expect hello
wait 1
req activate {}
EOF
grep -F 'result activate ok=true' "$d/reconn.out" >/dev/null && ! grep -F 'closed reason' "$d/reconn.out" >/dev/null
check "link-client: reconnect on a live connection keeps the new one open (per-connection reader state)" $? "$d/reconn.out"
# Two listeners (two named addresses, one key, one pin set), logged as listener=1|2, never by address.
mkdir -p "$d/two/pins"; cp "$d/phone.pem" "$d/two/pins/phone.pem"
port_two="$(newport)"
python3 -I "$srv" --bind 127.0.0.1 --bind ::1 --port "$port_two" --dir "$d/two" --ready-file "$d/two.ready" \
  --fixture "$here/fixtures/static.json" >"$d/two.server.log" 2>&1 &
pids+=($!); pid_two=$!
for _ in $(seq 1 80); do [[ -f "$d/two.ready" ]] && break; sleep 0.05; done
listen2="$(lsof -nP -a -p "$pid_two" -iTCP -sTCP:LISTEN 2>/dev/null | awk 'NR>1 {print $9}' | sort | tr '\n' ' ')"
[[ "$listen2" == "127.0.0.1:$port_two [::1]:$port_two " || "$listen2" == "[::1]:$port_two 127.0.0.1:$port_two " ]]; check "two --bind: listening on exactly those two addresses ($listen2)" $?
printf 'expect hello\nreq activate {}\n' | client two two-v4.out "${phone[@]}"
printf 'expect hello\nreq activate {}\n' | client two two-v6.out "${phone[@]}" --host ::1
grep -F 'result activate ok=true' "$d/two-v4.out" >/dev/null && grep -F 'result activate ok=true' "$d/two-v6.out" >/dev/null && \
  grep -F '"listener": 1' "$d/two/requests.jsonl" >/dev/null && grep -F '"listener": 2' "$d/two/requests.jsonl" >/dev/null && \
  grep -F 'listeners=2' "$d/two.server.log" >/dev/null && [[ "$(wc -l <"$d/two/server.sha256" | tr -d ' ')" == 1 ]]
check "two --bind: one pinned client handshakes on both, one server pin, requests logged listener=1 and =2" $? "$d/two.server.log"
p="$(newport)"
for pair in "127.0.0.1 0.0.0.0" "127.0.0.1 ::" "127.0.0.1 127.0.0.1" "127.0.0.1 localhost"; do
  read -r b1 b2 <<<"$pair"
  # timeout: a regression that serves instead of refusing must fail this case, not hang the suite (exit 124)
  timeout 10 python3 -I "$srv" --bind "$b1" --bind "$b2" --port "$p" --dir "$d/refuse2" >/dev/null 2>&1; rc=$?
  [[ $rc == 2 ]]; check "two --bind '$b1' '$b2' refused (exit $rc)" $?
done
for first in 1 2; do
  if [[ $first == 1 ]]; then b1=127.0.0.1 b2=""; else b1="" b2=127.0.0.1; fi
  timeout 10 python3 -I "$srv" --bind "$b1" --bind "$b2" --port "$p" --dir "$d/refuse2" >/dev/null 2>&1; rc=$?
  [[ $rc == 2 ]]; check "two --bind with an empty value in position $((3 - first)) refused (exit $rc)" $?
done
timeout 10 python3 -I "$srv" --bind 127.0.0.1 --bind ::1 --bind 127.0.0.2 --port "$p" --dir "$d/refuse2" >/dev/null 2>&1; rc=$?
[[ $rc == 2 ]]; check "three --bind refused (exit $rc)" $?
[[ -z "$(lsof -nP -iTCP:"$p" -sTCP:LISTEN 2>/dev/null || true)" ]]; check "nothing listening after the two-bind refusals" $?
# A main-thread failure (a fixture naming a missing workspace) prints one line, the type only: no traceback, no path.
echo '{"workspaces":[{"name":"alpha"}],"focus":{"center":"nobody"}}' >"$d/badfix.json"
timeout 10 python3 -I "$srv" --bind 127.0.0.1 --port "$(newport)" --dir "$d/badfix" --fixture "$d/badfix.json" >"$d/badfix.out" 2>&1; rc=$?
[[ $rc == 1 ]] && grep -F 'error type=KeyError' "$d/badfix.out" >/dev/null && ! grep -E 'Traceback|/' "$d/badfix.out" >/dev/null
check "a main-thread failure → exit 1, 'error type=KeyError', no traceback or path (exit $rc)" $? "$d/badfix.out"
# start(): a taken port is retried on another one; a server that never comes up is named, not silent.
bp=$((p + 1))
python3 -I -c 'import socket,sys,time; s=socket.socket(); s.bind(("127.0.0.1",int(sys.argv[1]))); s.listen(1); time.sleep(60)' \
  "$bp" >/dev/null 2>&1 &
pids+=($!); sleep 0.3
force_port=$bp start busy --fixture "$here/fixtures/static.json"; rc=$?
[[ $rc == 0 && "$port_busy" != "$bp" ]] && grep -F 'retrying on another port' "$d/busy.server.log" >/dev/null
check "start(): a taken port → retried on another, ready (rc $rc)" $? "$d/busy.server.log"
( failn=0; start never --fixture "$d/badfix.json"; echo "rc=$? failn=$failn" ) >"$d/never.out" 2>&1
grep -F 'FAIL - start never: server never became ready' "$d/never.out" >/dev/null && grep -F 'rc=1 failn=1' "$d/never.out" >/dev/null
check "start(): a server that never becomes ready → 'server never became ready', rc 1" $? "$d/never.out"

# ---------- 13. the phone's golden request lines (M5 WP4 Phase 2) ----------
# app/src/test/resources/link/phone-requests.jsonl is what LinkProtocolTest byte-compares the app's encoder against.
# Each line must still be one the stand-in (protocol v1 as Claudesk adopted it) answers ok:true, so the app's golden
# file and this oracle can't drift apart unnoticed. Order matters: new_workspace opens the picker, unpair closes.
gold="$here/../../app/src/test/resources/link/phone-requests.jsonl"
mkdir -p "$d/gold/pins"; cp "$d/phone.pem" "$d/gold/pins/phone.pem"
start gold --fixture "$here/fixtures/static.json"
ngold="$(grep -vc '^#' "$gold" || true)"
{ echo "expect hello"; grep -v '^#' "$gold" | while IFS= read -r l; do printf 'send %s\nexpect result\n' "$l"; done; } \
  | client gold gold.out "${phone[@]}"
nok="$(grep -c '^got result .*"ok":true' "$d/gold.out" || true)"
[[ "$ngold" -ge 11 && "$nok" == "$ngold" ]] && ! grep -F '"ok":false' "$d/gold.out" >/dev/null
check "the app's golden request lines ($ngold) are each answered ok:true by the stand-in ($nok)" $? "$d/gold.out"
}

# ---------- run the groups ----------
# They share only the certificates. Each runs in a subshell with its own folder and port range, stops its own servers,
# and leaves a tally and its ports; one that doesn't get that far fails the run. In series they took 54 s (2026-12-24).
run_group() { # <name> <index>
  local top="$d" p n
  d="$top/$1"; mkdir -p "$d"; cp "$top"/*.pem "$top"/*.key "$d/"
  port_base=$((20000 + $2 * 4000));
  pids=() pass=0 failn=0
  "group_$1"
  # kill + wait with stderr off: bash would otherwise print a "Terminated: 15" job notice for each helper it reaps
  for p in "${pids[@]}"; do { kill "$p" && wait "$p"; } 2>/dev/null; done
  for n in $(compgen -v port_ | grep -v '^port_base$'); do echo "${!n}"; done >"$top/$1.ports"
  echo "$pass $failn" >"$top/$1.tally"
}
GROUPS_ALL=(core time faults pairing robust)
i=0; gpids=()
for g in "${GROUPS_ALL[@]}"; do (run_group "$g" $i) >"$d/$g.txt" 2>&1 & gpids+=($!); i=$((i + 1)); done
wait "${gpids[@]}"
for g in "${GROUPS_ALL[@]}"; do
  cat "$d/$g.txt"
  if [[ -s "$d/$g.tally" ]]; then read -r p f <"$d/$g.tally"; pass=$((pass + p)) failn=$((failn + f)); else bad "group $g ran to its end"; fi
done

# ---------- 10. log hygiene ----------
printf 'expect hello\nreq deliver_text {"workspace_id":"ws-1","text":"10.1.2.3 fe80::1 host.local %s"}\n' \
  "$(printf 'ab%.0s' $(seq 1 32))" | client hb leak.out "${phone[@]}"
link_hygiene "$d/core/a.server.log" "$d/time/hb.server.log" "$d/time/day.server.log" "$d/faults/f1.server.log" "$d/faults/f2.server.log" "$d/faults/f3.server.log" "$d/faults/f4.server.log" "$d/faults/many.server.log" "$d/pairing/p1.server.log" "$d/pairing/p2.server.log" "$d/pairing/p3.server.log" "$d/pairing/p4.server.log" "$d/pairing/p5.server.log" "$d/pairing/p6.server.log" "$d/pairing/p7.server.log" "$d/robust/crash.server.log" "$d/robust/race.server.log" "$d/robust/two.server.log" "$d/robust/busy.server.log" "$d/robust/rb.server.log" "$d/robust/gold.server.log" \
  "$d/core/a/requests.jsonl" "$d/time/hb/requests.jsonl" "$d/pairing/p1/requests.jsonl" "$d/robust/two/requests.jsonl" "$d/robust/crash/requests.jsonl"
check "no address, .local name, fingerprint or delivered text in the stand-in's logs (incl. --lan and a leaky text)" $?

sleep 0.3
left=0 ports=0
for pp in $(cat "$d"/*.ports); do ports=$((ports + 1)); [[ -n "$(lsof -nP -iTCP:"$pp" -sTCP:LISTEN 2>/dev/null || true)" ]] && left=1; done
[[ $ports -ge 23 ]] || left="only $ports ports recorded"
[[ $left == 0 ]]; check "nothing left listening" $?

echo "test-fake-claudesk: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
