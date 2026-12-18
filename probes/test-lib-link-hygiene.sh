#!/usr/bin/env bash
# Self-test for probes/lib-link-hygiene.sh (`link_hygiene`), on temp files only:
#   - a clean file (counts, leg names, a logcat clock time) passes;
#   - a missing file fails, an empty one fails, an empty one after --allow-empty passes;
#   - each kind of leak fails: IPv4, IPv6 (compressed with hex beside "::", full 8 groups), a .local name,
#     a 64-hex fingerprint; the report names the kind, never the match.
# Exit 0 = all cases pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=lib-link-hygiene.sh
. "$here/lib-link-hygiene.sh"
d="$(mktemp -d "${TMPDIR:-/tmp}/link-hygiene-test.XXXXXX")"
trap 'rm -rf "$d"' EXIT
pass=0 failn=0
expect() { # <name> <want-exit> <got-exit>
  if [[ "$2" == "$3" ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1 (want $2, got $3)"; failn=$((failn + 1)); fi
}

printf '12-18 10:00:00.000  1234  5678 I Companion: link leg=tailnet ok=3/3 bytes=42\nrun=1-wifi-granted-strongbox ok_count=2\n' >"$d/clean"
link_hygiene "$d/clean" 2>/dev/null; expect "clean file (clock times, counts) passes" 0 $?
link_hygiene "$d/nope" 2>/dev/null; expect "missing file fails" 1 $?
: >"$d/empty"
link_hygiene "$d/empty" 2>/dev/null; expect "empty file fails" 1 $?
link_hygiene --allow-empty "$d/empty" 2>/dev/null; expect "empty file after --allow-empty passes" 0 $?
link_hygiene --allow-empty "$d/empty" "$d/empty" 2>/dev/null; expect "--allow-empty covers only the next file" 1 $?

leak() { # <name> <text>
  printf 'PROBE connect ok=true %s\n' "$2" >"$d/leak"
  local err; err="$(link_hygiene "$d/leak" 2>&1 >/dev/null)"; local rc=$?
  expect "$1 fails" 1 $rc
  if grep -F -- "$2" >/dev/null <<<"$err"; then expect "$1: report doesn't print the match" 0 1; else expect "$1: report doesn't print the match" 0 0; fi
}
leak "ipv4" "host=10.1.2.3"
leak "ipv6 link-local" "host=fe80::1"
leak "ipv6 tailnet" "host=fd7a:115c:a1e0::5"
leak "ipv6 full" "host=2001:0db8:0000:0000:0000:ff00:0042:8329"
leak ".local name" "srv=some-host.local port=1"
leak "64-hex fingerprint" "pin=$(printf 'ab%.0s' $(seq 1 32))"

# A leak buried after 70 KB of clean lines is still found (files are grepped directly, no pipe).
{ for _ in $(seq 1 1500); do echo "PROBE connect run=1-wifi ok=true tcp_ms=1 tls_ms=2 rtt_ms=3"; done; echo "host=10.9.8.7"; } >"$d/big"
link_hygiene "$d/big" 2>/dev/null; expect "a leak after 70 KB of clean lines fails" 1 $?

echo "test-lib-link-hygiene: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
