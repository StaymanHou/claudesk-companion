---
drive_mode: autopilot
---

# Feature: M5 WP5 — Pairing (QR scan, `PairingFlow`, Unpair) + the WP4 review pass

**Workflow:** feature
**State:** Completed 2026-12-21 (finalize)
**Created:** 2026-12-21
**WBS:** `workflow-system/product/wbs.md` → WP5 (tasks 5.1–5.4). Design: `arch.md` → "Milestone 5 design detail" → "Pairing (QR, operator 2026-12-18) and authentication", "Protocol v1", "Phone side" (`PairingFlow`). Protocol reference: `../claudesk/workflow-system/product/arch/companion-link.md` §C–§D (read-only). Inputs: backlog "Code-quality findings — m5-wp4-link-core (2026-12-19)" (11 findings, bodies in `backlog-quality-findings.md`), SURFACE-2026-12-21-WORKSPACES-SLOT-NULL-DROPS-SNAPSHOT (from inbox `2026-12-19-claudesk-m21-dev-build-reachable.md`).

## Problem Statement

The link core (WP4) connects only with pins a debug extra planted. WP5 makes pairing real: the operator opens Pair Phone in Claudesk (⌘⇧M on the Mac), scans its QR code with Google's code scanner from the app, Claudesk asks "Pair this phone?", the operator clicks Pair, and **the same TLS connection carries on as the link** (no reconnect). A pure `PairingFlow` names every way it can end (declined, a spent or wrong code, Claudesk not waiting for a phone, unreachable, a key that doesn't match the QR, cancelled), and a Claudesk panel on the strip offers Pair, Pair again and a confirmed Unpair (which tells Claudesk, then deletes the pins and the link key). Pairing leans on the link's error handling, so the WP4 review's MAJORs go first: a control-thread exception must never stall `LinkHub` with no log line, a transient TLS read error must not read as "pair again", and the Wi-Fi Allow needs a way out after a denial. Claudesk's dev-build note adds one protocol fix: `slot` is `null` from the 10th workspace, which today throws away the whole snapshot. Everything is verified against the WP3 stand-in (`fake-claudesk.py --pair`) with no Mac focus and no typing on the Mac; the real scan, the Confirm on the Mac and the first pairing against Claudesk's dev build (WBS 9.1b, handshake half) are the operator's.

Problem statement unchanged (2026-12-21, F9b from Phase 1 verify-self) — the failure was the device driver's own ordering (new modes after `strip` deletes the key) and two older timing races in its checks; the app behaved as specified in every mode, so what WP5 must build is the same.

Problem statement unchanged (2026-12-21, F9b from Phase 3 verify-self) — the scanner adapter's Task reports "cancelled" right after opening (a defect in how the app drives Google's scanner), and a planned fake-scanner test is missing; pairing itself, the panel and the ceremony are what WP5 still needs.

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
  - CLI: `grep -n 'a4dbf4c\|476ea9e' CLAUDE.md probes/m5wp1/drive-link.sh` shows one recovery recipe for the removed probe build (CLAUDE.md points at the driver's).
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
    - [x] one probe-build recipe — evidence: `grep` → CLAUDE.md:178 points at `probes/m5wp1/drive-link.sh`'s header (476ea9e); `a4dbf4c` gone
    - [x] guard suite — evidence: `bash probes/test-check-probes.sh` → 0, `99 passed, 0 failed` (orchestrator, background)
  - [x] verify-human  <!-- status: done 2026-12-21 --> — zero admissible leaves (F11)
  - [x] verify-codify  <!-- status: done 2026-12-21 -->
    Test scope: nearby — long suite (runtimes.md `bash probes/test-check-probes.sh` Last 452 s ≥ 300 s); the full guard suite ran in this phase's verify-self (99/99)
    — codified: the F9b regression, `strip` last in `drive-link.sh all` (+ `many`/`reset` included), as a static pin in `test-drive-link.sh` §11; mutation-checked (the old order fails it: "got: reset"). Already pinned before codify: the engine's error handling (`LinkHubTest`, mutation-checked), the alert-only classifier (`LinkConnectionTest`), `slot: null` (`LinkProtocolTest` + the stand-in self-test with `many.json`), the Allow decision (`LocalNetworkAskTest`), the RST fault (stand-in self-test). Integration boundary (the strip's Allow in `MainActivity`, `LinkHub` behind the app): its consuming-surface checks are the device drivers `drive-allow.sh denied` and `drive-link.sh all` (no CI here; the gate is local and has no device).
    — docs: CLAUDE.md's WP4 driver line lists `many|reset` and why `strip` stays last.
    — evidence: link unit tests 81/0; `test-drive-link.sh` → `31 passed, 0 failed`; `test-drive-allow.sh` → `15 passed, 0 failed`; `check-adb-input-safety.sh` OK; `check-probes.sh` OK; shellcheck 0

