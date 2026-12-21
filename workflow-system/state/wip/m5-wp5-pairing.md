---
drive_mode: autopilot
---

# Feature: M5 WP5 — Pairing (QR scan, `PairingFlow`, Unpair) + the WP4 review pass

**Workflow:** feature
**State:** verify-codify (phase 1 complete)
**Created:** 2026-12-21
**WBS:** `workflow-system/product/wbs.md` → WP5 (tasks 5.1–5.4). Design: `arch.md` → "Milestone 5 design detail" → "Pairing (QR, operator 2026-12-18) and authentication", "Protocol v1", "Phone side" (`PairingFlow`). Protocol reference: `../claudesk/workflow-system/product/arch/companion-link.md` §C–§D (read-only). Inputs: backlog "Code-quality findings — m5-wp4-link-core (2026-12-19)" (11 findings, bodies in `backlog-quality-findings.md`), SURFACE-2026-12-21-WORKSPACES-SLOT-NULL-DROPS-SNAPSHOT (from inbox `2026-12-19-claudesk-m21-dev-build-reachable.md`).

## Problem Statement

The link core (WP4) connects only with pins a debug extra planted. WP5 makes pairing real: the operator opens Pair Phone in Claudesk (⌘⇧M on the Mac), scans its QR code with Google's code scanner from the app, Claudesk asks "Pair this phone?", the operator clicks Pair, and **the same TLS connection carries on as the link** (no reconnect). A pure `PairingFlow` names every way it can end (declined, a spent or wrong code, Claudesk not waiting for a phone, unreachable, a key that doesn't match the QR, cancelled), and a Claudesk panel on the strip offers Pair, Pair again and a confirmed Unpair (which tells Claudesk, then deletes the pins and the link key). Pairing leans on the link's error handling, so the WP4 review's MAJORs go first: a control-thread exception must never stall `LinkHub` with no log line, a transient TLS read error must not read as "pair again", and the Wi-Fi Allow needs a way out after a denial. Claudesk's dev-build note adds one protocol fix: `slot` is `null` from the 10th workspace, which today throws away the whole snapshot. Everything is verified against the WP3 stand-in (`fake-claudesk.py --pair`) with no Mac focus and no typing on the Mac; the real scan, the Confirm on the Mac and the first pairing against Claudesk's dev build (WBS 9.1b, handshake half) are the operator's.

Problem statement unchanged (2026-12-21, F9b from Phase 1 verify-self) — the failure was the device driver's own ordering (new modes after `strip` deletes the key) and two older timing races in its checks; the app behaved as specified in every mode, so what WP5 must build is the same.

**3rd-party dependency check:** Google's code scanner was probed in WP1 (✅ `probes.md` §M5 WP1: no `CAMERA`, module already on this Pixel, `datatransport` telemetry accepted by the operator); the catalog entry `play-services-code-scanner` 16.1.0 exists and moves into `implementation`. Claudesk's pairing is specified (§D) and live in its dev build (inbox note 2026-12-19); the stand-in already pairs like §D. No unprobed dependency. `ModuleInstallClient` comes with Play services base (`play-services-base`, pulled in by the scanner); if a separate artifact is needed it's pinned in the catalog at Phase 3.

