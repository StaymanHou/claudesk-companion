#!/usr/bin/env bash
# Offline safety pins (no device) for every script that injects input into the phone.
#
# `adb shell input` goes to whatever window has focus, and Gboard is shared by every app
# (2026-12-09: a probe driver's keystrokes left a draft in a chat app that came to the front). So
# every non-test *.sh under scripts/ and probes/ that runs `input …` must:
#   1. source scripts/lib-adb-guard.sh and not define its own guard();
#   2. never inject text or keys (input text / keyevent / keycombination / swipe / press / roll /
#      draganddrop): only taps and touch streams on labelled nodes;
#   3. never `am force-stop` (relaunch with the lib's clear-task `relaunch`, so nothing else surfaces);
#   4. start no activity but the app's own MainActivity;
#   5. guard every `input tap` and `input motionevent DOWN`, whatever the prefix (`sh`, `adb shell`,
#      `adb -s X shell`): `guard …;` earlier on the same line as the last statement before it, or
#      `guard …` alone on the previous non-blank line. (MOVE/UP need none: Android delivers the rest
#      of a touch stream to the window that got the DOWN.)
#   6. (M2 WP3, WP4) a script that names a phone button which makes the phone SEND HID input to the Mac
#      (the labels in HID_LABELS below) must not tap itself: it taps through `hid_tap` / `hid_move` (lib-mac-focus.sh:
#      checks the Mac's frontmost window first, needs MAC_GREENLIGHT=1; a script calling it must source
#      that lib) or `dry_tap` / `dry_hold` / `dry_drag` (lib-adb-guard.sh: tap, press or drag only while the app shows its dry-run
#      banner, so nothing reaches the Mac). In lib-mac-focus.sh, every tap line must be directly preceded by a
#      `mac_guard` line; in lib-adb-guard.sh, every tap and touch-down by a `guard` line.
# Rules 3 and 4 also apply to scripts/lib-adb-guard.sh itself. Full-line comments are ignored;
# anything else that reads like an input command (even in a message string) counts, on the safe side.
#
#   scripts/check-adb-input-safety.sh [root]     # root defaults to this repo
#
# Prints one `path:line: reason` per hit. Exit codes: 0 ok, 1 a pin failed, 2 usage.
set -uo pipefail

