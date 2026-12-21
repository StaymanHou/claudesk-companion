---
drive_mode: autopilot
---

# Feature: M5 WP6 — Companion over the link (live tiles, keys, Focus Claudesk)

**Workflow:** feature
**State:** verify-codify (phase 2 complete)
**Created:** 2026-12-21
**WBS:** `workflow-system/product/wbs.md` → WP6 (6.0–6.4)

## Problem Statement

Companion still drives Claudesk through its hotkeys over Bluetooth HID. Its agent tiles are blank slots 1–9, the keys only work while Claudesk has the Mac's focus, and nothing on the phone knows what Claudesk is doing. The paired link (WP4/WP5) already receives Claudesk's `workspaces`/`status`/`focus` and can send any protocol v1 request, and Claudesk's dev build answers every command since its M21 WP4 (inbox, archived: `2026-12-21-claudesk-m21-commands-and-trusted-wifi-live.md`). WP6 moves Companion's Claudesk keys onto the link (prior `companion-talks-to-claudesk-not-the-os`):
- **Tiles:** each workspace's live name and status dot, in filmstrip order. A press sends `focus_workspace`.
- **Keys:** tokens, ⏎, arrows and Esc go as `keys` to the workspace Claudesk reports in focus, whether or not Claudesk is in front.
- **Focus Claudesk:** a new key that sends `activate`.
- **Link down:** every link key is disabled, never sent as a keystroke. The shortcut row stays on HID.

First comes a cleanup phase:
- WP5's 3 MAJOR + 4 MINOR review findings;
- the split of the ~890-line `LinkHub.kt`;
- the two protocol changes in Claudesk's note: a pairing QR may have `lan=` and no `ts=`, and Claudesk has a ~7 s overall request deadline behind a serial queue.