- [x] Phase 2: `PairingFlow` and pairing on the link (5.1, the debug half of 5.4)  <!-- status: done 2026-12-21 -->
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — pairing is WP5's core and WBS 9.1b waits on it (Claudesk's dev build is pairable since 2026-12-19)
  - Requirements unchanged: yes — Claudesk §D unchanged; its dev-build note confirmed the ceremony (Pair is focused-Cancel on the Mac, same-connection `hello`)
  - Solution still feasible: yes — Phase 1 left the engine testable (`LinkDeps`/`LinkChannel`) and the stand-in already pairs like §D
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `zsh -lc './gradlew testDebugUnitTest --tests "com.claudesk.companion.link.*"'` exits 0, with `PairingFlowTest` covering every D-e end state from scripted events (payload invalid; tailnet unreachable then Wi-Fi tried only when `lan=` is present and granted, and **never** after `pair` was sent; key mismatch; first-read alert → `NotPairing`; EOF after `pair` → `CodeRefused`; `pairing_declined`; `not_in_pairing_mode`; no result in 130 s → `TimedOut`; key locked; cancel at every step; `result ok` + `hello` → `Paired`), and a message for each; `PairPayloadTest` gains a 26-character Crockford code and the `requireCode` case.
  - CLI: `./scripts/verify-auto.sh` exits 0.
  - CLI (state-changing: installs the debug APK, starts `fake-claudesk.py --pair` on the Mac's tailnet address, writes the phone's pins): `bash probes/m5wp5/drive-pair.sh ok <out>` (the debug app in its dry run, HID stopped) → `--es pairPayload "$(cat <run>/payload.uri)"` → phone log in order `pair: state=connecting leg=tailnet`, `pair: state=awaiting_confirm` (entered when `pair` is written; build: no separate `sent` state), `pair: state=paired`, `link: state=up leg=tailnet`; the stand-in's stdout shows **one** TLS connection for the whole sequence ("confirmed, phone pinned; the connection carries on authenticated", then its `hello`/`workspaces`/`focus`); then the stand-in restarted **without** `--pair` (pins dir kept) and `--ez linkReconnect true` → `link: state=up` (the pins persisted on both sides).
  - CLI (same driver, one stand-in per mode): `declined` (`--confirm no`) → `pair: state=declined`; `wrong` (the URI's code altered) → `pair: state=code_refused`; `not-pairing` (stand-in without `--pair`) → `pair: state=not_pairing`; `unreachable` (a dead port) → `pair: state=unreachable` within 12 s; `mismatch` (the URI's `fp` altered) → `pair: state=key_mismatch`; `replace` (paired to stand-in A, then pair with stand-in B) → up on B, and a failed re-pair (B with `--confirm no`) leaves the link up on A again (D-f); `all` runs them in order. Each: exit 0.
  - CLI: `bash probes/lib-link-hygiene.sh`-style check over every `drive-pair.sh` run's logcat and stand-in logs: no address, no `.local`, no fingerprint, no pairing code, no `Pixel 8a` label in any phone log line (`link_hygiene` + a code/label grep), missing or empty fails.
  - CLI: `bash probes/m5wp5/test-drive-pair.sh` (stub adb, no phone) exits 0.
  **Alignment questions:**
  - D-d in action: Claudesk's sheet will say "Pair this phone? “Pixel 8a”" (the stand-in's log shows the label's length only; the words are visible at Phase 3's real pairing). Still the label you want?
  - [x] P2.1 `PairingFlow` (pure): states, events, the D-e messages, the D-c leg rule  <!-- status: done 2026-12-21 -->
  - [x] P2.2 `LinkConnection.openPairing(…)`: handshake pinned to the QR's `fp`, send `pair {req_id, code, phone_label}` at once (Claudesk's 10 s), wait for `result` (soTimeout 130 s), then read `hello` → an `Opened.Ok` the hub can adopt; every failure classified for `PairingFlow`  <!-- status: done 2026-12-21 -->
  - [x] P2.3 `LinkHub.pair(payload)` + `pairing: StateFlow<PairingState>` + `cancelPairing()`: on the control thread, stop the current link, run the flow on a pairing thread, on `result ok` `LinkStore.setPins` then adopt the connection (`onUp`); on any failure, restart with the old pins (D-f)  <!-- status: done 2026-12-21 -->
  - [x] P2.4 `LinkHub.unpair()` (D-g) and the debug `linkForget` routed through it; debug `--es pairPayload <uri>` (D-h)  <!-- status: done 2026-12-21 -->
  - build notes (2026-12-21): `PairingFlow` + `PairingState`/`PairFailure` (pure, `PairingFlowTest` 9); `LinkConnection.openPairing` (+ `LinkProtocol.encodePair`); `LinkEngine.pairUri/cancelPairing/unpair` with `LinkDeps` storePins/clearPins/deleteKey/phoneLabel/pairOpener (`LinkHubTest` +7: confirmed on the same connection, declined → old pins, Wi-Fi only before `pair`, invalid, cancel never adopts a late yes, unpair up/down); debug `pairPayload` + `pairCancel`; `PairPayloadTest` already covered the 26-char code and `requireCode`. Gate OK; smoke `drive-pair.sh ok` on the phone → 0 failed.
  - [x] P2.5 `probes/m5wp5/drive-pair.sh ok|declined|wrong|not-pairing|unreachable|mismatch|replace|unpair|all` + `test-drive-pair.sh` (in the guard suite), sourcing `lib-adb-guard.sh` (no input sent; extras only) and `lib-link-hygiene.sh`  <!-- status: done 2026-12-21 -->
  - [x] verify-auto  <!-- status: done 2026-12-21 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0, `verify-auto: OK` (after `ktlintFormat` + one split string)
    — evidence: link unit tests → 97, 0 failures (`PairingFlowTest` 9, `LinkHubTest` 14, `PairPayloadTest` 6)
    — evidence: `bash -n` + `shellcheck -S warning probes/m5wp5/*.sh` → 0; `bash probes/m5wp5/test-drive-pair.sh` → `16 passed, 0 failed`; `check-adb-input-safety.sh` OK; `check-probes.sh` OK; merged-manifest guard OK (no new permission)
    — evidence (build smoke, device): `bash probes/m5wp5/drive-pair.sh ok probes/m5wp5/run-2026-12-21-p2/smoke` → 0, `0 failed`
  - [x] verify-self  <!-- status: done 2026-12-21 (first runner: driver preflight bug, fixed in place — see [SHORTCUT-2026-12-21]; fresh runner all PASS) -->
    - [x] link unit tests — evidence: `gradlew testDebugUnitTest --tests link.*` → BUILD SUCCESSFUL; PairingFlowTest 9/0, PairPayloadTest 6/0 (26-char code, MissingCode), LinkHubTest 14/0 (engine cases), 14 link suites 0 failures
    - [x] verify-auto gate — evidence: orchestrator's run, `verify-auto: OK`
    - [x] `drive-pair.sh all` (state-changing: stand-ins on the tailnet address, the phone's pins) — evidence: `bash probes/m5wp5/drive-pair.sh all probes/m5wp5/run-2026-12-21-p2/all2` → 0, 27 ok, `drive-pair: all, 0 failed`. ok: `connecting leg=tailnet` → `awaiting_confirm` → `paired` → `link: state=up leg=tailnet ms=130` within 150 ms; the stand-in: one `conn open pairing`, "confirmed, phone pinned; the connection carries on authenticated"; restarted without --pair → reconnect up (pins kept both sides). declined → `declined`; wrong → `code_refused` (code spent); not-pairing → `why=refused:SSLProtocolException` → `not_pairing`; unreachable → 21 ms; mismatch → `key_mismatch`, never paired; replace: A paired → C declined → back up on A (D-f) → B paired, link to A closed `reason=pairing`; unpair: `unpair up=true` → `result type=unpair ok=true` → `unpaired pins=cleared key=deleted` → `not_paired`, the stand-in removed the pin
    - [x] hygiene — evidence: the driver's link_hygiene + code/label grep passed ("no pairing code or phone label in any log"); `grep -rl 'Pixel' …/all2` → 0 files
    - [x] driver self-test — evidence: `bash probes/m5wp5/test-drive-pair.sh` → `16 passed, 0 failed`
    - [x] guard suite — evidence: `bash probes/test-check-probes.sh` → 0, `100 passed, 0 failed`, 501 s (orchestrator, background)
    - [x] align: D-d `phone_label` = `Build.MODEL` — evidence: `adb shell getprop ro.product.model` → "Pixel 8a"; the stand-in logged the `pair` request at 94 bytes = compact JSON with a 26-char code + "Pixel 8a" (derived; `--confirm yes` skips its label-length line)
  - [x] verify-human  <!-- status: done 2026-12-21 (operator approved) -->
    - [x] P2.verify-human.1: D-d `phone_label` = the phone's model name ("Pixel 8a"), so Claudesk asks "Pair this phone? “Pixel 8a”" — still the label you want?  <!-- status: approved by the operator 2026-12-21 ("good") -->
  - [x] verify-codify  <!-- status: done 2026-12-21 -->
    Test scope: nearby — long suite (runtimes.md `bash probes/test-check-probes.sh` Last 501 s ≥ 300 s); the full guard suite ran in this phase's verify-self (100/0)
    — codified: `LinkPairingTest` (7, JVM) drives `LinkConnection.openPairing` against a real local TLS 1.3 server with throwaway fixture keys (`app/src/test/resources/link/tls/`, README says they secure nothing): confirmed → `pair` written at once with exactly type/req_id/code/phone_label, then `hello` and the next line on the SAME connection; declined → Claudesk's answer, no connection; close after `pair` → ClosedAfterPair; no result in time → NoResult; a server cert that isn't the QR's → KeyMismatch with nothing sent; nothing listening → NetworkBeforePair; the socket handed out first so a cancel closes it mid-wait → DroppedAfterPair. The TLS-alert case (Conscrypt's message) stays on the phone (`drive-pair.sh not-pairing`). Already pinned: `PairingFlowTest` (9), the engine's pairing/unpair (`LinkHubTest` +7), the driver (`test-drive-pair.sh` 16). Integration boundary (the debug `pairPayload`/`linkForget` extras → `LinkHub`): consuming-surface checks are `drive-pair.sh all` on the phone (27/0).
    — evidence: `./scripts/verify-auto.sh` → `verify-auto: OK`; all unit tests 939, 0 failures (LinkPairingTest 7/0); `test-drive-pair.sh` 16/0; `test-drive-allow.sh` 15/0; `check-probes.sh` OK

