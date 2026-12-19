---
drive_mode: autopilot
---

# Feature: M5 WP4 — Link core (`LinkProtocol`, `LinkKey`, `LinkHub`, both legs, permissions)

**Workflow:** feature
**State:** verify-codify (phase 2 complete)
**Created:** 2026-12-19
**WBS:** `workflow-system/product/wbs.md` → WP4 (tasks 4.1–4.6). Design: `arch.md` → "Milestone 5 design detail" (D2, Pairing, Protocol v1 as adopted by Claudesk M21, Phone side). Protocol reference: `../claudesk/workflow-system/product/arch/companion-link.md` §D–§F (read-only).

## Problem Statement

Companion's Claudesk keys, live tiles and link dictation (WP5–WP8) all need one thing first: a **paired, mutually authenticated TLS 1.3 link** from the phone to Claudesk, over the tailnet leg always and the direct Wi-Fi leg when Claudesk has reported a Wi-Fi address. WP4 builds that core and nothing above it: the pure protocol (`LinkProtocol`: every v1 message, `req_id` matching, the error object, the limits, the version check, the hold on `keys` after a `timeout`), the Keystore client key with pinned trust (`LinkKey`), and the process-wide `LinkHub` (both legs raced, the first `hello` wins, reconnect with backoff while the UI is in front, ping/pong, the shared 10-minute idle stop, network callbacks, `Refused(protocol | pair_again)`), plus the M5 permissions with the manifest guard's allow-list, and the link's line on the connection strip. Pairing is WP5, so pins are seeded by a debug-only extra here. It is verified entirely against the WP3 stand-in (`probes/m5wp3/fake-claudesk.py`) on the Mac's tailnet and LAN addresses, with no Claudesk build, no Mac focus and no typing on the Mac. The stand-in is the oracle, so its two MAJOR review findings (a reader thread that dies on a malformed request; `workspaces`/`status` able to precede `hello`) are fixed first, and it gains a second listener so the two-leg race can be tested against one server key, as Claudesk will run it.

Problem statement unchanged (2026-12-19, F9 from Phase 2 verify-auto) — an API-level slip in one call (`URLDecoder.decode(String, Charset)` is API 33), not a change in what the phase needs.

**3rd-party dependency check:** Tailscale (phone + Mac) and the Android 17 local-network permission were probed in WP1 (✅ `probes.md` §M5 WP1). Claudesk's listener is external but specified (M21 reply) and stood in for by WP3 (✅). No unprobed dependency. **New library:** `kotlinx-serialization-json` + the Kotlin serialization compiler plugin (CLAUDE.md's stack names `kotlinx.serialization`; versions pinned in the catalog at Phase 2; the plugin's version is the Kotlin version).

