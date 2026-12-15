#!/usr/bin/env bash
# M4 WP1 (READ-ONLY on the Mac): where is Claudesk's keyboard focus? No activate, click or keystroke:
# System Events only reads Claudesk's accessibility tree (ax-dump.js), and ax_focus.py classifies it.
#
#   probes/m4wp1/ax-focus.sh [marker]
#
# Prints one line, e.g.
#   front=1 tile=scratch focus=prompt slot=prompt prompt_len=21 prompt_lines=2 marker=1
# (see ax_focus.py). Lengths, counts and booleans only: no workspace name or editor text leaves the Mac.
# Takes ~4 s. Exit codes: 0 read, 2 Claudesk not running / no window / the read failed.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
dump="$(osascript -l JavaScript "$here/ax-dump.js" "${1:-}" 2>/dev/null)" || { echo "ax-focus: the accessibility read failed" >&2; exit 2; }
python3 -I "$here/ax_focus.py" <<<"$dump"