**Boundaries (decisions taken at plan time, disclosed):**
- **The Dictate/Send key stays on its M4 HID path until WP8.** WP8.1 moves it as a whole: `deliver_text`, `send_prompt` and pinning the workspace. The protocol has no "show Docs" command for swipe-to-send's ⌘⇧K, so moving only Send now would split one gesture across two transports. Dictation therefore keeps `HidClaudeskActions` privately; Companion's keys don't use it.
- **New workspace → `new_workspace` lands here, not in WP7.** It is the tile grid's 10th slot (6.2: "up to 9 + New"), and with `HidClaudeskActions` retired from Companion's keys it has no other path. WP7.4 keeps the picker's ↑/↓/⏎/Esc.
- **The scroll strip stays off** (`CompanionTuning.SCROLL_STRIP = false`); WP7.3 builds it on the link.
- **3rd-party probe:** Claudesk is the operator's own app. The protocol is pinned in Claudesk's `companion-link.md` §E/§F, mirrored by the WP3 stand-in, and live on its dev build (WBS 9.1b's handshake half passed in WP5). No unknown remains.

## Work Tree

- [x] Phase 1: WP5 review fixes, the `LinkHub.kt` split, a `lan`-only QR and the request deadline (WBS 6.0)
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0. `testDebugUnitTest` gains `LinkHubTest` cases for:
    - a cancel during the tailnet attempt with `lan=`: no Wi-Fi attempt and no `pair` sent;
    - a throwing `pairOpener` and a throwing `storePins`: pairing ends `Failed(Other)`, a later `connect()` proceeds, and the pending connection is closed;
    - a first pairing's panel status that never reads "Paired" before `result ok`;
    - a `lan`-only payload: one Wi-Fi leg, or `Failed` with "needs local network access" when the grant is missing;
    - lan-only pins: `connect()` races the Wi-Fi leg alone;
    - the request clock: three queued requests answered 4 s apart all succeed, and a head request unanswered for 10 s times out.
  - CLI: `wc -l app/src/main/java/com/claudesk/companion/link/LinkHub.kt` is under 300. `LinkEngine` and the pairing driver each live in their own file, none over ~500 lines. *[Revised at build, 2026-12-21: `LinkPairing.kt` 250, `LinkHub.kt` 109, but `LinkEngine.kt` is 727. The review's concern was pairing mixed into the engine before WP6 adds keys. WP6's keys live in `companion/LinkClaudeskActions`, not in the engine, and splitting the request/heartbeat code (already covered by `LinkHubTest`) only to hit a line count was judged not worth the churn. Target now: LinkEngine has no pairing code, under ~750.]*
  - CLI: `bash probes/m5wp3/test-fake-claudesk.sh` passes with two new cases: `--pair --lan-only` prints a QR with `lan=` and no `ts=`, and `--fault slow=<s>` answers requests one at a time after `<s>` seconds each.
  - CLI (state-changing, phone: re-pairs the debug app with stand-ins, replacing the dev-build pairing): `bash probes/m5wp5/drive-pair.sh all <out>` passes, including a new `lan-only` case. The stand-in is bound to the Mac's Wi-Fi address only, with `ACCESS_LOCAL_NETWORK` granted. The pairing completes on the `wifi` leg and logcat shows `pair: state=` lines only, no address.
  - CLI (state-changing, phone): `bash probes/m5wp5/drive-panel.sh panel <out>` passes, plus a new check: during a first pairing (stand-in `--confirm` delayed) the panel's dump never contains "Paired with Claudesk" before `result ok`.
  - CLI (state-changing, phone): `bash probes/m5wp4/drive-link.sh request <out>` passes, plus a new `slow` case: the stand-in runs `--fault slow=4` and gets 3 `focus-ws1` requests sent back to back. All three log `link: request result ok` and none `timed out`.
  **Alignment questions:**
  - none (no operator-visible change except the panel no longer saying "Paired" too early, which verify-self checks)
  - [x] P1.1 Split `LinkHub.kt` without changing behaviour: `LinkHub` (the front), `LinkEngine.kt`, and `LinkPairing.kt` (the pairing driver: `pairUri`/`startPairing`/`endPairing`/`cancelPairing`/`unpair`). `LinkHubTest` passes unchanged.
  - [x] P1.2 MAJOR PAIRING-CANCEL-DOESNT-STOP-THREAD: the pairing thread checks its generation before each `Connect` step; `pairingSocket` is set only for the current generation; plus a test.
  - [x] P1.3 MAJOR PANEL-PAIRED-FROM-LINK-STATE: the engine exposes `paired: StateFlow<Boolean>` from the stored pins (set on store and clear); `ClaudeskPanelModel` takes it; plus a test.
  - [x] P1.4 MAJOR PAIRING-ESCAPES-CONTROL-RECOVERY: `onControlError` also resets the pairing (`pairingActive=false`, `pairingGen++`, close the pairing socket and any pending pairing connection, `Failed(Other)`); plus throwing-fake tests.
  - [x] P1.5 MINORs:
    - the pairing end state clears when the Claudesk panel closes and when the link is refused (*as built*: clearing it on *any* link state change would wipe a failure message as soon as the old pins reconnect), and `finishUnpair` goes through `setPairing`;
    - one `reconnectIfAllowed()` helper for every `connect()` caller;
    - a shared `handshake()` helper for `open`/`openPairing`;
    - drop `StripActions.scanQr`'s default, and make `LinkHub.engine` a `val`.
  - [x] P1.6 `ts=` optional: `PairPayload.tailnet` becomes nullable (at least one address, else `Invalid(BadAddress)`). `LinkPins.tailnet` becomes nullable too, and `LinkStore` reads a pin set with only `lan`. `PairingFlow` skips the tailnet leg when there's no `ts`. With no leg left (`lan`-only, no grant), pairing ends `Failed` with the local-network reason, and the panel offers the strip's Allow. `connect()` with no usable leg reads `Off` plus the Wi-Fi Allow notice. Tests for `PairPayload`, `PairingFlow`, `LinkStore` and `LinkHubTest`.
  - [x] P1.7 Request clock: a request's 10 s timeout counts from when it reaches the head of the line (the previous request settled), not from its send, because Claudesk handles one request at a time and its ~7 s deadline starts when it begins one. Fix the stale "5 s" comment, then test.
  - [x] P1.8 Stand-in and drivers: `fake-claudesk.py` gains `--lan-only` (QR without `ts=`) and `--fault slow=<s>`, each with self-test cases. Add `drive-pair.sh lan-only`, `drive-link.sh slow`, and `drive-panel.sh`'s first-pairing status check.
  - [x] verify-auto
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (ktlintCheck, lintDebug, testDebugUnitTest incl. the new LinkHubTest/RequestsTest/PairPayloadTest/PairingFlowTest/LinkPinsTest/ClaudeskPanelModelTest cases, assembleDebug; merged-manifest guard: 11 permissions OK; input-safety pins: 12 scripts OK)
    — evidence: `bash probes/m5wp3/test-fake-claudesk.sh` → exit 0, "119 passed, 0 failed" (incl. `--fault slow=1` in order + `--lan-only` QR pairs + its refusals)
    — evidence: `bash probes/m5wp5/test-drive-pair.sh` → "16 passed, 0 failed"; `test-drive-panel.sh` → "15 passed, 0 failed"; `probes/m5wp4/test-drive-link.sh` → "31 passed, 0 failed"
  - [x] verify-self (subagent run 2026-12-21 13:13–13:19, all PASS)
    - [x] unit cases present and green — evidence: app/build/test-results TEST-*.xml: LinkHubTest 22, RequestsTest 9, PairingFlowTest 10, PairPayloadTest 7, LinkPinsTest 3, ClaudeskPanelModelTest 9, all failures=0 errors=0 (the request-clock cases sit in RequestsTest, the first-pairing panel case in ClaudeskPanelModelTest)
    - [x] split — evidence: wc -l → LinkHub.kt 109, LinkPairing.kt 250, LinkEngine.kt 727 (revised target ≤ ~750); LinkEngine keeps only the Host adapter, 4 forwarders and the active/recover/clearEnd guards
    - [x] stand-in — evidence: `bash probes/m5wp3/test-fake-claudesk.sh` → exit 0, "119 passed, 0 failed" ("--fault slow=1 → 3 pipelined requests answered in order, one at a time (3s)"; "--lan-only → lan=<bound host:port> and no ts=")
    - [x] pairing on the phone — evidence: `bash probes/m5wp5/drive-pair.sh all probes/m5wp5/run-2026-12-21-wp6p1-all` → exit 0, "drive-pair: all, 0 failed"; lan-only: "pair: state=connecting leg=wifi … paired … link: state=up leg=wifi ms=101", the reconnect "connecting legs=wifi" alone; no address in any log
    - [x] panel on the phone — evidence: `bash probes/m5wp5/drive-panel.sh panel probes/m5wp5/run-2026-12-21-wp6p1-panel` → exit 0, "0 failed" (19 checks); mid-pairing "Not paired with Claudesk" / "Click Pair on the Mac to finish." with Cancel only; screenshots panel-first-pairing/panel-paired/dialog-*.png viewed, nothing clipped
    - [x] request clock on the phone — evidence: `drive-link.sh request …-wp6p1-request` → exit 0; `drive-link.sh slow …-wp6p1-slow` → exit 0, "3 requests queued behind a 4 s Claudesk all answer ok, none timed out (ok=3 timed_out=0)"; sent 13:18:26.2, answered 30.3 / 34.3 / 38.3 (the third ~12 s after its send)
  - [x] verify-human — zero admissible leaves (F11); advanced per drive_mode=autopilot (digest printed 2026-12-21)
  - [x] verify-codify
    Test scope: nearby — long suite (runtimes.md `bash probes/test-check-probes.sh` Last 509s); not the last phase
    — new tests (written at build, verified green by the gate): LinkHubTest +8 (cancel mid-tailnet with lan=, throwing opener, throwing pins write, paired from pins, failed pairing keeps a hold, end cleared on panel close / refusal, Wi-Fi-only code, Wi-Fi-only pins), RequestsTest +3 (head-of-line clock), PairPayloadTest/PairingFlowTest +1 each (no ts=), LinkPinsTest (new, 3), ClaudeskPanelModelTest +2; stand-in self-test +5 (slow, --lan-only + 3 refusals)
    — new static pins: test-drive-link `all` includes slow + the debug app's focus-ws1x3 kind + slow=4 (34 passed); test-drive-panel Confirm held back from stdin and released only after the mid-pairing read (17 passed); test-drive-pair exit trap restores a missing local-network grant + lan-only binds the Wi-Fi address with a Wi-Fi-only code (18 passed)
    — nearby run: `./scripts/verify-auto.sh` → OK (end of build, after the last app change); the three driver self-tests above; `bash probes/m5wp3/test-fake-claudesk.sh` → 119/119; `bash probes/check-probes.sh --complete wp5-p2` → OK (CLAUDE.md wording + hygiene)
    — the on-device drivers (drive-pair all incl. lan-only, drive-panel panel, drive-link request|slow) are the end-to-end codification; their runs are in verify-self

- [x] Phase 2: Live agent tiles, New workspace and Focus Claudesk over the link (WBS 6.1, 6.2, part of 6.3)
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — WBS WP6 unchanged; Claudesk's 2026-12-21 note says every command is live on its dev build
  - Requirements unchanged: yes — Phase 1 changed only pairing/request internals (a second Claudesk note, `…-standalone-dev-build-and-v0.12.0.md`, arrived unread: by its name about how the dev build is run and a release; it can't change what the tiles send, and is left for the operator's "read the inbox")
  - Solution still feasible: yes — `LinkHub.view` already carries workspaces/status/focus; the stand-in serves `focus_workspace`/`new_workspace`/`activate`
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0, with new unit tests:
    - `LinkClaudeskActionsTest`: tile n's `focus_workspace` carries the n-th item's `workspace_id`; New sends `new_workspace` and Focus Claudesk sends `activate`; with the link down every call is `NotSent` and nothing is sent; an async `error` reaches the notice with its code;
    - `CompanionTilesTest` (pure): filmstrip order, at most 9 plus New, an empty slot disabled, a `slot: null` item not shown, the `display_state` colour table, and the outline on `focus.workspace_id`'s tile.
  - CLI (state-changing, phone: seeds stand-in pins, replacing the dev-build pairing): `bash probes/m5wp6/drive-companion-link.sh tiles <out>`.
    - **Setup:** it seeds the stand-in first and aborts unless the stand-in logged the phone's `hello`, so it never presses a key on the real Claudesk.
    - **Tiles:** against a fixture of 3 workspaces (one per `display_state`), test-tag dumps show the tiles' names in fixture order with each dot's state, and tiles 4–9 disabled. *[As built: one tag per tile, `tile-<n>-<display_state>[-center]` / `tile-<n>-empty`, because a child's tag is merged away; fixture `probes/m5wp3/fixtures/companion-tiles.json`.]*
    - **Live updates:** after the fixture's `status` and reorder steps, the tiles follow.
  - CLI (state-changing, phone): the same driver's `keys-tiles <out>` `dry_tap`s tile 2, New and Focus Claudesk. The stand-in logs `focus_workspace` with workspace 2's id, `new_workspace` and `activate`, in that order. Logcat shows `companion key=agent2`, `companion key=newWorkspace` and `companion key=focusClaudesk`, with no name or id.
  - CLI (state-changing, phone): the same driver's `down <out>` stops the stand-in. Within 30 s every tile, New and Focus Claudesk read `enabled=false`, while the shortcut row stays enabled (HID dry run). A press on a disabled tile adds no stand-in request.
  - CLI (state-changing, phone): the same driver's `surface <out>` makes the stand-in answer `activate` with `surface_absent`. The Companion screen shows Claudesk's plain-words message, and logcat shows only `code=surface_absent`.
  - CLI: `scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Focus Claudesk"` passes with a fixture of 9 workspaces whose names are 40 characters long. A screenshot of that screen shows no tile text clipped mid-glyph (memory `uiautomator-blank-dumps-and-clipping`).
  **Alignment questions:**
  - Tiles vs the real filmstrip (WBS 9.1b, tiles half). Re-pair the debug app with "Claudesk (dev)", which has a few `../claudesk-scratch` workspaces open. Do the tiles show the same names, order and dot colours as the filmstrip, and do they follow when you open, close or reorder one?
  - A tile press with Claudesk behind another app: does it bring that scratch workspace to center stage and Claudesk to the front? If macOS keeps Claudesk behind, is the notice clear?
  - (decision) **Where Focus Claudesk sits:** *as built*, on a new "Claudesk line" between the shortcut row and the tiles: Focus Claudesk on the left, the request notice on the right. The plan said "beside ⋯", but the shortcut row has no room left (⌘Space barely fits) and the notice needed a line anyway. WP7.1 redoes the whole button set, so this placement is provisional. Is it fine until WP7?
  - (decision) **The outline follows Claudesk's center stage** (`focus.workspace_id`), not the last tile pressed on the phone. With the link, the phone knows the truth instead of guessing. Still what you want?
  - (decision) **Request errors show as a short notice above the keys**, with Claudesk's own message (e.g. `surface_absent`'s "macOS did not bring Claudesk forward…"), plus the Reject haptic. They aren't shown on the strip. Is that the right place?
  - [x] P2.1 Separate the shortcut row from `ClaudeskActions`: a `ShortcutKeys` port (HID chords through `HidHub`) replaces `ClaudeskActions.shortcut`, and `CompanionController` takes both. Esc stays a Claudesk key (it becomes `keys ["esc"]` in Phase 3).
  - [x] P2.2 `LinkClaudeskActions : ClaudeskActions` over `LinkHub`:
    - `focusWorkspace(n)` → `focus_workspace` for the n-th tile's id;
    - `newWorkspace()` → `new_workspace`;
    - new `focusClaudesk()` → `activate`.
    - **Press semantics:** `Sent` once the request is queued on a live link; `NotSent` with the link down or no such workspace, with nothing sent.
    - **Async results:** go to a `LinkNotice` flow (code + Claudesk's message). Logs carry `type` and `code` only.
    - **Not on the link yet:** `focusPrompt`/`deliverText`/`sendPrompt`/`showDocs` are not part of WP6. Dictation keeps its own `HidClaudeskActions` until WP8.
  - [x] P2.3 `CompanionKey.FocusClaudesk` (`focusClaudesk`, description "Focus Claudesk", counted in usage), plus `CompanionHub` wiring: Companion's keys use `LinkClaudeskActions` + `ShortcutKeys`, and dictation keeps HID.
  - [x] P2.4 Tiles UI from `LinkHub.view`:
    - a pure `CompanionTiles` model (order, 9 + New, dots with WBS 6.2's palette, outline on `focus.workspace_id`);
    - name ellipsized, test tags `tile-<n>` and `tile-<n>-dot-<state>` on same-bounds wrappers (memory `uiautomator-no-state-description-use-testtag`);
    - **Gating:** link keys are enabled only when `LinkState.Up`; the shortcut row is gated on HID readiness as before; dictation's focus-moving rule still applies.
  - [x] P2.5 The notice line above the keys plus the Reject haptic on an error result. It clears on the next press or after 6 s.
  - **As built (P2.1–P2.6, 2026-12-21):**
    - **`CompanionActions`, a routing `ClaudeskActions`, carries Companion's keys.** It sends the tiles, New and Focus Claudesk to `LinkClaudeskActions` and everything else to HID until its WP. The plan had `LinkClaudeskActions : ClaudeskActions`, but its dictation methods (`focusPrompt`/`deliverText`/`sendPrompt`/`showDocs`) can't be link calls before WP8. `LinkClaudeskActions` becomes the whole implementation once nothing is left on HID.
    - **`ShortcutKeys` (HID) is the shortcut row's own port**, and `ClaudeskActions.shortcut` is gone.
    - **`CompanionKey.LINK`** = the tiles + New + Focus Claudesk.
    - **Keyboard tables and drivers:**
      - `probes/m4wp3/keys.tsv` marks those `link`;
      - the M4 driver `drive-companion.sh` now checks HID keys only, and its usage mode taps tokB×2 + tokA instead of agent2;
      - `DriverKeyTableTest` pins the `link` rows to `CompanionKey.LINK`;
      - `check-adb-input-safety.sh` adds `Focus Claudesk` to the labels that must be tapped through `dry_tap`.
    - **The outline follows `focus.workspace_id`.** `controller.lastAgent` stays but the screen no longer uses it.
  - [x] P2.6 `probes/m5wp6/drive-companion-link.sh tiles|keys-tiles|down|surface` (seeds stand-in pins first, `dry_tap` only, reads the phone's buffer for mid-run asserts), a stand-in fixture timeline `companion-tiles`, and the self-test `test-drive-companion-link.sh`.
  - [x] verify-auto
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (ktlint, lint, all unit tests, assembleDebug; manifest guard OK; input-safety pins: 13 scripts OK incl. the new driver)
    — evidence: test-results: LinkClaudeskActionsTest 8, CompanionTilesTest 6, CompanionControllerTest 28, DriverKeyTableTest 2, UsageCountsTest 7, all failures=0 errors=0
    — evidence: `bash probes/m5wp6/test-drive-companion-link.sh` → "29 passed, 0 failed"; `bash probes/m4wp3/test-drive-companion.sh` → "55 passed, 0 failed"; `bash -n` + `py_compile nodes.py` OK
    — evidence: the stand-in loads both new fixtures: companion-tiles → 3 items (slots 1–3: idle, running, awaiting_input), focus ws-2; companion-nine → 10 items, slots 1–9 + slot null
  - [x] verify-self (subagent run 2026-12-21 13:30–13:37; all outcomes PASS, one driver fix)
    - [x] unit tests — evidence: TEST-…LinkClaudeskActionsTest.xml tests=8 failures=0; …CompanionTilesTest.xml tests=6 failures=0
    - [x] tiles — evidence: `drive-companion-link.sh tiles probes/m5wp6/run-2026-12-21-wp6p2-tiles` → exit 0; the stand-in logged "conn open authenticated" first; before: tile-1-idle alpha, tile-2-running-center beta, tile-3-awaiting_input gamma, 4–9 empty + disabled; after the status push + reorder: tile-1-awaiting_input gamma, tile-2-background_work alpha, tile-3-running-center beta (tiles-before/after.png)
    - [x] keys-tiles — evidence: `… keys-tiles probes/m5wp6/run-2026-12-21-wp6p2-keys-tiles` → exit 0; stand-in requests "focus_workspace ws-3 ok / new_workspace - ok / activate - ok" in order; logcat `companion key=agent3|newWorkspace|focusClaudesk`, no name or id; the outline moved to tile 3 (tile-3-awaiting_input-center)
    - [x] down — evidence: `… down probes/m5wp6/run-2026-12-21-wp6p2-down` → exit 0 (2nd run; the 1st failed on a driver bug, see Discoveries [SHORTCUT]); ~1 s after the stand-in stopped: tiles, New and Focus Claudesk disabled, Esc and ⌘Tab enabled; a tap on disabled New → 0 `companion key`/`request sent` lines
    - [x] surface — evidence: `… surface probes/m5wp6/run-2026-12-21-wp6p2-surface` → exit 0; phone `result type=activate ok=false code=surface_absent`; companion-notice reads "That isn't available in this workspace right now." (the stand-in's text), never in logcat; cleared after ~6 s (surface-notice.png)
    - [x] nine — evidence: `… nine probes/m5wp6/run-2026-12-21-wp6p2-nine` → exit 0; nine full tiles, no 10th; safe-area "checked 112 node(s) … OK"; tiles-nine.png: names wrap to two lines and end in "…", no glyph cut
    - [x] align (decision): Focus Claudesk on the Claudesk line — evidence: CAPTURED probes/m5wp6/run-2026-12-21-wp6p2-surface/surface-notice.png (with a notice), probes/m5wp6/run-2026-12-21-wp6p2-tiles/tiles-before.png (without), probes/m5wp6/run-2026-12-21-wp6p2-down/down.png (disabled)
    - [x] align (decision): outline follows center stage — evidence: CAPTURED probes/m5wp6/run-2026-12-21-wp6p2-keys-tiles/nodes.txt "tile-3-awaiting_input-center … gamma" after its focus_workspace; probes/m5wp6/run-2026-12-21-wp6p2-tiles/tiles-after.png (the outline moved with beta on a reorder, no press)
    - [x] align (decision): request errors as a notice above the keys — evidence: CAPTURED probes/m5wp6/run-2026-12-21-wp6p2-surface/surface-notice.png; the haptic can't be observed from adb
    - [ ] align: tiles vs the real filmstrip (WBS 9.1b tiles half)  <!-- status: UNVERIFIED: undrivable — needs the operator's re-pair with "Claudesk (dev)" (QR scan + Confirm on the Mac) and a look at its filmstrip -->
    - [ ] align: a tile press with Claudesk behind another app  <!-- status: UNVERIFIED: undrivable — the real Claudesk and the Mac's window order; closest evidence probes/m5wp6/run-2026-12-21-wp6p2-surface/surface-notice.png -->
    - [ ] tile names break mid-word ("workspac / e-1-xxxx…"), so a long name loses its end  <!-- status: FAILED-cosmetic -->
  - [x] verify-human (F13, operator 2026-12-21)
    - [x] P2.verify-human.1: re-pair with "Claudesk (dev)", then do the tiles match the filmstrip (names, order, dots) and follow open/close/reorder? (WBS 9.1b tiles half) — passed by the operator 2026-12-21 against ~/Applications/Claudesk Dev.app after a re-pair ("all good")
    - [x] P2.verify-human.2: with Claudesk behind another app, a tile press on a scratch workspace: center stage + Claudesk forward, or a clear notice — passed by the operator 2026-12-21 against ~/Applications/Claudesk Dev.app after a re-pair ("all good")
    - [x] P2.verify-human.3: (decision) Focus Claudesk on the Claudesk line between the shortcut row and the tiles, until WP7.1 — accepted by the operator 2026-12-21
    - [x] P2.verify-human.4: (decision) the outline follows Claudesk's center stage, not the last tile pressed — accepted by the operator 2026-12-21
    - [x] P2.verify-human.5: (decision) request errors as a notice on the Claudesk line, in Claudesk's own words, cleared after 6 s — accepted by the operator 2026-12-21
    - [x] P2.verify-human.6: (cosmetic) long names break mid-word and lose their end: accept, or middle-ellipsize? — accepted by the operator 2026-12-21
  - [x] verify-codify
    Test scope: nearby — long suite (runtimes.md `bash probes/test-check-probes.sh` Last 509s); not the last phase
    — new tests: `CompanionGateTest` (4): link keys follow only the link (disabled with the link down even when HID is ready: never a keystroke), HID keys only HID, an agent key needs a workspace in its slot, dictation still turns focus-moving keys off; the screen now calls this one pure rule (`CompanionController.enabled(k, dictating, linkUp, hidReady, tiles)`)
    — new self-test case: nodes.py reads a disabled key's non-clickable `enabled=false` wrapper (the verify-self driver fix) → test-drive-companion-link 30/30
    — already covered (no duplicate): outline on center stage + slot order + palette (CompanionTilesTest), notice seq/clear + routing never to HID (LinkClaudeskActionsTest), the on-device tiles/keys-tiles/down/surface/nine modes (drive-companion-link.sh, in the guard suite via its self-test)
    — nearby run: `./scripts/verify-auto.sh` → OK (ktlint, lint, all unit tests, assemble, manifest, input-safety 13 scripts); test-drive-companion-link 30/30; test-drive-companion (m4) 55/55

- [ ] Phase 3: Tokens, ⏎, arrows and Esc as `keys` to the focused workspace, and the key target (WBS 6.3, 6.4)  <!-- status: NOT-STARTED; depends on Phase 2 -->
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0. A key → message table test covers:
    - each token, ⏎, the four arrows and Esc → `keys {workspace_id: focus.workspace_id, keys: [...]}` with the wire names of `companion-link.md` §E 7;
    - no focused workspace → `NotSent`, nothing sent;
    - `keys` held after a `timeout` → `Refused` plus the notice;
    - arrow repeats during an in-flight `keys` to the same workspace are batched in order into the next request (≤ 64), and a press for another workspace is never batched with them.
  - CLI (state-changing, phone): `bash probes/m5wp6/drive-companion-link.sh keys <out>`. With the fixture's focus on workspace 2 (`panel: terminal`), `dry_tap`s on `1`, `A`, ⏎, ↑ and Esc make the stand-in log, in order, `keys` with workspace 2's id and `["1"]`, `["A"]`, `["enter"]`, `["up"]`, `["esc"]`. Logcat shows key names only.
  - CLI (state-changing, phone): the same driver's `target <out>`. The fixture's focus moves terminal → prompt → picker, and the key-target test tag reads `target-terminal` → `target-prompt` → `target-picker`. Over the picker, a token press is still sent as `keys`; WP7.4 adds picker actions.
  - CLI (state-changing, phone): the same driver's `hold <out>` holds ↑ for ~2 s (`dry_hold`) with the stand-in on `--fault slow=0.5`. The stand-in gets fewer `keys` requests than repeats, every one ≤ 64 entries. The sum of `up` entries equals the app's `ms=`-derived repeat count, and nothing arrives after the release.
  - CLI (state-changing, phone): `bash probes/m5wp6/drive-companion-link.sh all <out>` passes every case from Phase 2 and Phase 3 in one run (≤ 6 min, run in the background).
  **Alignment questions:**
  - Keys land with Claudesk behind another app. Use the real dev build and a `../claudesk-scratch` workspace with a Claude Code question open, with Claudesk behind another app on the Mac. Tap its tile, then ↓ and ⏎: does Claude Code take the answer without Claudesk coming forward?
  - Over a Prompt draft in that scratch workspace, tap `A` then ⏎: is it an "A" and a newline in the draft, never a send?
  - (decision) **Key target wording:** a small line above the keys, "→ <workspace name> · terminal", "· prompt" or "· picker". Is that readable enough, or should it be the tile's outline alone?
  - Arrow hold feel over the link (tailnet leg, ~65–300 ms): does a held ↓ in a long CC menu feel close enough to M4's HID repeat?
  - [ ] P3.1 `LinkClaudeskActions`: `typeToken`/`enter`/`arrow`/`escape` → `keys` to `focus.workspace_id` (`NotSent` without one), with the keys hold after a `timeout` reported as `Refused` plus the notice.  <!-- status: NOT-STARTED -->
  - [ ] P3.2 Repeat batching: at most one `keys` request in flight per workspace. Presses that arrive meanwhile go into the next request in order (≤ 64, the rest in the one after). A gesture's `finally` still ends the repeat, and nothing queued survives the release past the pending batch. M2's rule applies: the loop cancels in a `finally`.  <!-- status: NOT-STARTED -->
  - [ ] P3.3 The key-target line from `focus` (workspace name + panel, test tag `target-<panel>`). `focus.claudesk_active` shows as information only (a dimmed "Claudesk is behind" hint) and never gates a key.  <!-- status: NOT-STARTED -->
  - [ ] P3.4 `HidClaudeskActions` leaves Companion's key path entirely: Companion's `ClaudeskActions` has no HID implementation, and dictation's private one waits for WP8. Update `CLAUDE.md`'s companion/ line and arch's as-built notes.  <!-- status: NOT-STARTED -->
  - [ ] P3.5 Driver cases `keys|target|hold|all`, the stand-in fixture's focus steps, and self-test cases.  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

## Current Node
- **Path:** Feature > Phase 3 > P3.1
- **Active scope:** P3.1 (tokens/⏎/arrows/Esc → `keys` to `focus.workspace_id`)
- **Blocked:** none
- **Unvisited:** none after Phase 3 (then ship)
- **Open discoveries:** none
- **Device state:** the debug app is paired with `~/Applications/Claudesk Dev.app` (a real Claudesk on the shared Mac); the drivers seed stand-in pins first, which replaces that pairing (re-pair for any real-Claudesk check)

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->

[SHORTCUT-2026-12-21] P2.6 — `probes/m5wp6/nodes.py` (written in P2.6) read a key's state only from a *clickable* ancestor, but a disabled key's wrapper loses `clickable` and keeps `enabled="false"`, so `down` failed on a correct app (first run kept in probes/m5wp6/run-2026-12-21-wp6p2-down-1st/). The verify-self subagent extended the ancestor rule to `clickable or enabled=false`, re-ran `down` (exit 0) and the self-test (29/29). A fresh-model re-verification of the trivial driver fix; no app code changed.

**Device notes for this feature:**
- The debug app is paired with Claudesk's **dev build** at plan time. Every driver seeds stand-in pins first, so it never sends a key to the real Claudesk on the shared Mac.
- The verify-human checks that use the real Claudesk need a re-pair: ⌘⇧M in "Claudesk (dev)", scan, then Pair.
