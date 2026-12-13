#!/usr/bin/env bash
# M2 WP4 Phase 3 device driver: the modifier row, Launch Claudesk and typing, checked on the Pixel.
#
#   probes/m2wp4/drive-keyboard.sh dry <package> <out-dir>
#       PHONE ONLY. Relaunches the debug app in its dry run (`--ez hidDryRun true`: nothing reaches the
#       Mac; every tap is a `dry_tap` / `dry_hold`, which refuse unless the app shows its dry-run banner)
#       and checks, from logcat and UI dumps:
#         - with Gboard up, the 12 row keys and Launch Claudesk are on screen, clickable, at least 48 dp tall;
#         - Launch Claudesk queues 12 items (⌘Space, 2 waits, "Claudesk", Return);
#         - ⌘ tap → armed; ⌘ + Gboard s → one chord; ⌘ → off again;
#         - ⌘ long press → locked; two Gboard s → two chords, still locked; a tap → off;
#         - holding ← for 1 s sends one key, then one every 50 ms after 400 ms.
#       Ends by relaunching with the dry run off.
#   MAC_GREENLIGHT=1 probes/m2wp4/drive-keyboard.sh mac <package> <out-dir>
#       TYPES ON THE MAC (the operator's greenlight, ~2 min). Opens a scratch TextEdit document
#       (lib-mac-focus.sh), switches its substitutions off when UI scripting is allowed, and pastes,
#       through Gboard's clipboard chip, the WP1 corpus (emoji left out) plus one line of the whole
#       Option layer. It reads the document back and diffs it (`probes/wp1/diff-corpus.sh` for the
#       corpus, exact for the Option line). Then ⌘A, ⌘C with sticky ⌘ + Gboard keys, and ⌘V into a
#       second scratch document, which must match. Every tap is a `hid_tap` (Mac guard, then the
#       phone guard). The scratch documents are closed unsaved at the end.
#   MAC_GREENLIGHT=1 probes/m2wp4/drive-keyboard.sh launch <package> <out-dir>
#       TYPES ON THE MAC. From the scratch document, taps Launch Claudesk and reads which app is in
#       front 3 s later (lsappinfo, read-only).
#
# Needs one adb device (ANDROID_SERIAL honoured), unlocked, Gboard as the keyboard, the debug build,
# the link up (mac, launch). bash 3.2 compatible. Exit codes: 0 all checks passed, 1 a check failed,
# 2 usage / environment, 3 aborted by a guard (nothing was sent), 4 no MAC_GREENLIGHT.
set -uo pipefail

