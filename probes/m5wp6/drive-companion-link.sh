#!/usr/bin/env bash
# M5 WP6: Companion over the Claudesk link, on the phone, against the WP3 stand-in (never the real Claudesk).
#
#   bash probes/m5wp6/drive-companion-link.sh <mode> <out>
#     tiles       fixture companion-tiles (alpha idle, beta running at center stage, gamma awaiting_input): the
#                 tiles read tile-1-idle, tile-2-running-center, tile-3-awaiting_input, their names, tiles 4–9 empty and
#                 disabled; then the fixture's status push (alpha → background_work, 20 s) and reorder (gamma, alpha,
#                 beta; 22 s) → the tiles follow
#     keys-tiles  dry_tap tile 3, New, Focus Claudesk → the stand-in logs focus_workspace ws-3, new_workspace,
#                 activate, in that order; the outline moves to tile 3; logcat names keys only (no name, no id)
#     down        the stand-in stopped → within 30 s every tile, New and Focus Claudesk read disabled while the
#                 shortcut row stays enabled (the HID dry run); a tap on a disabled tile adds no request
#     surface     the stand-in answers activate with surface_absent → the Companion screen shows its words
#                 (companion-notice) and logcat carries only code=surface_absent
#     nine        fixture companion-nine (ten 40-character names): nine tiles, no 10th; the safe-area guard passes;
#                 a screenshot (tiles.png) for the clipping look
#     keys        (Phase 3) first, with the dry run OFF and the HID link off (a read-only dump, no tap): every token,
#                 ⏎, arrow and Esc enabled (they ride the link) while ⌘Tab is disabled (HID): a key gated on the wrong
#                 carrier can't hide behind the dry run (P3.verify-human.1). Then, back in the dry run, focus on beta
#                 (ws-2, terminal): dry_tap 1, A, ⏎, ↑, Esc → the stand-in logs keys to ws-2 ["1"], ["A"], ["enter"],
#                 ["up"], ["esc"] in order; logcat names keys and counts only
#     target      (Phase 3) fixture companion-target: the key-target line reads target-terminal, then (15 s)
#                 target-prompt, then (30 s) target-picker with "Claudesk is behind"; over the picker a token is disabled
#                 and ↓ goes as a picker action (M5 WP7)
#     commands    (M5 WP7) fixture companion-commands: with the dry run OFF, Clear, Restore and the eight phrases are
#                 enabled (link keys). On alpha one tap on Clear sends nothing ("Clear?"), two send run_command clear;
#                 Restore sends session_restore; on beta (clear only) Restore isn't on screen; on gamma neither is
#     picker      (M5 WP7) New → target-picker; ↓ ↓ ↑ ⏎ → picker down, down, up, enter and no keys; the pick is at
#                 center stage; New, Esc → cancel. Over the picker: tokens, phrases, ← → and Clear disabled. Then the
#                 same with no workspace open (fixture companion-empty)
#     phrases     (M5 WP7) each of the eight phrase keys → one keys request of its length, never enter, send_prompt or
#                 deliver_text; logcat names phrase1…phrase8 only
#     legs        (Phase 4) one stand-in on the tailnet and Wi-Fi addresses, one connection per phone like Claudesk
#                 (--one-connection); the phone is seeded with a Wi-Fi address nothing answers on → the strip asks
#                 "Can't reach Claudesk" (Use tailnet is in the Claudesk panel, M8 WP2) and no tailnet connection is opened by
#                 itself; dry_tap Use tailnet → up on the tailnet; the stand-in restarted (a drop, same network) → back
#                 on the tailnet with no question. Grants ACCESS_LOCAL_NETWORK for the run (restored at exit)
#     retry       (M8 WP2) the phone seeded as in legs, Wi-Fi unanswered → the strip is one row with Retry Wi-Fi, inside the
#                 safe area, also at the largest font size (screenshots; the operator's font size is put back). The
#                 Claudesk panel offers Scan code and Use tailnet; a tap on the latter → "Tailnet didn't answer", and
#                 Retry Wi-Fi goes back. Once the pause between tries is long, the stand-in answers on
#                 that Wi-Fi address: dry_tap Retry Wi-Fi → a new Wi-Fi try at once, and the link is up.
#                 Nothing listens on the seeded tailnet address, so
#                 Tailscale may be on or off on the phone (run with it off so far). Grants ACCESS_LOCAL_NETWORK for the run (restored at exit)
#     scroll      (M5 WP7) a drag up the strip → scroll left with positive lines, down → negative; after the ◧/◨ toggle
#                 → right; the stand-in's lines add up to the app's own count; a drag from the strip's outer edge scrolls
#                 and the app stays in front (no back gesture). Then with 0.5 s answers: fewer requests than finger steps,
#                 none lost; then with scroll refused: one request and one notice for a whole drag. Then the momentum: a forced
#                 fling (--ei scrollFlingDp) goes on after the release, its lines all arrive, and it decays to a stop;
#                 a press stops a long one at once; one that reaches the end of the content stops with no notice
#     hold        (Phase 3) the stand-in answers 0.5 s late (--fault slow=0.5): ↑ held ~2 s (dry_hold) → fewer keys
#                 requests than presses (batched), each ≤ 64, and the stand-in's `up` entries add up to the app's
#                 batch counts (nothing lost, nothing doubled)
#     all         every mode above in order
#   env: PORT (default random 20000-39999; never 47823/47824), UP_WAIT=25 (s), APK, STAMP
#   Self-test (stub adb, no phone): probes/m5wp6/test-drive-companion-link.sh
#
# Each run: preflight (one phone, unlocked, the release app not in front), install the debug APK if it changed, export
# the phone's link certificate (the stand-ins pin it), then per mode start a stand-in bound to the Mac's ONE tailnet
# address and seed the phone's pins with it (`--es linkSeed`, which replaces any pairing, e.g. Claudesk's dev build),
# and ABORT unless the stand-in logged the phone's connection: nothing here can reach the real Claudesk. The app runs in
# the HID dry run with the HID link off (`--ez hidDisconnect true --ez hidDryRun true`): nothing reaches the Mac.
# Mid-run assertions read the phone's log buffer (`adb logcat -d`), marked by the phone's clock.
#
# Safety: taps only through dry_tap (lib-adb-guard: the dry-run banner on the app's own window, then guard); starts
# only the app's MainActivity, with relaunch; no text, no keys, no Mac focus. At exit the stand-ins are killed, the dry
# run is turned off, and the operator's real pairing is put back (probes/lib-link-pins.sh: no re-pair after a run), or the link is held off (`linkOff`) if nothing was saved. Raw results: <out>/ (keep it under the gitignored
# probes/m5wp6/run-*/). Logs are hygiene-checked (no address, .local name or fingerprint; no workspace name).
# Exit: 0 pass, 1 a check failed, 2 usage/setup, 3 install blocked or a guard refused, 4 the app never answered,
# 5 phone locked or busy, 6 hygiene failed.
# SC2319: `[[ … ]]; check "…" $?` passes the test's own result on purpose.
# (SC2154: lib-companion-link.sh sets pkg, addr, port, fp, up_mark, …)
# shellcheck disable=SC2319,SC2154
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
# shellcheck source=../../scripts/lib-adb-guard.sh
. "$root/scripts/lib-adb-guard.sh"
# shellcheck source=../lib-link-hygiene.sh
. "$here/../lib-link-hygiene.sh"
# shellcheck source=../lib-link-pins.sh
. "$here/../lib-link-pins.sh"
# shellcheck source=../lib-companion-link.sh
. "$here/../lib-companion-link.sh"
MODES="tiles keys-tiles down surface nine keys target commands picker phrases scroll hold legs retry"

