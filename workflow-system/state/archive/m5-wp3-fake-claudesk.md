---
drive_mode: autopilot
---

# Feature: M5 WP3 — a stand-in Claudesk listener (`probes/m5wp3/fake-claudesk.py`)

**Workflow:** feature
**State:** Completed 2026-12-18 (finalize)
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

- [x] Phase 2: the stand-in speaks protocol v1 as adopted: core, timelines, limits, faults (WBS 3.1, 3.3, 3.4)
  **Observable outcomes** (all on 127.0.0.1 with `link-client.py`, no phone, no Mac input):
  - CLI: `python3 -I probes/m5wp3/fake-claudesk.py --bind <b> …` exits 2 and listens on nothing for `0.0.0.0`, `::`, `""`, `*` and a hostname; `--port` missing → exit 2.
  - CLI: a client with no certificate, an RSA certificate, or an unpinned P-256 certificate fails the handshake (no `hello` received); a TLS 1.2-only client fails too. The stand-in logs `conn refused reason=…` with no address.
  - CLI: a pinned client receives, in order, `hello {protocol: 1, claudesk_version, identity: "dev"}` (plus `lan` only when `--lan` is given), then `workspaces` (items with `slot, workspace_id, name, display_state, remote, agent, commands`), then `focus`.
  - CLI: with `fixtures/day.json` the client sees, in order: an open, a reorder, a rename, a close, a `status` with `display_state: awaiting_input`, `focus.claudesk_active: false`, an `agy` workspace with `commands: []`, Restore leaving and rejoining a workspace's `commands`, and a simulated Claudesk restart after which every `workspace_id` is new (`ws-N` renumbered).
    [Revised 2026-12-18 at build: Claudesk's ids reset to `ws-1` at every launch (its arch §E.3), so "every id is new" can't hold literally. The restart drops the connection, and on reconnect the ids restart at `ws-1` in another order (reverse here): an id kept from before names a different workspace or none, which is the case the phone must not trip on.]
  - CLI: each P → C request gets `result {req_id, ok}`; failures carry `error {code, message}`: unknown id → `unknown_workspace`; `run_command` not in `commands` → `surface_absent`; `keys` with 65 entries or a 9-character token → `too_large`; `deliver_text` of 16 384 bytes → ok, 16 385 bytes (e.g. 5 462 × "中" = 16 386) → `too_large`; `deliver_text ""` → ok; `scroll lines: 900` → ok and logged as clamped to 500; malformed JSON / unknown type → `bad_request`.
  - CLI: the key target follows the adopted model: after `focus_workspace ws-2`, `keys` log `target=terminal`; after `deliver_text ws-2`, `target=prompt`; requests on one connection are answered in arrival order (a `deliver_text` then `keys` sent back-to-back: results in that order).
  - CLI: `ping` → `pong`; the client's silence for 25 s (shortened by `--ping-timeout 2` in the test) → the stand-in drops it; `unpair {}` → `result ok` then close, and the next connect with the same client fails the handshake (its pin removed, the stand-in's key replaced: `server.sha256` changed).
  - CLI: fault modes: `--fault drop-after=N` (connection closed after N lines), `--fault no-pong`, `--fault version=2` (`hello.protocol` 2), `--fault reject=<type>:<code>` (that request answered `ok: false` with that code), `--fault rotate-key` (a new server key at start: a client pinned to the old `fp` fails the handshake).
  - CLI: the request log (`<run>/requests.jsonl`) has one line per request with `type, req_id, ok, code, bytes` and nothing else;
    [Revised 2026-12-18 at build: plus non-identifying counts the outcomes above need: `ws` (the per-launch id), `target`, `n`, `text_bytes`, `lines`/`clamped`, `command`, `action`. Never the text.] `link_hygiene` (Phase 1's helper) passes on `stdout.log` + `requests.jsonl` after a run that delivered text containing an IPv4, an IPv6 and a 64-hex string.
  - CLI: `bash probes/m5wp3/test-fake-claudesk.sh` exits 0 (all of the above), and `bash probes/test-check-probes.sh` runs it.
  **Alignment questions:**
  - none
  - [x] P2.1 `fake-claudesk.py` server core: one-address bind (reuse `tls-echo.py`'s `one_address`), P-256 self-signed server key (`openssl`, run dir, `server.sha256` never printed), TLS 1.3 only, `CERT_REQUIRED` + exact SHA-256 pin set from `<run>/pins/*.pem`, ECDSA P-256 client certs only; one thread per connection, requests handled strictly one at a time
  - [x] P2.2 Protocol: `hello`, `workspaces`/`status`/`focus` from a fixture timeline (`fixtures/day.json`: timed steps; a `restart` step renumbers ids), every P → C message with the adopted limits and error codes, the per-workspace key target, `ping`/`pong` + timeout, `unpair` (pin removed, key replaced)
  - [x] P2.3 Fault modes (`--fault …`) and the request log (`requests.jsonl`, counts only)
  - [x] P2.4 `link-client.py` (scriptable: send lines, wait for message types, print results as `type ok code` only) and `test-fake-claudesk.sh` (every outcome above); wire it into `test-check-probes.sh`; `.gitignore` `probes/m5wp3/run-*/`
  - [x] verify-auto
    — evidence: `python3 -m py_compile probes/m5wp3/fake-claudesk.py probes/m5wp3/link-client.py` → 0; an AST unused-import scan → none (no Python linter is installed: ruff, pyflakes, flake8 all absent)
    — evidence: `bash -n` on test-fake-claudesk.sh + test-check-probes.sh → 0; `shellcheck -S warning probes/m5wp3/test-fake-claudesk.sh` → 0 (file-level disable of SC2319/SC2154 with the reason: `[[ ]]; check $?` on purpose, eval-set vars)
    — evidence: `fake-claudesk.py --help` → 0; both fixtures parse as JSON; `git check-ignore probes/m5wp3/run-x/` → ignored
    — evidence: `bash probes/m5wp3/test-fake-claudesk.sh` → 0, "61 passed, 0 failed" (16.5 s; 4 green runs in a row)
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0, "verify-auto: OK"
  - [x] verify-self  (subagent `feature-verify-self-runner`, 10/10 PASS; one side issue fixed in place, re-verified by a fresh runner: 2/2 PASS)
    - [x] bind refusals — evidence: by hand on a fresh port: 0.0.0.0, ::, "", *, localhost, example.com, missing --port, missing --bind → rc 2 each; `lsof` afterwards → nothing listening
    - [x] handshake refusals — evidence: link-client → no cert "TLSV13_ALERT_CERTIFICATE_REQUIRED", unpinned P-256 and RSA (pinned but skipped as not P-256) "TLSV1_ALERT_UNKNOWN_CA", TLS 1.2 "TLSV1_ALERT_PROTOCOL_VERSION", rc 3 each, no hello; server: "pin skipped reason=not_p256_certificate", 4 `conn refused` lines, no address
    - [x] session start — evidence: a raw TLS reader saw hello → workspaces → focus; hello keys exactly claudesk_version/identity/protocol/type (1, dev); items carry all 7 fields; `lan` only with --lan; listening on 127.0.0.1:<port> only
    - [x] day timeline — evidence: open ws-4, reorder (ids kept), rename (id kept), close, status ws-2 awaiting_input, claudesk_active false, alpha's commands [clear] then both, restart closes at 2.7 s; on reconnect delta-2=ws-1, alpha=ws-2, beta=ws-3; the kept id ws-4 → unknown_workspace
    - [x] error codes and limits — evidence: unknown_workspace, surface_absent, too_large (16 385 bytes; 中 × 5462 = 16 386 bytes; 65 keys; a 9-char token; 8 chars ok), "" ok, scroll 900 → logged lines 500 clamped true, non-JSON and unknown type → bad_request
    - [x] key target + order — evidence: requests.jsonl keys ws-2 target terminal after focus_workspace, target prompt after deliver_text; pipelined deliver_text,keys → "order deliver_text,keys"
    - [x] heartbeat + unpair — evidence: ping → pong with req_id; silent client dropped at 8.2 s with --ping-timeout 8 ("reason=silent"), an answering one kept; unpair → ok, closed, pin gone, server.sha256 changed, next connect refused (rc 3 new pin / rc 4 old pin)
    - [x] faults — evidence: version=2 → protocol 2; reject=activate:internal → code internal; drop-after=2 → "reason=fault_drop_after lines=2"; no-pong → no pong (rc 5); rotate-key → old pin rc 4, new pin connects
    - [x] log hygiene — evidence: after delivering "10.9.8.7 fe80::2 <64 hex>", grep finds none of them (nor 127.0.0.1, the pin, the text) in the stand-in's stdout or requests.jsonl; `link_hygiene` → 0 (and 1 on planted negatives)
    - [x] self-test + guard suite (the consuming surface `probes/test-check-probes.sh`) — evidence: test-fake-claudesk.sh ×2 → 61/61 (16.7 s, 16.5 s); `bash probes/test-check-probes.sh` → 0, 429 s, "ok - m5wp3: test-fake-claudesk.sh passes …", "96 passed, 0 failed"
    - [x] hang-up fix (in-place shortcut, see Discoveries) — evidence (fresh runner): 3 old-pin clients rc 4 → stand-in logs "conn closed reason=send_failed" each, 0 Traceback, 0 /Users/ or /home/ lines, then a current-pin client gets hello; test-fake-claudesk.sh ×2 → 63/63
  - [x] verify-human — zero admissible leaves (F11); digest printed, advanced per drive_mode=autopilot
  - [x] verify-codify — 3 cases added to test-fake-claudesk.sh for what verify-self drove by hand but the self-test didn't pin: after a restart the kept id ws-4 → unknown_workspace (and ws-1, now another workspace, is accepted); exactly 16 385 bytes → too_large; a missing --bind refused. Everything else verified is already pinned by the self-test (written in build), which the consuming surface `probes/test-check-probes.sh` runs.
    Test scope: nearby — long suite (runtimes.md `bash probes/test-check-probes.sh` Last 400s; verify-self's run took 429 s and passed 96/96)
    — evidence: `bash probes/m5wp3/test-fake-claudesk.sh` → 66 passed, 0 failed; `bash probes/check-probes.sh` → OK; `bash probes/test-lib-link-hygiene.sh` → 18 passed

- [x] Phase 3: pairing mode (WBS 3.2)
  **Observable outcomes** (127.0.0.1 + `link-client.py`; the QR is decoded by CoreImage's `CIDetector`, no app opens):
  - CLI: `fake-claudesk.py --pair …` writes `<run>/qr.png` and `<run>/payload.uri` (mode 600); decoding `qr.png` gives exactly `payload.uri`'s text, which parses as `claudesk-companion://pair?v=1&ts=…&fp=…&code=…` with the tailnet `host:port` (the bound address), `lan=` only when `--lan` is given, `fp` = `server.sha256`, and a 128-bit `code`. Nothing on stdout or in the logs contains the code or `fp` (`link_hygiene` + a grep for the code).
  - CLI: on a pairing connection an unpinned P-256 client is accepted; `pair {code, phone_label}` with the right code + `--auto-confirm` → `result {ok: true}`, then `hello` + `workspaces` + `focus` **on the same connection**; the client's certificate is now in `<run>/pins/`, and a fresh connection with it is accepted outside pairing mode.
  - CLI: a wrong code → the code is spent and the connection closes with no `result` (Claudesk §D); the right code afterwards is refused (its certificate is no longer accepted: pairing mode is over until a new code); any message other than `pair` → closed; no `pair` within 10 s of the handshake (`--pair-wait 1` in the test) → closed; a code older than its TTL (`--code-ttl 1`) → `pairing_declined`, closed; a declined confirm (stdin `n`) → `pairing_declined`, closed.
  - CLI: an interactive confirm reads one keypress from stdin (`y`/`n`); `--qr-terminal` prints the QR as half-block characters (off by default).
    [Revised 2026-12-18 at verify-human (operator): the confirm reads one **line** (`y`/`n` + Enter), which also works with piped input; accepted as-is.]
  - CLI: `bash probes/m5wp3/test-fake-claudesk.sh` exits 0 with the pairing cases; `./scripts/verify-auto.sh` exits 0.
  **Alignment questions:**
  - none
    [Revised 2026-12-18 at Phase 2 build: the planned (decision) about a wrong code is settled by Claudesk's own spec (`../claudesk/workflow-system/product/arch/companion-link.md` §D, read-only): a wrong code **closes the connection with no `result`**; only a Cancel or the 120 s running out answers `pairing_declined`. The stand-in copies that, so there is nothing left to decide.]
  - [x] P3.1 `--pair` mode: code (128-bit), `ts`, TTL, URI, `payload.uri`, `qr.png` via a `swift` CoreImage helper (`probes/m5wp3/qr.swift`: `render <text> <png>` / `decode <png>`), the opt-in terminal QR
  - [x] P3.2 Pairing connection rules (only `pair`, 10 s, code spent on any attempt, confirm by keypress or `--auto-confirm`, decline → `pairing_declined`), the pin written on success, the same connection carrying on
  - [x] P3.3 Pairing cases in `test-fake-claudesk.sh`; a short usage block at the top of `fake-claudesk.py` (how WP4–WP8 drivers start it: bind the tailnet address, `--port`, `--fixture`, `--pins`, `--pair`)
  - [x] verify-auto
    — evidence: `python3 -m py_compile` on fake-claudesk.py + link-client.py → 0; `swiftc -parse probes/m5wp3/qr.swift` → no diagnostics; AST unused-import scan → none
    — evidence: `shellcheck -S warning probes/m5wp3/test-fake-claudesk.sh` → 0
    — evidence: import smoke: `AcceptAny()` self-check passes (libssl matched by version), `crockford_code()` → 26 characters
    — evidence (build): `bash probes/m5wp3/test-fake-claudesk.sh` → 90 passed, 0 failed (×2)
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0, "verify-auto: OK"
  - [x] verify-self  (subagent `feature-verify-self-runner`: 4 PASS + 1 FAIL-cosmetic; one non-outcome finding fixed in place and re-verified by a fresh runner: 2/2 PASS)
    - [x] QR + payload — evidence: qr.png decodes (CIDetector) to payload.uri byte for byte; URI = v=1&ts=127.0.0.1:<port>&fp=<server.sha256>&code=<26 Crockford chars, secrets.randbits(128)>, lan= only with --lan; the runner opened qr.png: a 708×708 square QR, three finder patterns, white quiet zone; the code and fp in 0 lines of 9 stand-in logs
    - [x] pairing happy path — evidence: unpinned P-256 cert → `result pair ok=true`, then hello/workspaces/focus and `activate` ok on the same connection; pins/ 0 → 1 (its DER SHA-256 = the client's); reconnect → `conn open authenticated`; restart without --pair: the paired cert connects, an unpinned one gets `TLSV1_ALERT_UNKNOWN_CA`
    - [x] pairing refusals — evidence: wrong code → closed, no result (`pairing_wrong_code`); right code afterwards → refused at TLS; a non-pair first message → closed at once; silent with --pair-wait 1 → closed at 1.0 s (neither spent the code); --code-ttl 1 → `pairing_declined`; stdin `n` / --confirm no → `pairing_declined`, pins/ empty
    - [x] interactive confirm + terminal QR  <!-- status: FAILED-cosmetic (accepted by the operator at verify-human, 2026-12-18): the stdin confirm reads a line (`y` + Enter), not a single keypress as the outcome says; under a pty a bare `y` waited until the code ran out (declined at 9 s), `y` + Enter confirmed at once; piped lines work and the label is counted, never printed. --qr-terminal: 28 block-character lines, no code or fp; off by default -->
    - [x] self-test + gate — evidence: test-fake-claudesk.sh ×2 → 90/90 (29.5 s); `zsh -lc './scripts/verify-auto.sh'` → 0, "verify-auto: OK"
    - [x] qr.png mode (in-place shortcut, see Discoveries) — evidence (fresh runner): qr.png and payload.uri both mode 600, decode still byte-identical (149 B), the URI never on stdout; test-fake-claudesk.sh ×2 → 90/90
  - [x] verify-human — 1 leaf, approved
    - [x] P3.verify-human.1: (decision, from the FAILED-cosmetic leaf) the stand-in's stdin Confirm reads a line (`y` + Enter), not one keypress — operator 2026-12-18: **keep y + Enter** (accepted as-is; the outcome wording is corrected below)
  - [x] verify-codify — 2 cases added to test-fake-claudesk.sh for what verify-self drove by hand: a stdin `n` → pairing_declined, nothing pinned; the paired phone survives a restart without --pair (its pin in pins/). Everything else verified in this phase is pinned by the 24 pairing cases written in build. One test-ordering triage (see "Test Triage"), no stand-in code changed.
    Test scope: full — last phase
    — evidence: `bash probes/m5wp3/test-fake-claudesk.sh` → 92 passed, 0 failed (×2); `bash probes/test-check-probes.sh` → 0, 401 s, "96 passed, 0 failed" incl. "ok - m5wp3: test-fake-claudesk.sh passes"; `zsh -lc './scripts/verify-auto.sh'` → 0, "verify-auto: OK"

## Ship
- Full suite: reused the last-phase codify run (`Test scope: full — last phase`, `bash probes/test-check-probes.sh` → 96 passed, 0 failed, 401 s); only docs changed since (WBS WP3 shipped, CLAUDE.md WP3 line + probes tree, arch's stand-in path).
- Gate at ship: `zsh -lc './scripts/verify-auto.sh'` → 0, "verify-auto: OK"; `check-probes.sh --complete wp5-p2 --complete m5wp1-p5` → OK.
- No remote: shipped as commits on `main` (as WP1).

## Reconcile at WP9 (stand-in choices the reply leaves open)
Settled at Phase 2 build from Claudesk's own spec (`../claudesk/workflow-system/product/arch/companion-link.md` §D–§F, read-only): every message has a `type`; a line over 64 KiB closes the connection; a wrong pairing code closes with no `result` (Cancel or the 120 s timeout → `pairing_declined`); `picker` with no picker open → `surface_absent`; Claudesk pings every 10 s and drops after 25 s of silence. Still stand-in choices:
- `hello.protocol` is the integer `1`; `claudesk_version` is a placeholder string (`0.0.0-stand-in`).
- `scroll` beyond ±500 is clamped and answered `ok` (Claudesk says "clamped", not "refused").
- `ping` carries no fields from the stand-in; `pong` echoes a `req_id` if the phone's `ping` had one.
- `keys` with an empty list, an empty token or a non-string entry → `bad_request`; `run_command` with a command outside `clear`/`session_restore` → `bad_request`.
- A `restart` renumbers the ids in reverse order (any order would do; reverse makes a kept id visibly wrong).
- `picker enter` opens a workspace named `picked-N` and makes it center stage.

## Current Node
- **Path:** Feature > finalize (complete)
- **Active scope:** none (archived)
- **Blocked:** none
- **Unvisited:** none (Phase 3 is the last)
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
- [SURFACED-2026-12-18] finalize — the guard suite (`bash probes/test-check-probes.sh`) is at 401–429 s, past the point where 1.5× + 60 s fits the Bash tool's 600 s cap → backlog SURFACE-2026-12-18-GUARD-SUITE-NEAR-BASH-CAP.
- [SHORTCUT-2026-12-18] P3.1 — verify-self's runner noted qr.png was written mode 644 while payload.uri (the same code as text) is 600. Extended P3.1's `open_pairing` with `os.chmod(png, 0o600)`; the mode case in test-fake-claudesk.sh now covers both files and fails on the unfixed code (89/90); re-verified by a fresh `feature-verify-self-runner` (2/2 PASS, 90/90 ×2).
- [NOTE-2026-12-18] Phase 3 build — the accept-any hook first resolved `SSL_CTX_set_verify` with `ctypes.CDLL(None)`, which found the macOS system LibreSSL (`/usr/lib/libssl.48.dylib`, loaded alongside Homebrew's OpenSSL 3): the startup self-check caught it and pairing mode refused to start, as designed. Fixed by taking the loaded libssl image whose `OpenSSL_version(0)` equals `ssl.OPENSSL_VERSION`.
- [NOTE-2026-12-18] Phase 3 build — a pairing client (`link-client.py --pairing`) doesn't read before `pair`, so a handshake refusal reaches it as `closed reason=TLSV1_ALERT_UNKNOWN_CA (no result)` on that first read, not as `refused`; the self-test asserts that plus the stand-in's own `conn refused` line. Decisions taken from Claudesk §D where the plan was silent: a non-`pair` first message or a silent pairing connection does **not** spend the code (only a `pair` attempt does); a `pair` on an already-paired connection → `not_in_pairing_mode`; one code per run (restart with --pair for a new one, as Claudesk's "New code" click).
- [SHORTCUT-2026-12-18] P2.1 — verify-self's runner saw a connection thread die with an uncaught `OSError` (Errno 9) when a client hangs up right after the handshake, printing a traceback with the file's home-directory path (the account name) to the stand-in's log; the listener kept serving. Fixed in place as an extension of P2.1's `Conn.read_loop` (return if already closed; catch the `settimeout` OSError) plus a one-line `threading.excepthook` (type only, no traceback); a regression case in test-fake-claudesk.sh fails 3/3 on the unfixed code and passes on the fix; re-verified by a fresh `feature-verify-self-runner` (2/2 PASS, self-test 63/63 ×2).
- [NOTE-2026-12-18] Phase 2 build — pairing mode's accept-any client certificate (Phase 3) needs a verify callback Python's `ssl` doesn't expose (`CERT_OPTIONAL` still fails `CERTIFICATE_VERIFY_FAILED`, tried). Probed: installing a return-1 callback with libssl's `SSL_CTX_set_verify` through `ctypes` on the context accepts an unpinned P-256 certificate and still refuses a client with none (OpenSSL still checks CertificateVerify, so key possession is proven, as in Claudesk §D). Phase 3 uses it behind a startup self-check (the context pointer must read back the verify mode Python set), else pairing mode refuses to start.
- [NOTE-2026-12-18] Phase 2 build — link-client.py's first draft dropped messages of other types while waiting (a `focus` broadcast racing its `result` was lost) and kept the 10 s connect timeout on the reader; fixed (a pending list + `expect-where`, a blocking reader) before the self-test went green.
- [NOTE-2026-12-18] Phase 1 build — outcome (c)'s "missing probe.log → exit 6" is pinned at the helper level (`probes/test-lib-link-hygiene.sh`: missing and empty files fail) rather than through the driver, whose run can't reach the hygiene step without a probe.log. The driver-level case is the empty listener check (`test-drive-link.sh` case 11). All 8 new cases (7 driver + the fd case) were run against the pre-fix code and fail there.

## Code-Quality Review — m5-wp3-fake-claudesk

(Reviewer: `code-quality-reviewer`, ship bb4e365, base 4201ed5. drive_mode=autopilot: 0 CRITICAL; 2 MAJOR + 6 MINOR auto-backlogged to `workflow-system/state/backlog-quality-findings.md` → `# m5-wp3-fake-claudesk — 2026-12-18`.)

### Strengths
- Log hygiene is built in: `say()` and `requests.jsonl` record types/counts/reasons only, `threading.excepthook` stops traceback paths, and `lib-link-hygiene.sh` fails a missing/empty file and reports the leak kind without the match (its self-test buries a leak past 70 KB).
- The stand-in fails closed at startup: `one_address` rejects wildcards and host names, no default port, mode-600 pairing files, the payload passed to `qr.swift` by file, and the ctypes hook behind a version-matched libssl lookup plus a three-mode self-check (which caught the system LibreSSL during build).
- Protocol gaps are written down, not guessed: the WIP's "Reconcile at WP9" list gives WP9 a checklist.
- The WP1 review's findings were fixed before being copied, each with a regression case that fails on the old code.
- The self-test pins the edges that matter (bytes vs characters, the 16 385-byte boundary, a stale id after restart, arrival order, pairing code-spend) and runs in the guard suite.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [probes/m5wp3/fake-claudesk.py:597] A `picker` with a non-hashable `action` (`[]`, `{}`) raises `TypeError` on the set membership test; `handle()` catches only `Err`, so the reader thread dies, the connection is never closed, no `result` is sent, and the phone is dropped 25 s later as `reason=silent`. — The stand-in is WP4–WP8's reference for error handling; a catch-all in `handle()` answering `internal` (+ an `isinstance(action, str)` guard) closes the class.
- [probes/m5wp3/fake-claudesk.py:683-688, 785-788] The connection joins `self.conns` with `authed=True` before `start_session()` sends `hello`, so a timeline broadcast in between can put `workspaces`/`focus`/`status` on the wire before `hello` (and a `status` for an id the phone hasn't seen). — A phone reconnecting during a running fixture (WP6's live tiles) can flake in a way that looks phone-side. Fix: hold `conn.wlock` across the add + session sends, or add under `world.lock` together with the snapshot build.

**MINOR**
- [workflow-system/product/wbs.md:109, 145] WBS 3.2 and 5.4 still say `--auto-confirm`; the shipped flag is `--confirm yes|no|stdin`. — WP5's verify-self would follow the WBS and fail.
- [probes/m5wp3/link-client.py:108-134, 270-275] Reader threads share `self.q`/`self.closed_at`/`self.close_reason`; a `reconnect` on a live connection can let the old reader mark the new one closed. — Keep reader state per connection, or document "reconnect only after expect-close".
- [probes/m5wp3/fake-claudesk.py:963-965, 715-720] `threading.excepthook` covers worker threads only; a main-thread failure (bad fixture, `--qr-terminal` with a failed `matrix`, `accept()` EMFILE) still prints a path-bearing traceback. — Set `sys.excepthook` too.
- [probes/m5wp3/fake-claudesk.py:111-115, 141-143] The `_ptr` self-check reads an address from CPython's object layout; on a different layout it more likely segfaults than refuses. — Say "refuses or crashes" in the docstring.
- [probes/m5wp3/test-fake-claudesk.sh:42; probes/m5wp1/test-drive-link.sh:227] Pipes into `head` under pipefail (CLAUDE.md forbids it; harmless here, statuses unchecked). — Use `sed -n 1,30p` / `grep -m1`.
- [probes/m5wp3/test-fake-claudesk.sh:50-63] `newport()` doesn't check the port is free and `start()` continues silently when the ready file never appears. — Fail in `start()` with "server never became ready".

### Assessment
Careful, well-documented tooling: the security-critical parts (one-address bind, TLS 1.3 P-256 pinning, pairing code-spend, counts-only logs) fail closed and are pinned by a 92-case self-test in the guard suite, and the prose matches the code except the WBS's stale `--auto-confirm`. The real debt is concurrency and error handling (`handle()` has no catch-all, session start isn't atomic against timeline broadcasts, the client's `reconnect` shares reader state). None breaks today's tests, but WP4–WP8 will lean on this oracle, so they would surface as phone-side-looking flakes; each fix is a few lines and worth doing before WP4 depends on it.

### If you disagree
Operator: dismiss any finding by editing this section and marking the line `[DISMISSED]` before `feature-finalize` archives the WIP.

## Test Triage — test-fake-claudesk.sh: "pairing: once the code is spent, an unpinned phone is refused at the handshake"
Classification: Obsolete test ordering — the test is still correct, but the codify case added just before it (restart p1 without --pair) moved p1 to a new port while `pclient` reads the port from p1's old `payload.uri`, so the client failed to connect (exit 1) instead of reaching the stand-in.
Confidence: high
Evidence: `start()` assigns a fresh port on every start; the failing case is the first `pclient p1` after the new `start p1`.
Action: move the restart case to after the spent-code case (end of the p1 block), so the spent-code case runs against the pairing-mode server as before; no stand-in code changed.

## Retrospect
- **What changed in our understanding:** Claudesk's own spec (`../claudesk/.../companion-link.md` §D–§F) answered most of what the reply left open — the `type` envelope, the 64 KiB line limit, a wrong code closing with no `result`, ids resetting to `ws-1` per launch — so reading the sibling repo (read-only) removed a planned operator decision and two guesses. Python's `ssl` can't accept an arbitrary client certificate (no verify callback; `CERT_OPTIONAL` still fails), so pairing mode needed libssl's own hook through `ctypes`, and macOS loads two libssl images (system LibreSSL and Homebrew OpenSSL), so the hook has to pick the one by version.
- **Assumptions that held:** fixing WP1's driver findings first (3.0) was cheap and caught all 8 by regression cases that fail on the old code; a Python stand-in on 127.0.0.1 could verify the whole protocol surface with no phone and no Mac input; CoreImage covers both QR render and decode with nothing installed.
- **Assumptions that were wrong:** "every id is new after a restart" (Claudesk resets to `ws-1`, so the faithful test is "a kept id names another workspace"); the test client's first draft dropped messages of other types while waiting and kept the connect timeout on its reader; a pairing client sees a TLS refusal on its first read, not at the handshake; the stand-in leaked a home-dir path through an uncaught thread traceback (verify-self caught it); the confirm was planned as "one keypress" and shipped as a line (operator accepted).
- **Approach delta:** 3 phases as planned, plus two in-place verify-self fixes (thread hang-up crash, qr.png mode) with fresh-runner re-verification; the restart and request-log outcomes revised at build with reasons; WBS 7.1a (short-reply measurement) added mid-feature at the operator's request; a direct message to the Claudesk session (before the plan) settled `hello.lan` and request order.

**Feature complete:** Requester = operator — closure notice for self-record. M5 WP3 has shipped: `probes/m5wp3/fake-claudesk.py` is a stand-in Claudesk that speaks protocol v1 as Claudesk adopted it and pairs the way Claudesk will, so WP4–WP8 can be verified on the phone with no Claudesk build and no Mac input. See its header for usage; `bash probes/m5wp3/test-fake-claudesk.sh` (92 cases, in the guard suite) shows it working.
