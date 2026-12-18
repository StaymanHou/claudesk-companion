---
drive_mode: autopilot
---

# Feature: M5 WP3 — a stand-in Claudesk listener (`probes/m5wp3/fake-claudesk.py`)

**Workflow:** feature
**State:** verify-codify (phase 1 complete)
**Created:** 2026-12-18

## Problem Statement
WP4–WP8 build the phone's half of the Claudesk link before Claudesk's M21 listener exists. They need a listener on the Mac that speaks **protocol v1 as Claudesk adopted it** (arch → "Protocol v1 (as adopted by Claudesk M21)", "Pairing (QR, operator 2026-12-18) and authentication"), so the agent can verify the phone side with **no Claudesk build, no Mac focus and no typing on the Mac**. WP1's driver and echo listener (`probes/m5wp1/drive-link.sh`, `tls-echo.py`) are the starting point, but WP1's code review found flaws the stand-in would copy (backlog "Code-quality findings — m5-wp1-link-probe": the MAJOR mobile-data restore, plus 6 MINOR in the driver/listener and the untested "Bonjour first" pin), so they're fixed first (WBS 3.0). No 3rd-party dependency: Python stdlib (`ssl`, `json`, `socket`), `openssl` for throwaway keys, and macOS CoreImage via `swift` for the QR PNG (already used by WP1's `scan` mode).

