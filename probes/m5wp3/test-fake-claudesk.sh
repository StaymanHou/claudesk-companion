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
#   8. faults: drop-after, no-pong, version, reject, rotate-key;
#   9. unpair: answered, closed, the pin removed and the server key replaced;
#  10. the logs (stdout + requests.jsonl) carry no address, fingerprint or delivered text (lib-link-hygiene).
# Exit 0 = all cases pass. KEEP=1 keeps the temp dir (servers, client outputs) for a failing case's post-mortem.
# SC2319: `[[ … ]]; check "…" $?` passes the test's own result on purpose. SC2154: pid_<name>/port_<name> are
# set by start() through eval.
# shellcheck disable=SC2319,SC2154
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
bad() { echo "FAIL - $1"; [[ -n "${2:-}" && -f "$2" ]] && sed 's/^/       /' "$2" | head -30; failn=$((failn + 1)); }
check() { if [[ "$2" == 0 ]]; then ok "$1"; else bad "$1" "${3:-}"; fi; }

mkcert() { openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -keyout "$d/$1.key" -out "$d/$1.pem" -days 1 -subj "/CN=$1" >/dev/null 2>&1; }
mkcert phone
mkcert stranger
openssl req -x509 -newkey rsa:2048 -nodes -keyout "$d/rsa.key" -out "$d/rsa.pem" -days 1 -subj "/CN=rsa" >/dev/null 2>&1

newport() { echo $((20000 + RANDOM % 20000)); }
# start <name> <args…>: starts a server with its run dir $d/<name>, waits until ready; sets $port.
start() {
  local name="$1"; shift
  port="$(newport)"
  mkdir -p "$d/$name/pins"
  python3 -I "$srv" --bind 127.0.0.1 --port "$port" --dir "$d/$name" --ready-file "$d/$name.ready" "$@" \
    >>"$d/$name.server.log" 2>&1 &
  pids+=($!)
  eval "pid_$name=$!"
  eval "port_$name=$port"
  for _ in $(seq 1 80); do [[ -f "$d/$name.ready" ]] && break; sleep 0.05; done
  rm -f "$d/$name.ready"
}
# client <name> <out> [client args…] < script — uses the server's current pin unless --pin-file is given.
client() {
  local name="$1" out="$2"; shift 2
  local p; eval "p=\$port_$name"
  local pf="$d/$name/server.sha256"
  python3 -I "$cli" --port "$p" --pin-file "$pf" "$@" >"$d/$out" 2>&1
}
phone=(--cert "$d/phone.pem" --key "$d/phone.key")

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

# ---------- 9. unpair ----------
old_pin="$(cat "$d/a/server.sha256")"
cp "$d/a/server.sha256" "$d/a-old.sha256"
printf 'expect hello\nreq unpair\nexpect-close 3\n' | client a unpair.out "${phone[@]}"; rc=$?
[[ $rc == 0 ]] && grep -F 'result unpair ok=true' "$d/unpair.out" >/dev/null; check "unpair → result ok, then closed (exit $rc)" $? "$d/unpair.out"
sleep 0.3
[[ ! -f "$d/a/pins/phone.pem" && "$(cat "$d/a/server.sha256")" != "$old_pin" ]]; check "unpair removed the pin and replaced the server key" $?
echo "expect hello" | client a after-unpair.out "${phone[@]}"; rc=$?
[[ $rc == 3 ]]; check "the unpaired phone is refused on the next connect (exit $rc)" $? "$d/after-unpair.out"

# ---------- 10. log hygiene ----------
printf 'expect hello\nreq deliver_text {"workspace_id":"ws-1","text":"10.1.2.3 fe80::1 host.local %s"}\n' \
  "$(printf 'ab%.0s' $(seq 1 32))" | client hb leak.out "${phone[@]}"
link_hygiene "$d"/{a,hb,day,f1,f2,f3}.server.log "$d/a/requests.jsonl" "$d/hb/requests.jsonl"
check "no address, .local name, fingerprint or delivered text in the stand-in's logs (incl. --lan and a leaky text)" $?

for p in "${pids[@]}"; do kill "$p" 2>/dev/null; done
sleep 0.3
left=0; for n in a hb day f1 f2 f3; do eval "pp=\$port_$n"; [[ -n "$(lsof -nP -iTCP:"$pp" -sTCP:LISTEN 2>/dev/null || true)" ]] && left=1; done
[[ $left == 0 ]]; check "nothing left listening" $?

echo "test-fake-claudesk: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