[[ $# -le 1 ]] || { sed -n '2,26p' "$0" >&2; exit 2; }
root="${1:-$(cd "$(dirname "$0")/.." && pwd)}"
[[ -d "$root/scripts" ]] || { echo "no scripts/ under $root" >&2; exit 2; }
lib="$root/scripts/lib-adb-guard.sh"

SENDS='(^|[^[:alnum:]_.-])input[[:space:]]+(tap|text|keyevent|keycombination|swipe|press|roll|motionevent|draganddrop)([[:space:]]|$)'

# Phone buttons that send HID input to the Mac: the WP3.7 debug buttons, and (WP4) Launch Claudesk and
# the modifier row's key descriptions. Gboard's own keys also type on the Mac since WP4: a driver that
# taps them names "Type here" (the bridge), so that counts too. WP5: the pointer pad (Trackpad.kt's labels).
# M3 WP4: the Unlock key (UnlockKey.kt), which types the stored password on the Mac, and its "⏎ Log in" (Return).
HID_LABELS=('Type "hello"' '⌘⇧O' '⌘↵' 'Launch Claudesk' 'Type here' 'Trackpad' 'Left click' 'Right click' 'Unlock' '⏎ Log in')
# M4 WP3: every Companion key (CompanionKey descriptions: "Workspace N", "Type 1" … "Type Return", "Arrow up" …,
# "Esc key", "Shortcut ⌘Tab" …). A unit test pins that each description starts with one of these.
HID_LABELS+=('Workspace ' 'Type ' 'Arrow ' 'Esc key' 'Shortcut ')
# M5 WP6: Focus Claudesk is a link key (`activate`), not HID, but a tap acts on the real Claudesk on the shared Mac
# whenever the phone is paired with it, so a driver must reach it through dry_tap (whose banner check also proves
# the debug app is in front) exactly like the HID keys.
HID_LABELS+=('Focus Claudesk')
# M5 WP7: Clear, Restore and the short replies act on the real session the same way.
HID_LABELS+=('Command ' 'Phrase ')
# The Dictate/Send key (a swipe sends ⌘↵ then ⌘⇧K) and the scroll strip with its
# panel toggle (link requests since M5 WP7).
HID_LABELS+=('Dictate' 'Scroll ')
# The modifier row's own keys (ModifierRow.kt; `ModifiersTest` pins that these and the states below match the app).
HID_LABELS+=('Tab key' 'arrow key' 'Delete key' 'Return key')
# The modifier row: each sticky modifier's description in each state (ModifierRow.kt: "<cap> <state>").
for m in '⌘' '⌥' '⌃' '⇧'; do for st in off armed locked; do HID_LABELS+=("$m $st"); done; done

labels="$(printf '%s\n' "${HID_LABELS[@]}")"

fail=0
hit() { echo "$1"; fail=1; }

# Non-comment lines of <file>, numbered "N:line".
code() { grep -n '' "$1" | grep -vE '^[0-9]+:[[:space:]]*#'; }

check_launch() { # <numbered code lines> <rel>: rules 3 and 4
  local n l
  while IFS=: read -r n l; do hit "$2:$n: force-stops an app (use relaunch from lib-adb-guard.sh)"; done \
    < <(grep -E 'am[[:space:]]+force-stop' <<<"$1")
  while IFS=: read -r n l; do hit "$2:$n: starts an activity other than com.claudesk.companion.MainActivity"; done \
    < <(grep -E 'am[[:space:]]+start' <<<"$1" | grep -v 'com\.claudesk\.companion\.MainActivity')
}

[[ -f "$lib" ]] && check_launch "$(code "$lib")" "scripts/lib-adb-guard.sh"

# The scripts worth reading closely: any that mention an input command, a tap helper or a guard lib at all. Looser than
# every test below, so it only skips scripts none of them could match (this check runs ~50 times in the probe self-test).
candidates() { # [more find tests]
  find "$root/scripts" "$root/probes" -type f -name '*.sh' ! -name 'test-*.sh' "$@" \
    -exec grep -lE 'input|dry_|hid_|guard|relaunch|lib-mac-focus' {} + 2>/dev/null | sort
}

scanned=0
# Read each script once and grep the text: under pipefail, `code "$f" | grep -q …` races (grep -q exits early,
# the writer gets SIGPIPE, the pipeline "fails"), which made these pins nondeterministic (M2 WP3, 2026-12-11).
has() { grep -qE -- "$2" <<<"$1"; }      # <text> <ERE>

# A call to the lib's tap helpers sends input too (WP4: dry_tap, hid_tap), so rules 1-4 apply to its caller.
TAPS='(^[0-9]+:[[:space:]]*|[;&|{][[:space:]]*|(then|do|else)[[:space:]]+)(dry_tap2?|dry_hold|dry_drag|hid_tap|hid_move)([[:space:]]|$)'

while IFS= read -r f; do
  c="$(code "$f")"
  has "$c" "$SENDS" || has "$c" "$TAPS" || continue
  rel="${f#"$root"/}"
  scanned=$((scanned + 1))
  # 1. the shared guard, not a local copy
  # (lib-mac-focus.sh sources lib-adb-guard.sh itself.)
  has "$c" '(^[0-9]+:|[;&|][[:space:]]*)[[:space:]]*(\.|source)[[:space:]]+[^;]*lib-(adb-guard|mac-focus)\.sh' \
    || hit "$rel: sends input but doesn't source scripts/lib-adb-guard.sh"
  while IFS=: read -r n l; do hit "$rel:$n: defines its own guard() (use the one in lib-adb-guard.sh)"; done \
    < <(grep -E '^[0-9]+:[[:space:]]*(function[[:space:]]+)?guard[[:space:]]*\(\)' <<<"$c")
  # 2. no text or key injection
  while IFS=: read -r n l; do hit "$rel:$n: injects text or keys (only guarded taps / touch streams are allowed)"; done \
    < <(grep -E '(^|[^[:alnum:]_.-])input[[:space:]]+(text|keyevent|keycombination|swipe|press|roll|draganddrop)([[:space:]]|$)' <<<"$c")
  # 3, 4
  check_launch "$c" "$rel"
  # 5. every tap / touch-down guarded
  while IFS= read -r n; do hit "$rel:$n: a tap or touch-down not directly preceded by guard"; done < <(awk '
    /^[[:space:]]*#/ { next }
    /(^|[^[:alnum:]_.-])input[[:space:]]+(tap|motionevent[[:space:]]+DOWN)([[:space:]]|$)/ {
      line = $0
      sub(/input[[:space:]]+(tap|motionevent[[:space:]]+DOWN).*/, "", line)
      k = split(line, seg, ";")
      # the statement before it is a guard call, possibly opening a { group or after then / do / else
      ok = (k >= 2 && seg[k - 1] ~ /^[[:space:]]*((.*\{|then|do|else)[[:space:]]+)?guard([[:space:]]|$)/)
      if (!ok && prev ~ /^[[:space:]]*guard([[:space:]].*)?$/) ok = 1
      if (!ok) print NR
    }
    NF { prev = $0 }' "$f")
done < <(candidates ! -name 'lib-adb-guard.sh')

# 6. HID-sending buttons: Mac-side focus guard
hid_scanned=0
while IFS= read -r f; do
  rel="${f#"$root"/}"
  [[ "$rel" == scripts/check-adb-input-safety.sh ]] && continue
  c="$(code "$f")"
  # Only drivers count: a script that sends input or sources a guard lib (a doc checker that merely
  # mentions a label in a regex, like probes/check-probes.sh, is not one).
  has "$c" "$SENDS" || has "$c" 'lib-(adb-guard|mac-focus)\.sh' || has "$c" '(^[0-9]+:[[:space:]]*|[;&|{][[:space:]]*|(then|do|else)[[:space:]]+)(hid_tap|hid_move|dry_tap2?|dry_hold|dry_drag|guard|relaunch)([[:space:]]|$)' || continue
  grep -qF -- "$labels" <<<"$c" || continue  # one pattern per line: any label
  hid_scanned=$((hid_scanned + 1))
  if has "$c" '(^[0-9]+:[[:space:]]*|[;&|{][[:space:]]*|(then|do|else)[[:space:]]+)hid_(tap|move)([[:space:]]|$)'; then
    has "$c" '(^[0-9]+:|[;&|][[:space:]]*)[[:space:]]*(\.|source)[[:space:]]+[^;]*lib-mac-focus\.sh' \
      || hit "$rel: calls hid_tap/hid_move but doesn't source scripts/lib-mac-focus.sh"
  fi
  while IFS=: read -r n l; do hit "$rel:$n: taps directly; tap HID-sending buttons with hid_tap (lib-mac-focus.sh) or dry_tap (lib-adb-guard.sh)"; done \
    < <(grep -E '(^|[^[:alnum:]_.-])input[[:space:]]+(tap|motionevent)([[:space:]]|$)' <<<"$c")
done < <(candidates ! -name 'lib-mac-focus.sh')
ag="$root/scripts/lib-adb-guard.sh"
if [[ -f "$ag" ]]; then
  while IFS= read -r n; do hit "scripts/lib-adb-guard.sh:$n: a tap not directly preceded by a guard line"; done < <(awk '
    /^[[:space:]]*#/ { next }
    /(^|[^[:alnum:]_.-])input[[:space:]]+(tap|motionevent[[:space:]]+DOWN)([[:space:]]|$)/ {
      if (prev !~ /^[[:space:]]*guard[[:space:]]+"?\$1"?[[:space:]]*$/) print NR
    }
    NF { prev = $0 }' "$ag")
fi
mf="$root/scripts/lib-mac-focus.sh"
if [[ -f "$mf" ]]; then
  while IFS= read -r n; do hit "scripts/lib-mac-focus.sh:$n: a tap not directly preceded by a mac_guard line"; done < <(awk '
    /^[[:space:]]*#/ { next }
    /(^|[^[:alnum:]_.-])input[[:space:]]+(tap|motionevent[[:space:]]+DOWN)([[:space:]]|$)/ {
      if (prev !~ /^[[:space:]]*mac_guard[[:space:]]*$/) print NR
    }
    NF { prev = $0 }' "$mf")
fi

echo "check-adb-input-safety: $scanned input-sending script(s) checked, $hid_scanned HID-button script(s)"
[[ $fail -eq 0 ]] && echo "OK" || echo "check-adb-input-safety: FAILED"
exit $fail