[[ $# -eq 3 ]] || { sed -n '2,31p' "$0" >&2; exit 2; }
mode="$1" pkg="$2" out="$3"
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
# shellcheck source=../../scripts/lib-mac-focus.sh
. "$root/scripts/lib-mac-focus.sh"  # guard, relaunch, dry_tap, dry_hold (lib-adb-guard.sh) + hid_tap, mac_*
G=com.google.android.inputmethod.latin
mkdir -p "$out" || exit 2
fails=0
ok() { echo "ok   - $1"; }
no() { echo "FAIL - $1"; fails=$((fails + 1)); }

ui() { # fresh dump of every window → $out/ui.xml
  local w
  w="$(adb shell dumpsys window </dev/null 2>/dev/null)"  # a variable, not a pipe into grep -q (pipefail + SIGPIPE)
  grep -q 'isKeyguardShowing=true' <<<"$w" && { echo "the phone is locked" >&2; exit 2; }
  adb shell rm -f /sdcard/drive-keyboard.xml </dev/null >/dev/null 2>&1
  adb shell uiautomator dump --windows /sdcard/drive-keyboard.xml </dev/null >/dev/null 2>&1
  adb pull /sdcard/drive-keyboard.xml "$out/ui.xml" </dev/null >/dev/null 2>&1
}

nodes() { python3 -I "$here/ui_nodes.py" "$@"; }  # <ui.xml> <package> <exact|prefix|check-row> [label]

at() { nodes "$out/ui.xml" "$1" exact "$2" 2>/dev/null; }    # <package> <label> → "x y"
has() { at "$@" >/dev/null; }                                 # <package> <label>

log_start() { adb logcat -c </dev/null; adb logcat -s 'Companion:*' >"$out/logcat.txt" 2>/dev/null & LOGCAT=$!; sleep 0.5; }
log_stop() { kill "$LOGCAT" 2>/dev/null; wait "$LOGCAT" 2>/dev/null; }
mark() { wc -l <"$out/logcat.txt" | tr -d ' '; }
since() { tail -n "+$(( $1 + 1 ))" "$out/logcat.txt"; }        # <mark>
wait_for() { # <mark> <fixed text> <secs>
  local _
  for _ in $(seq 1 $(( $3 * 4 ))); do grep -qF -- "$2" <<<"$(since "$1")" && return 0; sleep 0.25; done
  return 1
}

keyboard_up() { # <tap-fn>: tap Type here, wait for Gboard's "s" key
  local xy _
  ui; xy="$(at "$pkg" "Type here")" || xy="$(at "$pkg" "Dry run — nothing is sent")" || xy="$(at "$pkg" "Typing goes to the Mac")" \
    || { no "no typing surface on screen"; return 1; }
  "$1" "$pkg" $xy
  for _ in 1 2 3 4 5 6; do sleep 1; ui; has "$G" s && return 0; done
  no "Gboard did not come up"; return 1
}

# ---------------------------------------------------------------- dry: phone only
dry() {
  trap 'log_stop; relaunch "$pkg" --ez hidDryRun false >/dev/null 2>&1' EXIT
  log_start
  relaunch "$pkg" --ez hidDryRun true || { echo "cannot start $pkg" >&2; exit 2; }
  # A cold start (e.g. right after installDebug) can take a few seconds to compose: wait for the banner.
  local _
  for _ in $(seq 1 16); do sleep 0.5; ui; has "$pkg" "Dry run — nothing reaches the Mac" && break; done
  has "$pkg" "Dry run — nothing reaches the Mac" || { no "no dry-run banner within 8 s of the relaunch"; return; }
  local dpi px m n xy
  dpi="$(adb shell wm density </dev/null | awk -F': ' '/density/ { d = $2 } END { print d + 0 }')"
  px=$(( 48 * dpi / 160 ))

  m=$(mark); dry_tap "$pkg" $(at "$pkg" "Launch Claudesk")
  if wait_for "$m" "HID dry-run: 12 items (keys=9 chords=1 waits=2 pointers=0)" 5; then ok "Launch Claudesk: 12 items (⌘Space, 2 waits, 8 letters + Return)"; else no "Launch Claudesk: no 12-item dry-run line"; fi

  keyboard_up dry_tap || return
  # The row is drawn only while Gboard is up (since M2 WP5), so it is checked on keyboard_up's last dump.
  if nodes "$out/ui.xml" "$pkg" check-row "$px" >"$out/row.txt"; then ok "12 row keys + Launch Claudesk: clickable, ≥ 48 dp ($px px at ${dpi} dpi)"; else no "row: $(grep -v '^ok' "$out/row.txt" | tr '\n' ';')"; fi
  ui; dry_tap "$pkg" $(at "$pkg" "⌘ off"); ui
  has "$pkg" "⌘ armed" && ok "⌘ tap → armed" || no "⌘ tap didn't arm (no '⌘ armed')"
  m=$(mark); dry_tap "$pkg" $(at "$G" s)
  if wait_for "$m" "HID dry-run: 1 items (keys=0 chords=1 waits=0 pointers=0)" 5; then ok "⌘ + Gboard s → one chord"; else no "⌘ + s: no chord line"; fi
  ui; has "$pkg" "⌘ off" && ok "⌘ off again after one key" || no "⌘ still on after one key"

  xy="$(at "$pkg" "⌘ off")"; dry_hold "$pkg" $xy 900; ui
  has "$pkg" "⌘ locked" && ok "⌘ long press → locked" || no "⌘ long press didn't lock"
  m=$(mark); dry_tap "$pkg" $(at "$G" s); sleep 0.8; dry_tap "$pkg" $(at "$G" s); sleep 0.8
  n=$(grep -cF "HID dry-run: 1 items (keys=0 chords=1" <<<"$(since "$m")")
  [[ "$n" -eq 2 ]] && ok "locked ⌘: two Gboard s → two chords" || no "locked ⌘: $n chord lines, want 2"
  ui; has "$pkg" "⌘ locked" && ok "still locked after two keys" || no "lock didn't hold"
  dry_tap "$pkg" $(at "$pkg" "⌘ locked"); ui
  has "$pkg" "⌘ off" && ok "a tap on locked ⌘ → off" || no "locked ⌘ didn't turn off"

  m=$(mark); dry_hold "$pkg" $(at "$pkg" "Left") 1000; sleep 0.3
  n=$(grep -cF "HID dry-run: 1 items (keys=1 chords=0" <<<"$(since "$m")")
  # 1 at press + one per 50 ms from 400 ms to ~1000 ms ≈ 13; adb timing makes the hold approximate.
  if [[ "$n" -ge 8 && "$n" -le 18 ]]; then ok "hold ← 1 s → $n keys (≈ 13 expected)"; else no "hold ← 1 s → $n keys (want ≈ 13)"; fi
}

# ---------------------------------------------------------------- mac: types on the Mac (greenlight)
settled() { # wait until the scratch document's text stops changing (2 s unchanged, at most <secs>)
  local last="" now _ same=0
  for _ in $(seq 1 "$1"); do
    sleep 1; now="$(mac_scratch_text)"
    if [[ -n "$now" && "$now" == "$last" ]]; then same=$((same + 1)); [[ $same -ge 2 ]] && return 0; else same=0; fi
    last="$now"
  done
  return 1
}

mac_subst_off() { # best effort: the scratch document's Edit → Substitutions items off (per document, as in WP1)
  osascript >/dev/null 2>&1 <<'AS'
tell application "System Events" to tell process "TextEdit"
  set m to menu 1 of menu item "Substitutions" of menu "Edit" of menu bar 1
  repeat with nm in {"Smart Quotes", "Smart Dashes", "Text Replacement"}
    if exists menu item nm of m then
      if value of attribute "AXMenuItemMarkChar" of menu item nm of m is not missing value then click menu item nm of m
    end if
  end repeat
end tell
AS
}

macrun() {
  local corpus="$out/corpus-m2wp4.txt" typed="$out/typed.txt" first xy _ copy
  trap 'log_stop; osascript -e "tell application \"TextEdit\" to close (every document whose name starts with \"m2wp4-\") saving no" >/dev/null 2>&1' EXIT
  # The WP1 corpus without its emoji (untypable by design), then the whole Option layer on one line,
  # led by a digit so macOS's auto-capitalisation has no first letter to touch.
  { head -n 7 "$root/probes/wp1/corpus.txt"; printf 'é — “”\n0'; awk -F'\t' '$1 == "single" || $1 == "dead" { print $3 }' "$here/us-option-layer.tsv" \
      | python3 -I -c 'import sys; seen=[]; [seen.append(c) for c in sys.stdin.read().split("\n") if len(c) == 1 and ord(c) > 127 and c not in seen]; print("".join(seen))'; } >"$corpus"
  first="$(head -n 1 "$corpus")"
  log_start
  mac_focus_scratch "$root/tmp/m2wp4-typed.txt" || { no "scratch TextEdit document didn't come to the front"; return; }
  mac_subst_off && echo "note: TextEdit substitutions switched off for the scratch document" || echo "note: UI scripting not allowed; substitutions stay on (diff-corpus tags them)"
  relaunch "$pkg" --ez hidDryRun false --es probeClipB64 "$(base64 <"$corpus" | tr -d '\n')" || { echo "cannot start $pkg" >&2; exit 2; }
  sleep 1.5; ui
  has "$pkg" "Connected to the Mac" || { no "the link isn't up (strip doesn't read 'Connected to the Mac')"; return; }
  keyboard_up hid_tap || return
  # The clip on Gboard's toolbar when it's offered, else in its Clipboard panel (as in WP2), closed after.
  local panel=""
  ui
  if ! xy="$(nodes "$out/ui.xml" "$G" prefix "$first")"; then
    xy="$(at "$G" Clipboard)" || { no "no Gboard clipboard button"; return; }
    hid_tap "$pkg" $xy
    panel=1
    sleep 1; ui
    xy="$(nodes "$out/ui.xml" "$G" prefix "$first")" || { no "Gboard didn't offer the corpus clip (toolbar or panel)"; return; }
  fi
  hid_tap "$pkg" $xy
  # ~500 keys at ~24 ms each: wait for the typing to finish, not for a line count.
  settled 60 || no "the scratch document was still changing after 60 s"
  mac_scratch_text >"$typed"
  head -n 8 "$corpus" >"$out/corpus8.txt"; head -n 8 "$typed" >"$out/typed8.txt"
  "$root/probes/wp1/diff-corpus.sh" "$out/corpus8.txt" "$out/typed8.txt" | tee "$out/diff.txt"
  # A differing line tagged "substitution?" is a macOS text substitution (WP1: line-start capitalisation by
  # the global "Capitalize words automatically"), not HID loss; any other difference is a failure.
  local diffs subst
  diffs=$(grep -cE '^\[[a-z0-9-]+\] line [0-9]+:' "$out/diff.txt")
  subst=$(grep -cE '^\[[a-z0-9-]+\] line [0-9]+:.*substitution\?' "$out/diff.txt")
  if [[ "$diffs" -eq "$subst" ]]; then ok "WP1 corpus: no HID loss ($subst line(s) differ only by a macOS substitution)"; else no "corpus diff: $((diffs - subst)) line(s) differ beyond substitutions (see $out/diff.txt)"; fi
  if [[ "$(sed -n 9p "$corpus")" == "$(sed -n 9p "$typed")" ]]; then ok "Option layer line: all $(( $(sed -n 9p "$corpus" | wc -m) - 2 )) characters exact"; else no "Option layer line differs (see $typed)"; fi
  grep -q 'HID input refused\|HID send failed' "$out/logcat.txt" && no "logcat shows refused or failed input"

  # ⌘A, ⌘C with sticky ⌘ + Gboard keys, then ⌘V into a second scratch document.
  copy="$(mac_scratch_text)"
  if [[ -n "$panel" ]]; then
    ui; xy="$(at "$G" "Hide clipboard")" || xy="$(at "$G" Clipboard)" || { no "can't close Gboard's clipboard panel"; return; }
    hid_tap "$pkg" $xy; sleep 1
  fi
  ui; hid_tap "$pkg" $(at "$pkg" "⌘ off"); ui; hid_tap "$pkg" $(at "$G" a); sleep 0.5
  ui; hid_tap "$pkg" $(at "$pkg" "⌘ off"); ui; hid_tap "$pkg" $(at "$G" c); sleep 0.5
  mac_focus_scratch "$root/tmp/m2wp4-pasted.txt" || { no "second scratch document didn't come to the front"; return; }
  ui; hid_tap "$pkg" $(at "$pkg" "⌘ off"); ui; hid_tap "$pkg" $(at "$G" v)
  settled 20 || no "the pasted document was still changing after 20 s"
  [[ "$(mac_scratch_text)" == "$copy" ]] && ok "⌘A ⌘C, then ⌘V into a new document: identical text" || no "⌘V'd text differs from the copied text"
}

launchrun() {
  local front
  trap 'osascript -e "tell application \"TextEdit\" to close (every document whose name starts with \"m2wp4-\") saving no" >/dev/null 2>&1' EXIT
  relaunch "$pkg" --ez hidDryRun false || { echo "cannot start $pkg" >&2; exit 2; }
  sleep 1.5; ui
  has "$pkg" "Connected to the Mac" || { no "the link isn't up"; return; }
  mac_focus_scratch "$root/tmp/m2wp4-launch.txt" || { no "scratch document didn't come to the front"; return; }
  hid_tap "$pkg" $(at "$pkg" "Launch Claudesk")
  sleep 3
  front="$(lsappinfo info -only name "$(lsappinfo front)" 2>/dev/null | sed -E 's/.*"name"="?([^"]*)"?.*/\1/')"
  [[ "$front" == Claudesk ]] && ok "Launch Claudesk → Claudesk is in front" || no "Launch Claudesk → '$front' in front"
}

case "$mode" in
  dry) dry ;;
  mac) macrun ;;
  launch) launchrun ;;
  *) sed -n '2,31p' "$0" >&2; exit 2 ;;
esac
echo "drive-keyboard $mode: $fails failure(s)"
[[ $fails -eq 0 ]]
