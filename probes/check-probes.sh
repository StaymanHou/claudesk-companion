#!/usr/bin/env bash
# Milestone-1 probe-notes check (read-only). Two jobs:
#
#  1. STRUCTURE: workflow-system/product/probes.md has the sections each WP needs,
#     and, for each phase named with --complete, its verdict lines.
#  2. HYGIENE: this machine's real names (computer/host name, account, full name,
#     paired Bluetooth device names) appear nowhere in probes.md or probes/.
#     The names are read at RUNTIME, so they are never written into the repo.
#     A hit prints file:line only, never the matched value.
#     Generic strings that collide with a real name (e.g. a device whose name is
#     just its model name) can be allowed one per line in probes/.hygiene-allow.
#
#   probes/check-probes.sh                       # structure + hygiene + every phase in probes/completed-phases
#   probes/check-probes.sh --complete wp1-p2     # also require a phase not yet listed there
#
# probes/completed-phases lists (one per line) the phases whose evidence is
# approved; it is appended to at each phase's verify-codify, so evidence once
# recorded can't be silently dropped. CHECK_PROBES_ROOT overrides the repo root
# (used by probes/test-check-probes.sh to run against a scratch copy).
#
# Exit codes: 0 ok, 1 check failed, 2 usage.
set -uo pipefail

root="${CHECK_PROBES_ROOT:-$(cd "$(dirname "$0")/.." && pwd)}"
notes="$root/workflow-system/product/probes.md"
allow="$root/probes/.hygiene-allow"
fail=0
complete=()

while [[ $# -gt 0 ]]; do
  case "$1" in
    --complete) complete+=("${2:?--complete needs a phase id}"); shift 2 ;;
    *) echo "usage: $0 [--complete wp1-p1|wp1-p2|wp1-p3]..." >&2; exit 2 ;;
  esac
done

err() { echo "FAIL: $*"; fail=1; }

if [[ -f "$root/probes/completed-phases" ]]; then
  while IFS= read -r c; do
    [[ -z "$c" || "$c" == \#* ]] && continue
    complete+=("$c")
  done <"$root/probes/completed-phases"
fi

# ---------- 1. structure ----------
if [[ ! -f "$notes" ]]; then
  err "missing workflow-system/product/probes.md"
else
  need_heading() { grep -qE "^#{2,4} $1\$" "$notes" || err "probes.md lacks heading '$1'"; }
  need_line() { grep -qE "$1" "$notes" || err "probes.md lacks: $2"; }

  need_heading "Environment"
  need_heading "WP1: .*"
  for h in "App" "Pairing" "FileVault screen" "Lock screen after sleep" \
           "Text fidelity" "Hotkeys" "Reconnect" "Soak" "Pointer baseline" "WP1 verdicts"; do
    need_heading "$h"
  done

  for c in "${complete[@]+"${complete[@]}"}"; do
    case "$c" in
      wp1-p1)
        need_line '^\*\*FileVault verdict:\*\* (control passes, phone passes|control passes, phone fails|control fails)$' \
          "a FileVault verdict line (one of the three WBS verdicts)"
        need_line '^\*\*WP2:\*\* (skipped|required)' "the WP2 consequence line"
        need_line '^\*\*Lock-screen verdict:\*\* (pass|fail)' "the lock-screen-after-sleep verdict line"
        need_line '^\*\*Live HID capture.*\(1,6\) keyboard' "the live HID capture line (keyboard usage seen)"
        need_line '^\| \(iii\) Unlocked with \| travel keyboard' "the unlock-device row (travel keyboard)"
        ;;
      wp1-p2)
        need_line '^\*\*Text-fidelity verdict:\*\* (go|no-go|workaround)' "the text-fidelity verdict line"
        need_line '^\*\*Hotkeys verdict:\*\* (go|no-go|workaround)' "the hotkeys verdict line"
        need_line '⌘⇧O.*focus' "a ⌘⇧O row stating editor focus"
        ;;
      wp1-p3)
        need_line '^\*\*Reconnect verdict:\*\* (go|no-go|workaround)' "the reconnect verdict line"
        need_line '^\*\*Soak:\*\* (disconnects=[0-9]+ .*per hour|deferred to M2)' "the soak line (numbers, or an explicit deferral)"
        need_line '^\*\*WP1 verdict:\*\* (go|no-go|workaround)' "the WP1 summary verdict line"
        ;;
      *) echo "unknown phase id: $c" >&2; exit 2 ;;
    esac
  done
fi

# ---------- 2. hygiene ----------
names=()
add() { local v; v="$(printf '%s' "$1" | tr -d '\r')"; [[ ${#v} -ge 3 ]] && names+=("$v"); }
add "$(scutil --get ComputerName 2>/dev/null)"
add "$(scutil --get LocalHostName 2>/dev/null)"
add "$(scutil --get HostName 2>/dev/null)"
add "$(id -un)"
add "$(id -F 2>/dev/null)"
while IFS= read -r n; do add "$n"; done < <(
  system_profiler SPBluetoothDataType -json 2>/dev/null | jq -r '
    .SPBluetoothDataType[0]
    | ((.device_connected // []) + (.device_not_connected // []))[]
    | keys[]')
if command -v tailscale >/dev/null 2>&1; then
  add "$(tailscale status --json 2>/dev/null | jq -r '.Self.HostName // empty')"
fi

if [[ -f "$allow" ]]; then
  filtered=()
  for n in "${names[@]+"${names[@]}"}"; do
    grep -qixF -- "$n" "$allow" || filtered+=("$n")
  done
  names=("${filtered[@]+"${filtered[@]}"}")
fi

targets=()
[[ -f "$notes" ]] && targets+=("$notes")
targets+=("$root/probes")

# Every line of every target as "file:line:text", with <placeholder> tokens removed
# first: a placeholder like <mac-mini> is allowed even when it happens to equal a
# generic default host name.
corpus="$(grep -rnH --exclude=.hygiene-allow '' "${targets[@]}" 2>/dev/null | sed -E 's/<[^<>[:space:]]+>//g')"

hits=0
for n in "${names[@]+"${names[@]}"}"; do
  while IFS= read -r loc; do
    [[ -z "$loc" ]] && continue
    echo "FAIL: a real machine/account/device name appears at ${loc#"$root"/}"
    hits=1
  # Match the line TEXT only (not the file path, which contains the account name).
  done < <(printf '%s\n' "$corpus" | NAME="$n" awk '
    BEGIN { needle = tolower(ENVIRON["NAME"]) }
    {
      i = index($0, ":"); f = substr($0, 1, i - 1); rest = substr($0, i + 1)
      j = index(rest, ":"); l = substr(rest, 1, j - 1); text = substr(rest, j + 1)
      if (index(tolower(text), needle)) print f ":" l
    }')
done
[[ $hits -eq 1 ]] && fail=1

echo "checked ${#names[@]} runtime names against probes.md + probes/"
[[ $fail -eq 0 ]] && echo "OK" || echo "check-probes: FAILED"
exit "$fail"
