#!/usr/bin/env bash
# M5 WP9.4, the security exit check, from the Mac: an unpaired client gets nothing from Claudesk's link listener, and
# nothing listens where nothing should. It opens connections to the one address given and changes nothing.
#
#   check-refusals.sh open   <tailnet|wifi|address> --port <p> [--pin-file <f>]
#       no client certificate, a wrong P-256 one, and TLS 1.2 are each refused with no application data
#   check-refusals.sh closed <tailnet|wifi|address> --port <p>
#       nothing listens on that address, while Claudesk still listens on another one
#
# Both fail on a wildcard listener. `open` expects the sheet with the pairing QR to be CLOSED: while it is up, Claudesk
# accepts an unpinned certificate for `pair` only, which reads here as "stayed open". Pass --pin-file <sha256> to name
# the certificate the listener must have; without it the first case's certificate is what the others must match.
# `open` passing doesn't show that the paired phone gets in: pair it with a phone connect on the same leg.
# Exit: 0 pass · 1 got through / something listens · 2 usage · 3 proves nothing · 4 another server's certificate.
# Env: REFUSAL_WAIT (s, default 6): how long a silent, open connection is watched before it counts as not refused.
# Prints the leg and verdicts, never an address or fingerprint.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"

usage() { sed -n '4,8p' "$0" >&2; exit 2; }
[[ $# -ge 2 ]] || usage
mode="$1" where="$2"; shift 2
port="" pin=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --port) port="${2:-}"; shift; [[ $# -gt 0 ]] && shift ;;
    --pin-file) pin="${2:-}"; [[ -s "$pin" ]] || { echo "no such pin file, or it is empty" >&2; exit 2; }; shift 2 ;;
    *) usage ;;
  esac
done
[[ "$mode" == open || "$mode" == closed ]] || usage
[[ "$port" =~ ^[0-9]+$ ]] || usage

case "$where" in
  tailnet) # 100.64.0.0/10 on a utun interface, as Claudesk finds it
    leg=tailnet
    addr="$(ifconfig | awk '/^[a-z]/ {u = ($1 ~ /^utun/)} u && $1 == "inet" {split($2, o, "."); if (o[1] == 100 && o[2] >= 64 && o[2] <= 127 && !n++) print $2}')" ;;
  wifi) # the default route's interface
    leg=wifi
    ifc="$(route -n get default 2>/dev/null | awk '$1 == "interface:" {print $2}')"
    addr=""
    [[ -n "$ifc" ]] && addr="$(ipconfig getifaddr "$ifc" 2>/dev/null)" ;;
  *) leg=given addr="$where" ;;
esac
[[ "$addr" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "PROVES NOTHING: no $leg address on this Mac" >&2; exit 3; }
[[ "$addr" != 0.0.0.0 ]] || usage

all="$(netstat -an -p tcp)" || { echo "PROVES NOTHING: netstat failed" >&2; exit 3; }
listeners="$(awk -v p=".$port" '$NF == "LISTEN" && substr($4, length($4) - length(p) + 1) == p {print $4}' <<<"$all")"
if grep -E '^(\*|0\.0\.0\.0|::)\.' <<<"$listeners" >/dev/null; then
  echo "FAIL: a wildcard listener on the port (every network can reach it)"
  exit 1
fi

if [[ "$mode" == closed ]]; then
  if grep -Fx "$addr.$port" <<<"$listeners" >/dev/null || nc -z -G 3 "$addr" "$port" >/dev/null 2>&1; then
    echo "FAIL: something listens on the $leg address"
    exit 1
  fi
  if [[ -z "$listeners" ]]; then
    echo "PROVES NOTHING: the port isn't open on any address, so Claudesk's link isn't running"
    exit 3
  fi
  echo "ok: nothing listens on the $leg address; the link still listens on another one"
  exit 0
fi

d="$(mktemp -d "${TMPDIR:-/tmp}/check-refusals.XXXXXX")"
trap 'rm -rf "$d"' EXIT
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -keyout "$d/k" -out "$d/c" -days 1 \
  -subj "/CN=stranger" >/dev/null 2>&1 || { echo "PROVES NOTHING: openssl made no certificate" >&2; exit 3; }

worst=0
try() { # <name> <client args…>
  local name="$1" msg st pinarg; shift
  if [[ -n "$pin" ]]; then pinarg=(--pin-file "$pin"); else pinarg=(--learn-pin "$d/pin"); fi
  msg="$(python3 -I "$here/refusal-client.py" --host "$addr" --port "$port" --wait "${REFUSAL_WAIT:-6}" "${pinarg[@]}" "$@" 2>"$d/err")"
  st=$?
  case "$st" in
    0) echo "ok: $leg, $name: $msg" ;;
    1) [[ -n "$msg" ]] || msg="the client crashed: $(tail -1 "$d/err" | cut -d: -f1)" # python's own exit code is 1
       echo "FAIL: $leg, $name: $msg" ;;
    *) echo "FAIL: $leg, $name: ${msg:-the client failed}" ;;
  esac
  [[ -z "$pin" && -s "$d/pin" ]] && pin="$d/pin"
  # Getting through (1) outranks every other failure.
  if [[ $st == 1 ]]; then worst=1; elif [[ $st != 0 && $worst == 0 ]]; then worst=$st; fi
}
try "no certificate"
try "a wrong certificate" --cert "$d/c" --key "$d/k"
try "TLS 1.2" --tls12 --cert "$d/c" --key "$d/k"
exit "$worst"
