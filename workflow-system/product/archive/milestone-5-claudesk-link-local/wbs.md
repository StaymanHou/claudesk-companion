---
stage: wbs
state: complete
updated: 2026-12-24
---

# WBS — Milestone 5: Claudesk link (local)

**Scope:** Milestone 5 only. M6 and M7 are tracked in `roadmap.md` and get decomposed just-in-time when M5 closes.

**Output of the whole milestone:** a **paired, mutually authenticated link** from the app to Claudesk, over Tailscale always and direct Wi-Fi on operator-trusted networks (D2). **Companion mode moves onto it entirely** (prior `companion-talks-to-claudesk-not-the-os`, operator 2026-12-18): every Companion key that acts on Claudesk is a direct call that works whether Claudesk is in front or not. There is no HID fallback; the shortcut row is the one HID exception. Bluetooth HID stays for Keyboard & mouse, Unlock and Launch Claudesk. Over the link:
- **agent tiles show each open workspace's name + status dot**, matching Claudesk's filmstrip; a press focuses that workspace;
- **dictation is delivered as text** into a named workspace's Prompt panel (any language, so 中文 too), and Send goes over the link;
- **new link-only keys:** Clear and Restore, scrolling either panel, arrow-picking in the project picker;
- **keys (arrows, ⏎, Esc, tokens) land wherever Claudesk has focus inside the workspace**, the CC terminal or the Prompt editor (`keys`), never through macOS. A **Focus Claudesk** key brings the window forward (`activate`), and so does an agent-tile press.

**Exit (roadmap M5):** a working day in which the phone's agent keys agree with Claudesk's filmstrip at all times, plus a security check that an unpaired device can't reach the listener. For a hybrid transport that means: on any leg, an unpaired device fails the TLS handshake, and on an untrusted network nothing listens on the Mac's Wi-Fi address.

**Inputs:**
- `arch.md` → "Milestone 5 design detail" (D2, pairing, protocol v1, phone side, probes) and `research.md` (2026-12-18, with its operator revision).
- Backlog, folded in here:
  - SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS → WP7;
  - SURFACE-2026-12-17-DICTATION-OTHER-LANGUAGES-ZH → WP1 + WP8;
  - SURFACE-2026-12-16-SCROLL-STRIP-DEFERRED-TO-M5 and SURFACE-2026-12-16-SCROLL-THE-RIGHT-PANEL-TOO → WP7.
- Deferred code-quality findings whose "pickup shape" names M5: `CompanionTuning` living in `SendSwipe.kt` (WP3 review) → WP7.

**Cross-repo dependency (the critical path):** Claudesk builds the listener, the pairing sheet, trusted networks and the call handlers (vision principle 7). WP2 sends the request on day one, and the phone side is built and verified against a stand-in (WP3) meanwhile. WP9 runs only once Claudesk replies that its side has shipped. If Claudesk pushes back on part of protocol v1, that's a P11 SURFACE-IN to this WBS, not a silent change.

**Facts read at WBS time (2026-12-18, read-only):**
- **Tailscale is installed and running on the Mac.** Its tailnet has 27 peers, so at the network level the tailnet leg is reachable from many devices, and **mutual TLS is the real gate there**, not the tailnet. Tightening the tailnet's ACLs to phone → Mac is the operator's option, not a requirement.
- **Tailscale is installed on the Pixel** (WP1, 2026-12-18; was the operator step). The Pixel has its system VPN configuration (Pixel VPN): it must not hold the always-on slot, because Android runs one VPN at a time.
- **macOS has zh_CN voices** (`say -v Eddy`, …), so the zh-CN recognizer probe can run silently from files, like M4 WP2.

**Revised 2026-12-18 (operator, M5 WP2 verify-human):** Companion talks to Claudesk, not the OS. WP6/WP7/WP8 lose the HID fallback and the focus-aware refusals, and gain `keys` (terminal or Prompt), a Focus Claudesk key (`activate`) and link-only dictation. The shortcut row stays HID.

**Design priors consulted:**
- `[PRIOR: visible-block-over-silent-buffer]` agrees with:
  - Companion's Claudesk keys disabled with a reason while the link is down (WP6, WP7);
  - a dictation that ends on a leg drop, with nothing typed elsewhere (WP8).
- `[PRIOR: companion-talks-to-claudesk-not-the-os]` (operator, 2026-12-18; supersedes `wait-for-the-claudesk-link-over-focus-dependent-workarounds`) shapes WP6–WP8:
  - every Companion key except the shortcut row is a link call;
  - no HID fallback;
  - a Focus Claudesk key.