**Decisions taken at plan time (the WBS left them open; each is an Alignment question where it first becomes visible):**
- **D-a, where pairing lives: a "Claudesk" panel on the strip, not a Settings screen.** The app has no Settings screen; the Mac's equivalents (Pair a Mac, Forget, the password) live in the "Mac" bottom sheet opened from the strip's HID line. WBS 5.3's "Settings → Claudesk link" becomes a **"Claudesk" button on the strip's link line** opening a bottom sheet of the same shape (prior `input-device-first`: no status screen). Not paired → the strip's link line also offers **Pair** directly.
- **D-b, no phone-side expiry check.** The QR carries no timestamp (`v`, `ts`, `lan`, `fp`, `code`), so WBS 5.1's "not expired" can't be checked on the phone. An expired code shows up as Claudesk's answer (`pairing_declined`, or no pairing listener) and reads as such.
- **D-c, one leg for pairing.** Any `pair` spends the code, so the legs are **not** raced: the tailnet leg first; the Wi-Fi leg (the QR's `lan=`, with `ACCESS_LOCAL_NETWORK` granted) only if the tailnet leg failed **before** `pair` was sent. Claudesk's dev build is tailnet-only until its WP5.
- **D-d, `phone_label` = `Build.MODEL`** (e.g. "Pixel 8a", a stock model name; never the user-set device name, which can be personal). Claudesk shows it in "Pair this phone? “…”". Sent on the wire only, never logged.
- **D-e, the end states and their words** (pure `PairingFlow`, unit-tested; logs carry the state name only):
  - TCP refused / timeout on every leg → `Unreachable`: "Can't reach Claudesk. Is Tailscale on, on the phone and the Mac?"
  - Claudesk's certificate ≠ the QR's `fp` → `KeyMismatch`: "This code doesn't match Claudesk's key. Scan a fresh code."
  - A TLS alert on the first read (Claudesk has no pairing open, so it refused an unpinned phone), or `result not_in_pairing_mode` → `NotPairing`: "Claudesk isn't waiting for a phone. Open Pair Phone in Claudesk (⌘⇧M) and scan again."
  - The connection closes after `pair` with no `result` (Claudesk §D: a wrong code closes silently; every attempt spends it) → `CodeRefused`: "That code was already used or is wrong. Click New code in Claudesk and scan again."
  - `result pairing_declined` (Cancel on the Mac, or the 120 s ran out) → `Declined`: "Pairing was declined on the Mac, or the code ran out. Click New code in Claudesk and scan again."
  - No `result` within 130 s of `pair` → `TimedOut` (same advice as Declined).
  - The link key can't sign → `KeyLocked`: "Unlock the phone with your PIN, then scan again."
  - The operator cancels on the phone (panel Cancel, or the scanner closed) → `Cancelled`: the connection is closed, nothing changes.
  - A payload that doesn't parse (`PairPayload.Reason`) → `Invalid`: "That isn't a Claudesk pairing code."
  - `result ok` → pins stored → `hello` read on the same connection → `Paired`, and `LinkHub` adopts it as the live link.
- **D-f, the old pairing survives a failed re-pair.** Pairing (again) closes the current link while it runs, but the stored pins are replaced only on `result ok`. Any failure leaves the old pins and restarts the link with them. Pair again (from the paired state) and Unpair each confirm in a dialog first (prior `confirm-destructive-actions`).
- **D-g, Unpair on the control thread:** if up, send `unpair {}` and wait for its `result` (≤ 5 s, then go on anyway); close; `LinkStore.clear()`; `LinkKey.delete()`; state `NotPaired`. The debug `linkForget` goes through the same path (fixes the review's "linkForget deletes the key on its own thread while connect() may run").
- **D-h, the debug pair path:** `--es pairPayload <uri>` (debug only) runs the real `PairingFlow` with the scan bypassed (WBS 5.4). Logs the payload's length only.

## Work Tree

- [x] Phase 1: The link's robustness pass (WP4 review) + `slot: null`  <!-- status: done 2026-12-21 -->
  **Observable outcomes:**
  - CLI: `zsh -lc './gradlew testDebugUnitTest --tests "com.claudesk.companion.link.*" --tests "com.claudesk.companion.ui.*"'` exits 0, with new cases:
    - `LinkHubTest` (JVM, fakes behind a new internal `LinkDeps` seam, no `Context`): a pins read that throws, a key read that throws, a leg opener that throws a `RuntimeException`, a request callback that throws, a heartbeat body that throws → each logs `link: control error err=<Class>` (class name only; a leg thread logs `why=leg_error:<Class>` and a callback `link: callback error err=<Class>`, the link staying up), the state settles (Off + a retry is scheduled, or `NotPaired`/`Refused` as the case says), and a following `uiStarted`/`restart` still connects (the control thread is alive).
    - `LinkConnectionTest`: a first-read `SSLException` shaped like a TLS alert → `PinMismatch`; one shaped like a reset (`SSLException` caused by `SocketException`, no alert) → `Network`; both go through `classify()` (the `handshook` branch is now the path `open()` uses).
    - `LinkProtocolTest`: a `workspaces` with 10 items whose 10th `slot` is `null` decodes to 10 items (`slot == null` on the 10th), not `Malformed`.
    - a pure local-network ask decision (`LocalNetworkAsk`): first denial → keep the notice; a denial after the strip's Allow already asked once → open the app's settings.
    - `LinkHubTest`: a failed `send` closes the connection, so every request in flight settles as `Dropped` (build: the review's second option, simpler than a per-id remove).
  - CLI: `./scripts/verify-auto.sh` exits 0.
  - CLI: `bash probes/m5wp3/test-fake-claudesk.sh` exits 0, with new cases: the stand-in sends `slot: null` from the 10th item (fixture `probes/m5wp3/fixtures/many.json`, 11 workspaces); `--fault reset-before-hello` closes the TCP connection with a RST right after the TLS handshake, before `hello`.
  - CLI (state-changing: installs the debug APK, starts stand-ins on the Mac's tailnet address): `bash probes/m5wp4/drive-link.sh all <out>` exits 0 (regression, ~6 min), plus two new modes:
    - `many`: `FIXTURE=many.json` → phone log `link: workspaces n=11`, no `link: malformed line ignored`.
    - `reset`: `--fault reset-before-hello` → phone log `link: leg failed leg=tailnet failure=Network`, then `link: retry backoff_ms=1000`; **no** `refused reason=pair_again` within 15 s.
    - `both` (tightened, review MINOR): after the winner's `state=up`, a `link: leg lost leg=<loser>` line for the other leg and a close on the loser's listener in the stand-in log.
  - CLI (state-changing: the debug app's `ACCESS_LOCAL_NETWORK` revoked and flagged `user-fixed` with `pm`, restored at exit; pins seeded with TEST-NET addresses): `bash probes/m5wp5/drive-allow.sh denied <out>` → one `dry_tap` on the strip's Allow (no dialog left, as after two denials) → log `link: local network grant=no`, then `link: local network settings opened`, and `dumpsys window` `mCurrentFocus` names a system settings window; the driver relaunches the app (clear-task) and restores the flag and grant. *(Build: its own driver, not a `drive-link.sh` mode: a script that taps may start no activity but MainActivity, and `drive-link.sh idle` sends a HOME intent; input-safety rule 4.)* Self-test `probes/m5wp5/test-drive-allow.sh` (guard suite).
  - CLI: `grep -n 'ee2f77c\|9ab054a' CLAUDE.md probes/m5wp1/drive-link.sh` shows one recovery recipe for the removed probe build (CLAUDE.md points at the driver's).
  **Alignment questions:**
  - none
  - [x] P1.1 `LinkHub`: a `LinkDeps` seam (pins, key, TLS context, leg opener, `wifiGranted`, idle limit, `onHello` store; the Android implementation wraps today's calls) + a `post {}` wrapper for every control task with a catch-all (`link: control error err=<Class>`, abandon the race, close live, Off + retry); `runCatching` around each leg thread's body → `Failed(Network, <Class>)`; the heartbeat body wrapped so one throw can't cancel later ticks; `settleAll` runs every callback even if one throws (MAJOR, SURFACE-2026-12-19-QUALITY-LINK-HUB-SWALLOWED-EXCEPTIONS)  <!-- status: done 2026-12-21 -->
  - [x] P1.2 `LinkConnection`: the first-read `SSLException` goes through `classify(…, firstRead = true)`: only an alert (an `SSLProtocolException`, or an alert named in the chain; the message is inspected, never logged) is `PinMismatch`; the rest is `Network`. Decide the alert test from two device captures (the stand-in refusing the phone's certificate vs `reset-before-hello`) before writing it (MAJOR, SURFACE-2026-12-19-QUALITY-LINK-FIRST-READ-SSL-AS-PIN-MISMATCH)  <!-- status: done 2026-12-21 -->
  - [x] P1.3 The strip's local-network Allow: a second denial opens `ACTION_APPLICATION_DETAILS_SETTINGS`, mirroring the HID Allow (pure `LocalNetworkAsk`) (MAJOR, SURFACE-2026-12-19-QUALITY-LOCAL-NETWORK-ALLOW-NO-SETTINGS-FALLBACK)  <!-- status: done 2026-12-21 -->
  - [x] P1.4 `WorkspaceItem.slot: Int?` (null = beyond ⌘⇧9; the item is kept); the stand-in sends `null` from the 10th item; fixture `many.json`; the stand-in's `--fault reset-before-hello` (SURFACE-2026-12-21-WORKSPACES-SLOT-NULL-DROPS-SNAPSHOT)  <!-- status: done 2026-12-21 -->
  - [x] P1.5 The 8 MINORs: a send failure closes the connection so `onDropped` settles everything (LINK-SEND-FAIL-DROPS-ALL-EXPIRY); the stale `log` comment (LINK-HUB-STALE-LOG-COMMENT, now true with `LinkHubTest`); `claudeskVersion` set beside `_identity` (LINK-CLAUDESK-VERSION-PLACEMENT); `KeyHold.reset` removed (KEYHOLD-RESET-DEAD); the formatter-wrapped conditions (LINK-FORMATTER-WRAPPED-CONDITIONS); the `link-debug` thread's `runCatching` (LINK-DEBUG-THREAD-NO-CATCH); `drive-link.sh both`'s loser check (DRIVE-LINK-BOTH-LOSER-CHECK-LOOSE); CLAUDE.md's probe-build recipe points at the driver (PROBE-BUILD-RECOVERY-DOC-DRIFT)  <!-- status: done 2026-12-21 -->
  - [x] P1.6 `drive-link.sh` modes `many`, `reset`; the Allow-denied check as `probes/m5wp5/drive-allow.sh denied` + `test-drive-allow.sh` (see the outcome's build note)  <!-- status: done 2026-12-21 -->
    — F9b fix (2026-12-21): `all` runs `many reset` before `strip` (strip's last state deletes the link key the stand-ins pin); `silent` measures from the last `focus` line before the drop (was the reconnect's, after it: −1.3 s); `lan-learn` judges the last `legs tried` before the first `state=up` after the seed (a retry on the old pins can log after `seeded`). Replayed offline on the failing run's logs: silent 25.0 s, lan-learn first-up attempt `legs tried=1`.
  - [x] verify-auto  <!-- status: done 2026-12-21 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0, `verify-auto: OK` (ktlint after `ktlintFormat`, lintDebug, testDebugUnitTest, assembleDebug; merged-manifest guard 11 permissions OK; input-safety pins 11 scripts OK), 25 s
    — evidence: link unit tests (`app/build/test-results/…/TEST-com.claudesk.companion.link.*.xml`) → 81 tests, 0 failures/errors (new: `LinkHubTest` 7, `LocalNetworkAskTest` 3, `LinkConnectionTest` +1, `LinkProtocolTest` +1); mutation check: `guarded` narrowed to `IOException` → 3/7 `LinkHubTest` fail, restored
    — evidence: `python3 -m py_compile probes/m5wp3/fake-claudesk.py` → 0; `bash -n` on the 5 changed scripts → 0; `shellcheck -S warning` → 0 new findings (drive-allow.sh gained the project's SC2319 disable with its reason)
    — evidence: `bash probes/m5wp3/test-fake-claudesk.sh` → `113 passed, 0 failed` (new: reset-before-hello ×2, slots 1–9 then null); `bash probes/m5wp4/test-drive-link.sh` → `28 passed, 0 failed`; `bash probes/m5wp5/test-drive-allow.sh` → `15 passed, 0 failed`; `bash probes/check-probes.sh` → OK
    — evidence (after the F9b fix, `drive-link.sh` only): `bash -n` → 0; `shellcheck -S warning` → 0 findings; `bash probes/m5wp4/test-drive-link.sh` → `28 passed, 0 failed`; `bash scripts/check-adb-input-safety.sh` → OK
  - [x] verify-self  <!-- status: done 2026-12-21 (first run: V1.4 FAILED on the driver, F9b fix, re-check PASS) -->
    - [x] unit tests (link + ui) — evidence: `gradlew testDebugUnitTest --tests link.* --tests ui.*` → BUILD SUCCESSFUL; LinkHubTest 7/0, LinkConnectionTest 6/0, LinkProtocolTest 22/0, LocalNetworkAskTest 3/0
    - [x] verify-auto gate — evidence: orchestrator's run, `verify-auto: OK`
    - [x] stand-in self-test — evidence: `bash probes/m5wp3/test-fake-claudesk.sh` → 0, `113 passed, 0 failed` (reset-before-hello, slots 1–9 then None)
    - [x] V1.4 `drive-link.sh all` exits 0  <!-- status: PASS 2026-12-21 (fresh runner after F9b) -->
      — evidence (verify-self re-check, fresh runner): `bash probes/m5wp4/drive-link.sh all probes/m5wp4/run-2026-12-21-p1/all3` → 0, 342 s, `drive-link: all, 0 failed`, 71 ok; `many` n=11, no malformed; `reset` `failure=Network why=SocketException` → backoff 1000/2000/4000/8000, no pair_again; `both` Wi-Fi won, `leg lost leg=tailnet`; `pair-again` unpinned `failure=PinMismatch why=client_rejected:SSLProtocolException`; `silent` 25.0 s; `lan-learn` 1 then 2
      — re-verify (build gate, F9b): `bash probes/m5wp4/drive-link.sh all probes/m5wp4/run-2026-12-21-p1/all2` → 0, `drive-link: all, 0 failed`, 71 ok, 341 s; `many` n=11 no malformed; `reset` `failure=Network why=SocketException`, backoff 1000, no pair_again; `silent` 25.0 s; `lan-learn` 1 then 2; `both` loser closed; `pair-again` unpinned → pair_again
      — first run (FAILED): exit 1, 7 failed (runner, 2026-12-21)
      — evidence: `bash probes/m5wp4/drive-link.sh all probes/m5wp4/run-2026-12-21-p1/all` → 1, "all, 7 failed": `many` ×1 + `reset` ×4 run AFTER `strip`, whose last state (not paired, `linkForget`) deletes the link key; the new key's certificate never reaches the stand-ins → `conn refused reason=CERTIFICATE_VERIFY_FAILED`, phone `pair_again` (driver ordering, P1.6). Alone both PASS: `many` → `workspaces n=11`, no malformed; `reset` → `failure=Network why=SocketException`, retries 1000/2000/4000/8000 ms, never pair_again.
      — evidence: `lan-learn` "tried 1 leg before, 2 after" FAIL in `all` (a retry with the previous mode's pins logs `legs tried=2` after the `seeded` line), PASS on rerun; `silent` "dropped as silent -1.3s" FAIL in `all` (the check's "last line" is the reconnect's `focus`, after the drop; the phone's own log: 25.04 s), PASS on rerun → two pre-existing driver timing races.
      — evidence (this phase's device checks inside `all`, PASS): `pair-again` "Claudesk no longer pins the phone → refused (pair_again)" under the alert-only rule, `why=client_rejected:SSLProtocolException`; `both` tightened: `link: leg lost leg=wifi` after `state=up leg=tailnet`, stand-in `conn closed … listener=2`.
    - [x] drive-allow denied — evidence: `bash probes/m5wp5/drive-allow.sh denied probes/m5wp5/run-2026-12-21-p1/denied` → 0, "0 failed"; log `link: local network grant=no` → `link: local network settings opened`; focus `com.android.settings/.spa.SpaActivity`; `after-allow.png` = the system "App info" page for "Companion DEBUG"; afterwards `granted=true`, USER_FIXED gone; self-test 15/0
    - [x] one probe-build recipe — evidence: `grep` → CLAUDE.md:178 points at `probes/m5wp1/drive-link.sh`'s header (9ab054a); `ee2f77c` gone
    - [x] guard suite — evidence: `bash probes/test-check-probes.sh` → 0, `99 passed, 0 failed` (orchestrator, background)
  - [x] verify-human  <!-- status: done 2026-12-21 --> — zero admissible leaves (F11)
  - [x] verify-codify  <!-- status: done 2026-12-21 -->
    Test scope: nearby — long suite (runtimes.md `bash probes/test-check-probes.sh` Last 452 s ≥ 300 s); the full guard suite ran in this phase's verify-self (99/99)
    — codified: the F9b regression, `strip` last in `drive-link.sh all` (+ `many`/`reset` included), as a static pin in `test-drive-link.sh` §11; mutation-checked (the old order fails it: "got: reset"). Already pinned before codify: the engine's error handling (`LinkHubTest`, mutation-checked), the alert-only classifier (`LinkConnectionTest`), `slot: null` (`LinkProtocolTest` + the stand-in self-test with `many.json`), the Allow decision (`LocalNetworkAskTest`), the RST fault (stand-in self-test). Integration boundary (the strip's Allow in `MainActivity`, `LinkHub` behind the app): its consuming-surface checks are the device drivers `drive-allow.sh denied` and `drive-link.sh all` (no CI here; the gate is local and has no device).
    — docs: CLAUDE.md's WP4 driver line lists `many|reset` and why `strip` stays last.
    — evidence: link unit tests 81/0; `test-drive-link.sh` → `31 passed, 0 failed`; `test-drive-allow.sh` → `15 passed, 0 failed`; `check-adb-input-safety.sh` OK; `check-probes.sh` OK; shellcheck 0

- [ ] Phase 2: `PairingFlow` and pairing on the link (5.1, the debug half of 5.4)  <!-- status: NOT-STARTED; depends on Phase 1 -->
  **Observable outcomes:**
  - CLI: `zsh -lc './gradlew testDebugUnitTest --tests "com.claudesk.companion.link.*"'` exits 0, with `PairingFlowTest` covering every D-e end state from scripted events (payload invalid; tailnet unreachable then Wi-Fi tried only when `lan=` is present and granted, and **never** after `pair` was sent; key mismatch; first-read alert → `NotPairing`; EOF after `pair` → `CodeRefused`; `pairing_declined`; `not_in_pairing_mode`; no result in 130 s → `TimedOut`; key locked; cancel at every step; `result ok` + `hello` → `Paired`), and a message for each; `PairPayloadTest` gains a 26-character Crockford code and the `requireCode` case.
  - CLI: `./scripts/verify-auto.sh` exits 0.
  - CLI (state-changing: installs the debug APK, starts `fake-claudesk.py --pair` on the Mac's tailnet address, writes the phone's pins): `bash probes/m5wp5/drive-pair.sh ok <out>` (the debug app in its dry run, HID stopped) → `--es pairPayload "$(cat <run>/payload.uri)"` → phone log in order `pair: state=connecting leg=tailnet`, `pair: state=sent`, `pair: state=awaiting_confirm`, `pair: state=paired`, `link: state=up leg=tailnet`; the stand-in's stdout shows **one** TLS connection for the whole sequence ("confirmed, phone pinned; the connection carries on authenticated", then its `hello`/`workspaces`/`focus`); then the stand-in restarted **without** `--pair` (pins dir kept) and `--ez linkReconnect true` → `link: state=up` (the pins persisted on both sides).
  - CLI (same driver, one stand-in per mode): `declined` (`--confirm no`) → `pair: state=declined`; `wrong` (the URI's code altered) → `pair: state=code_refused`; `not-pairing` (stand-in without `--pair`) → `pair: state=not_pairing`; `unreachable` (a dead port) → `pair: state=unreachable` within 12 s; `mismatch` (the URI's `fp` altered) → `pair: state=key_mismatch`; `replace` (paired to stand-in A, then pair with stand-in B) → up on B, and a failed re-pair (B with `--confirm no`) leaves the link up on A again (D-f); `all` runs them in order. Each: exit 0.
  - CLI: `bash probes/lib-link-hygiene.sh`-style check over every `drive-pair.sh` run's logcat and stand-in logs: no address, no `.local`, no fingerprint, no pairing code, no `Pixel 8a` label in any phone log line (`link_hygiene` + a code/label grep), missing or empty fails.
  - CLI: `bash probes/m5wp5/test-drive-pair.sh` (stub adb, no phone) exits 0.
  **Alignment questions:**
  - D-d in action: Claudesk's sheet will say "Pair this phone? “Pixel 8a”" (the stand-in's log shows the label's length only; the words are visible at Phase 3's real pairing). Still the label you want?
  - [ ] P2.1 `PairingFlow` (pure): states, events, the D-e messages, the D-c leg rule  <!-- status: NOT-STARTED -->
  - [ ] P2.2 `LinkConnection.openPairing(…)`: handshake pinned to the QR's `fp`, send `pair {req_id, code, phone_label}` at once (Claudesk's 10 s), wait for `result` (soTimeout 130 s), then read `hello` → an `Opened.Ok` the hub can adopt; every failure classified for `PairingFlow`  <!-- status: NOT-STARTED -->
  - [ ] P2.3 `LinkHub.pair(payload)` + `pairing: StateFlow<PairingState>` + `cancelPairing()`: on the control thread, stop the current link, run the flow on a pairing thread, on `result ok` `LinkStore.setPins` then adopt the connection (`onUp`); on any failure, restart with the old pins (D-f)  <!-- status: NOT-STARTED -->
  - [ ] P2.4 `LinkHub.unpair()` (D-g) and the debug `linkForget` routed through it; debug `--es pairPayload <uri>` (D-h)  <!-- status: NOT-STARTED -->
  - [ ] P2.5 `probes/m5wp5/drive-pair.sh ok|declined|wrong|not-pairing|unreachable|mismatch|replace|unpair|all` + `test-drive-pair.sh` (in the guard suite), sourcing `lib-adb-guard.sh` (no input sent; extras only) and `lib-link-hygiene.sh`  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

- [ ] Phase 3: The scanner and the Claudesk panel (5.2, 5.3, the human half of 5.4)  <!-- status: NOT-STARTED; depends on Phase 2 -->
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0, including the merged-manifest permission guard with `play-services-code-scanner` in `implementation`: **no `CAMERA`**, nothing outside the allow-list.
  - CLI: `zsh -lc './gradlew testDebugUnitTest --tests "com.claudesk.companion.ui.*" --tests "com.claudesk.companion.link.*"'` exits 0 with a pure `ClaudeskPanelModel` test: not paired → Pair; pairing → the step's words + Cancel; paired → "Paired with Claudesk" (+ " (dev build)" for `identity=dev`) + Pair again + Unpair; refused `pair_again` → Pair again first; never an address, fingerprint or name in any string; and the `QrScanner` port's fake (scanned / cancelled / module downloading / failed) driving `PairingFlow`.
  - CLI (state-changing: installs the debug APK, a stand-in with `--pair --identity dev`, debug dry run): `bash probes/m5wp5/drive-pair.sh panel <out>` (uiautomator dumps + `dry_tap` on the app's own nodes only; the panel repeats the dry-run banner) →
    - not paired: the strip's link line shows `Claudesk link: not paired` with **Pair** and **Claudesk**;
    - `dry_tap` **Pair** → `dumpsys window` `mCurrentFocus` names Google's scanner activity (a `com.google.android.gms` window) and the log has `pair: scanner opened`; the driver relaunches the app (clear-task, no input into the scanner) and the log reads `pair: state=cancelled`;
    - paired via `pairPayload`, then the panel opened: "Paired with Claudesk (dev build)", **Pair again**, **Unpair**;
    - `dry_tap` Unpair → the dialog's title is on screen → `dry_tap` its confirm → the stand-in logs one `unpair` request answered ok, the phone logs `link: unpaired`, then `link: state=not_paired`; `--ez linkExportCert true` afterwards logs a newly generated key (`gen_ms=`), proving the old one was deleted;
    - `dry_tap` Pair again (paired) → its dialog shows before anything is sent (stand-in: no new connection).
  - CLI: `./scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Paired with Claudesk"` with the panel open exits 0, plus a screenshot of the panel and of each dialog in `<out>` (clipping check, memory `uiautomator-blank-dumps-and-clipping`).
  **Alignment questions:**
  - D-a in action: the Claudesk panel on the strip (beside the Mac panel) instead of a Settings screen, and Pair on the link line while not paired. Is that where you want pairing?
  - The real ceremony against the stand-in: the agent starts `fake-claudesk.py --pair --confirm stdin` and leaves `qr.png` in the run dir; you open it on the Mac yourself, tap Pair on the phone, scan, and the agent answers the Confirm. Do the scanner's first screen, the "waiting for the Mac" step and the end state read right?
  - **WBS 9.1b (handshake half), if Claudesk's dev build is running:** in "Claudesk (dev)", ⌘⇧M, scan, click Pair on the Mac. Does the phone say "Paired with Claudesk (dev build)" and the strip `Link: tailnet (dev build)`? (The agent records the phone's log; the "tiles match the filmstrip" half waits for WP6, and the result goes to Claudesk's inbox.)
  - D-e/D-f words in action: the Unpair and Pair again dialogs, and one failure message (e.g. scan the same QR twice → "That code was already used…"). Clear enough?
  - [ ] P3.1 `QrScanner` port + `GmsQrScanner` (`GmsBarcodeScanning`, QR only, `ModuleInstallClient` check → "Getting the scanner ready…" while `installModules` runs); the code scanner moved to `implementation`; the scan result's length only in the log  <!-- status: NOT-STARTED -->
  - [ ] P3.2 `ClaudeskPanel` (bottom sheet from the strip's link line, the dry-run banner repeated) + `ClaudeskPanelModel` (pure); the link line's **Pair** while not paired; the Pair again and Unpair dialogs (D-f, D-g)  <!-- status: NOT-STARTED -->
  - [ ] P3.3 `drive-pair.sh panel` + its self-test cases; the safe-area check and screenshots  <!-- status: NOT-STARTED -->
  - [ ] P3.4 Docs: CLAUDE.md (WP5 line, the driver, the new debug extras, `ui/` + `link/` file lists), arch "Pairing" as-built (D-a…D-h), WBS WP5 ticked at finalize; after a CLAUDE.md/arch rewording run `bash probes/test-check-probes.sh` (background, ~7 min)  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

## Current Node
- **Path:** Feature > Phase 2 > P2.1
- **Active scope:** P2.1 (`PairingFlow`, pure) — Phase 1 done 2026-12-21
- **Blocked:** none
- **Unvisited:** Phase 3 (the scanner and the Claudesk panel)
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
