#!/usr/bin/env bash
# Self-test for probes/m5wp1/tls-echo.py, entirely on 127.0.0.1 (no network, no phone):
#  1. a wildcard or empty --bind (0.0.0.0, ::, "", *) exits 2 and listens on nothing;
#  2. a client with no certificate is refused (no echo);
#  3. a client with a certificate that isn't pinned is refused;
#  4. the pinned client gets {"ok":true} back;
#  5. while it runs, the listener is on 127.0.0.1 only, never `*:`;
#  6. no connection's fd is left open after it ends (the listener's TCP fds are its listening socket only).
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
tmp="$(mktemp -d)"
pid=""
cleanup() { [[ -n "$pid" ]] && kill "$pid" 2>/dev/null; rm -rf "$tmp"; }
trap cleanup EXIT
fail=0
ok() { echo "ok   $1"; }
bad() { echo "FAIL $1"; fail=1; }

mkcert() { openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -keyout "$tmp/$1.key" -out "$tmp/$1.pem" -days 1 -subj "/CN=$1" >/dev/null 2>&1; }
mkcert pinned
mkcert stranger

port=$((20000 + RANDOM % 20000))

for b in 0.0.0.0 :: "" "*"; do
  python3 -I "$here/tls-echo.py" --bind "$b" --port "$port" --dir "$tmp/run" --client-pem "$tmp/pinned.pem" >/dev/null 2>&1
  rc=$?
  [[ $rc -eq 2 ]] && ok "bind '$b' refused (exit 2)" || bad "bind '$b' exit $rc, expected 2"
done
listen="$(lsof -nP -iTCP:"$port" -sTCP:LISTEN 2>/dev/null || true)"
[[ -z "$listen" ]] && ok "nothing listening after the refusals" || bad "something listens on $port"

python3 -I "$here/tls-echo.py" --bind 127.0.0.1 --port "$port" --dir "$tmp/run" --client-pem "$tmp/pinned.pem" \
  --ready-file "$tmp/ready" >"$tmp/server.out" 2>&1 &
pid=$!
for _ in $(seq 1 50); do [[ -f "$tmp/ready" ]] && break; sleep 0.1; done
[[ -f "$tmp/ready" ]] || { bad "listener never became ready"; cat "$tmp/server.out"; exit 1; }

listen="$(lsof -nP -a -p "$pid" -iTCP -sTCP:LISTEN 2>/dev/null || true)"
if grep -E '127\.0\.0\.1:'"$port" >/dev/null <<<"$listen" && ! grep -E '\*:'"$port" >/dev/null <<<"$listen"; then
  ok "listening on 127.0.0.1 only"
else
  bad "listener not on 127.0.0.1 alone: $listen"
fi

# The server's pin, as the phone would get it; s_client checks it by fingerprint below.
pin="$(cat "$tmp/run/server.sha256")"
srv_fp="$(openssl x509 -in "$tmp/run/server.crt" -noout -fingerprint -sha256 | sed 's/.*=//; s/://g' | tr 'A-F' 'a-f')"
[[ "$pin" == "$srv_fp" ]] && ok "server.sha256 is the certificate's SHA-256" || bad "server.sha256 mismatch"

client() { # $@ = extra s_client args; prints what came back
  printf '{"probe":"hello"}\n' | timeout 10 openssl s_client -quiet -tls1_3 -connect "127.0.0.1:$port" "$@" 2>/dev/null || true
}
# The three clients run at once: each mostly waits out its 10 s timeout (in series this test took 64 s).
client >"$tmp/none.out" & c1=$!
client -cert "$tmp/stranger.pem" -key "$tmp/stranger.key" >"$tmp/stranger.out" & c2=$!
client -cert "$tmp/pinned.pem" -key "$tmp/pinned.key" >"$tmp/pinned.out" & c3=$!
wait $c1 $c2 $c3
out="$(cat "$tmp/none.out")"
grep -F '"ok":true' >/dev/null <<<"$out" && bad "no client certificate was echoed" || ok "no client certificate: refused"
out="$(cat "$tmp/stranger.out")"
grep -F '"ok":true' >/dev/null <<<"$out" && bad "an unpinned certificate was echoed" || ok "unpinned certificate: refused"
out="$(cat "$tmp/pinned.out")"
grep -F '"ok":true' >/dev/null <<<"$out" && ok "pinned certificate: echoed" || bad "the pinned certificate got no echo"

# 6. No fd left behind: after 5 more pinned connections, the listener holds its listening socket only (the
#    makefile used to keep each connection's socket open until the next one).
#    One after another (the listener serves one connection at a time); each leaves once it has its answer.
quick() { # a pinned client that closes as soon as the echo is in
  : >"$tmp/quick.out"
  { printf '{"probe":"hello"}\n'; for _ in $(seq 1 100); do grep -F '"ok":true' "$tmp/quick.out" >/dev/null && break; sleep 0.1; done; } |
    timeout 12 openssl s_client -quiet -no_ign_eof -tls1_3 -connect "127.0.0.1:$port" -cert "$tmp/pinned.pem" -key "$tmp/pinned.key" >"$tmp/quick.out" 2>/dev/null
  grep -F '"ok":true' "$tmp/quick.out" >/dev/null
}
echoed=0
for _ in 1 2 3 4 5; do quick && echoed=$((echoed + 1)); done
[[ $echoed == 5 ]] && ok "five more pinned connections, each echoed" || bad "only $echoed of 5 more pinned connections were echoed"
sleep 0.5
tcp="$(lsof -nP -a -p "$pid" -iTCP 2>/dev/null | awk 'NR>1' || true)"
ntcp="$(grep -c . <<<"$tcp" || true)"
[[ "$ntcp" == 1 ]] && grep -F '(LISTEN)' >/dev/null <<<"$tcp" && ok "no connection fd left open (TCP fds: $ntcp)" || bad "connection fds left open: $ntcp"

sleep 0.3
if grep -E '([0-9]{1,3}\.){3}[0-9]{1,3}' >/dev/null <"$tmp/server.out"; then bad "the listener printed an address"; else ok "listener output carries no address"; fi
nref="$(grep -c '^conn refused' "$tmp/server.out" || true)"
[[ "$nref" == 2 ]] && ok "two refusals counted" || bad "refusal count: $nref"

[[ $fail -eq 0 ]] && echo "test-tls-echo: PASS" || echo "test-tls-echo: FAILED"
exit "$fail"