- `[PRIOR: confirm-destructive-actions]` agrees with Unpair asking first (WP5). Turning a trusted network off is reversible, so no dialog (Claudesk's side, proposed in WP2).
- `[PRIOR: input-device-first]` agrees with status dots and names on the tiles (status, a selection), and with picking projects by arrows rather than a project list on the phone (WP7).
- `[PRIOR: works-offline-over-marginal-accuracy]` agrees with the trusted-Wi-Fi leg on the phone's hotspot being proved, not assumed (WP1 probe 2, WP4).
- `[PRIOR: red-means-error-only]` governs the status dots, since they sit on the Companion screen. They mirror Claudesk's palette; **if Claudesk uses red for a routine state, surface it** rather than copying or recolouring it silently (WP6).
- **Operator time** (memory `operator-time-lead-with-agent-evidence`): every probe runs silently and phone-side, against a Python stand-in on the Mac's tailnet address, with no Mac focus or typing. The operator's steps are installing Tailscale on the Pixel (WP1), the QR ceremony (WP5/WP9) and the acceptance day (WP10).

---

### WP1: Probe — the network legs, TLS from Keystore, discovery on the hotspot, zh-CN recognition ✅ SHIPPED 2026-12-18 (commit a4dbf4c; verdicts: `probes.md` §M5 WP1)
**Type:** probe
**Milestone:** 5
**Dependencies:** none (operator step: install Tailscale on the Pixel and log in to the same tailnet; make sure no other VPN holds always-on)
**Size:** M
**Learning objective:** do the arch's network assumptions hold on the Pixel 8a (API 37, target SDK 37)?
- Which legs need `ACCESS_LOCAL_NETWORK`?
- Can a Keystore EC key do the TLS client handshake (StrongBox vs TEE, and how long)?
- Does Bonjour discovery work when the Mac is on the phone's hotspot?
- Does the code scanner keep `CAMERA` out of the merged manifest?
- Is zh-CN available to the on-device recognizer?

**Timebox:** one working session (~half a day), phone-side and silent.
**Success criterion:** a `probes.md` §M5 WP1 entry with a go / workaround / no-go verdict per question, and the arch updated where a verdict changes it (e.g. no Bonjour → last-known address only; StrongBox too slow → TEE).
**Tasks:**
- [x] 1.1 A debug-only `LinkProbeActivity` (`src/debug`), driven by intent extras like M4's probes (`singleTop`, a `start` line at once, the driver's `-f 0x24000000`). It connects TLS to a given `host:port` with a pinned server fingerprint, presents a client certificate from a fresh Keystore key, sends one JSON line and logs `leg= ok= ms= blocked_reason=`. No addresses in logcat.
- [x] 1.2 A Python `ssl` stand-in server on the Mac (`probes/m5wp1/tls-echo.py`), **bound to one address at a time** (tailnet, then LAN), with client certificate required and a pinned client fingerprint. The phone's certificate goes in by a debug export of its public certificate only.
- [x] 1.3 Run the matrix: {tailnet leg, Wi-Fi leg} × {`ACCESS_LOCAL_NETWORK` granted, not granted} × {StrongBox, TEE}. Record outcomes, timeouts and handshake ms. Without the grant a timeout is the documented symptom, so the driver confirms with a positive control (granted) before reading a timeout as a block.
- [x] 1.4 Hotspot discovery: the operator joins the Mac to the Pixel's hotspot (one step, ~1 min; Wi-Fi only, no Mac focus). The Mac advertises `dns-sd -R` for `_claudesk-link._tcp`, and the probe runs `NsdManager` discovery on the phone, then connects to what it found. Also record the tailnet leg's behaviour on the hotspot with the phone's mobile data on and off.
- [x] 1.5 Code scanner: add `play-services-code-scanner` to a debug-only source set, build, run `scripts/check-manifest-permissions.sh` on the merged manifest, record what it injects, and trigger one scan to time the module's first download. (Scan a QR shown on the Mac's screen; the operator holds the phone up, ~30 s, folded into 1.4's visit.)
- [x] 1.6 zh-CN recognizer: `checkRecognitionSupport` for `zh-CN` on the on-device recognizer (installed / supported-not-installed / unsupported), `triggerModelDownload` if needed, then the M4 WP2 file path (`say -v Eddy -o …` → `EXTRA_AUDIO_SOURCE`) on 3–5 short Mandarin prompts, CER by eye. Log counts only, no text.
- [x] 1.7 Record verdicts in `probes.md` §M5 WP1, and update arch's "Probes first" and its affected bullets.