- [x] Phase 3: The scanner and the Claudesk panel (5.2, 5.3, the human half of 5.4)  <!-- status: done 2026-12-21 -->
  **Relevance check (before Phase 3):**
  - Requester still needs this: yes — without the scanner and the panel, pairing exists only as a debug extra
  - Requirements unchanged: yes — the operator approved D-d's label at Phase 2; D-a (panel on the strip) is still to be seen in action here
  - Solution still feasible: yes — `pairUri`/`cancelPairing`/`unpair` are in place and proven on the phone (drive-pair 27/0); the code scanner was probed in WP1
  - No superior alternative discovered: yes
  **Verdict:** proceed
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
  - [x] P3.1 `QrScanner` port + `GmsQrScanner` (`GmsBarcodeScanning`, QR only, `ModuleInstallClient` check → "Getting the scanner ready…" while `installModules` runs); the code scanner moved to `implementation`; the scan result's length only in the log  <!-- status: done 2026-12-21 -->
  - [x] P3.2 `ClaudeskPanel` (bottom sheet from the strip's link line, the dry-run banner repeated) + `ClaudeskPanelModel` (pure); the link line's **Pair** while not paired; the Pair again and Unpair dialogs (D-f, D-g)  <!-- status: done 2026-12-21 -->
  - [x] P3.3 `drive-pair.sh panel` + its self-test cases; the safe-area check and screenshots  <!-- status: done 2026-12-21 -->
  - build notes (2026-12-21): `QrScanner` port + `GmsQrScanner` + `QrScan` state; `play-services-code-scanner` 16.1.0 in `implementation` (merged manifest still 11 permissions, no `CAMERA`); `ClaudeskPanel` + `ClaudeskPanelModel` (pure, `ClaudeskPanelModelTest` 7) with the Pair again / Unpair dialogs (banner repeated); the strip's link line gains Pair (`StripAction.PairClaudesk`, `LinkViewTest` updated: not paired now offers Pair) and Claudesk; `MainActivity.scanPairingCode` → `LinkHub.pairUri`. The panel check is its own driver, `probes/m5wp5/drive-panel.sh panel` (it taps, so it may start nothing but MainActivity; never screenshots the scanner, which shows the camera) + `test-drive-panel.sh` (15, guard suite). Smoke on the phone: `drive-panel.sh panel` → 16/0; screenshots looked at (strip, panel, Unpair dialog: no clipping).
  - [x] P3.4 Docs: CLAUDE.md (WP5 line, the driver, the new debug extras, `ui/` + `link/` file lists), arch "Pairing" as-built (D-a…D-h), WBS WP5 ticked at finalize; after a CLAUDE.md/arch rewording run `bash probes/test-check-probes.sh` (background, ~7 min)  <!-- status: done 2026-12-21 -->
  - [x] verify-auto  <!-- status: done 2026-12-21 -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0, `verify-auto: OK`; merged-manifest guard `checked 11 requested permission(s)` OK with the code scanner in `implementation` (no `CAMERA`)
    — evidence: unit tests 946, 0 failures (`ClaudeskPanelModelTest` 7/0, `LinkViewTest` 7/0)
    — evidence: `bash probes/m5wp5/test-drive-panel.sh` → `15 passed, 0 failed`; `shellcheck -S warning probes/m5wp5/*.sh` → 0; input-safety pins OK (12 tapping scripts)
    — evidence (build smoke, device): `bash probes/m5wp5/drive-panel.sh panel probes/m5wp5/run-2026-12-21-p3/smoke` → 0, `16/0`
    — evidence (after the F9b fix): `zsh -lc './scripts/verify-auto.sh'` → `verify-auto: OK` (after ktlintFormat); `QrScannerTest` 3/0; input-safety pins OK; guard suite after the doc rewording → `101 passed, 0 failed`
  - [x] verify-self  <!-- status: done 2026-12-21 (first run: V3.5 misread + V3.2b missing → F9b; fresh re-check PASS; a real scan is the operator's) -->
    - [x] gate + merged manifest — evidence: `verify-auto: OK; checked 11 requested permission(s)`; merged debug manifest: INTERNET, ACCESS_NETWORK_STATE, ACCESS_LOCAL_NETWORK, BLUETOOTH_CONNECT/ADVERTISE, FOREGROUND_SERVICE(+_CONNECTED_DEVICE), POST_NOTIFICATIONS, RECORD_AUDIO, USE_BIOMETRIC, DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION; `CAMERA` only in an XML comment
    - [x] ui + link unit tests — evidence: 239 tests, 0 failures; `ClaudeskPanelModelTest` 7/0
    - [x] V3.2b the `QrScanner` fake driving the pairing (planned in the outcome)  <!-- status: PASS 2026-12-21 (fresh runner) -->
      — evidence (re-check): `gradlew testDebugUnitTest --tests QrScannerTest --tests ui.*` → BUILD SUCCESSFUL; QrScannerTest 3/0; `MainActivity.kt:183` `GmsQrScanner(this).scanToPair { LinkHub.pairUri(this, it) }`
      — first run: FAILED, missing — no test used QrScanner/ScanResult (runner)
      — F9b: `QrScanner.scanToPair` (Scanned → pair, Cancelled/Failed → nothing), used by `MainActivity`; `QrScannerTest` 3/0
    - [x] `drive-panel.sh panel` — evidence: `bash probes/m5wp5/drive-panel.sh panel probes/m5wp5/run-2026-12-21-p3/verify` → 0, 16/0: not paired line + Pair/Claudesk; Pair → `BarcodeScanningActivityProxy` in front, app back after relaunch; paired → "Paired with Claudesk (dev build)", Pair again + Unpair; Pair again dialog, stand-in connections 1 → 1; Unpair dialog → `result type=unpair ok=true` → `unpaired pins=cleared key=deleted` → `not_paired`; next key `gen_ms=76`
    - [x] safe area + screenshots — evidence: `safe-area.txt` "checked 10 node(s) … OK"; 5 screenshots looked at, nothing clipped, banner on sheet and both dialogs
    - [x] V3.5 a scan's result isn't reset by an earlier scan  <!-- status: PASS 2026-12-21 (fresh runner) -->
      — evidence (re-check): installed APK = the fixed build (sha256 match, dex has "stale scan result ignored"); `scan-twice.sh` → `scanner opened scan=4` → `stale scan result ignored scan=3 what=cancelled`, `scan=5` → `… scan=4 …`, no plain `pair: scan cancelled`; `drive-panel.sh panel …/recheck` → 0, 16/0 (scan=6 opened, scan=5 stale)
    - [x] V3.5b a REAL scan delivers its code to pairing  <!-- status: confirmed at verify-human 2026-12-21: `pair: scanned scan=7 bytes=174` → paired (P3.verify-human.1) -->
      — F9b cause (experiment, scratch `scan-twice.sh`, two scans from the strip's Pair with a relaunch between): the early "cancelled" was the PREVIOUS scan's: a scanner left open by a clear-task relaunch is cancelled by Play services only when the next scan starts (`scanner opened scan=2` → `scan cancelled scan=1` 25 ms later; the smoke run's scan in the same process was the one cancelled in the verify run). The new scan was never cancelled. Fix: scans are numbered in the log and only the latest may report (`stale scan result ignored scan=N what=cancelled`), so a late callback can't reset the open scan's state. Re-run: `scanner opened scan=2` → `stale scan result ignored scan=1 what=cancelled`, scan=3 → `… scan=2 …`; `drive-panel.sh panel …/reverify` → 16/0.
      — first run: `pair: scan cancelled` logged 21 ms after `pair: scanner opened` (12:16:01.972 → .993) while Google's scanner stayed in front until the relaunch at 12:16:05.238; the startScan Task ended as cancelled at once, so its success listener would never deliver a scanned code (runner, 2026-12-21) — a misread, see the F9b cause above
    - [x] align: D-a — evidence: strip-not-paired.png (link line "Claudesk link: not paired" with Pair and Claudesk, under the HID line), panel-paired.png, panel-unpaired.png (hint "On the Mac, open Pair Phone in Claudesk (⌘⇧M), then tap Pair with Claudesk and scan its code.") in `probes/m5wp5/run-2026-12-21-p3/verify/`
    - [x] align: the real ceremony — evidence: operator-run at verify-human; step words: "Connecting to Claudesk…", "Click Pair on the Mac to finish.", "Paired.", "Pairing cancelled."; blocked on V3.5
    - [x] align: WBS 9.1b — evidence: Claudesk's dev build is running on the Mac (a `claudesk` process listening on 47824; ⌘⇧M = `pair-phone` in its chordRegistry); operator-run, blocked on V3.5
    - [x] align: D-e/D-f words — evidence: dialog-pair-again.png ("Pair again?" … Cancel / Scan a new code), dialog-unpair.png ("Unpair from Claudesk?" … Cancel / Unpair), the 10 `PairingFlow.message` strings
  - [x] verify-human  <!-- status: done 2026-12-21 (operator: "did A, all good") -->
    - [x] P3.verify-human.1: the happy path for real — pair the debug app with Claudesk's dev build (⌘⇧M, scan, Pair on the Mac): "Paired with Claudesk (dev build)" + `Link: tailnet (dev build)`; covers the real ceremony, a real scan (V3.5b) and WBS 9.1b's handshake half  <!-- status: approved 2026-12-21 (path A, Claudesk's dev build) -->
      — evidence (phone log, 12:29–12:30): `pair: scanner opened scan=7` (scan=6's late cancel ignored) → `pair: scanned scan=7 bytes=174` → `pair: state=connecting leg=tailnet` → `awaiting_confirm` → (the operator's Pair on the Mac, 4.2 s) → `pair: attempt leg=tailnet why=ok` → `paired` → `link: state=up leg=tailnet ms=4308` (no reconnect: the same connection) → `link: hello protocol=1 identity=dev lan=yes` → `workspaces n=0`, `focus panel=picker`. Conscrypt's pinned TLS 1.3 against Claudesk's rustls verifier: works (WBS 9.1b handshake half). Claudesk's dev build now sends `hello.lan`.
    - [x] P3.verify-human.2: D-a — pairing lives in the Claudesk panel on the strip (+ Pair on the link line), not a settings screen: where you want it?  <!-- status: approved 2026-12-21 -->
    - [x] P3.verify-human.3: D-e/D-f words — the declined message (Cancel on the Mac once), the Pair again and Unpair dialogs: clear enough?  <!-- status: approved 2026-12-21 -->
  - [x] verify-codify  <!-- status: done 2026-12-21 -->
    Test scope: full — last phase
    — codified: the stale-scan rule as a pure `ScanSequence` (begin / isCurrent) that `GmsQrScanner` uses, + its `QrScannerTest` case (4/0). Already pinned: `ClaudeskPanelModelTest` 7, `QrScannerTest` (scanToPair), `LinkViewTest` (Pair while not paired), `test-drive-panel.sh` 15 (static pins: dry_tap only, relaunch only, no scanner screenshot). Integration boundary (the connection strip's link line and `MainActivity`'s scanner launch): consuming-surface checks are the device runs, `drive-panel.sh panel` (16/0 ×3) and the operator's real pairing with Claudesk's dev build (P3.verify-human.1).
    — WBS 9.1b handshake half reported to Claudesk: `workflow-system/outbox/2026-12-21-claudesk-companion-m21-dev-pairing-works.md` (copy in `../claudesk/workflow-system/inbox/`); `wbs.md` 9.1b notes it.
    — evidence (full): `./scripts/verify-auto.sh` → `verify-auto: OK` (11 permissions); all unit tests 950, 0 failures; `bash probes/test-check-probes.sh` → 0, `101 passed, 0 failed`

## Current Node
- **Path:** Feature > done
- **Active scope:** none — finalized 2026-12-21
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** none

## Ship (2026-12-21)
- Cleanup: no TODO/FIXME/debug output in WP5's files (only `mktemp` templates matched); scratch experiments live outside the repo.
- Full suite: reused the last-phase codify run (`Test scope: full — last phase`: `verify-auto: OK`, unit 950/0, guard suite 101/0); nothing changed since.
- Release: the project ships on `main` directly (no remote; the phases are committed there).

## Code-Quality Review — m5-wp5-pairing (2026-12-21, ship 8f167c2)

### Strengths
- The `LinkDeps`/`LinkChannel` seam makes `LinkEngine` testable on the JVM, and WP4's three MAJORs are really closed: every control task is guarded, leg threads that throw post `Failed(Network, leg_error:…)`, heartbeat ticks are guarded per tick, and one throwing callback can't stop the others. `LinkHubTest` pins each case, and a mutation check backed it.
- The first-read TLS error goes through `classify(…, handshook = true)` with an alert-only refusal grounded in device captures; the tested classifier and `open()` no longer disagree.
- `PairingFlow` is a small pure state machine; the one-leg rule is data (`legs` + `connectNext`), each end has its own message, and it is tested at three levels (`PairingFlowTest`, `LinkHubTest`, `LinkPairingTest` over real TLS).
- Careful log hygiene: only the payload's length is logged; the code and label go on the wire only; `drive-pair.sh` greps every saved log for codes and the label; the new scripts follow the shell rules.
- D-f (a failed re-pair keeps the old pins) via `pairingGen`, and `ScanSequence` for the scanner's late cancel: small pure mechanisms, each tested.

### Issues
**CRITICAL**
- (none)

**MAJOR** (auto-backlogged, drive_mode=autopilot)
- [LinkHub.kt:685-702, 735-743] **Cancel doesn't stop the pairing thread.** A cancel during the tailnet attempt fails it as `NetworkBeforePair`, so the flow moves on to the Wi-Fi leg (with `lan=` and the grant). It sends `pair`, spending the code and making the Mac ask after the operator cancelled; `pairingSocket` can be overwritten by an old attempt. → SURFACE-2026-12-21-QUALITY-PAIRING-CANCEL-DOESNT-STOP-THREAD
- [ClaudeskPanelModel.kt:42] **The panel says "Paired" during a first pairing**, because it infers "paired" from the link state (`startPairing` sets `Connecting` with no pins), so it shows "Paired with Claudesk" beside "Click Pair on the Mac to finish." → SURFACE-2026-12-21-QUALITY-PANEL-PAIRED-FROM-LINK-STATE
- [LinkHub.kt:229-240, 666-684, 720-726] **Pairing escapes the Phase-1 recovery.** `onControlError` doesn't reset `pairingActive`/`_pairing`, so a throw can leave the link stuck "connecting" or the panel at AwaitingConfirm with a Cancel that does nothing. → SURFACE-2026-12-21-QUALITY-PAIRING-ESCAPES-CONTROL-RECOVERY

**MINOR** (auto-backlogged)
- [LinkHub.kt:723, 729, 788] Pairing end states never return to Idle; `finishUnpair` bypasses `setPairing` (no log line). → SURFACE-2026-12-21-QUALITY-PAIRING-END-STATE-STICKS
- [LinkHub.kt:726, 730, 742] `endPairing`/`cancelPairing` call `connect()` without the `held`/visible checks. → SURFACE-2026-12-21-QUALITY-PAIRING-CONNECT-SKIPS-HOLD
- [LinkConnection.kt:158-237 vs 248-305] `openPairing` duplicates `open()`'s handshake setup and chain-name logic. → SURFACE-2026-12-21-QUALITY-OPEN-PAIRING-DUPLICATES-HANDSHAKE
- [ConnectionStrip.kt:50; LinkHub.kt:20] `StripActions.scanQr` silent default; `LinkHub.engine` an unused `internal var`. → SURFACE-2026-12-21-QUALITY-UNUSED-SEAMS
- [CLAUDE.md:187, 190] WP5 status says Phases 1–2 shipped; `drive-pair.sh all` timing. → SURFACE-2026-12-21-QUALITY-CLAUDE-MD-WP5-STATUS-DRIFT

### Assessment
A well-built feature that leaves the codebase better than WP4 did. Phase 1 really closes the earlier review's findings, and the `LinkDeps` seam pays off at once in the pairing tests. `PairingFlow`, `LocalNetworkAsk`, `ClaudeskPanelModel` and `ScanSequence` keep decisions pure. The weak spot is cancelling and superseding a pairing: the control-thread state is carefully set, but the pairing thread is never told to stop, and the Phase-1 recovery doesn't cover the pairing fields. Two latent holes sit in the one ceremony where every attempt spends the code. The panel's "paired" status also reads the wrong source. All three are local fixes the existing fakes can test. `LinkHub.kt` is now about 900 lines; splitting out the pairing section before WP6 adds keys would help.

### If you disagree
Edit this section and mark a finding `[DISMISSED]` before `feature-finalize` archives the WIP.

## Retrospect
- **What changed in our understanding:** Google's code scanner leaves a scan open across a clear-task relaunch and Play services cancels it only when the next scan starts, so a late "cancelled" can arrive while a newer scanner is on screen. And Claudesk's dev build already sends `hello.lan`, so its Wi-Fi listener is live sooner than the WBS assumed.
- **Assumptions that held:** the stand-in's `--pair` mode was a faithful enough oracle that the real pairing with Claudesk's dev build worked first time (same-connection hello, `identity: dev`); Conscrypt's pinned TLS 1.3 works against rustls; the engine seam (`LinkDeps`) made every pairing rule testable on the JVM; BoringSSL names a received alert in its message (`*_ALERT_*`), so "pair again" vs "the network" is decidable.
- **Assumptions that were wrong:** that a tapping check could live in `drive-link.sh` (input-safety rule 4 forbids it beside a HOME intent: separate drivers); that a driver's preflight could wait for a `link: state=` line (a held-off link logs nothing); that `drive-link.sh all` could take new modes at the end (`strip` deletes the key); and the verify-self runner's reading that the scanner's task was cancelled at once (it was the previous scan's).
- **Approach delta:** three phases as planned. Phase 1 grew a pure `LocalNetworkAsk` and its own tapping driver (`drive-allow.sh`); Phase 2 dropped the plan's separate `sent` state (the phone goes straight to `awaiting_confirm`) and added `LinkPairingTest` (real TLS on the JVM) at codify; Phase 3 put the panel check in its own driver (`drive-panel.sh`, no screenshot of the camera), added `ScanSequence` after the back-loop, and used Claudesk's real dev build for the human ceremony instead of the stand-in. Two in-place/back-loop driver fixes (preflight, `all` ordering + two timing races).

## Closure
> **Feature complete:** M5 WP5 pairing has shipped. The phone pairs with Claudesk by scanning the QR from Claudesk's Pair Phone (⌘⇧M) and the operator's Pair on the Mac; the same TLS connection becomes the link, and the Claudesk panel on the strip offers Pair again and a confirmed Unpair. Verified for real against Claudesk's dev build on 2026-12-21 ("Paired with Claudesk (dev build)").
Requester = operator — closure notice for self-record.

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
[SHORTCUT-2026-12-21] P2.5 — `drive-pair.sh`'s preflight waited for a `link: state=` line, which a held-off link (a previous run's `linkOff`) never logs, so every run after the first aborted with exit 4 before any mode (the first verify-self runner hit it 4 times, then died on an API error). Fixed in place: preflight sends `linkReconnect` and waits for its `link: debug reconnect` line (also clears the hold); reproduced (exit 4) and fixed (`declined` → 0 failed) by the orchestrator; re-verified by a fresh verify-self runner.