**Decisions taken at plan time (the WBS left them open; each is an Alignment question where it first becomes visible):**
- **D-a, the Wi-Fi address cache (WBS 4.3 "decided at WP4's plan"): one cached value, not per network.** Any `hello.lan` replaces it, and the pairing QR's `lan=` seeds it; a `hello` *without* `lan` keeps it (until Claudesk ships its Wi-Fi listener, `hello` never carries `lan`, so clearing on absence would kill the leg). A stale address costs one failed parallel attempt; the tailnet leg is unaffected. Per-network keying would need the phone's network identity (the SSID needs location) for little gain.
- **D-b, not paired:** with no pins stored, `LinkHub` never connects and the strip reads `Claudesk link: not paired` (a variant of Off).
- **D-c, the local-network ask:** no surprise system dialog. When a Wi-Fi-leg attempt is due (an address is cached) and `ACCESS_LOCAL_NETWORK` isn't granted, the Wi-Fi leg is skipped, the tailnet leg proceeds, and the strip offers **Allow** with one line: `Direct Wi-Fi to Claudesk needs local network access` (the M2 Bluetooth-permission pattern). A Wi-Fi-leg timeout with the grant missing reads "permission needed", never "Claudesk down".
- **D-d, refusals don't loop:** `Refused(protocol)` and `Refused(pair_again)` stop retrying until the network changes, the UI comes back, or the pins change. Network failures retry with backoff 1, 2, 4, 8, 16, 30 s (cap), reset by a network change or the UI's return.
- **D-e, the winner:** the first leg whose **`hello` line arrives** wins (in TLS 1.3 only the first read proves Claudesk accepted the client certificate, WP1). The loser is closed at once. Connect + handshake timeout 5 s a leg (WP1: an already-up Tailscale goes direct after one 5 s timeout).
- **D-f, pins storage:** the pins (`ts` host:port, `lan` host:port, Claudesk's `fp`, the last `identity`) live in DataStore next to the HID settings (app-private, never backed up); the client key is Keystore alias `companion-link`. `workspace_id`s are never stored.
- **D-g, the debug seed:** until WP5, `--es linkSeed <QR-form URI>` (debug only) stores the pins from the stand-in's `payload.uri` as if pairing had finished, and `--ez linkExportCert true` writes the client certificate's PEM (public only) to `files/link/client.pem` for the stand-in's pins dir. A pure `PairPayload` parser (version, fields, expiry not checked for a seed) is built here and reused by WP5's `PairingFlow`.
- **D-h, a debug request path that can't touch the real Mac:** `--es linkRequest <kind>` (debug only) sends one request (e.g. `activate`, an over-limit `keys`, a malformed `picker`) and logs the `result` code, **refused unless `hello.claudesk_version` ends in `-stand-in`**, so it can never act on a real Claudesk.

## Work Tree

- [x] Phase 1: Stand-in robustness pass (WP3 review) + a second listener
  **Observable outcomes:**
  - CLI: `bash probes/m5wp3/test-fake-claudesk.sh` exits 0, with new cases passing: (a) `{"type":"picker","req_id":…,"action":[]}` and `"action":{}` → `result ok:false code=bad_request` within 1 s and the connection stays open (a following `ping` gets `pong`); (b) a forced exception inside a handler → `code=internal`, the log line names the exception type only, no path; (c) 50 connects while a fast fixture timeline broadcasts → on every connection the first line is `hello`, then `workspaces`, then `focus`, never a `status`/`workspaces` first; (d) `--bind A --bind B` (two named addresses, one server key, one `server.sha256`) → a pinned client handshakes on both, `requests.jsonl` lines carry `listener=1|2`; a wildcard or empty value in either `--bind` exits 2; (e) a main-thread failure (bad fixture key) prints no path (`sys.excepthook`); (f) `start()` fails with "server never became ready" when the port is taken.
  - CLI: `link-client.py reconnect` on a live connection: the old reader can't mark the new connection closed (self-test case).
  - CLI: `grep -nE '\| *head' probes/m5wp3/test-fake-claudesk.sh probes/m5wp1/test-drive-link.sh` prints nothing.
  - CLI: `bash probes/test-check-probes.sh` passes (≈ 430 s, registry timeout).
  **Alignment questions:**
  - none
  - [x] P1.1 `handle()`: a catch-all answering `internal` (type-only log) + `isinstance(action, str)` on `picker.action` → `bad_request` (MAJOR, SURFACE-2026-12-18-QUALITY-PICKER-NONHASHABLE-KILLS-READER)  <!-- status: done -->
  - [x] P1.2 Atomic session start: add the connection and send `hello`+`workspaces`+`focus` under `conn.wlock` with the snapshot built under `world.lock`, so no broadcast can precede `hello` (MAJOR, SURFACE-2026-12-18-QUALITY-SESSION-START-RACES-BROADCAST)  <!-- status: done -->
  - [x] P1.3 MINORs: `sys.excepthook`; per-connection reader state in `link-client.py`; the ctypes docstring says "refuses or crashes"; the two `head` pipes → `sed -n`/`grep -m1`; `start()` fails loudly and retries one other port  <!-- status: done -->
  - [x] P1.4 A repeatable `--bind` (at most 2, each one named address, the same refusals), one key and pin set for both, a `listener=N` field in the request log; header usage updated  <!-- status: done -->
  - [x] P1.5 Self-test cases for P1.1–P1.4  <!-- status: done -->
  - [x] verify-auto  <!-- status: done 2026-12-19 -->
    — evidence: `python3 -m py_compile probes/m5wp3/fake-claudesk.py probes/m5wp3/link-client.py` → 0
    — evidence: `bash -n` on `test-fake-claudesk.sh` + `test-drive-link.sh` → 0
    — evidence: `shellcheck` → no new findings vs HEAD (test-drive-link: the same 13 pre-existing SC2319; test-fake-claudesk: SC2030/2031 from the deliberate `start()` subshell, now disabled with a reason; 1 SC1091 + 2 SC2012 info pre-existing)
    — evidence: `bash scripts/check-adb-input-safety.sh` → 0, `OK`; `bash probes/check-probes.sh` → 0, `checked 9 runtime names … OK`
    — evidence (build, targeted): `bash probes/m5wp3/test-fake-claudesk.sh` → 0, `107 passed, 0 failed` (45 s); `bash probes/m5wp1/test-drive-link.sh` → 0, `34 passed, 0 failed`; the new section-12 cases fail against HEAD's stand-in (picker, crash→internal, hello-first 32/50, two listeners, excepthook)
  - [x] verify-self  <!-- status: done 2026-12-19 (runner subagent, 4/4 PASS) -->
    - [x] test-fake-claudesk.sh (a)–(f) — evidence: `bash probes/m5wp3/test-fake-claudesk.sh` → 0, `107 passed, 0 failed` (37 s). (a) driven literally too: port 29558, two bad pickers → `bad_request` at 0.023 s, a phone `ping` → `pong` at 0.024 s, a server `ping` and `activate ok=true` at 1.04 s on the same connection. (d) also `--bind 127.0.0.1 --bind ''` and `--bind '' --bind 127.0.0.1` → exit 2, nothing listening. (f) as built: a taken port is retried once on another port (ready, rc 0); "server never became ready" (rc 1) only when that fails too
    - [x] link-client reconnect — evidence: self-test `ok - link-client: reconnect on a live connection keeps the new one open (per-connection reader state)`
    - [x] no `| head` — evidence: `grep -nE '\| *head' …` → no output, rc 1
    - [x] guard suite — evidence: `bash probes/test-check-probes.sh` → 0, `96 passed, 0 failed`, 439 s (auto-backgrounded at 180 s, waited, one copy)
    - note (cosmetic, not a failure): the self-test prints a bash `Terminated: 15` job notice when it kills its own port-holding helper
  - [x] verify-human  <!-- status: done 2026-12-19 --> — zero admissible leaves (F11)
  - [x] verify-codify  <!-- status: done 2026-12-19 -->
    Test scope: nearby — long suite (runtimes.md `bash probes/test-check-probes.sh` Last 439 s ≥ 300 s); verify-self ran the full suite this phase (96/96)
    — codified: the cases verify-self drove by hand (an empty value in either `--bind` position → exit 2; `ping` → `pong` after the malformed pickers); the self-test's helper kills now `wait` silently (no `Terminated: 15`). No integration boundary beyond the stand-in's own CLI, which the self-test drives end to end (`fake-claudesk.py --bind … --bind …`).
    — evidence: `bash probes/m5wp3/test-fake-claudesk.sh` → 0, `109 passed, 0 failed`; `bash probes/m5wp1/test-drive-link.sh` → `34 passed, 0 failed`; `shellcheck` → 1 SC1091 + 2 SC2012 (info, pre-existing); input-safety `OK`; `check-probes.sh` `OK`
    — resolves at finalize (CHANGELOG + delete): the 7 WP3 findings (SURFACE-2026-12-18-QUALITY-PICKER-NONHASHABLE-KILLS-READER, -SESSION-START-RACES-BROADCAST, -LINK-CLIENT-RECONNECT-SHARES-READER-STATE, -MAIN-THREAD-TRACEBACK-PATH, -CTYPES-PTR-MAY-CRASH, -TEST-PIPES-INTO-HEAD, -TEST-START-SILENT-ON-NO-READY)

- [x] Phase 2: `LinkProtocol` and the link's pure policies (4.1)
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — WP5–WP8 all sit on the protocol core
  - Requirements unchanged: yes — arch's adopted protocol v1 table is unchanged since the plan (2026-12-19)
  - Solution still feasible: yes — kotlinx-serialization-json 1.13.0 is built against Kotlin 2.4.10 (compatible with our 2.4.21)
  - No superior alternative discovered: yes — org.json isn't usable in JVM unit tests (Android stub), so kotlinx stays
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `zsh -lc './gradlew testDebugUnitTest --tests "com.claudesk.companion.link.*"'` exits 0, covering:
    - decode of every C→P message (`hello`, `workspaces`, `status`, `focus`, `result` ok and each error `code`, `ping`, `pong`) from fixture lines captured from the stand-in (`app/src/test/resources/link/*.jsonl`), with unknown fields and an unknown `type` ignored (not an error);
    - encode of every P→C request with snake_case fields exactly as the arch table (`focus_workspace`, `deliver_text`, `send_prompt`, `run_command`, `scroll`, `keys`, `activate`, `new_workspace`, `picker`, `unpair`, `ping`, `pong`), byte-compared to golden lines;
    - limits refused locally before sending: 65 `keys` entries, a 9-character token, `deliver_text` of 16 385 UTF-8 bytes (a 中文 string of 5 462 characters), `scroll` clamped to ±500;
    - `req_id` matching: out-of-order results, a result for an unknown id ignored, a request timing out (fake clock);
    - `hello.protocol != 1` → `Refused(protocol)`;
    - after a `timeout` error for workspace W, `keys` to W are held until a `deliver_text` to W succeeds or the next `workspaces` snapshot arrives; other workspaces unaffected;
    - `PairPayload.parse` on the stand-in's `payload.uri` form (with and without `lan`, wrong `v`, missing `fp`, non-hex `fp`);
    - `LegRace` (the first `hello` wins, the loser is closed) and `Backoff` (1, 2, 4, 8, 16, 30, 30… s; reset).
  - CLI: `./scripts/verify-auto.sh` exits 0 (ktlint, lint, unit tests, assemble, the manifest guard unchanged: no `INTERNET` yet).
  **Alignment questions:**
  - none
  - [x] P2.1 Add `kotlinx-serialization-json` + the serialization plugin to the catalog (exact pins) and `app`  <!-- status: done -->
  - [x] P2.2 `link/LinkProtocol.kt`: the message model (sealed, `type` discriminator, `ignoreUnknownKeys`), encode/decode, the version check, the limits, `LinkError {code, message}`  <!-- status: done -->
  - [x] P2.3 `link/Requests.kt`: `req_id` allocation and matching with a timeout (pure, clock injected); the per-workspace `keys` hold after `timeout`  <!-- status: done -->
  - [x] P2.4 `link/PairPayload.kt` (pure QR-URI parser, D-g), `link/LegRace.kt`, `link/Backoff.kt`, `link/LinkState.kt` (`NotPaired`/`Off`/`Connecting`/`Up(leg)`/`Refused(reason)`)  <!-- status: done -->
  - [x] P2.5 Fixture lines captured from the Phase 1 stand-in with `link-client.py`, and the unit tests above  <!-- status: done -->
  - [x] verify-auto  <!-- status: done 2026-12-19 (second run, after F9) -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0, `verify-auto: OK` (ktlintCheck, lintDebug with warnings as errors, testDebugUnitTest, assembleDebug; merged-manifest guard `checked 8 requested permission(s) … OK`, so kotlinx-serialization adds no permission; input-safety pins OK)
    — evidence: link unit tests 48/48 (LinkProtocolTest 20, PairPayloadTest 6, RequestsTest 6, KeyHoldTest 6, LegRaceTest 6, HostPortTest 2, BackoffTest 2)
    — evidence (build): a mutant encoder (type/req_id order) + token limit 9 fails 4 LinkProtocolTest cases
    — FAILED (F9, code bug): `zsh -lc './scripts/verify-auto.sh'` → 1: lintDebug `PairPayload.kt:86: Error: Call requires API level 33 … java.net.URLDecoder#decode [NewApi]` (the `Charset` overload is API 33; minSdk 31). Fix: the `String` charset-name overload (API 1). ktlint and the 47 link unit tests passed in build.
    — fixed in build (2026-12-19): the charset-name overload; also `parse` now returns `Invalid(NotAPairingCode)` on a broken %-escape instead of throwing (new test). `verify-auto.sh` → 0, `verify-auto: OK`; link tests 48/48.
  - [x] verify-self  <!-- status: done 2026-12-19 (runner subagent, 2/2 PASS) -->
    - [x] link unit tests — evidence: `zsh -lc './gradlew testDebugUnitTest --tests "com.claudesk.companion.link.*"'` → 0; JUnit XML 7 suites / 48 cases, 0 failures; each outcome bullet mapped to named passing cases (decode from the 24 captured lines, unknown fields/type, every error code; golden encode of 11 requests; limits 65 keys / 9-char token / 中×5 462 = 16 386 B / scroll ±500 clamped; req_id order/unknown/timeout on a fake clock; protocol 2/0 refused; the keys hold; PairPayload forms; LegRace + Backoff). Ping/pong are heartbeat constants (`PING_LINE`/`PONG_LINE`), decoded in a test; no golden line for them
    - [x] independent cross-check — evidence: all 11 golden request lines sent byte for byte to a fault-free stand-in → 11× `ok:true` (r2 `text_bytes=13`, r6 `lines=-500, clamped=false`, r15 → `conn closed reason=unpaired`); the stand-in's byte counts match `wc -c` of each line; a raw `{"type":"ping"}` → `{"type":"pong"}`, a raw pong taken silently; the stand-in's `--pair` `payload.uri` (mode 600) has the tests' form (v, ts, [lan], fp 64 lowercase hex, code 26 Crockford, trailing newline)
    - [x] gate — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0, `verify-auto: OK`; merged debug manifest 8 permissions, no INTERNET; `scripts/` unchanged
    - note: `LinkProtocol.check` and `KeyHold` are pure decisions here; LinkHub (Phase 4) is the first caller on a real send path
  - [x] verify-human  <!-- status: done 2026-12-19 --> — zero admissible leaves (F11)
  - [x] verify-codify  <!-- status: done 2026-12-19 -->
    Test scope: nearby — long suite (runtimes.md `bash probes/test-check-probes.sh` Last 439 s ≥ 300 s): the link unit tests + the gate + the stand-in self-test (it now carries this phase's oracle check)
    — codified: `PING_LINE`/`PONG_LINE` pinned byte for byte (LinkProtocolTest 21); `test-fake-claudesk.sh` §13 replays the app's golden request file to a fresh stand-in and expects every line `ok:true`, so the app's golden lines and the oracle can't drift apart (a mutant `"action":"sideways"` line fails it: 10/11). No integration boundary — phase adds isolated new artifacts only (`link/` has no caller yet).
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → 0, `verify-auto: OK`; `bash probes/m5wp3/test-fake-claudesk.sh` → 0, `110 passed, 0 failed`; shellcheck unchanged (1 SC1091 + 2 SC2012 info)

- [ ] Phase 3: Permissions, `LinkKey`, pins and one tailnet connection (4.2, 4.4)  <!-- status: NOT-STARTED; depends on Phase 2 -->
  **Observable outcomes:**
  - CLI: `zsh -lc './gradlew assembleDebug' && scripts/check-manifest-permissions.sh` → OK; `aapt2 dump permissions` of the debug APK lists `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_LOCAL_NETWORK` and nothing else new.
  - CLI: `bash scripts/test-check-manifest-permissions.sh` exits 0 with the flipped cases: `INTERNET` (and its sdk-23 form) passes; `CAMERA` fails, including a `CAMERA` line early in a > 64 KB dump (CLAUDE.md's negated-pin rule).
  - CLI: the probe build type is gone: `zsh -lc './gradlew tasks --all'` lists no `assembleProbe`; `app/src/probe/` doesn't exist; `build.gradle.kts` has no `probeImplementation`.
  - CLI (state-changing, dev phone): `adb uninstall com.claudesk.companion.probe` (the WP1 probe app, with its own `INTERNET` and keys) succeeds or reports not installed.
  - CLI (state-changing, dev phone, debug app): `am start … --ez linkExportCert true` → logcat `link: key level=strongbox gen_ms=N` (first run) and `link: cert exported`; `adb exec-out run-as com.claudesk.companion.debug cat files/link/client.pem` is a P-256 certificate (`openssl x509 -noout -text` shows `prime256v1`), and the key reports `setUnlockedDeviceRequired` (`link: key unlocked_required=true`).
  - CLI (state-changing, Mac run dir only): the stand-in on the Mac's tailnet address with that PEM in its pins dir; `am start … --es linkSeed "$(cat <run>/payload.uri)"` then the app in front → logcat `link: state=up leg=tailnet ms=N`, `link: hello protocol=1 identity=dev lan=no`, `link: workspaces n=N`, `link: focus panel=…`; the stand-in's `requests.jsonl` shows the connection. No address, `.local` name or fingerprint in the run's logcat (`lib-link-hygiene.sh`'s `link_hygiene`).
  - CLI: `./scripts/verify-auto.sh` exits 0.
  **Alignment questions:**
  - none
  - [ ] P3.1 Manifest: `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_LOCAL_NETWORK`; `check-manifest-permissions.sh` allow-list + an explicit `CAMERA` refusal (and drop the "INTERNET always fails" branch); its self-test flipped and extended  <!-- status: NOT-STARTED -->
  - [ ] P3.2 Remove the `probe` build type, `app/src/probe/` and the `probeImplementation` line (keep the code-scanner catalog entry for WP5); note in `probes/m5wp1/drive-link.sh`'s header that its app is gone (recover with `git checkout ee2f77c -- app/src/probe`); close the two WP1 MINOR findings at finalize  <!-- status: NOT-STARTED -->
  - [ ] P3.3 `link/LinkKey.kt`: Keystore EC P-256 sign key, StrongBox with a TEE fallback only when StrongBox generation fails (the level logged), `setUnlockedDeviceRequired(true)`, its self-signed certificate; the `X509ExtendedKeyManager` and the exact-SHA-256 `TrustManager` (carried from WP1's `PinnedTls`)  <!-- status: NOT-STARTED -->
  - [ ] P3.4 `link/LinkStore.kt` (D-f) on DataStore: pins + the cached Wi-Fi address (D-a)  <!-- status: NOT-STARTED -->
  - [ ] P3.5 A minimal `LinkHub.connectOnce(leg)` on the tailnet leg: socket (5 s), TLS 1.3, read `hello`, reader thread, decode, log counts only  <!-- status: NOT-STARTED -->
  - [ ] P3.6 Debug extras (src/debug, D-g): `linkSeed`, `linkExportCert`, `linkForget` (clears pins + key); release twin no-ops  <!-- status: NOT-STARTED -->
  - [ ] P3.7 Driver `probes/m5wp4/drive-link.sh seed|tailnet` (starts the stand-in on the tailnet address in a gitignored run dir, exports and pins the phone's cert, seeds, asserts on `adb logcat -d`, runs `link_hygiene`); it never binds `0.0.0.0` and never uses 47823/47824  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

- [ ] Phase 4: `LinkHub` — both legs, lifecycle, health, refusals (4.3, 4.6)  <!-- status: NOT-STARTED; depends on Phase 3 -->
  **Observable outcomes:** (each a `probes/m5wp4/drive-link.sh <mode>` run against the stand-in, asserting on `adb logcat -d -s 'Companion:*'` and the stand-in's `requests.jsonl`; every run ends with `link_hygiene` clean)
  - CLI `wifi`: stand-in on the LAN address only, pins seeded with a dead tailnet port and the LAN `lan=` → `link: state=up leg=wifi`.
  - CLI `both`: stand-in with `--bind <tailnet> --bind <lan>` → exactly one `state=up leg=…`; the stand-in's log shows the other listener's connection closed within 1 s of the winner's `hello`.
  - CLI `lan-learn`: seeded without `lan`, stand-in started with `--lan <LAN host:port>` on the tailnet leg → `link: hello … lan=yes`; after a forced reconnect both legs are tried (`link: legs tried=2`) (D-a).
  - CLI `drop`: `--fault drop-after=3` → `link: drop reason=closed` then `state=connecting` then `state=up` again within the backoff (≤ 2 s for the first retry); logged `backoff_ms=` values follow 1000, 2000, 4000… across repeated drops.
  - CLI `silent`: `--fault no-pong` → `link: drop reason=silent` 25 s (± 3 s) after the last line received, then a reconnect.
  - CLI `pong`: the stand-in's `ping` gets a `pong` (the stand-in logs `pong` from the phone), and the phone's `ping` every 10 s is logged by the stand-in.
  - CLI `version`: `--fault version=2` → `link: state=refused reason=protocol`, and no further connect attempts for 60 s (stand-in log shows one connection) (D-d).
  - CLI `pair-again`: `--fault rotate-key` → `link: state=refused reason=pair_again`; and with the phone's PEM removed from the stand-in's pins dir → also `reason=pair_again`, never a network-error state (D-d).
  - CLI `request` (debug, D-h): `--es linkRequest keys-over-limit` → `link: request refused locally reason=too_large` and nothing in `requests.jsonl`; `linkRequest picker-bad` → `link: result code=bad_request`; `linkRequest activate` → `link: result ok=true` and `activate` in `requests.jsonl`; with a stand-in reporting any other `claudesk_version`, the extra is refused (`link: request refused (not the stand-in)`).
  - CLI `idle` (state-changing, dev phone): `--ei idleStopSec 20`, the app sent to the background (`am start` of the launcher home via `input keyevent HOME` is forbidden by the input-safety pins, so the driver uses `am start -a android.intent.action.MAIN -c android.intent.category.HOME`) → `link: idle stop` ~20 s later and the stand-in logs the close; back in front → `state=up` again.
  - CLI `restart`: a fixture `restart` → the phone reconnects and logs `workspaces n=` with ids renumbered; no old `workspace_id` is kept (unit-tested in P4; the device run asserts the reconnect).
  - CLI: `./scripts/verify-auto.sh` exits 0.
  **Alignment questions:**
  - none
  - [ ] P4.1 `LinkHub`: two legs started together (tailnet + cached Wi-Fi when granted), `LegRace`, the loser closed; `state: StateFlow<LinkState>`; a single writer thread for outgoing lines; the reader loop; `requests` from Phase 2  <!-- status: NOT-STARTED -->
  - [ ] P4.2 Health: answer `ping` with `pong`, send `ping` every 10 s, a leg with no line for 25 s is down  <!-- status: NOT-STARTED -->
  - [ ] P4.3 Lifecycle: start when the UI is in front and pins exist; reconnect with `Backoff` while in front; idle stop shared with HID (the same `IdleStopPolicy` limit and the `idleStopSec` debug override); `ConnectivityManager.registerDefaultNetworkCallback` (a change resets the backoff and reconnects; while `Up`, an immediate `ping` with a 5 s deadline); no state replayed on activity recreate (the WP1 `LinkProbeActivity` lesson)  <!-- status: NOT-STARTED -->
  - [ ] P4.4 Refusals: `CertificateException` from the pin, or the server's certificate alert on the first read → `Refused(pair_again)`; `hello.protocol` mismatch → `Refused(protocol)`; neither retries (D-d)  <!-- status: NOT-STARTED -->
  - [ ] P4.5 The snapshot: the latest `workspaces`/`status`/`focus` held as a `ClaudeskView` flow for WP6 (counts logged only), cleared on every disconnect; `hello.lan` → `LinkStore` (D-a)  <!-- status: NOT-STARTED -->
  - [ ] P4.6 Debug `linkRequest` (D-h) and `linkOff` (stops the link like `hidDisconnect`)  <!-- status: NOT-STARTED -->
  - [ ] P4.7 Driver modes `wifi|both|lan-learn|drop|silent|pong|version|pair-again|request|idle|restart|all`  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

- [ ] Phase 5: The link on the connection strip + the local-network ask (4.5, rest of 4.4) + docs  <!-- status: NOT-STARTED; depends on Phase 4 -->
  **Observable outcomes:**
  - CLI: unit tests for the strip's link line (pure `linkView`): `Up(tailnet)` → `Link: tailnet`; `Up(wifi)` → `Link: Wi-Fi`; `Off`/`Connecting` → `Claudesk link: off` / `Claudesk link: connecting…`; `NotPaired` → `Claudesk link: not paired`; `Refused(protocol)` → `Link refused: Claudesk speaks another protocol version`; `Refused(pair_again)` → `Link refused: pair again`; the Wi-Fi grant missing with a cached address → notice `Direct Wi-Fi to Claudesk needs local network access` + action Allow; `identity=dev` appends ` (dev build)`.
  - CLI (dev phone, app in front): `uiautomator dump` shows the HID line and the link line together on the Keyboard & mouse and Companion screens, for each of: stand-in up (`Link: tailnet`), stand-in stopped (`Claudesk link: off`), `rotate-key` (`Link refused: pair again`), pins cleared (`Claudesk link: not paired`).
  - CLI (state-changing, dev phone): `pm revoke com.claudesk.companion.debug android.permission.ACCESS_LOCAL_NETWORK` with a cached Wi-Fi address → the strip shows the notice and **Allow**, logcat `link: wifi leg skipped reason=permission`, and the tailnet leg still comes up; `pm grant …` then a reconnect → `legs tried=2`. The driver never taps the system dialog.
  - CLI: `scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Claudesk link"` passes on both modes; a screenshot of the strip shows no clipping (memory `uiautomator-blank-dumps-and-clipping`).
  - CLI: `./scripts/verify-auto.sh` exits 0; `bash probes/test-check-probes.sh` exits 0 after the doc rewording (CLAUDE.md's `INTERNET` line, arch's permission paragraph).
  **Alignment questions:**
  - D-b + the strip wording in action (screenshots of the four states beside the HID line): is a second line on the strip what you want, and do the words read right?
  - D-c in action (decision): the Wi-Fi leg waits for an **Allow** on the strip instead of a system dialog appearing on its own the first time. Still what you want?
  - D-a in action (decision): one remembered Wi-Fi address, replaced whenever Claudesk reports a new one, never cleared by a `hello` without one. OK?
  - [ ] P5.1 `ui/LinkView.kt` (pure) + the strip's second line, beside the HID state; Companion keys' disabled state is WP6's  <!-- status: NOT-STARTED -->
  - [ ] P5.2 The Allow action → `ActivityResultContracts.RequestPermission(ACCESS_LOCAL_NETWORK)`; a denial keeps the notice; record whether the grant came with the Nearby devices group (BLUETOOTH_CONNECT already granted) in `probes.md`  <!-- status: NOT-STARTED -->
  - [ ] P5.3 Driver mode `strip` (dumps per state, `testTag`s per memory `uiautomator-no-state-description-use-testtag`) + `local-network`  <!-- status: NOT-STARTED -->
  - [ ] P5.4 Docs: CLAUDE.md (`INTERNET` no longer forbidden, the M5 allow-list, `link/` package now built, the WP4 tools and debug extras), arch (permissions paragraph, D-a/D-c/D-d/D-e), WBS WP4 marked; `bash probes/test-check-probes.sh`  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

## Current Node
- **Path:** Feature > Phase 3 > P3.1
- **Active scope:** P3.1 (manifest permissions + the guard's allow-list), after the Phase 3 relevance check
- **Blocked:** none
- **Unvisited:** Phase 4 → Phase 5
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
