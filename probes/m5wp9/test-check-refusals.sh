#!/usr/bin/env bash
# Self-test for probes/m5wp9/check-refusals.sh, on 127.0.0.1 only (no phone, no Claudesk). It pins:
#   1. usage errors → 2; a wildcard address → 2;
#   2. `open` against the stand-in Claudesk → 0, three refusals, and the stand-in really serves a paired client;
#   3. a listener that lets anyone in (sends hello, or stays silent), or that takes TLS 1.2 → 1, the case named;
#   4. nothing listening → 3; another certificate than --pin-file → 4; a listener that isn't TLS → 3;
#   5. `closed`: something listens → 1; nothing there but the link up elsewhere → 0; the link not running → 3;
#   6. a wildcard listener in netstat → 1 in both modes, even early in a table over 64 KB (a stub: none is opened);
#   7. no address or fingerprint in any output.
# shellcheck disable=SC2319
set -uo pipefail
p=""
here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=../lib-link-hygiene.sh
. "$here/../lib-link-hygiene.sh"
chk="$here/check-refusals.sh"
d="$(mktemp -d "${TMPDIR:-/tmp}/check-refusals-test.XXXXXX")"
pids=()
trap 'for p in "${pids[@]:-}"; do [[ -n "$p" ]] && kill "$p" 2>/dev/null; done; wait 2>/dev/null; rm -rf "$d"' EXIT
pass=0 failn=0
check() { if [[ "$2" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else
  echo "FAIL - $1"; sed -n 's/^/       /;1,20p' "$d/out"; failn=$((failn + 1)); fi; }
run() { # <want exit> <name> <args…>
  local want="$1" name="$2" got; shift 2
  "$chk" "$@" >"$d/out" 2>&1; got=$?
  cat "$d/out" >>"$d/all"
  [[ $got == "$want" ]]; check "$name (exit $got, want $want)" $?
}
has() { grep -F -- "$1" "$d/out" >/dev/null; check "  says: $1" $?; }
freeport() { python3 -I -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])'; }
ready() { local t=0; while [[ ! -e "$1" && $t -lt 100 ]]; do sleep 0.1; t=$((t + 1)); done; [[ -e "$1" ]]; check "$2 is up" $?; }

for n in phone server; do
  openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -keyout "$d/$n.key" -out "$d/$n.pem" \
    -days 1 -subj "/CN=$n" >/dev/null 2>&1
done

# 1.
run 2 "no arguments"
run 2 "no --port" open 127.0.0.1
run 2 "an unknown mode" maybe 127.0.0.1 --port 1
run 2 "a wildcard address" open 0.0.0.0 --port 1
run 2 "a missing pin file" open 127.0.0.1 --port 1 --pin-file "$d/none"

# 2.
mkdir -p "$d/fake/pins"; cp "$d/phone.pem" "$d/fake/pins/"
fport="$(freeport)"
python3 -I "$here/../m5wp3/fake-claudesk.py" --bind 127.0.0.1 --port "$fport" --dir "$d/fake" --ready-file "$d/fake.ready" \
  >"$d/fake.log" 2>&1 &
pids+=("$!")
ready "$d/fake.ready" "the stand-in"
run 0 "the stand-in refuses all three" open 127.0.0.1 --port "$fport"
n="$(grep -c '^ok: ' "$d/out")"; [[ $n == 3 ]]; check "  three refusals ($n)" $?
run 0 "the stand-in, against its own pin" open 127.0.0.1 --port "$fport" --pin-file "$d/fake/server.sha256"
echo 'expect hello' | python3 -I "$here/../m5wp3/link-client.py" --port "$fport" --pin-file "$d/fake/server.sha256" \
  --cert "$d/phone.pem" --key "$d/phone.key" >"$d/out" 2>&1
check "the paired client gets hello from the same listener" $?

# 3. An open door: asks for no certificate, and by mode sends hello, says nothing, or takes TLS 1.2 only.
cat >"$d/door.py" <<'PY'
import socket, ssl, sys, time
port, cert, key, how, ready = int(sys.argv[1]), *sys.argv[2:6]
s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); s.bind(("127.0.0.1", port)); s.listen(5)
open(ready, "w").close()
ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); ctx.load_cert_chain(cert, key)
keep = []
while True:
    c, _ = s.accept()
    try:
        if how == "plain":
            c.sendall(b"hello\n"); c.close(); continue
        t = ctx.wrap_socket(c, server_side=True); keep.append(t)
        if how == "hello" or (how == "only12" and t.version() == "TLSv1.2"):
            t.sendall(b'{"type":"hello"}\n')
        elif how == "only12":
            t.close()
    except OSError:
        pass
PY
door() { # <how>: sets $dport
  dport="$(freeport)"
  python3 -I "$d/door.py" "$dport" "$d/server.pem" "$d/server.key" "$1" "$d/$1.ready" 2>/dev/null &
  pids+=("$!"); ready "$d/$1.ready" "the '$1' listener"
}
door hello
run 1 "a listener that greets anyone" open 127.0.0.1 --port "$dport"
has "no certificate: NOT refused"; has "a wrong certificate: NOT refused"; has "TLS 1.2: NOT refused"
hport="$dport"
door silent
# Stays open whatever the wait, so a short one loses nothing.
REFUSAL_WAIT=1 run 1 "a listener that accepts anyone and says nothing" open 127.0.0.1 --port "$dport"
has "stayed open"
door only12
run 1 "a listener that is open to TLS 1.2 only" open 127.0.0.1 --port "$dport"
has "ok: given, no certificate"; has "TLS 1.2: NOT refused"

# 4.
none="$(freeport)"
run 3 "nothing listening proves nothing" open 127.0.0.1 --port "$none"
printf '%064d\n' 0 >"$d/badpin"
run 4 "another server's certificate (file)" open 127.0.0.1 --port "$fport" --pin-file "$d/badpin"
door plain
run 3 "a listener that isn't TLS" open 127.0.0.1 --port "$dport"

# 5 and 6 fake the listener table, so no other address is ever bound.
mkdir -p "$d/bin"
printf '#!/bin/sh\ncat "%s"\n' "$d/table" >"$d/bin/netstat"; chmod +x "$d/bin/netstat"
row() { printf 'tcp4       0      0  %-22s *.*                    LISTEN\n' "$1"; }
run 1 "closed: something listens" closed 127.0.0.1 --port "$hport"
run 3 "closed: the link isn't running anywhere" closed 127.0.0.1 --port "$none"
PATH="$d/bin:$PATH"
row "10.9.9.9.$none" >"$d/table"
run 0 "closed: nothing here, the link is up elsewhere" closed 127.0.0.1 --port "$none"
row "10.9.9.9.1$none" >"$d/table"
run 3 "closed: a longer port number isn't this port" closed 127.0.0.1 --port "$none"
{ row "*.$fport"; for ((i = 0; i < 1500; i++)); do row "10.9.9.9.$fport"; done; } >"$d/table"
[[ $(wc -c <"$d/table") -gt 65536 ]]; check "the wildcard fixture is over 64 KB" $?
run 1 "a wildcard listener fails open" open 127.0.0.1 --port "$fport"
has "wildcard"
run 1 "a wildcard listener fails closed" closed 127.0.0.1 --port "$fport"

# 7.
link_hygiene "$d/all"; check "no address or fingerprint in any output" $?

echo "$pass passed, $failn failed"
[[ $failn == 0 ]]
