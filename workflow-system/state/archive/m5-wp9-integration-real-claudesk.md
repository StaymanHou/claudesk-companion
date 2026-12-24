---
drive_mode: autopilot
---

# Feature: M5 WP9 — Integration with the real Claudesk

**Workflow:** feature
**State:** Completed 2026-12-24
**Created:** 2026-12-24
**WBS:** `workflow-system/product/wbs.md` → WP9 (9.2–9.4)

## Problem Statement

Every link feature was built against the stand-in listener. Only parts were tried on the real Claudesk: pairing, tiles, one scroll and dictation, all on its dev build. WP9 shows the whole Companion mode working against the real listener on both legs (tailnet and Wi-Fi), and proves M5's security exit criterion: an unpaired client gets nothing on any leg, and on an untrusted network nothing listens on the Mac's Wi-Fi address.

**Boundaries and decisions taken at plan time (disclosed):**
- **Target = `~/Applications/Claudesk Dev.app`** (dev identity, port 47824), with scratch workspaces from `../claudesk-scratch` only. The installed prod Claudesk (v0.12.0, port 47823) lacks `show_docs` and is running the operator's real sessions; pairing with it belongs to WP10.
- **The Dev build must be rebuilt by Claudesk's side** from `959ca2c` or later (the installed one is from 2026-12-23 12:19). This repo never builds in `../claudesk`.
- **A refusal is judged by what the client receives, not by the handshake.** In TLS 1.3 a client can finish its half before the server rejects its certificate, so `openssl s_client` may look connected. The check passes only if the connection ends with no application data (`hello` never arrives).
- **Every refusal needs a positive control:** the listener answers, sends the certificate the phone has pinned, and the phone itself connects on that leg in the same run. Otherwise "refused" could just mean "not running".
- **"Times out" becomes "nothing listens"** for the untrusted network (WBS 9.4): from the Mac itself a closed port is refused at once instead of timing out. The check reads `lsof` and tries a connect from the Mac and from the phone.
- **Refusals run with the Phone sheet closed.** While it shows a live QR, Claudesk deliberately accepts an unpinned certificate for `pair` only.
- **The agent may drive the phone's link keys into scratch workspaces**: they act inside Claudesk and don't type on the Mac. Focus Claudesk, tiles and New bring its window forward, so they need a greenlight or the operator.
- **3rd-party probe:** done (`probes.md` §M5 WP1; protocol from Claudesk's `arch/companion-link.md`).
- **Backlog:** no high-priority item. SURFACE-2026-12-23-SHOW-DOCS-AFTER-SEND-AWAITS-CLAUDESK closes in Phase 2.

## Work Tree

- [x] Phase 1: The security check, proven against the stand-in
  **Observable outcomes:**
  - CLI: `probes/m5wp9/check-refusals.sh` against `fake-claudesk.py` → exit 0; it reports no certificate, a wrong P-256 certificate and TLS 1.2 each refused with 0 bytes of application data
  - CLI: with a listener that accepts any client certificate → exit 1, naming the case that got through
  - CLI: with nothing listening, or a server certificate other than the expected pin → a distinct "proves nothing" exit, never 0
  - CLI: `check-refusals.sh closed <address>` → exit 0 when nothing listens there while the port is open on another address, 1 when something does, 3 when the port is open nowhere (Claudesk not running proves nothing); a wildcard listener on the port always fails
  - CLI: the output holds no address and no fingerprint (`link_hygiene`)
  **Alignment questions:**
  - none
  - [x] P1.1 `probes/m5wp9/check-refusals.sh` (+ a small Python client if needed), reusing `m5wp3/link-client.py` and `lib-link-hygiene.sh`
  - [x] P1.2 `test-check-refusals.sh`, with an accept-anything listener as the negative case; queued in `probes/test-check-probes.sh`; `.gitignore` for `m5wp9/run-*/`
  - [x] verify-auto
    - evidence: `verify-auto.sh` → exit 0; `test-check-refusals.sh` → 35 passed, 0 failed (7 s); shellcheck clean
  - [x] verify-self (runner, 2026-12-24; no integration boundary: isolated new artifacts)
    - [x] the stand-in refuses all three — evidence: `open 127.0.0.1` → exit 0; also on the tailnet address → exit 0
    - [x] an open listener is caught — evidence: `openssl s_server` without -Verify → exit 1 "stayed open"; a greeting listener → exit 1 "17 bytes of application data"
    - [x] nothing listening → exit 3; another certificate → exit 4
    - [x] `closed` → 1 / 0 / 3 as specified; a wildcard row (stub netstat) → exit 1 in both modes
    - [x] no address or fingerprint in the output — evidence: scan of 13 runs → 0 hits
  - [x] verify-human — zero admissible leaves (F11)
  - [x] verify-codify — the phase's deliverable came with its self-test, queued in the guard suite. No integration boundary.
    - Test scope: full — suite not long (runtimes.md: gate 17s, guard suite 112s)
    - evidence: `verify-auto.sh` → exit 0; `test-check-probes.sh` → exit 0; after a one-word output fix, `test-check-refusals.sh` rerun → 35 passed

- [x] Phase 1b: Finding the Mac on Wi-Fi without a tap (added 2026-12-24)
  **Why:** Phase 2's first run found the phone stuck on an old Wi-Fi address, asking. Operator: "the wifi address of course will constantly change, even just between home and office. you need to fix the logic".
  **Plan revised the same day:** the first build fell back to the tailnet by itself. Operator: "No, it should NOT switch to Tailscale by itself … I don't want to keep it on in my day to day use". So the Mac is found on Wi-Fi by its `.local` name, and the tailnet needs a tap.
  **Simplified the same day (operator):** "making the broadcast the normal way to connect every time. drop the remembered addresses route. just fall back to QR code route (with or without re-pairing)". The look-up comes first; `LanCache` is gone; a code without `code=` only updates the address. The verify-self evidence below is from before this change unless it says otherwise.
  **Observable outcomes:**
  - CLI: `verify-auto.sh` → 0; `LegChoiceTest`, `LanCacheTest`, `MdnsTest`, `LinkHubTest` cover: look-up first, then the last code's address, an address-only code, never the tailnet unasked, quiet Wi-Fi retries under the question, Use tailnet held over a VPN change, another machine at an old address, no name or address in the log
  - CLI (phone, real Claudesk, Tailscale off): `drive-real.sh moved` and `wifi` → 0 failed, no tap
  - CLI (phone, stand-in): `drive-companion-link.sh legs`, `drive-link.sh local-network`, `drive-pair.sh ok|lan-only`, `drive-allow.sh denied` → 0 failed
  - CLI (phone, real Claudesk, cellular): `drive-real.sh tailnet` → it asks, then connects on Use tailnet
  **Alignment questions:**
  - Going between home and office with Tailscale off: is it seamless now?
  - [x] P1b.1 `LegChoice`, `LanCache`, `Mdns`, `LinkStore`, `LinkEngine`, `PairingFlow` (Wi-Fi first), the strip
  - [x] P1b.2 drivers, arch, CLAUDE.md, WBS 10.0
  - [x] verify-auto — evidence: `verify-auto.sh` → exit 0
  - [x] verify-self (driven directly, 2026-12-24)
    - [x] **after the simplification, on the phone:** real Claudesk `drive-real.sh moved` (0.2 s, no wrong address tried, nothing asked) and `wifi`, both with Tailscale off, and `tailnet` → 0 failed; stand-in `legs`, `lan-learn`, `local-network`, `drive-pair.sh ok|lan-only` → 0 failed; gate → exit 0; guard suite → 105 passed. `moved` failed once because the phone wasn't on Wi-Fi (the app rightly asked); the driver now checks that first and puts the code's address back; the pins backup keeps the Mac's name
    - [ ] `drive-panel.sh panel` not run: it deletes the phone's link key, so the operator would have to pair again  <!-- status: UNVERIFIED: destructive — needs operator OK -->
    - [x] stand-in (first version) — evidence: `legs`, `local-network`, `drive-pair.sh ok|lan-only`, `drive-allow.sh denied` → 0 failed each
    - [x] real Claudesk — evidence: `drive-real.sh wifi`, Tailscale off → 0 failed (110 ms); `tailnet` over cellular → 0 failed: the strip asks, no tailnet attempt before the tap, up in 703 ms (its first run failed on the driver's own check, which waited for a log line a kept state doesn't write)
    - [x] guard suite → 105 passed, 0 failed (before that one-check driver fix; its self-test rerun → 22 passed)
    - [x] moved — evidence: `drive-real.sh moved` → 0 failed: another network 0.2 s, an old address here 2.3 s (2 s of it the old address), nothing asked, Tailscale off
  - [x] verify-human (operator, 2026-12-24): design settled in conversation; paired and connected on it. A real move between places: WBS 10.0
  - [x] verify-codify — `LegChoiceTest`, `MdnsTest`, `LinkHubTest`, `PairingFlowTest`, `LinkViewTest`, `PinsBackupTest`; on the consuming surface `drive-real.sh` and `check-refusals.sh`, each with a self-test
    - Test scope: full — last phase
    - evidence: `verify-auto.sh` → exit 0; `test-check-probes.sh` → 105 passed, 0 failed (119s)

- [x] Phase 2: The real Claudesk, both legs and the security exit check
  **Observable outcomes:**
  - CLI: `check-refusals.sh` against Claudesk Dev → all refused on the tailnet address and on the trusted Wi-Fi address; no wildcard listener on 47824
  - CLI (state-changing, phone): the debug app links on Wi-Fi, then on the tailnet with the phone's Wi-Fi turned off over adb; logcat shows `hello` with `identity=dev` on each leg; the phone's Wi-Fi and Tailscale states are put back afterwards
  - CLI (state-changing, scratch workspace): on each leg, dictation from the audio file, then Send, reaches the scratch session: its Claude Code transcript holds the prompt, and the phone logs `ok` for `deliver_text`, `send_prompt` and `show_docs`
  - CLI (operator turns Trust off): `check-refusals.sh closed` on the Wi-Fi address → exit 0 within 10 s, while the tailnet address still answers
  - CLI: the phone's log of the whole run passes `link_hygiene` and holds no dictated text
  **Alignment questions:**
  - Pairing from the sheet's QR, scan to tiles: does the real ceremony read clearly on both screens?
  - On each leg, do the tiles match the filmstrip through open, close, reorder and a verify-human overlay?
  - Dictate into a scratch workspace with another app in front, then Send: does Docs come forward inside Claudesk without taking the Mac's focus, and is that what you want?
  - Clear, Restore (`restore-test`), scrolling and the project picker: do they do what you expect?
  - [x] P2.1 Preconditions: the operator has the rebuilt Claudesk Dev running on scratch workspaces; Tailscale on the phone; the debug app current — Claudesk Dev built from f15cf1c, opened by the operator with `claudesk-scratch`
  - [x] P2.2 Agent runs: refusals on both addresses, the phone on both legs, dictation and Send on both legs
    - refusals: `check-refusals.sh open tailnet|wifi --port 47824` → exit 0 on both, 3 cases each
    - Wi-Fi: `drive-real.sh wifi` → 0 failed (up in 182 ms; deliver_text, send_prompt, show_docs ok; the prompt in the scratch transcript, answered)
    - tailnet, phone's Wi-Fi off, over cellular: `drive-real.sh tailnet` → 0 failed (asked once, "Use tailnet", up in 601 ms)
    - Claudesk stayed behind the front app throughout (`focus … active=false`); hygiene clean on both logs
  - [x] P2.2b `test-drive-real.sh` (19 checks), queued in the guard suite; the suite last ran before it was queued (104 passed), run it again at codify
  - [x] P2.3 One operator sitting (2026-12-24)
    - [x] QR pairing (operator, 10:11) — evidence: scanned → awaiting_confirm → paired → up on Wi-Fi, Tailscale off, the Mac's name learned
    - [x] Trust off — evidence: `check-refusals.sh closed wifi` → exit 0; the phone's connect to that address is refused while it can ping the Mac; `open tailnet` → exit 0
    - [x] tiles, dictation by hand, Clear/Restore, scroll, picker: **skipped by the operator** ("nothing changed in this wp would affect"), not re-tested. Checked: the diff touches only `link/` and the strip/panel, not the keys, tiles or dictation; the operator approved each on Claudesk Dev on 2026-12-21/23 (WP6 Phase 2, WP7 Phases 2–3, WP8). Dictation, Send and show_docs also ran on this version by `drive-real.sh`
  - [x] P2.4 Fixed: finding the Mac (Phase 1b). To Claudesk: the address-only code (outbox)
  - [x] P2.5 `probes.md` §M5 WP9; the show_docs item closes at finalize
  - [x] verify-auto — evidence: `verify-auto.sh` → exit 0
  - [x] verify-self — evidence: P2.2 and P2.3
  - [x] verify-human (operator, 2026-12-24)
  - [x] verify-codify — `LegChoiceTest`, `MdnsTest`, `LinkHubTest`, `PairingFlowTest`, `LinkViewTest`, `PinsBackupTest`; on the consuming surface `drive-real.sh` and `check-refusals.sh`, each with a self-test
    - Test scope: full — last phase
    - evidence: `verify-auto.sh` → exit 0; `test-check-probes.sh` → 105 passed, 0 failed (119s)

- [x] ship — on `main` (no remote). Full suite: reused the last-phase codify run (`Test scope: full — last phase`, 105 passed); only docs changed since. The release build assembles, signed with the operator's key; not installed.

## Code-Quality Review — m5-wp9-integration-real-claudesk

0 CRITICAL, 2 MAJOR, 5 MINOR (reviewer on e12f60f, 2026-12-24). **All fixed the same day** instead of backlogged, because WP10 relies on the first.
- **MAJOR, fixed:** a successful connection didn't start a new round, so after a drop the old address was tried before the network was asked (`LinkEngine.onUp` → `choice.startRound()`).
- **MAJOR, fixed:** pins with no tailnet address never asked, so Scan code never showed (`asksAtEnd`; `AskLeg.canUseTailnet`).
- **MINOR, fixed:** the certificate mismatch outlived its round; a late name could be stored for another pairing; the Mac's unreachable addresses could crowd out the right one; stale design text in CLAUDE.md and arch; stale comments on `AskLeg` and `LocalNetwork`.
- **Found while rechecking, fixed:** new addresses kept the old question on the strip (`restart()`).
- Evidence: `verify-auto.sh` → exit 0; guard suite → 105 passed; on the phone `lan-learn` and `legs` (stand-in) → 0 failed. `drive-real.sh moved|wifi` not rerun on the final build: Trust was still off in Claudesk Dev.

## Current Node
- **Path:** done
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none after Phase 2
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
- [SURFACED-2026-12-24] Phase 2 — the Mac's Wi-Fi address had changed since the last connect, so the phone tried the old one, timed out after 5 s and asked; "Use tailnet" fetched the new address → fixed in Phase 1b

## Retrospect
- **What changed in our understanding:** pairing says who the Mac is, never where it is. The link had treated a stored address as part of the pairing, which only worked while nobody moved. macOS already answers "where is <name>?" on the local network, so no change in Claudesk was needed.
- **Assumptions that held:** Claudesk's refusals are as strict as its spec says; everything built against the stand-in worked on the real listener unchanged.
- **Assumptions that were wrong:** that a changed Wi-Fi address was a rare case worth a question; that an automatic switch to Tailscale would be welcome (it is off day to day); that Claudesk shows a new code while a phone is paired. The first proposal to the operator (a fixed address on the router) missed the point: they move between places.
- **Approach delta:** planned as two phases of checking; a third was added to find the Mac, and it was redesigned three times in a day (fall back to Tailscale → look up by name after remembered addresses → look up first, remember nothing). Asking how the operator uses the link before the first redesign would have saved one.

## Closure
> **Feature complete:** M5 WP9 has shipped. The phone works against the real Claudesk, finds the Mac by itself on Wi-Fi with Tailscale off, and an unpaired client gets nothing. See it in the "Companion DEBUG" app; `probes/m5wp9/` replays the checks.

Requester = operator — closure notice for self-record.
