#!/usr/bin/env bash
# WP1 probe helper (read-only). Lists the Mac's Bluetooth devices with their
# names REDACTED and their addresses masked, so the output can be pasted into
# probe notes. With a baseline (a saved `system_profiler SPBluetoothDataType -json`),
# it also lists devices that are new since that baseline.
#
#   probes/wp1/bt-snapshot.sh                          # current devices
#   probes/wp1/bt-snapshot.sh tmp/wp1-bt-baseline.json # + new since baseline
#
# Exit codes: 0 ok, 2 usage / unreadable baseline.
set -euo pipefail

baseline="${1:-}"
if [[ -n "$baseline" && ! -r "$baseline" ]]; then
  echo "usage: $0 [baseline.json]  (cannot read: $baseline)" >&2
  exit 2
fi

if [[ -n "$baseline" ]] && ! jq -e '.SPBluetoothDataType[0] | type == "object"' "$baseline" >/dev/null 2>&1; then
  echo "$0: $baseline is not a saved 'system_profiler SPBluetoothDataType -json'" >&2
  exit 2
fi

now="$(system_profiler SPBluetoothDataType -json)"

# One line per device: <state>\t<address>\t<minorType>. Names are never emitted.
rows() {
  jq -r '
    .SPBluetoothDataType[0]
    | (["device_connected", "device_not_connected"][]) as $k
    | (.[$k] // [])[]
    | to_entries[]
    | [($k | sub("device_"; "")), .value.device_address, (.value.device_minorType // "?")]
    | @tsv'
}

mask() { awk -F'\t' '{ split($2, o, ":"); printf "%-14s %-17s  %s\n", $1, (o[6] == "" ? "(no address)" : "XX:XX:XX:XX:" o[5] ":" o[6]), $3 }'; }

echo "== devices (names redacted) =="
printf '%s' "$now" | rows | mask

if [[ -n "$baseline" ]]; then
  echo "== new since baseline =="
  new="$(comm -13 <(rows <"$baseline" | cut -f2 | sort -u) <(printf '%s' "$now" | rows | cut -f2 | grep . | sort -u))"
  if [[ -z "$new" ]]; then
    echo "(none)"
  else
    printf '%s' "$now" | rows | grep -F -f <(printf '%s\n' "$new") | mask | sed 's/^/<new-device> /'
  fi
fi