mode="${1:-}"; out="${2:-}"
case " $MODES all " in *" $mode "*) ;; *) mode="" ;; esac
[[ -n "$mode" && -n "$out" ]] || { echo "usage: $0 ${MODES// /|}|all <out>" >&2; exit 2; }
PORT="${PORT:-$((20000 + RANDOM % 20000))}"
case "$PORT" in 47823 | 47824) echo "refusing Claudesk's own port $PORT" >&2; exit 2 ;; esac
mkdir -p "$out"
out="$(cd "$out" && pwd)"
# The stand-ins append to their logs, so an earlier run's lines in a reused <out> would count as this run's (they would
# also satisfy link_up's "the phone is on the stand-in" check). Only this driver's own files are dropped.
for f in "$out"/*.log "$out"/*/requests.jsonl; do [[ -f "$f" ]] && rm -f "$f"; done

PHRASES=() # the short replies' descriptions, from the key table a unit test holds to the app
while IFS=$'\t' read -r _k _d _; do case "$_k" in phrase*) PHRASES+=("$_d") ;; esac; done <"$root/probes/m4wp3/keys.tsv"
[[ ${#PHRASES[@]} -gt 0 ]] || { echo "no phrase rows in probes/m4wp3/keys.tsv" >&2; exit 2; }
phrase_tokens() { # <description>: its reply as the stand-in logs it, "<8>,<2>" (LinkClaudeskActions.phraseTokens)
  local t="${1#Phrase }" o=""
  while [[ -n "$t" ]]; do o="$o,<$(printf %s "${t:0:8}" | wc -m | tr -d ' ')>"; t="${t:8}"; done
  printf '%s' "${o#,}"
}
cl_preflight

mode_tiles() {
  standin tiles companion-tiles.json
  link_up tiles
  local m="$up_mark"
  dump || { check "tiles: the Companion screen was dumped" 1; stop_standin; next_port; return; }
  cp "$out/nodes.txt" "$out/tiles-before.txt"
  [[ -n "$(row 'tile-1-idle')" && -n "$(row 'tile-2-running-center')" && -n "$(row 'tile-3-awaiting_input')" ]]
  check "tiles: slot 1 alpha idle, slot 2 beta running at center stage, slot 3 gamma awaiting input" $?
  [[ "$(row 'tile-1-idle' | cut -f3)" == *alpha* && "$(row 'tile-2-running-center' | cut -f3)" == *beta* && "$(row 'tile-3-awaiting_input' | cut -f3)" == *gamma* ]]
  st=$?; check "tiles: each tile shows its workspace's name ($(row 'tile-1-idle' | cut -f3) / $(row 'tile-2-running-center' | cut -f3) / $(row 'tile-3-awaiting_input' | cut -f3))" $st
  local n bad=0
  for n in 4 5 6 7 8 9; do [[ "$(state "tile-$n-empty")" == disabled ]] || bad=1; done
  for n in 1 2 3; do [[ "$(state "tile-$n-[a-z_]+(-center)?")" == enabled ]] || bad=1; done
  [[ $bad == 0 ]]; check "tiles: tiles 1–3 enabled, 4–9 empty and disabled" $?
  [[ "$(state 'Workspace new')" == enabled && "$(state 'Focus Claudesk')" == enabled ]]; check "tiles: New and Focus Claudesk enabled" $?
  shot tiles-before
  wait_line "$m" 'link: status state=background_work' 30 >/dev/null; local r1=$?
  sleep 3
  dump
  cp "$out/nodes.txt" "$out/tiles-after.txt"
  [[ $r1 == 0 && -n "$(row 'tile-1-awaiting_input')" && -n "$(row 'tile-2-background_work')" && -n "$(row 'tile-3-running-center')" ]]
  check "tiles: after the status push and the reorder → gamma, alpha (background work), beta (center)" $?
  [[ "$(row 'tile-2-background_work' | cut -f3)" == *alpha* ]]; check "tiles: the renamed slot shows alpha's name" $?
  shot tiles-after
  since "$m" >"$out/tiles.logcat"
  stop_standin; next_port
}

mode_keys_tiles() {
  standin keystiles companion-tiles.json
  link_up keystiles
  local m="$up_mark"
  dump || { check "keys-tiles: the Companion screen was dumped" 1; stop_standin; next_port; return; }
  local mk; mk="$(mark)"
  tap 'tile-3-awaiting_input' || check "keys-tiles: tile 3 was on screen" 1
  wait_line "$mk" 'companion key=agent3' 10 >/dev/null
  tap 'Workspace new' || check "keys-tiles: New was on screen" 1
  wait_line "$mk" 'companion key=newWorkspace' 10 >/dev/null
  tap 'Focus Claudesk' || check "keys-tiles: Focus Claudesk was on screen" 1
  wait_line "$mk" 'link: result type=activate' 10 >/dev/null
  sleep 1
  requests keystiles >"$out/keystiles-requests.txt"
  [[ "$(cat "$out/keystiles-requests.txt")" == "$(printf 'focus_workspace ws-3 ok\nnew_workspace - ok\nactivate - ok')" ]]
  st=$?; check "keys-tiles: the stand-in got focus_workspace ws-3, new_workspace, activate, in order ($(tr '\n' ';' <"$out/keystiles-requests.txt"))" $st
  since "$mk" >"$out/keystiles.logcat"
  grep -F 'companion key=agent3' "$out/keystiles.logcat" >/dev/null && grep -F 'companion key=newWorkspace' "$out/keystiles.logcat" >/dev/null &&
    grep -F 'companion key=focusClaudesk' "$out/keystiles.logcat" >/dev/null
  check "keys-tiles: logcat names the keys (agent3, newWorkspace, focusClaudesk)" $?
  if grep -E 'alpha|beta|gamma|ws-[0-9]' "$out/keystiles.logcat" >/dev/null; then false; else true; fi
  check "keys-tiles: no workspace name or id in logcat" $?
  sleep 1
  dump
  [[ -n "$(row 'tile-3-awaiting_input-center')" && -z "$(row 'tile-2-running-center')" ]]; check "keys-tiles: the outline moved to tile 3 (Claudesk's new center stage)" $?
  stop_standin; next_port
}

mode_down() {
  standin down companion-tiles.json
  link_up down
  local m="$up_mark"
  stop_standin
  local t=0 n bad
  while ((t < 30)); do
    dump
    bad=0
    for n in 1 2 3; do [[ "$(state "tile-$n-[a-z_]+(-center)?")" == disabled || -n "$(row "tile-$n-empty")" ]] || bad=1; done
    [[ "$(state 'Workspace new')" == disabled && "$(state 'Focus Claudesk')" == disabled ]] || bad=1
    [[ $bad == 0 ]] && break
    sleep 2; t=$((t + 2))
  done
  [[ $bad == 0 ]]; check "down: the stand-in stopped → every tile, New and Focus Claudesk disabled (~${t}s)" $?
  # Phase 3: Esc goes over the link as keys ["esc"], so it is a link key now: disabled with the link down. The HID
  # exception is ⌘Tab, ⌘Space, ⌃↑, ⌘C/V/Z.
  [[ "$(state 'Shortcut ⌘Tab')" == enabled && "$(state 'Esc key')" == disabled ]]
  check "down: the shortcut row stays enabled (HID dry run), Esc (a link key since Phase 3) disabled" $?
  local up; up="$(not_in_state disabled "${PHRASES[@]}" 'Command Clear')"
  [[ -z "$up" ]]; check "down: Clear and the phrases disabled (not:${up:- none})" $?
  up="$(not_in_state disabled 'Scroll strip' 'Scroll panel left')"
  [[ -z "$up" ]]; check "down: the scroll strip and its toggle disabled (not:${up:- none})" $?
  # The stand-in is stopped, so it can't log a request: the app's own log is the evidence (no key line for New).
  local tm; tm="$(mark)"
  tap 'Workspace new' || true # disabled: dry_tap still touches; the app must send nothing
  sleep 2
  if since "$tm" | grep -F 'companion key=newWorkspace' >/dev/null; then false; else true; fi
  check "down: a tap on a disabled link key sends nothing (no companion key=newWorkspace)" $?
  shot down
  since "$m" >"$out/down.logcat"
  next_port
}

mode_surface() {
  standin surface companion-tiles.json --fault reject=activate:surface_absent
  link_up surface
  local m="$up_mark"
  dump
  local mk; mk="$(mark)"
  tap 'Focus Claudesk' || check "surface: Focus Claudesk was on screen" 1
  wait_line "$mk" 'link: result type=activate ok=false code=surface_absent' 10 >/dev/null; check "surface: the phone logged activate → code=surface_absent" $?
  sleep 1
  dump
  local words
  words="$(row 'companion-notice' | cut -f3)"
  [[ "$words" == "That isn't available in this workspace right now." ]]; check "surface: the notice shows Claudesk's own words (\"$words\")" $?
  shot surface-notice
  since "$mk" >"$out/surface.logcat"
  if grep -F "available in this workspace" "$out/surface.logcat" >/dev/null; then false; else true; fi
  check "surface: Claudesk's message never reaches logcat (code only)" $?
  sleep 6
  dump
  # Phase 3: once the notice clears, the same box shows the key-target line (→ <name> · <panel>), or nothing.
  local after; after="$(row 'companion-notice' | cut -f3)"
  [[ "$after" == - || "$after" == *" → "* ]]; check "surface: the notice clears after ~6 s (now: $after)" $?
  stop_standin; next_port
}

mode_nine() {
  standin nine companion-nine.json
  link_up nine
  local m="$up_mark"
  dump
  local n bad=0
  for n in 1 2 3 4 5 6 7 8 9; do [[ -n "$(row "tile-$n-[a-z_]+(-center)?")" && -z "$(row "tile-$n-empty")" ]] || bad=1; done
  [[ $bad == 0 ]]; check "nine: nine full tiles (the 10th workspace, slot null, has none)" $?
  "$root/scripts/check-ui-safe-area.sh" "$pkg" "Focus Claudesk" >"$out/safe-area.txt" 2>&1
  st=$?; check "nine: every node inside the safe area ($(tail -1 "$out/safe-area.txt"))" $st
  shot tiles-nine
  stop_standin; next_port
}

mode_keys() {
  standin keys companion-tiles.json
  link_up keys
  # The carrier check, dry run OFF (HID link off): read only, no tap, so no banner is needed.
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun false --es uiMode Companion >/dev/null 2>&1
  sleep 2
  dump || { check "keys: the Companion screen was dumped (dry run off)" 1; stop_standin; next_port; return; }
  cp "$out/nodes.txt" "$out/keys-dryrun-off.txt"
  local k off=""
  for k in 'Type 1' 'Type 2' 'Type 3' 'Type 4' 'Type 5' 'Type A' 'Type B' 'Type C' 'Type Return' 'Arrow up' 'Arrow down' 'Arrow left' 'Arrow right' 'Esc key'; do
    [[ "$(state "$k")" == enabled ]] || off="$off [$k]"
  done
  [[ -z "$off" && "$(state 'Shortcut ⌘Tab')" == disabled ]]
  st=$?; check "keys: with the HID link off and no dry run, the link keys are enabled (off:${off:- none}) and ⌘Tab is not ($(state 'Shortcut ⌘Tab'))" $st
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion >/dev/null 2>&1
  sleep 2
  dump || { check "keys: the Companion screen was dumped" 1; stop_standin; next_port; return; }
  [[ -n "$(row 'target-terminal')" ]]; st=$?; check "keys: the key target reads beta · terminal ($(row 'target-terminal' | cut -f3))" $st
  local mk n; mk="$(mark)"
  for n in 'Type 1' 'Type A' 'Type Return' 'Arrow up' 'Esc key'; do
    tap "$n" || check "keys: '$n' was on screen" 1
    sleep 1
  done
  wait_line "$mk" 'link: result type=keys' 10 >/dev/null
  sleep 2
  requests keys | grep '^keys' >"$out/keys-requests.txt"
  [[ "$(cat "$out/keys-requests.txt")" == "$(printf 'keys ws-2 ok 1\nkeys ws-2 ok A\nkeys ws-2 ok enter\nkeys ws-2 ok up\nkeys ws-2 ok esc')" ]]
  st=$?; check "keys: the stand-in got keys to ws-2: 1, A, enter, up, esc, in order ($(tr '\n' ';' <"$out/keys-requests.txt"))" $st
  since "$mk" >"$out/keys.logcat"
  [[ "$(grep -c 'companion keys batch n=1' "$out/keys.logcat" || true)" == 5 ]]; check "keys: five one-key batches logged by count" $?
  if grep -E 'alpha|beta|gamma|ws-[0-9]' "$out/keys.logcat" >/dev/null; then false; else true; fi
  check "keys: no workspace name or id in logcat" $?
  stop_standin; next_port
}

mode_target() {
  standin target companion-target.json
  link_up target
  local m="$up_mark"
  dump
  [[ -n "$(row 'target-terminal')" ]]; st=$?; check "target: terminal first ($(row 'target-terminal' | cut -f3))" $st
  wait_line "$m" 'link: focus panel=prompt' 30 >/dev/null
  sleep 1; dump
  [[ -n "$(row 'target-prompt')" ]]; st=$?; check "target: then the Prompt ($(row 'target-prompt' | cut -f3))" $st
  wait_line "$m" 'link: focus panel=picker active=false' 30 >/dev/null
  sleep 1; dump
  [[ -n "$(row 'target-picker')" && "$(row 'target-picker' | cut -f3)" == "picker → "*"Claudesk is behind"* ]]
  st=$?; check "target: then the picker, with Claudesk behind ($(row 'target-picker' | cut -f3))" $st
  shot target-picker
  [[ "$(state 'Type 1')" == disabled && "$(state 'Arrow down')" == enabled ]]
  check "target: over the picker a token is off and ↓ is on (Claudesk behind never gates a key)" $?
  local mk; mk="$(mark)"
  tap 'Arrow down' || check "target: ↓ was on screen" 1
  wait_line "$mk" 'link: result type=picker' 10 >/dev/null
  [[ "$(requests target)" == 'picker - ok down' ]]; st=$?; check "target: ↓ over the picker is a picker action, not keys ($(requests target | tr '\n' ';'))" $st
  stop_standin; next_port
}

mode_commands() {
  standin commands companion-commands.json
  link_up commands
  # The carrier check, dry run OFF (HID link off): read only, no tap.
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun false --es uiMode Companion >/dev/null 2>&1
  sleep 2
  dump || { check "commands: the Companion screen was dumped (dry run off)" 1; stop_standin; next_port; return; }
  local off; off="$(not_in_state enabled "${PHRASES[@]}" 'Command Clear' 'Command Restore')"
  [[ -z "$off" && "$(state 'Shortcut ⌘Tab')" == disabled ]]
  check "commands: with the HID link off and no dry run, Clear, Restore and the phrases are enabled (off:${off:- none})" $?
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion >/dev/null 2>&1
  sleep 2
  dump || { check "commands: the Companion screen was dumped" 1; stop_standin; next_port; return; }
  shot commands
  local mk; mk="$(mark)"
  tap 'Command Clear' || check "commands: Clear was on screen" 1
  shot commands-armed
  wait_line "$mk" 'companion key=clear armed' 10 >/dev/null
  sleep 4 # past the 3 s window
  [[ -z "$(requests commands)" ]] && since "$mk" | grep -F 'companion key=clear armed' >/dev/null
  check "commands: one tap on Clear arms it and sends nothing" $?
  tap2 'Command Clear' || check "commands: Clear was on screen" 1
  wait_line "$mk" 'link: result type=run_command' 10 >/dev/null
  tap 'Command Restore' || check "commands: Restore was on screen" 1
  sleep 2
  requests commands >"$out/commands-requests.txt"
  [[ "$(cat "$out/commands-requests.txt")" == "$(printf 'run_command ws-1 ok clear\nrun_command ws-1 ok session_restore')" ]]
  st=$?; check "commands: two taps clear once, Restore restores, both on alpha ($(tr '\n' ';' <"$out/commands-requests.txt"))" $st
  tap 'tile-2-idle' || check "commands: tile 2 was on screen" 1
  sleep 2; dump
  [[ -n "$(row 'tile-2-idle-center')" && "$(state 'Command Clear')" == enabled && -z "$(row 'Command Restore')" ]]
  check "commands: beta offers Clear only → no Restore key" $?
  # Clear stayed enabled across the switch, so its gesture is the one it had on alpha: the guard must still arm on beta
  # (a key that kept the old workspace shows no "Clear?" and would let a second tap through).
  tap 'Command Clear' || check "commands: Clear was on screen on beta" 1
  shot commands-armed-beta
  dump # a key's row has no text: the cap is read from the dump itself
  grep -F 'text="Clear?"' "$out/ui.xml" >/dev/null; check "commands: on beta one tap asks too (Clear? is on screen)" $?
  [[ "$(requests commands | wc -l | tr -d ' ')" == 3 ]]; check "commands: … and sends nothing" $?
  tap 'tile-3-idle' || check "commands: tile 3 was on screen" 1
  sleep 2; dump
  [[ -n "$(row 'tile-3-idle-center')" && -z "$(row 'Command Clear')" && -z "$(row 'Command Restore')" ]]
  check "commands: gamma offers neither → neither key" $?
  since "$mk" >"$out/commands.logcat"
  stop_standin; next_port
}

picker_round() { # <name> <its center tile after the pick> <workspace in focus: yes|no>
  local name="$1" mk k off; mk="$(mark)"
  tap 'Workspace new' || check "$name: New was on screen" 1
  wait_line "$mk" 'link: focus panel=picker' 10 >/dev/null
  sleep 1; dump
  [[ -n "$(row 'target-picker')" ]]; st=$?; check "$name: New opens the picker, and the key target says so ($(row 'target-picker' | cut -f3))" $st
  off="$(not_in_state disabled 'Type 1' 'Type A' "${PHRASES[@]}" 'Arrow left' 'Arrow right' 'Command Clear')"
  [[ -z "$off" && -z "$(not_in_state enabled 'Arrow up' 'Arrow down' 'Type Return' 'Esc key')" ]]
  check "$name: over the picker only ↑ ↓ ⏎ Esc are on (wrongly on:${off:- none})" $?
  shot "$name"
  for k in 'Arrow down' 'Arrow down' 'Arrow up' 'Type Return'; do tap "$k" || check "$name: '$k' was on screen" 1; done
  sleep 2; dump
  [[ -n "$(row "$2")" && -z "$(row 'target-picker')" ]]; check "$name: the pick is at center stage ($2)" $?
  tap 'Workspace new' || check "$name: New was on screen" 1
  sleep 2
  tap 'Esc key' || check "$name: Esc was on screen" 1
  sleep 2
  requests "$name" >"$out/$name-requests.txt"
  [[ "$(cat "$out/$name-requests.txt")" == "$(printf '%s\n' 'new_workspace - ok' 'picker - ok down' 'picker - ok down' 'picker - ok up' 'picker - ok enter' 'new_workspace - ok' 'picker - ok cancel')" ]]
  st=$?; check "$name: New, down, down, up, enter, New, cancel in order, and no keys ($(tr '\n' ';' <"$out/$name-requests.txt"))" $st
  since "$mk" >"$out/$name.logcat"
}

mode_picker() {
  standin picker companion-commands.json
  link_up picker
  dump || { check "picker: the Companion screen was dumped" 1; stop_standin; next_port; return; }
  picker_round picker 'tile-4-idle-center'
  stop_standin; next_port
  standin picker-empty companion-empty.json
  link_up picker-empty
  dump || { check "picker-empty: the Companion screen was dumped" 1; stop_standin; next_port; return; }
  [[ "$(state 'Arrow down')" == disabled && "$(state 'Workspace new')" == enabled ]]
  check "picker-empty: with no workspace open the arrows are off and New is on" $?
  picker_round picker-empty 'tile-1-idle-center'
  stop_standin; next_port
}

mode_phrases() {
  standin phrases companion-commands.json
  link_up phrases
  dump || { check "phrases: the Companion screen was dumped" 1; stop_standin; next_port; return; }
  local mk k n; mk="$(mark)"
  for k in "${PHRASES[@]}"; do tap "$k" || check "phrases: '$k' was on screen" 1; done
  sleep 2
  requests phrases >"$out/phrases-requests.txt"
  # The stand-in logs a longer token by its length only (<8> = "continue"), so the words stay out of the run's logs.
  [[ "$(cat "$out/phrases-requests.txt")" == "$(for k in "${PHRASES[@]}"; do echo "keys ws-1 ok $(phrase_tokens "$k")"; done)" ]]
  st=$?; check "phrases: one keys request each, in tokens of the phrase's length, nothing else ($(tr '\n' ';' <"$out/phrases-requests.txt"))" $st
  since "$mk" >"$out/phrases.logcat"
  [[ "$(grep -oE 'companion key=[A-Za-z0-9]+' "$out/phrases.logcat" | tr '\n' ' ')" == "$(for n in 1 2 3 4 5 6 7 8; do printf 'companion key=phrase%s ' "$n"; done)" ]]
  check "phrases: logcat names phrase1…phrase8" $?
  if grep -E 'companion ' "$out/phrases.logcat" | grep -vE 'companion (key=phrase[1-8]|keys batch n=1)$' >/dev/null; then false; else true; fi
  check "phrases: … and never the words" $?
  stop_standin; next_port
}

# strip_drag <dx px from the strip's centre> <up|down>: a 1.2 s drag along the middle of the strip, 300 px
strip_drag() {
  local xy x y
  xy="$(centre 'Scroll strip')"
  [[ -n "$xy" ]] || return 1
  read -r x y <<<"$xy"
  if [[ "$2" == up ]]; then
    dry_drag "$pkg" $((x + $1)) $((y + 150)) $((x + $1)) $((y - 150)) 1200 12
  else
    dry_drag "$pkg" $((x + $1)) $((y - 150)) $((x + $1)) $((y + 150)) 1200 12
  fi
}
# scroll_sum <stand-in> <panel>: "<requests> <sum of lines> <smallest> <largest>" of its ok scroll requests
scroll_sum() {
  python3 -I - "$out/$1/requests.jsonl" "$2" <<'PY' 2>/dev/null || echo "0 0 0 0"
import json, sys
n = [r["lines"] for r in map(json.loads, open(sys.argv[1])) if r.get("type") == "scroll" and r.get("ok") and r.get("panel") == sys.argv[2]]
print(len(n), sum(n), min(n, default=0), max(n, default=0))
PY
}
app_sum() { # <mark> <panel>: "<gestures> <steps> <lines>" the app counted
  since "$1" | awk -v p="panel=$2" '/companion scroll end/ && index($0, p " ") { g++; for (i = 1; i <= NF; i++) { split($i, a, "="); if (a[1] == "steps") s += a[2]; if (a[1] == "lines") l += a[2] } } END { print g + 0, s + 0, l + 0 }'
}

mode_scroll() {
  local mk n sum lo hi g steps lines
  standin scroll companion-commands.json
  link_up scroll
  dump || { check "scroll: the Companion screen was dumped" 1; stop_standin; next_port; return; }
  [[ "$(state 'Scroll strip')" == enabled && -n "$(row 'scroll-panel-left')" ]]; check "scroll: the strip is on, set to the left panel" $?
  shot scroll-left
  mk="$(mark)"
  strip_drag 0 up || check "scroll: the strip was on screen" 1
  wait_line "$mk" 'companion scroll end' 10 >/dev/null; sleep 1
  read -r n sum lo hi <<<"$(scroll_sum scroll left)"
  read -r g steps lines <<<"$(app_sum "$mk" left)"
  [[ "$n" -ge 1 && "$lo" -gt 0 && "$sum" == "$lines" ]]; check "scroll: finger up → $n scroll left, all positive, $sum lines = the app's $lines" $?
  mk="$(mark)"
  tap 'scroll-panel-left' || check "scroll: the toggle was on screen" 1
  wait_line "$mk" 'companion scrollPanel=right' 10 >/dev/null; sleep 1
  dump; shot scroll-right
  [[ -n "$(row 'scroll-panel-right')" ]]; check "scroll: the toggle shows the right panel" $?
  mk="$(mark)"
  strip_drag 0 down || check "scroll: the strip was on screen" 1
  wait_line "$mk" 'companion scroll end' 10 >/dev/null; sleep 1
  read -r n sum lo hi <<<"$(scroll_sum scroll right)"
  read -r g steps lines <<<"$(app_sum "$mk" right)"
  [[ "$n" -ge 1 && "$hi" -lt 0 && "$sum" == "$lines" ]]; check "scroll: finger down → $n scroll right, all negative, $sum lines = the app's $lines" $?
  # The strip starts 16 dp from the screen's edge, inside Android's back-gesture zone: a drag from its outer 4 dp.
  mk="$(mark)"
  local dpi; dpi="$(ash wm density | awk -F': ' '/density/ { d = $2 } END { print d + 0 }')"
  strip_drag $((-22 * dpi / 160)) up || check "scroll: the strip was on screen" 1
  wait_line "$mk" 'companion scroll end' 10 >/dev/null; sleep 1
  read -r g steps lines <<<"$(app_sum "$mk" right)"
  [[ "$g" == 1 && "$lines" -gt 0 && "$(front)" == "$pkg"/* ]]; check "scroll: a drag from the strip's outer edge scrolls ($lines lines) and the app stays in front" $?
  if requests scroll | grep -v '^scroll ws-1 ok' >/dev/null; then false; else true; fi; check "scroll: nothing but scroll requests, all for the center-stage workspace" $?
  since "$mk" >"$out/scroll.logcat"
  tap 'scroll-panel-right' || check "scroll: the toggle was on screen" 1 # back to left: the panel outlives a relaunch
  stop_standin; next_port

  standin scroll-slow companion-commands.json --fault slow=0.5
  link_up scroll-slow
  dump
  mk="$(mark)"
  strip_drag 0 up || check "scroll: the strip was on screen (slow)" 1
  wait_line "$mk" 'companion scroll end' 10 >/dev/null; sleep 3
  read -r n sum lo hi <<<"$(scroll_sum scroll-slow left)"
  read -r g steps lines <<<"$(app_sum "$mk" left)"
  [[ "$n" -ge 1 && "$n" -lt "$steps" && "$sum" == "$lines" && "$lines" -gt 0 ]]
  check "scroll: with 0.5 s answers, $n requests for $steps finger steps, $sum of $lines lines arrived" $?
  stop_standin; next_port

  standin scroll-end companion-commands.json --fault reject=scroll:surface_absent
  link_up scroll-end
  dump
  mk="$(mark)"
  strip_drag 0 up || check "scroll: the strip was on screen (refused)" 1
  dump
  [[ "$(row 'companion-notice' | cut -f3)" == "That isn't available"* ]]; check "scroll: a refused scroll shows Claudesk's words" $?
  [[ "$(requests scroll-end | wc -l | tr -d ' ')" == 1 ]]; check "scroll: … after one request, however far the finger goes on" $?
  stop_standin; next_port

  # Momentum. The drag alone is 300 px (~18 lines); the forced fling adds far more.
  standin scroll-fling companion-commands.json
  link_up scroll-fling
  fling_drag 3000 || check "scroll: the strip was on screen (fling)" 1
  wait_line "$fling_mark" 'companion scroll end' 15 >/dev/null; sleep 1
  read -r n sum lo hi <<<"$(scroll_sum scroll-fling left)"
  read -r g steps lines <<<"$(app_sum "$fling_mark" left)"
  [[ "$g" == 1 && "$lines" -gt 40 && "$sum" == "$lines" ]] && ! since "$fling_mark" | grep -F 'stopped' >/dev/null
  check "scroll: a flick keeps going after the release: $lines lines in $n requests, all arrived, and it ends by itself" $?
  # A press on the strip stops a long fling. dry_tap needs ~3 s before it touches, so this one is fast (~5 s long).
  fling_drag 20000 || check "scroll: the strip was on screen (stop)" 1
  tap 'Scroll strip' || check "scroll: the strip was on screen (press)" 1
  wait_line "$fling_mark" 'companion scroll end.*stopped' 5 >/dev/null; check "scroll: a press on the strip stops the fling" $?
  sleep 2
  since "$fling_mark" | sed -n '/companion scroll end.*stopped/,$p' >"$out/after-stop.txt"
  [[ -s "$out/after-stop.txt" ]] && ! grep -E 'companion scroll panel=' "$out/after-stop.txt" >/dev/null
  check "scroll: … at once: no scroll goes out after the press" $?
  stop_standin; next_port

  standin scroll-room companion-commands.json --fault scroll-room=60
  link_up scroll-room
  fling_drag 6000 || check "scroll: the strip was on screen (end of the content)" 1
  wait_line "$fling_mark" 'companion scroll end' 15 >/dev/null; sleep 1
  dump
  [[ "$(requests scroll-room | grep -c 'code=surface_absent' || true)" == 1 && "$(row 'companion-notice' | cut -f3)" == "terminal → "* ]]
  st=$?; check "scroll: a fling that reaches the end stops after one refusal, with no notice (now: $(row 'companion-notice' | cut -f3))" $st
  stop_standin; next_port
}
# fling_drag <dp/s>: a drag up whose release flings at that speed (adb's own touches are too slow to flick).
fling_mark=""
fling_drag() {
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion --ei scrollFlingDp "$1" >/dev/null 2>&1
  sleep 2; dump
  fling_mark="$(mark)"
  strip_drag 0 up
}

mode_hold() {
  standin hold companion-tiles.json --fault slow=0.5
  link_up hold
  dump
  local xy x y mk; xy="$(centre 'Arrow up')"
  [[ -n "$xy" ]] || { check "hold: ↑ was on screen" 1; stop_standin; next_port; return; }
  read -r x y <<<"$xy"
  mk="$(mark)"
  dry_hold "$pkg" "$x" "$y" 2000
  sleep 8 # the queue drains, one 0.5 s answer at a time
  since "$mk" >"$out/hold.logcat"
  local nreq sent ups maxn
  nreq="$(grep -c 'companion keys batch n=' "$out/hold.logcat" || true)"
  sent="$(grep -oE 'companion keys batch n=[0-9]+' "$out/hold.logcat" | awk -F= '{ s += $2 } END { print s + 0 }')"
  maxn="$(grep -oE 'companion keys batch n=[0-9]+' "$out/hold.logcat" | awk -F= '$2 > m { m = $2 } END { print m + 0 }')"
  ups="$(python3 -I - "$out/hold/requests.jsonl" <<'PY' 2>/dev/null || echo 0
import json, sys
print(sum(r.get("keys", []).count("up") for r in map(json.loads, open(sys.argv[1])) if r.get("type") == "keys" and r.get("ok")))
PY
)"
  [[ "$nreq" -ge 1 && "$maxn" -gt 1 && "$nreq" -lt "$sent" ]]
  check "hold: batched (requests=$nreq for $sent presses, largest batch $maxn)" $?
  [[ "$maxn" -le 64 ]]; check "hold: every batch ≤ 64" $?
  [[ "$sent" -gt 0 && "$ups" == "$sent" ]]; check "hold: the stand-in's up entries ($ups) = the app's batched presses ($sent): none lost or doubled" $?
  if grep -F 'companion keys dropped' "$out/hold.logcat" >/dev/null; then false; else true; fi; check "hold: nothing dropped" $?
  stop_standin; next_port
}

mode_legs() {
  local lan wifi_if
  wifi_if="${MAC_IF:-$(networksetup -listallhardwareports 2>/dev/null | awk '/Hardware Port: Wi-Fi/ { getline; print $2; exit }')}"
  lan="$(ipconfig getifaddr "${wifi_if:-en1}" 2>/dev/null || true)"
  [[ -n "$lan" ]] || { check "legs: the Mac has a Wi-Fi address (the phone and the Mac on one network)" 1; return; }
  ash pm grant "$pkg" "$perm" >/dev/null 2>&1
  standin legs companion-tiles.json --bind "$lan" --one-connection
  local dead=$((port + 1)) m mk
  m="$(mark)"
  # A Wi-Fi address nothing answers on (the port beside the stand-in's): the Wi-Fi leg fails on the network.
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion \
    --es linkSeed "'claudesk-companion://pair?v=1&ts=$addr:$port&lan=$lan:$dead&fp=$fp'" >/dev/null 2>&1
  wait_line "$m" 'link: state=ask_leg' 20 >/dev/null; check "legs: a failed Wi-Fi leg asks (link: state=ask_leg)" $?
  sleep 3
  since "$m" >"$out/legs-ask.logcat"
  ! grep -F 'link: connecting leg=tailnet' "$out/legs-ask.logcat" >/dev/null &&
    ! grep -E '^conn open authenticated' "$out/legs.log" >/dev/null
  check "legs: nothing falls back to the tailnet by itself (no tailnet attempt, no stand-in connection)" $?
  [[ "$(grep -cF 'link: connecting leg=wifi' "$out/legs-ask.logcat")" -ge 2 ]]; check "legs: Wi-Fi is retried quietly while it asks (M5 WP9)" $?
  dump
  [[ "$(row 'strip-link' | cut -f3)" == "Can't reach Claudesk" && -n "$(row 'strip-link-retry-wifi')" ]]
  st=$?; check "legs: the strip asks: \"$(row 'strip-link' | cut -f3)\" with Retry Wi-Fi" $st
  shot legs-ask
  mk="$(mark)"
  { open_panel && tap 'claudesk-panel-usetailnet'; } || check "legs: the panel offered Use tailnet" 1
  wait_line "$mk" 'link: state=up leg=tailnet' "$UP_WAIT" >/dev/null; check "legs: Use tailnet → up on the tailnet" $?
  since "$mk" | grep -F 'link: leg choice=use_tailnet' >/dev/null; check "legs: the choice was logged (use_tailnet)" $?
  # A drop on the same network: the stand-in restarts (same dir, key and port), the phone comes back on the tailnet.
  stop_standin
  standin legs companion-tiles.json --bind "$lan" --one-connection
  wait_line "$mk" 'link: drop ' 30 >/dev/null
  local m2; m2="$(mark)"
  wait_line "$m2" 'link: state=up leg=tailnet' 40 >/dev/null; local r=$?
  since "$mk" >"$out/legs-after.logcat"
  [[ $r == 0 ]] && ! since "$m2" | grep -F 'link: state=ask_leg' >/dev/null
  check "legs: after a drop on the same network, back on the tailnet with no question" $?
  stop_standin; next_port
}

# secs <logcat line>: its time of day in seconds
secs() { awk '{ split($2, t, ":"); printf "%.3f", t[1] * 3600 + t[2] * 60 + t[3] }' <<<"$1"; }
font0=""
font_back() {
  [[ -n "$font0" ]] || return 0
  if [[ "$font0" == null ]]; then ash settings delete system font_scale >/dev/null 2>&1
  else ash settings put system font_scale "$font0" >/dev/null 2>&1; fi
  font0=""
}
retry_look() { # <name> <text>: the link line, and the safe area
  local tags
  dump || { check "retry: the screen was dumped ($1)" 1; return; }
  cp "$out/nodes.txt" "$out/retry-$1.txt"; cp "$out/ui.xml" "$out/retry-$1.xml"
  tags="$(cut -f1 "$out/nodes.txt" | grep -E '^strip-link-' | tr '\n' ' ')"
  [[ "$tags" == "strip-link-retry-wifi strip-link-claudesk " && "$(row 'strip-link' | cut -f3)" == "$2" ]]
  st=$?; check "retry: the strip says \"$(row 'strip-link' | cut -f3)\" with ($1): $tags" $st
  shot "retry-$1"
  "$root/scripts/check-ui-safe-area.sh" "$pkg" "Retry Wi-Fi" "$2" >"$out/retry-$1-safe-area.txt" 2>&1
  check "retry: the line is inside the safe area ($1)" $?
}
one_row() { # <name>: the link line is one row, its text as tall as the Bluetooth line's
  python3 -I - "$out/retry-$1.xml" <<'PY'
import re, sys, xml.etree.ElementTree as ET
b = {n.get("resource-id"): list(map(int, re.findall(r"-?\d+", n.get("bounds") or ""))) for n in ET.parse(sys.argv[1]).iter("node")}
hid, link = b["strip-hid"], b["strip-link"]
rows = [b["strip-link-retry-wifi"], b["strip-link-claudesk"]]
mid = lambda r: (r[1] + r[3]) / 2
sys.exit(not (abs((link[3] - link[1]) - (hid[3] - hid[1])) <= 2 and all(abs(mid(r) - mid(link)) <= 3 for r in rows)))
PY
  check "retry: one row, like the Bluetooth line ($1)" $?
}
mode_retry() {
  local lan wifi_if dead m mk lines before choice after gap wait_s
  wifi_if="${MAC_IF:-$(networksetup -listallhardwareports 2>/dev/null | awk '/Hardware Port: Wi-Fi/ { getline; print $2; exit }')}"
  lan="$(ipconfig getifaddr "${wifi_if:-en1}" 2>/dev/null || true)"
  [[ -n "$lan" ]] || { check "retry: the Mac has a Wi-Fi address (the phone and the Mac on one network)" 1; return; }
  ash pm grant "$pkg" "$perm" >/dev/null 2>&1
  # Wi-Fi only: the tailnet address goes into the seed and is never listened on (Tailscale may be stopped on the Mac).
  local ts="$addr" addr="$lan"
  standin retry companion-tiles.json --one-connection
  dead=$((port + 1))
  m="$(mark)"
  relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true --es uiMode Companion \
    --es linkSeed "'claudesk-companion://pair?v=1&ts=$ts:$port&lan=$lan:$dead&fp=$fp'" >/dev/null 2>&1
  wait_line "$m" 'link: state=ask_leg' 20 >/dev/null; check "retry: Wi-Fi unanswered → the link asks (link: state=ask_leg)" $?
  retry_look usual "Can't reach Claudesk"
  one_row usual
  # The other ways are in the Claudesk panel. Use tailnet there, with no Tailscale: it doesn't answer.
  open_panel; check "retry: Claudesk opens its panel" $?
  [[ -n "$(row 'claudesk-panel-scancode')" && -n "$(row 'claudesk-panel-usetailnet')" ]]
  check "retry: the panel offers Scan code and Use tailnet" $?
  sleep 1; shot retry-panel
  "$root/scripts/check-ui-safe-area.sh" "$pkg" "Scan code" "Use tailnet" "Pair again" "Unpair" >"$out/retry-panel-safe-area.txt" 2>&1
  check "retry: the whole panel is inside the safe area" $?
  ! since "$m" | grep -F 'link: connecting leg=tailnet' >/dev/null
  check "retry: the tailnet wasn't tried before the tap" $?
  tap 'claudesk-panel-usetailnet' || check "retry: Use tailnet was on screen" 1
  wait_line "$m" 'link: leg choice=use_tailnet' 5 >/dev/null; check "retry: the tap was logged (leg choice=use_tailnet)" $?
  wait_line "$m" 'link: state=ask_leg tailnet=failed' 25 >/dev/null; check "retry: with no Tailscale it asks again (tailnet=failed)" $?
  retry_look tailnet-failed "Tailnet didn't answer"
  one_row tailnet-failed
  tap 'strip-link-retry-wifi' || check "retry: Retry Wi-Fi was on screen (tailnet failed)" 1
  m="$(mark)"
  font0="$(ash settings get system font_scale | tr -d '\r')"
  if [[ -n "$font0" ]]; then
    trap 'font_back; cleanup' EXIT
    ash settings put system font_scale 2.0 >/dev/null 2>&1
    sleep 3
    retry_look largest-font "Can't reach Claudesk"
    font_back
    sleep 3
    dump
  else
    check "retry: the phone's font size was read (else it couldn't be put back, so it isn't changed)" 1
  fi
  # The pause doubles (1, 2, 4, 8, 16, 30 s) and starts over when the screen comes back (the font change). Go on right
  # after a try that came 8 s or more after the one before: the next is then due 15 s or more later.
  mk="$(mark)"
  gap=0
  for _ in $(seq 1 60); do
    before="$(since "$mk" | grep -F 'link: connecting leg=wifi' | tail -2)"
    if [[ "$(grep -c . <<<"$before")" == 2 ]]; then
      gap="$(awk -v a="$(secs "$(sed -n 1p <<<"$before")")" -v b="$(secs "$(sed -n 2p <<<"$before")")" 'BEGIN { printf "%.1f", b - a }')"
      awk -v g="$gap" 'BEGIN { exit !(g >= 7.5) }' && break
    fi
    sleep 0.5
  done
  awk -v g="$gap" 'BEGIN { exit !(g >= 7.5) }'; check "retry: Wi-Fi is still tried by itself, the last two ${gap}s apart" $?
  # Claudesk is back on that Wi-Fi address (same key), and only the tap can reach it this soon.
  stop_standin
  port=$dead
  standin retry companion-tiles.json --one-connection
  tap 'strip-link-retry-wifi' || check "retry: Retry Wi-Fi was on screen" 1
  wait_line "$mk" 'link: state=up leg=wifi' 10 >/dev/null; check "retry: a tap → up on Wi-Fi" $?
  since "$mk" >"$out/retry-tap.logcat"
  choice="$(grep -F 'link: leg choice=retry_wifi' "$out/retry-tap.logcat" | sed -n 1p)"
  lines="$(awk '/link: leg choice=retry_wifi/ { exit } /link: connecting leg=wifi/' "$out/retry-tap.logcat" | tail -1)"
  after="$(awk 'seen && /link: connecting leg=wifi/ { print; exit } /link: leg choice=retry_wifi/ { seen = 1 }' "$out/retry-tap.logcat")"
  wait_s="$(awk -v a="$(secs "$choice")" -v b="$(secs "$after")" 'BEGIN { printf "%.2f", b - a }')"
  [[ -n "$choice" && -n "$after" && "$lines" == "$(tail -1 <<<"$before")" ]] && awk -v w="$wait_s" 'BEGIN { exit !(w >= 0 && w < 1) }'
  check "retry: the new try came ${wait_s}s after the tap, with no background try in between" $?
  grep -E '^conn open authenticated' "$out/retry.log" >/dev/null; check "retry: the stand-in saw the phone connect" $?
  ! since "$m" | grep -F 'link: connecting leg=tailnet' >/dev/null
  check "retry: back on Wi-Fi, the tailnet isn't tried any more" $?
  stop_standin; next_port
}

case "$mode" in
  all) for f in $MODES; do "mode_${f//-/_}"; done ;;
  *) "mode_${mode//-/_}" ;;
esac
cl_finish drive-companion-link "$mode"