**WP1 → WP4 rationale:** the link core's permission requests, leg order and key storage depend on 1.3/1.4. Building them on assumed behaviour risks a link that silently times out on one leg (the documented Android 17 failure mode).

---

### WP2: The Claudesk `feature-request` (protocol v1 and everything Claudesk-side) ✅ SHIPPED 2026-12-18 (commit 43b08e7; review fixes c104aa2)
**Milestone:** 5
**Dependencies:** none (arch). Send on day one; WP1's verdicts follow as a short `note` if they change anything Claudesk-side (e.g. Bonjour not needed).
**Size:** S
**Description:** one self-contained `feature-request` to `../claudesk/workflow-system/inbox/`, with a copy in `workflow-system/outbox/`: **`2026-12-18-claudesk-companion-m5-companion-link.md`** (operator-reviewed and **sent 2026-12-18**; awaiting Claudesk's reply). It proposes; Claudesk decides how.
**Tasks:**
- [x] 2.1 Write the request:
  - **Why:** M5 status parity, focus-independent delivery, the M4 deferrals.
  - **The listener:** tailnet address always; Wi-Fi address only on trusted networks keyed by gateway MAC + subnet; never `0.0.0.0`; closes on a network change.
  - **Mutual TLS 1.3 with pinned certificates.**
  - **The pairing sheet:** QR payload fields, a 2-minute single-use code, "Pair this phone?" Confirm, Unpair asking first.
  - **Protocol v1 verbatim from arch:** messages, snake_case DTOs, `display_state` with the overlay, `keys` (to the element focused inside the workspace, not through macOS) and `activate`, `focus` (information + the picker), the 16 KB `deliver_text` cap, ping/pong.
  - **The filmstrip divider** after tile 5.
  - **What "done" looks like:** the WP3 stand-in's transcript as a conformance reference.
  - **The ask:** an ETA and any part they would change.
- [x] 2.2 Read `../claudesk` (read-only) to confirm what the request cites: the `WorkspaceStatusUpdate` fields, `displayStateFor`'s palette (for WP6), how the header's Clear/Restore buttons run their commands, the project picker's component. Write only the inbox file in `../claudesk`; never commit there.
- [x] 2.3 Cite the outbox filename from this WBS and the M5 WIP items.

**WP2 ∥ WP1 rationale:** Claudesk's build is the longest pole and needs nothing from WP1 except, possibly, a Bonjour detail, which can follow as a note.

---

### WP3: A stand-in Claudesk listener (`probes/m5wp3/fake-claudesk`) ✅ SHIPPED 2026-12-18 (commit bb4e365; `probes/m5wp3/fake-claudesk.py`, self-test 92 cases; review findings: backlog "Code-quality findings — m5-wp3-fake-claudesk")
**Milestone:** 5
**Dependencies:** WP1 (its TLS server and certificate handling carry over)
**Size:** S
**Description:** a small Python (`ssl`, `json`) server that speaks protocol v1 **as Claudesk adopted it** (M21 reply, 2026-12-18; arch → "Protocol v1 (as adopted by Claudesk M21)"). It lets WP4–WP8 be verified by the agent with **no Claudesk build, no Mac focus and no typing on the Mac**.
**Tasks:**
- [x] 3.0 First, the WP1 review's driver robustness pass, so the stand-in doesn't copy its flaws (backlog "Code-quality findings — m5-wp1-link-probe": the `MOBILE_DATA=off` restore when the state is unknown (MAJOR), a log filter by run id, non-vacuous hygiene checks plus IPv6/`.local`, per-store control, `with makefile` in `tls-echo.py`).
- [x] 3.1 The server: pinned mutual TLS (TLS 1.3 only, client certificate mandatory, ECDSA P-256), `hello` with `identity` (`dev`/`prod`) and an optional `lan`, scripted `workspaces`/`status`/`focus` timelines from a fixture file (open, reorder, rename, close, a verify-human overlay as `awaiting_input`, Claudesk not in front, an `agy` workspace with `commands: []`, a Restore that comes and goes), per-launch `ws-N` ids that change on a simulated Claudesk restart, and a log of every request with its `req_id`, `ok` and error `code`. `deliver_text` logs a byte length only, never the text. It enforces the adopted limits (`keys` ≤ 64 entries, tokens ≤ 8 characters, `deliver_text` ≤ 16 KiB of bytes → `too_large`; `scroll` clamped ±500; a command absent from `commands` → `surface_absent`), answers errors as `{code, message}`, and takes `unpair {}` (answered, then the connection closes and the stand-in's key is replaced).
- [x] 3.2 Pairing mode: it prints a QR code (terminal + PNG) with the adopted URI (`claudesk-companion://pair?v=1&ts=…&lan=…&fp=…&code=…`), takes `pair {code, phone_label}` as the only message, within 10 s of the handshake, and confirms by a keypress (the stand-in for Claudesk's Confirm click), or confirms by itself with `--confirm yes` for agent runs. Any attempt spends the code; a wrong one closes the connection. After `result {ok: true}` the same connection carries on with `hello` + `workspaces` + `focus`.
- [x] 3.3 Fault modes: drop the connection mid-stream, never answer a `ping`, send a protocol-version mismatch, reject a request with `ok: false` and a chosen error `code`, and a rotated key (the phone's stored `fp` no longer matches → its "Pair again" path).
- [x] 3.4 It binds to one address given on the command line (tailnet, or the LAN address while at home) and refuses `0.0.0.0`. A self-test (`test-fake-claudesk.sh`) asserts that, plus the handshake refusal without a client certificate.

---

### WP4: Link core — `LinkHub`, `LinkProtocol`, both legs, permissions ✅ SHIPPED 2026-12-19 (commit eda6365; archive `workflow-system/state/archive/m5-wp4-link-core.md`; review: 3 MAJOR + 8 MINOR backlogged)
**Milestone:** 5
**Dependencies:** WP1, WP3
**Size:** L
**Built:** 2026-12-19 (`workflow-system/state/wip/m5-wp4-link-core.md`; as-built notes in arch → `LinkHub`, D-a/D-c/D-d/D-e, `key_locked`, the HID-FGS dependency)
**Tasks:**
- [x] 4.1 `LinkProtocol` (pure): every v1 message both ways as adopted (M21), unknown fields ignored, `req_id` matching with a timeout, the `error {code, message}` object (after a `timeout`, `keys` held until the workspace re-syncs: Claudesk's order guarantee lapses), the version check → `Refused(protocol)`, and the limits checked before sending (`keys` ≤ 64 entries, tokens ≤ 8 characters, `deliver_text` ≤ 16 KiB of UTF-8 bytes). Unit-tested on fixture lines.
- [x] 4.2 `LinkKey`: the Keystore EC key and its self-signed certificate, the `X509ExtendedKeyManager`, the server-fingerprint `TrustManager` (exact SHA-256 match, nothing else trusted), and **StrongBox** (WP1: a signature ~40 ms; the TEE only if StrongBox key generation fails). Keep `drive-link.sh`/`tls-echo.py`'s pinning shape (WP1): in TLS 1.3 only the first read proves the server accepted the client certificate.
- [x] 4.3 `LinkHub`:
  - **Legs:** tailnet, plus Wi-Fi at **the last address Claudesk reported** (`hello.lan` on either leg, else the pairing QR's `lan=`), cached on the phone. **No Bonjour** (Claudesk M21; operator, 2026-12-18; supersedes WP1's "Bonjour first"). Both are tried together and the first completed handshake wins. Away from home the tailnet leg is slower (~300 ms relayed on the hotspot, ~400 ms on cellular, WP1), so on a trusted hotspot the Wi-Fi leg usually wins. Whether the cache is kept per network the phone is on is decided at WP4's plan.
  - **Pins:** a handshake that fails against the stored `fp` → `Refused(pair_again)`, shown as "Pair again" (Unpair or Claudesk's "Reset link key" gives Claudesk a new key), never as a network error. `workspace_id`s are never stored across a reconnect (they last one Claudesk launch).
  - **Lifecycle:** reconnect with backoff while the UI is in front; `ConnectivityManager` callbacks; the 10-minute idle stop shared with HID (`UiPresence`/`IdleStopPolicy`).
  - **Health:** ping/pong.
  - **State:** `state: StateFlow<LinkState>`.
  - **Logs:** the leg name and counts only.
- [x] 4.4 Permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_LOCAL_NETWORK` (asked at the first Wi-Fi-leg attempt with a one-line reason; **the tailnet leg doesn't need it**, WP1; a Wi-Fi-leg timeout with the grant missing reads "permission needed"). Update `scripts/check-manifest-permissions.sh`'s allow-list and its self-test in the same change, with a negative case: `CAMERA` must fail.
- [x] 4.5 The connection strip shows the link: `Link: tailnet` / `Link: Wi-Fi` / `Claudesk link: off` (Companion's keys disabled, shortcut row excepted) / `Link refused: <reason>`, beside the HID state. Safe-area check after.
- [x] 4.6 Verify-self against the WP3 stand-in (pins seeded by a debug extra until WP5): connect on each leg, the drop → reconnect, the ping timeout, the version refusal, no `INTERNET`-dependent library sneaking in (the merged-manifest guard).

**WP4 → WP5 rationale:** pairing is a client of the link core's TLS and pin storage; building it first would duplicate both.

---

### WP5: Pairing — QR scan, `PairingFlow`, Unpair ✅ SHIPPED 2026-12-21 (commit 8f167c2; archive `workflow-system/state/archive/m5-wp5-pairing.md`; first phase fixed WP4's review; this review: 3 MAJOR + 5 MINOR backlogged; a real pairing with Claudesk's dev build passed)
**Milestone:** 5
**Dependencies:** WP4
**Size:** M
**Tasks:**
- [x] 5.1 `PairingFlow` (pure): scanned → payload valid (version, fields, not expired) → connecting → `pair` sent (within Claudesk's 10 s) → awaiting Confirm → paired (pins stored, **the same connection carries on as the link**: no reconnect) / declined (`pairing_declined`: the code is spent, "click New code in Claudesk and scan again") / not in pairing mode / expired / cancelled. Each end state has its message. Unit-tested.
- [x] 5.2 Google code scanner (`play-services-code-scanner` 16.1.0 as WP1 pinned it, moved from the probe build into `implementation`) behind a `QrScanner` port, so tests use a fake. A missing module shows "Getting the scanner ready…" while `ModuleInstallClient.installModules` runs (WP1: already on this Pixel, so the first download is unmeasured). Its `datatransport` telemetry is accepted (operator, WP1). Log the payload's length only.
- [x] 5.3 Settings → "Claudesk link": Pair (scan), the paired state ("Paired with Claudesk", plus "(dev build)" when `hello.identity` is `dev`; no names or addresses on screen), "Pair again" when the stored pin no longer matches, and **Unpair**, which confirms in a dialog (prior `confirm-destructive-actions`), sends `unpair {}` if the link is up, and deletes the pins and the Keystore key. Pairing again replaces the old pin, also after a dialog. **No Pair Phone (⌘⇧M) key** (operator, 2026-12-18: pairing is one-time).
- [x] 5.4 Verify-self with the stand-in's `--confirm yes` and a debug `--es pairPayload <uri>` (the scan bypassed in debug only); verify-human: a real scan of the stand-in's QR on the Mac screen, then the Confirm keypress.

---

### WP6: Companion over the link — live tiles, keys, Focus Claudesk ✅ SHIPPED 2026-12-21 (commit 3068624; archive `workflow-system/state/archive/m5-wp6-companion-over-the-link.md`; 4 phases: WP5 review fixes + `ts=` optional + the request clock; live tiles + New + Focus Claudesk; keys to the focused workspace; **one leg at a time, Wi-Fi first then ask** (Phase 4, added when the leg race broke against the real Claudesk); review: 2 MAJOR + 10 MINOR backlogged, best fixed as WP7's first phase)
**Milestone:** 5
**Dependencies:** WP4 (WP5 for the release path)
**Size:** M
**Tasks:**
- [x] 6.0 First phase (as WP5 did with WP4's): WP5's review findings (backlog "Code-quality findings — m5-wp5-pairing (2026-12-21)") **plus Claudesk's 2026-12-21 note** (`workflow-system/inbox/archive/2026-12-21-claudesk-m21-commands-and-trusted-wifi-live.md`): (a) **`ts=` is optional in the pairing QR**: `PairPayload` accepts a QR with `lan=` alone (at least one address), and such a pairing goes straight to the Wi-Fi leg (it needs `ACCESS_LOCAL_NETWORK`); stored state with no tailnet address is handled by the link too; (b) **Claudesk's ~7 s overall request deadline**: check the phone's 10 s request timeout (`Requests.DEFAULT_TIMEOUT_MS`) against it, counting time queued behind earlier requests, and fix the stale "5 s" comment. Unit-tested.
- [x] 6.1 `LinkClaudeskActions : ClaudeskActions`, the only implementation for Companion's Claudesk keys. Link down → every call refused with "Claudesk link is off" (no HID fallback). `HidClaudeskActions` retires from Companion. The shortcut row (⌘Tab, ⌘Space, ⌃↑, ⌘C/V/Z) keeps its HID chords through `HidHub` on a separate path. Unit-tested.
- [x] 6.2 Agent tiles from `workspaces`/`status`: name + status dot in filmstrip order, up to 9 + New, with **`display_state`** colours from Claudesk's `App.css` status-dot palette (running `#d97757`, idle `#6e7681`, awaiting_input `#539bf5`, background_work `#a371f7`, unknown `#484f58`; **confirmed by Claudesk M21**; `[PRIOR: red-means-error-only]`: surface any routine red). A press sends `focus_workspace {workspace_id}`. Link down → the tiles are disabled (no ⌘⇧N fallback, prior `companion-talks-to-claudesk-not-the-os`). Long names are ellipsized; safe-area and clipping checks (memory `uiautomator-blank-dumps-and-clipping`: screenshot it).
- [x] 6.3 Keys and Focus Claudesk: tokens, ⏎, arrows and Esc → `keys` to `focus.workspace_id`. They land in the terminal after a tile press and in the Prompt after dictation, with Claudesk in front or not, and the key area shows the target from `focus.panel`. An agent tile's `focus_workspace` brings Claudesk forward. A new **Focus Claudesk** key → `activate`. `focus.claudesk_active` is shown as information only and never gates a key. Unit-tested key → message table.
- [x] 6.4 Verify-self: a `drive-companion.sh`-style driver (`probes/m5wp6/`) against the stand-in's timelines asserts tile names, order and dots via test tags (memory `uiautomator-no-state-description-use-testtag`), each key's message in the stand-in's log (`focus_workspace`, `keys`, `activate`), the shortcut row's dry-run HID summaries, and every Claudesk key disabled with the stand-in stopped.

---

### WP7: New link-only keys — Clear, Restore, scroll both panels, project picker; the button set ✅ SHIPPED 2026-12-23 (commit 2479d87; archive `workflow-system/state/archive/m5-wp7-link-only-keys.md`)
**Milestone:** 5
**Dependencies:** WP6
**Size:** M
**Tasks:**
- [x] 7.1 Button set (Focus Claudesk joins it; the shortcut row stays as it is): read SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS and, if the M4 dogfood day has reported, its Usage Copy. Propose the M5 layout (keep, demote, add) to the operator at the feature spec, with a mockup if the options are spatial (`/util-option-mockup`).
- [x] 7.1a **Short-reply keys from measured use** (operator, 2026-12-18: "measure the other most frequent words/phrases I use in short messages, so I can have a button for them instead of dictating, like yes / no / continue / ok"). Count the operator's own short messages (≤ ~6 words) across the local Claude Code transcripts (`~/.claude/projects/*/*.jsonl`, user turns only, ~1 800 sessions; dictated and typed both, since the transcripts label dictated blocks), normalized (case, trailing punctuation), with frequency and the share of sessions they occur in. **Local only:** the raw transcripts never enter the repo or leave the Mac; only the top ~20 phrases with counts are written down, after the operator reviews the list. The result feeds 7.1's layout as phrase keys (`keys` text tokens are ≤ 8 characters, so a longer phrase goes as `deliver_text` + the separate Send, never an automatic Send). Run it before 7.1's spec so the proposal starts from the numbers.
- [x] 7.2 **Clear** and **Restore**: two separate keys (operator, 2026-12-17) → `run_command` on the center-stage workspace. **Each is hidden when absent from that workspace's `commands`** (Claudesk M21: Restore only with the workflow feature gate on; an `agy` workspace may have neither). Disabled with the link down. Usage counts `clear` and `restore`.
- [x] 7.3 Scroll strip on while the link is up (`CompanionTuning.SCROLL_STRIP` becomes link-gated), with a ◧/◨ panel toggle → `scroll {workspace_id, panel, lines}`, same `ScrollMapper` feel. `PointerHoming` is not used on this path. Move `CompanionTuning` out of `SendSwipe.kt` (deferred WP3 MINOR).
- [x] 7.4 Project picker: New workspace → `new_workspace` (*done in WP6 Phase 2*). While `focus.panel` says the picker is open, ↑/↓/⏎/Esc send `picker {action}`.
- [x] 7.5 Verify-self against the stand-in (requests logged, disabled states with the link down).

---

### WP8: Dictation over the link + 中文 ✅ SHIPPED 2026-12-23 (commit cfe19ab, review fixes 4d7fa64; archive `workflow-system/state/archive/m5-wp8-dictation-over-the-link.md`; 4 phases: WP7 review fixes, dictation + Send over the link, 中文, the Docs tab after a Send)
**Milestone:** 5
**Dependencies:** WP6, WP1 (1.6 verdict)
**Size:** M
**Tasks:**
- [x] 8.1 Link path: Dictate pins `focus.workspace_id` at start (no ⌘⇧O). Each committed segment → `deliver_text`, chained on its `result` (M4's one-at-a-time ordering kept; Claudesk applies requests in arrival order, so a token key after a segment lands after it, except after a `timeout` error); a segment over 16 KiB of UTF-8 bytes is split before sending (中文 is 3 bytes a character). Swipe-to-send → `send_prompt` to the pinned workspace. A leg drop ends the dictation the M4 way. **Companion's HID dictation path (`TextRun`, ⌘⇧O) retires:** dictation is link-only. `DictationSession` delivers through a port; unit-tested.
- [x] 8.2 Language: a long-press on Dictate switches English / 中文 (shown on the key face). (Dictation is link-only, so 中文 needs nothing extra.) `AndroidRecognizer` takes the locale. Before the first 中文 use, the model is checked or downloaded with the recognizer's own tag **`cmn-Hans-CN`** (WP1: both recognizers refuse `zh-CN`; download ~4 min; mean CER 5.8 %). `VocabularyFixups` and the punctuation counts stay English-only.
- [x] 8.3 Verify-self: the M4 file-audio path (`--es dictationAudio`) against the stand-in for both languages. The stand-in logs `deliver_text` lengths in order and the `send_prompt`, plus the drop case.

---

### WP9: Integration with the real Claudesk listener ✅ SHIPPED 2026-12-24 (commit e12f60f, review fixes 3291fd0; archive `workflow-system/state/archive/m5-wp9-integration-real-claudesk.md`)
**Milestone:** 5
**Dependencies:** WP4–WP8, and **Claudesk's reply that its side has shipped** (external)
**Size:** M
**Tasks:**
- [x] 9.1 Claudesk's reply read and reconciled 2026-12-18 (M21: 11 changes folded into arch and WP3–WP8 before WP3). The follow-up (`workflow-system/outbox/2026-12-18-claudesk-companion-m21-hello-lan-and-key-order.md`, sent directly) was answered the same day: **`hello.lan` accepted** (ships with Claudesk's Wi-Fi listener WP) and **requests apply in arrival order**, except after a `timeout` error (then the phone holds `keys` until the workspace re-syncs; WP4.1/WP8.1).
- [x] 9.1b **Early check at Claudesk's M21 WP3:** pair the Pixel against Claudesk's dev build (port 47824, `identity = "dev"`) once our WP5 is built, to test Conscrypt against Claudesk's verifier (its probes covered OpenSSL/LibreSSL only). **Reachable since 2026-12-19** (inbox `2026-12-19-claudesk-m21-dev-build-reachable.md`): in the dev build (window "Claudesk (dev)"), ⌘⇧M (a Mac-side key, not ours) opens the Phone sheet with a 120 s QR; the operator presses **Pair** (Cancel is focused), then `hello` + the snapshot follow on the same connection. Tailnet only until Claudesk's WP5 (no `lan=`/`hello.lan` yet). Claudesk's WP4 (the input commands) shipped the same day (`287bc0e`), so the commands answer too, not only `ping`/`unpair`. Report back to Claudesk's inbox: do the tiles match the filmstrip, does the pinned TLS 1.3 handshake complete on Conscrypt, and any field read differently. **Handshake half ✅ 2026-12-21** (WP5 Phase 3 verify-human: the Pixel paired with "Claudesk (dev)" from its QR, same-connection `hello` with `identity: dev` and `lan`; reported in `workflow-system/outbox/2026-12-21-claudesk-companion-m21-dev-pairing-works.md`). **Tiles half ✅ 2026-12-21** (WP6 Phase 2 verify-human: the operator re-paired with the standalone `~/Applications/Claudesk Dev.app` and the tiles matched the filmstrip's names, order and dots and followed open/close/reorder; a tile press brought a scratch workspace forward with Claudesk behind another app). Report it to Claudesk's inbox at WP6's close.
- [x] 9.2 ✅ 2026-12-24 (over Wi-Fi, Tailscale off: scan to paired in ~5 s). The real QR ceremony with Claudesk's sheet (operator: scan + Confirm), against `../claudesk-scratch` workspaces only.
- [x] 9.3 ✅ 2026-12-24 (dictation, Send and the Docs command on both legs by `drive-real.sh`; tiles, Clear, Restore, scroll and picker stand on the operator's approvals of 2026-12-21/23, not re-tested). End to end on both legs: tiles vs the filmstrip through open, close, reorder and a verify-human overlay; dictation into a workspace with Claudesk behind another app; Clear and Restore; scroll (Docs ✅ 2026-12-23: the operator's flick moves the document in Claudesk Dev); a Send followed by the Docs tab (SURFACE-2026-12-23-SHOW-DOCS-AFTER-SEND-AWAITS-CLAUDESK, needs a build from `959ca2c`); picker. Anything that acts on the real Mac goes to verify-human or a greenlit window (CLAUDE.md: the Mac is shared).
- [x] 9.4 ✅ 2026-12-24 (`probes/m5wp9/check-refusals.sh`; an unpaired client was tried from the Mac only, and the phone only checked that the untrusted Wi-Fi port is closed). **The security exit check:** `openssl s_client` from the Mac with no client certificate and with a wrong one → refused on the tailnet and Wi-Fi addresses. On an untrusted network → `nc -z` on the Wi-Fi address times out. From a second tailnet device if available → refused.

---

### WP10: Acceptance — a working day on the link (release build) ✅ SHIPPED 2026-12-24 (commit ca9a2ac), go, provisional (archive `workflow-system/state/archive/m5-wp10-acceptance.md`)
**Milestone:** 5
**Dependencies:** WP9
**Size:** S
**Tasks:**
- 10.0 → **moved out of the WP, not done** (operator, 2026-12-24): SURFACE-2026-12-24-M5-DOGFOOD-DAY-VERDICT. Moving between places in real use, with Tailscale off: at home and at the office the link comes up on Wi-Fi with no tap (WP9, operator 2026-12-24). Off Wi-Fi the strip offers Use tailnet, never taken by itself.
- [x] 10.0b ✅ 2026-12-24, 0 failed each. Before the day, with Trust on in Claudesk Dev: `drive-real.sh moved` and `wifi` once on the final build (WP9's review fixes were rerun on the stand-in only).
- [x] 10.1 ✅ 2026-12-24, beside Claudesk v0.12.1. Release build installed (signing guard), paired for real, the passive capture started (link state changes, refusals, counts; no text, no addresses). Needs a Claudesk release newer than v0.12.0 for the Docs tab after a Send.
- 10.2 → **moved out of the WP, not done**: the same item; the operator dogfoods. The exit day: the agent keys agree with the filmstrip all day (the operator reports any mismatch; the capture counts `status` events and reconnects), plus one offline stretch on the phone's hotspot if the day allows.
- [x] 10.3 ✅ 2026-12-24: go, provisional. Record the verdict in `probes.md` §M5 acceptance, and route button-set notes to the backlog for M6.

---

## Dependency map

```
WP1 (probe) ─┬─> WP3 (stand-in) ─> WP4 (link core) ─> WP5 (pairing)
             │                                    └─> WP6 (tiles, keys) ─┬─> WP7 (new keys)
             │                                                           └─> WP8 (dictation + 中文) <─ WP1.6
WP2 (request to Claudesk) ··· Claudesk builds ··················································> WP9 (integration) ─> WP10 (acceptance)
                                                                     WP5, WP7, WP8 ───────> WP9
```

- **Critical path:** WP2 → Claudesk's build → WP9 → WP10, which is external. Phone-side critical path: WP1 → WP3 → WP4 → WP6 → WP8.
- **Parallel:** WP2 alongside WP1 (day one); WP5 alongside WP6; WP7 alongside WP8.
- **Order of work:** WP2 + WP1 → WP3 → WP4 → WP5 → WP6 → WP7 → WP8 → (wait for Claudesk) → WP9 → WP10.
- **Not in M5:** the M4 dogfood day (SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT) stays its own item. It can run any day on the installed release build, and its Usage Copy feeds WP7.1 if it lands first.
