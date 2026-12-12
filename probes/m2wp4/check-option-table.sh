#!/usr/bin/env bash
# M2 WP4.1: check KeyMapper's whole key map against the Mac's own U.S. layout data.
#
#   probes/m2wp4/check-option-table.sh [keymap.tsv]
#
# keymap.tsv is written by KeyMapperTest ("exports the key map for the layout check") during the unit
# tests, at app/build/keymap/keymap.tsv by default. option-table.swift types each row with
# UCKeyTranslate: read-only, no Mac focus, no keys sent. Prints the mismatches and a summary line.
#
# Exit codes: 0 every row matches, 1 a mismatch, 2 usage / missing file / no layout data.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
tsv="${1:-$here/../../app/build/keymap/keymap.tsv}"
if [[ ! -r "$tsv" ]]; then
  echo "usage: $0 [keymap.tsv]  (run the unit tests first: none at $tsv)" >&2
  exit 2
fi

rc=0
out="$(swift "$here/option-table.swift" <"$tsv")" || rc=$?
grep -v '^ok' <<<"$out" || true
exit "$rc"