**Plan decisions (no spec; WBS WP3 is the spec):**
- **One file:** `probes/m5wp3/fake-claudesk.py` (the WBS's `fake-claudesk`), a test client `probes/m5wp3/link-client.py` (the self-test's and verify-self's phone stand-in: stdlib TLS with an `openssl` P-256 key), fixtures in `probes/m5wp3/fixtures/`, self-test `probes/m5wp3/test-fake-claudesk.sh`, run dirs under gitignored `probes/m5wp3/run-*/`.
- **The stand-in's logs follow the M5 rules:** request type, `req_id`, `ok`, error `code` and byte counts only; never an address, a fingerprint, a code or delivered text.
- **QR:** PNG + a `payload.uri` file (mode 600) in the run dir. The terminal rendering is opt-in (`--qr-terminal`), so an agent run never prints the code or the fingerprint into a transcript.
- **Default identity `dev`, no default port** (`--port` required): the stand-in must never shadow Claudesk's own ports (47823 prod / 47824 dev) by accident.
- Things the reply leaves open are stand-in choices, logged in "Reconcile at WP9" below, not guessed silently.

## Work Tree

- [x] Phase 1: WP1 driver + listener robustness pass (WBS 3.0)
  **Observable outcomes:**
  - CLI: `bash probes/m5wp1/test-drive-link.sh` exits 0 with new cases passing: (a) `MOBILE_DATA=off` with an unknown saved state (`STUB_DATA=` empty, and `null`) ends with mobile data **enabled** (`svc data enable` in the stub's call log), and with saved `0` it stays off; (b) the saved `probe.log` is filtered by the run-id prefix: a stub phone clock 5 min behind the Mac still keeps the run's lines; (c) an empty `listen-check.txt` → exit 6, a missing `probe.log` → exit 6; (d) an IPv6 literal (`fe80::1`) or a `<name>.local` in a log → exit 6; (e) a granted-StrongBox pass + a failed granted-TEE leaves denied-TEE's failure **not** counted as a block (per-store control).
  - CLI: `bash probes/m5wp1/test-tls-echo.sh` exits 0, plus a new case: after 5 sequential pinned connections the listener's open fd count (`lsof -p <pid>`, TCP) returns to the listening socket only.
  - CLI: `grep -nE '\| *head' probes/m5wp1/drive-link.sh probes/m4wp2/run-probe.sh` prints nothing (`front()` uses `grep -m1 -o`).
  - CLI: `bash probes/test-check-probes.sh` exits 0 with a new mutation case: `probes.md`'s M5 WP1 section with "Bonjour first" removed → `check-probes.sh --complete m5wp1-p5` exits 1.
  - CLI: `./scripts/verify-auto.sh` exits 0 (the input-safety pins still pass on the edited drivers).
  - CLI (state-changing, phone: the probe app comes to the front, `ACCESS_LOCAL_NETWORK` toggled and restored; only if the phone isn't in use — check the front app and recent `Companion` dictation lines first, ask if it is): `bash probes/m5wp1/drive-link.sh wifi probes/m5wp1/run-<date>-p1` exits 0, `hygiene: clean`, `summary.txt` shows 4 cells.
  **Alignment questions:**
  - none
  - [x] P1.1 `drive-link.sh`: `MOBILE_DATA=off` restores to **on** unless the saved state was exactly `0` (unknown → on, printed as "was unknown, restoring on"); run-id log filter in place of the Mac-clock `since`; non-vacuous hygiene (exactly one `LISTEN one-address` line required, a missing/empty log is a failure); per-key-store positive control; `front()` via `grep -m1 -oE` (also in `probes/m4wp2/run-probe.sh`)
  - [x] P1.2 One shared hygiene helper `probes/lib-link-hygiene.sh` (`link_hygiene <file>…`: dotted IPv4, IPv6 literals, `*.local` names, 64-hex fingerprints; a missing or empty file fails), used by `drive-link.sh` now and by WP3+ drivers later; its own cases in `test-drive-link.sh` (or a small `probes/test-lib-link-hygiene.sh`, wired into `test-check-probes.sh`)
  - [x] P1.3 `tls-echo.py`: `with s.makefile("rwb") as f:`; the fd case in `test-tls-echo.sh`
  - [x] P1.4 `test-check-probes.sh`: the "Bonjour first" mutation case for `m5wp1-p5`; `test-drive-link.sh`: cases (a)–(e)
  - [x] verify-auto
    — evidence: `bash -n` on the 7 edited/new scripts → 0 each; `python3 -m py_compile probes/m5wp1/tls-echo.py` → 0
    — evidence: `shellcheck -S warning probes/m5wp1/drive-link.sh probes/lib-link-hygiene.sh probes/test-lib-link-hygiene.sh` → 0 (after adding `# shellcheck shell=bash` to the sourced helper; SC2148 was the only finding)
    — evidence: `grep -nE '\| *head' probes/m5wp1/drive-link.sh probes/m4wp2/run-probe.sh` → no match (exit 1)
    — evidence: `bash probes/test-lib-link-hygiene.sh` → 18 passed, 0 failed (re-run after the directive)
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0, "verify-auto: OK" (permission guard OK; input-safety pins: 10 input-sending scripts, 8 HID-button scripts, OK)
    — evidence (build, kept for the digest): `bash probes/m5wp1/test-drive-link.sh` → 34 passed (7 new cases fail on the pre-fix driver); `bash probes/m5wp1/test-tls-echo.sh` → PASS (the fd case fails on the pre-fix listener: 2 fds); `bash probes/test-check-probes.sh` → 95 passed, 374 s
  - [x] verify-self  (subagent `feature-verify-self-runner`, 6/6 PASS)
    - [x] test-drive-link new cases (a)–(e) — evidence: `bash probes/m5wp1/test-drive-link.sh` → 0, "34 passed, 0 failed" (unknown saved state '' and 'null' restored on; saved 0 stays off; clock far behind → 4 cells kept; empty listener check → 6; IPv6 → 6; .local → 6, match not printed; granted-TEE failed → denied-TEE skipped, denied-StrongBox run, exit 1); `bash probes/test-lib-link-hygiene.sh` → 0, 18 passed (missing/empty files fail)
    - [x] tls-echo fd case — evidence: `bash probes/m5wp1/test-tls-echo.sh` → 0, "no connection fd left open (TCP fds: 1)"
    - [x] no `| head` in the drivers — evidence: `grep -nE '\| *head' probes/m5wp1/drive-link.sh probes/m4wp2/run-probe.sh` → exit 1, no output
    - [x] Bonjour-first mutation — evidence: `bash probes/test-check-probes.sh` → 0, "95 passed, 0 failed" (400 s), "m5wp1-p5 operator's Wi-Fi address order (Bonjour first) dropped caught"
    - [x] gate — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0, "verify-auto: OK"
    - [x] real phone run (the consuming surface) — evidence: phone idle on the launcher, unlocked, no Companion lines before; `bash probes/m5wp1/drive-link.sh wifi probes/m5wp1/run-2026-12-18-p1` → 0, "LISTEN one-address", "hygiene: clean", summary 4 cells (granted StrongBox 5/5, granted TEE 5/5, denied 0/5 each by TCP timeout); afterwards launcher in front, `ACCESS_LOCAL_NETWORK` back to granted=false
  - [x] verify-human — zero admissible leaves (F11); digest printed, advanced per drive_mode=autopilot
  - [x] verify-codify — no new tests: every verified behaviour is pinned by tests written in build and run by `probes/test-check-probes.sh` (test-drive-link cases 8/10–13 incl. the consuming surface `drive-link.sh` end to end against stub adb + the real listener; test-lib-link-hygiene (new, wired in); test-tls-echo case 6; the m5wp1-p5 "Bonjour first" mutation)
    Test scope: nearby — long suite (runtimes.md `bash probes/test-check-probes.sh` Last 400s); the full suite also ran at verify-self (95/95)
    — evidence: test-drive-link 34/0, test-tls-echo PASS, test-lib-link-hygiene 18/0, `check-probes.sh --complete m5wp1-p5` OK

- [ ] Phase 2: the stand-in speaks protocol v1 as adopted: core, timelines, limits, faults (WBS 3.1, 3.3, 3.4)  <!-- status: in-progress -->
  **Observable outcomes** (all on 127.0.0.1 with `link-client.py`, no phone, no Mac input):
  - CLI: `python3 -I probes/m5wp3/fake-claudesk.py --bind <b> …` exits 2 and listens on nothing for `0.0.0.0`, `::`, `""`, `*` and a hostname; `--port` missing → exit 2.
  - CLI: a client with no certificate, an RSA certificate, or an unpinned P-256 certificate fails the handshake (no `hello` received); a TLS 1.2-only client fails too. The stand-in logs `conn refused reason=…` with no address.
  - CLI: a pinned client receives, in order, `hello {protocol: 1, claudesk_version, identity: "dev"}` (plus `lan` only when `--lan` is given), then `workspaces` (items with `slot, workspace_id, name, display_state, remote, agent, commands`), then `focus`.
  - CLI: with `fixtures/day.json` the client sees, in order: an open, a reorder, a rename, a close, a `status` with `display_state: awaiting_input`, `focus.claudesk_active: false`, an `agy` workspace with `commands: []`, Restore leaving and rejoining a workspace's `commands`, and a simulated Claudesk restart after which every `workspace_id` is new (`ws-N` renumbered).
  - CLI: each P → C request gets `result {req_id, ok}`; failures carry `error {code, message}`: unknown id → `unknown_workspace`; `run_command` not in `commands` → `surface_absent`; `keys` with 65 entries or a 9-character token → `too_large`; `deliver_text` of 16 384 bytes → ok, 16 385 bytes (e.g. 5 462 × "中" = 16 386) → `too_large`; `deliver_text ""` → ok; `scroll lines: 900` → ok and logged as clamped to 500; malformed JSON / unknown type → `bad_request`.
  - CLI: the key target follows the adopted model: after `focus_workspace ws-2`, `keys` log `target=terminal`; after `deliver_text ws-2`, `target=prompt`; requests on one connection are answered in arrival order (a `deliver_text` then `keys` sent back-to-back: results in that order).
  - CLI: `ping` → `pong`; the client's silence for 25 s (shortened by `--ping-timeout 2` in the test) → the stand-in drops it; `unpair {}` → `result ok` then close, and the next connect with the same client fails the handshake (its pin removed, the stand-in's key replaced: `server.sha256` changed).
  - CLI: fault modes: `--fault drop-after=N` (connection closed after N lines), `--fault no-pong`, `--fault version=2` (`hello.protocol` 2), `--fault reject=<type>:<code>` (that request answered `ok: false` with that code), `--fault rotate-key` (a new server key at start: a client pinned to the old `fp` fails the handshake).
  - CLI: the request log (`<run>/requests.jsonl`) has one line per request with `type, req_id, ok, code, bytes` and nothing else; `link_hygiene` (Phase 1's helper) passes on `stdout.log` + `requests.jsonl` after a run that delivered text containing an IPv4, an IPv6 and a 64-hex string.
  - CLI: `bash probes/m5wp3/test-fake-claudesk.sh` exits 0 (all of the above), and `bash probes/test-check-probes.sh` runs it.
  **Alignment questions:**
  - none
  - [ ] P2.1 `fake-claudesk.py` server core: one-address bind (reuse `tls-echo.py`'s `one_address`), P-256 self-signed server key (`openssl`, run dir, `server.sha256` never printed), TLS 1.3 only, `CERT_REQUIRED` + exact SHA-256 pin set from `<run>/pins/*.pem`, ECDSA P-256 client certs only; one thread per connection, requests handled strictly one at a time  <!-- status: NOT-STARTED -->
  - [ ] P2.2 Protocol: `hello`, `workspaces`/`status`/`focus` from a fixture timeline (`fixtures/day.json`: timed steps; a `restart` step renumbers ids), every P → C message with the adopted limits and error codes, the per-workspace key target, `ping`/`pong` + timeout, `unpair` (pin removed, key replaced)  <!-- status: NOT-STARTED -->
  - [ ] P2.3 Fault modes (`--fault …`) and the request log (`requests.jsonl`, counts only)  <!-- status: NOT-STARTED -->
  - [ ] P2.4 `link-client.py` (scriptable: send lines, wait for message types, print results as `type ok code` only) and `test-fake-claudesk.sh` (every outcome above); wire it into `test-check-probes.sh`; `.gitignore` `probes/m5wp3/run-*/`  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

- [ ] Phase 3: pairing mode (WBS 3.2)  <!-- status: NOT-STARTED; depends on Phase 2 -->
  **Observable outcomes** (127.0.0.1 + `link-client.py`; the QR is decoded by CoreImage's `CIDetector`, no app opens):
  - CLI: `fake-claudesk.py --pair …` writes `<run>/qr.png` and `<run>/payload.uri` (mode 600); decoding `qr.png` gives exactly `payload.uri`'s text, which parses as `claudesk-companion://pair?v=1&ts=…&fp=…&code=…` with the tailnet `host:port` (the bound address), `lan=` only when `--lan` is given, `fp` = `server.sha256`, and a 128-bit `code`. Nothing on stdout or in the logs contains the code or `fp` (`link_hygiene` + a grep for the code).
  - CLI: on a pairing connection an unpinned P-256 client is accepted; `pair {code, phone_label}` with the right code + `--auto-confirm` → `result {ok: true}`, then `hello` + `workspaces` + `focus` **on the same connection**; the client's certificate is now in `<run>/pins/`, and a fresh connection with it is accepted outside pairing mode.
  - CLI: a wrong code → the code is spent and the connection closes; the right code afterwards is refused (`not_in_pairing_mode` until a new code); any message other than `pair` → closed; no `pair` within 10 s of the handshake (`--pair-wait 1` in the test) → closed; a code older than its TTL (`--code-ttl 1`) → refused; a declined confirm (stdin `n`) → `pairing_declined`.
  - CLI: an interactive confirm reads one keypress from stdin (`y`/`n`); `--qr-terminal` prints the QR as half-block characters (off by default).
  - CLI: `bash probes/m5wp3/test-fake-claudesk.sh` exits 0 with the pairing cases; `./scripts/verify-auto.sh` exits 0.
  **Alignment questions:**
  - (decision) A wrong pairing code: the reply says it "closes the connection"; the stand-in answers `result {ok: false, error: {code: "pairing_declined"}}` first, then closes, so the phone can say "the code is spent: click New code". Is that the behaviour you want the phone to expect (and should we confirm it with Claudesk directly)?
  - [ ] P3.1 `--pair` mode: code (128-bit), `ts`, TTL, URI, `payload.uri`, `qr.png` via a `swift` CoreImage helper (`probes/m5wp3/qr.swift`: `render <text> <png>` / `decode <png>`), the opt-in terminal QR  <!-- status: NOT-STARTED -->
  - [ ] P3.2 Pairing connection rules (only `pair`, 10 s, code spent on any attempt, confirm by keypress or `--auto-confirm`, decline → `pairing_declined`), the pin written on success, the same connection carrying on  <!-- status: NOT-STARTED -->
  - [ ] P3.3 Pairing cases in `test-fake-claudesk.sh`; a short usage block at the top of `fake-claudesk.py` (how WP4–WP8 drivers start it: bind the tailnet address, `--port`, `--fixture`, `--pins`, `--pair`)  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

## Reconcile at WP9 (stand-in choices the reply leaves open)
- A wrong pairing code answers `pairing_declined` before closing (Phase 3's decision).
- `hello.protocol` is the integer `1`; `claudesk_version` is a placeholder string (`0.0.0-stand-in`).
- `scroll` beyond ±500 is clamped and answered `ok` (the reply says "clamped", not "refused").
- `ping`/`pong` carry no fields; the stand-in answers a phone `ping` and sends its own every 10 s.

## Current Node
- **Path:** Feature > Phase 2 > P2.1
- **Active scope:** P2.1
- **Blocked:** none
- **Unvisited:** Phase 3
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
- [NOTE-2026-12-18] Phase 1 build — outcome (c)'s "missing probe.log → exit 6" is pinned at the helper level (`probes/test-lib-link-hygiene.sh`: missing and empty files fail) rather than through the driver, whose run can't reach the hygiene step without a probe.log. The driver-level case is the empty listener check (`test-drive-link.sh` case 11). All 8 new cases (7 driver + the fd case) were run against the pre-fix code and fail there.
