---
drive_mode: autopilot
---

# Feature: M2 WP3 — HidService: registration, pairing, wake on demand

**Workflow:** feature
**State:** finalize (Completed 2026-12-11)
**Completed:** 2026-12-11 (ship commit 9742d4e)
**Created:** 2026-12-11
**Entry:** spec (complex feature)
**Source:** `workflow-system/product/wbs.md` → WP3 (tasks 3.1–3.7); design in `arch.md` → "Milestone 2 design detail" → HidService / Report descriptor / UI shell.

## Problem Statement

The app has a shell, a mode switcher, a placeholder "Not connected" strip and the WP2 soft-keyboard bridge, but nothing that talks Bluetooth. Every later M2 work package (WP4 keyboard, WP5 trackpoint, WP6 soak) and M3/M4 (unlock key, companion keys) needs one long-lived owner of the HID link that:

- registers the phone as a Bluetooth keyboard + mouse with our own descriptor;
- pairs with the Mac (Mac-initiated, as M1 WP1 proved) and remembers which Mac it is;
- wakes the on-demand link (it idles off; ~1 s wake, M1) when input arrives, without losing that first input and without ever delivering it stale;
- sends every report through one serialized thread, so a modifier can never leak between chords and a late key-up can never auto-repeat (WP1 saw `11111111111` / `ttest`);
- logs each wake as the instrument for WP6's soak;
- holds nothing registered once it stops.

WP3 builds that service and proves it end to end with debug buttons, before the real keyboard (WP4) exists.


**Back-loop re-check (F9b, 2026-12-11):** Problem statement unchanged: the service still has to own the link and remember the Mac. What shifted is how "remember the already bonded Mac" can work. The Mac doesn't connect to a newly registered HID app by itself (it lists the phone as paired, "Not Connected", for 4.5 min), so waiting for its connection never adopts it. The stack does report the bonded host as the "plugged" device when the app registers, so adoption takes that host (Computer class only) when nothing is stored.

**Back-loop re-check (F9b, Phase 2, 2026-12-11):** Problem statement unchanged. The service's lifecycle, its notices and the strip are still what Phase 2 delivers. The failures were implementation bugs (UI visibility as a flag instead of a count; a duplicate proxy request) and a guard false positive (a modal sheet's scrim), not a change in what's needed.

[Updated 2026-12-11: block, don't buffer] Phase 2 verify-human showed that keys flushed at Bluetooth CONNECTED reach the Mac only partly: the Mac drops the first reports right after a connection. The operator directed that input be blocked while connecting (prior `visible-block-over-silent-buffer`). The problem now includes knowing when the Mac is **ready** for keys, and connecting proactively while the UI is in front, so the link is ready before the operator types. Wake-on-demand buffering is replaced.

**Back-loop re-check (F12, Phase 3, 2026-12-11):** Problem statement unchanged. The operator added a rule: destructive actions need a confirmation dialog. In this WP the only destructive action is Forget this Mac (Disconnect is undone by Connect; Pair a Mac already has Android's Allow/Deny prompt).

## User Stories

- As the operator, I want to pair the phone with my Mac once, from the Mac's Bluetooth settings, and then type immediately, so that setup is one step and WP1's "nothing arrives after pairing" gotcha never comes back.
- As the operator, I want the first key I press after the link has idled to arrive (about 1 s late), so that I never have to "wake" the keyboard by hand.
- As the operator, I want input that can't be delivered within 3 s to be thrown away with a visible notice and a Reconnect button, so that stale keystrokes never land in whatever window has focus on the Mac later.
- As the operator, I want a connection strip that always says whether the phone is registered, connecting or connected, and when the last wake failed, so that I know whether my keys are going anywhere.
- As the operator, I want "Disconnect" and "Forget this Mac", so that I can hand the Mac back to a real keyboard or re-pair cleanly.
- As the agent running WP6's soak, I want one logcat line per wake (`connected in N ms` / `failed after N ms (dropped k reports)`), so that failed wakes can be counted from a log.

## Acceptance Criteria

**3.1 `HidDescriptor` (pure, `hid/`)**
- AC1. Report 1 is the 8-byte boot keyboard report (modifier byte, reserved, 6 key slots), byte-identical to the M1 harness descriptor's keyboard collection.
- AC2. Report 2 is the mouse: 3 buttons, 8-bit relative X, Y, vertical wheel, plus **AC Pan** (Consumer page 0x0C, usage 0x0238, 8-bit relative) for horizontal scroll (5 data bytes).
- AC3. Pure report builders (`keyboardReport(mods, keys)`, `mouseReport(buttons, dx, dy, wheel, pan)`, clamping to ±127) and the descriptor bytes are pinned by byte-exact JVM unit tests. Any file copied from WearMouse keeps its Apache-2.0 notice; nothing is copied from GPL sources.

**3.2 `HidService` (foreground, `hid/`)**
- AC4. A foreground service of type `connectedDevice` (same type in the manifest and in `startForeground`), with an ongoing notification that carries a **Disconnect** action.
- AC5. One dedicated HID thread owns the profile proxy, `registerApp`, `connect`, `disconnect`, `unregisterApp` and every `sendReport`; the Bluetooth callbacks run on it (executor = that thread). Other threads only enqueue items and read `state: StateFlow<HidState>`.
- AC6. `HidState` is `Unregistered`, `Registered`, `Connecting`, `Connected(host)`, `Error(reason)`; reasons cover at least Bluetooth off, permission missing, and no HID device role (proxy bind timeout, as on the `<oneplus>`).
- AC7. Queue items are atomic: a **key** item (press + release), a **chord** item (modifiers down, key down, all up) and a **wait** item (sleep N ms on the HID thread, for later macros). The thread never yields between a press and its release. A **pointer** item sends one mouse report (API only in WP3; WP5 drives it).
- AC8. Reports are sent only to the remembered Mac (`pairedMac`) while it is connected. A connection from any other host outside an explicit pairing window is disconnected and logged (by device class, never name or address).

**3.3 Pairing**
- AC9. Runtime permissions: `BLUETOOTH_CONNECT` (and `POST_NOTIFICATIONS`) are asked for when the app starts; `BLUETOOTH_ADVERTISE` is asked for when the operator taps **Pair a Mac**. A denial shows as `Error(permission)` with a button that asks again; nothing crashes.
- AC10. **Pair a Mac** makes the phone discoverable (`ACTION_REQUEST_DISCOVERABLE`) and shows short instructions (Mac: System Settings → Bluetooth → Connect; confirm the code on both sides; choose ANSI if Keyboard Setup Assistant opens). The first Computer-class host that connects during that window becomes `pairedMac` in DataStore.
- AC11. A Mac already bonded from M1 (no `pairedMac` stored yet) is adopted the same way the first time it connects: no re-pair needed.
- AC12. **Forget this Mac** clears `pairedMac` and tells the operator to also remove the bond in Android Bluetooth settings and on the Mac (an app can't remove a bond through the public API).

**3.4 Wake on demand**
- AC13. Input enqueued while `pairedMac` is set but not connected triggers `connect(pairedMac)`; the input stays buffered in order and is flushed on `CONNECTED`. One automatic retry of `connect` happens inside the timeout.
- AC14. If the link isn't up within the **wake timeout (3 s, DataStore setting)**, the whole buffer is dropped and the strip shows "Not connected — input discarded" with a **Reconnect** button. Input enqueued with no `pairedMac` is dropped at once with "No Mac paired".
- AC15. Every wake logs exactly one line on tag `Companion`: `HID wake requested → connected in <N> ms` or `HID wake failed after <N> ms (dropped <k> reports)`. No log line from `hid/` carries a Bluetooth address, a device name or report contents.
- AC16. The wake/buffer/timeout/retry decisions live in a pure, clock-injected state machine with JVM unit tests (connect on first input, flush order, one retry, drop at timeout, no double connect, a connection that arrives after the drop flushes nothing).

**3.5 Lifecycle**
- AC17. The service starts with the app's UI (activity start) once `BLUETOOTH_CONNECT` is granted, and registers.
- AC18. When the UI has been gone for the **idle stop time (10 min, DataStore setting)**, the service unregisters, closes the proxy and stops; returning to the app before then cancels the countdown.
- AC19. **Disconnect** (strip or notification) unregisters and stops at once. It holds until the operator taps **Connect** or the app process is started fresh.
- AC20. After every stop path, `dumpsys bluetooth_manager` shows our app no longer registered (as WP4b's clean `unregistered` path).

**3.6 Connection strip**
- AC21. The bottom strip (replacing the placeholder) shows the live `HidState` in words, the last failed-wake notice with Reconnect, and opens a small Mac panel with Pair a Mac / Forget this Mac / Disconnect·Connect. It passes `scripts/check-ui-safe-area.sh`.

**3.7 Device check (Pixel 8a + the Mac)**
- AC22. Debug builds only: a **Type "hello"**, a **⌘⇧O** and a **⌘↵** button (labelled, so the adb guard can tap them). They call `HidService` directly; release builds don't have them.
- AC23. Pair from scratch (bond removed on both sides first), then tap Type "hello" straight away: `hello` arrives on the Mac on the first try.
- AC24. `ioreg -r -c IOHIDDevice`, captured while the phone sends, shows one Bluetooth-transport device with usage pairs (1,6) keyboard and (1,2) mouse.
- AC25. After 2+ min idle (link not connected), one tap wakes the link and the input arrives; logcat shows a `connected in N ms` wake line.
- AC26. In `../claudesk-scratch`, the phone's ⌘⇧O opens Claudesk's Prompt panel and ⌘↵ sends the draft (the first phone-side Claudesk chords, carried over from M1 WP1.3).
- AC27. `./scripts/verify-auto.sh` is green: the merged manifest requests only permissions on the allowlist (adds `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `POST_NOTIFICATIONS`; no `INTERNET`, no `BLUETOOTH_SCAN`, no location), including whatever DataStore brings.

## Out of Scope

- `KeyMapper`, `sendText(text): TypeResult` and the Option-sequence table: **WP4**. WP3's debug "hello" is a fixed list of key items, not a text mapper.
- Wiring the WP2 `InputConnection` bridge to `HidService`, and removing its typed-text logging (backlog SURFACE-2026-12-09-M2-WP4-TYPED-TEXT-IN-LOGCAT): **WP4.2**.
- The modifier row, Launch Claudesk macro: WP4. Trackpoint UI and `TransferCurve`: WP5 (WP3 ships the mouse report and the pointer queue item only).
- The ~1 h soak and pointer-feel notes: **WP6** (WP3 only ships the wake log it counts).
- A settings screen: the wake timeout and idle stop time live in DataStore with defaults; a UI for them comes when a later WP needs a settings screen.
- Starting on boot or staying registered indefinitely; Companion Device Manager; `BLUETOOTH_SCAN`; removing bonds through hidden APIs.
- `ClaudeskActions` / `HidClaudeskActions` (M4). The debug chord buttons aren't companion UI.

## Technical Constraints

- **3rd-party probe check:** no 3rd-party service. The platform `BluetoothHidDevice` API is covered by completed probes: M1 WP1 (role, Mac-initiated pairing, FileVault, on-demand ~1 s wake), WP4b (our own `registerApp` works on the Pixel 8a; clean unregister).
- **Unproven on the Pixel from our code:** a phone-initiated `connect(pairedMac)` waking the idle link. WP1 saw it from the off-the-shelf app and WP4b only registered. The plan should put the first on-device connect early (Phase 1), so a surprise there redirects before the UI is built.
- Thread confinement, atomic items, wake buffering, 3 s timeout and the log format are fixed by arch (answers the WP4 quality finding about `HidProbe`'s missing confinement).
- Starting point: `HidProbe.kt` at tag `m1-probe-harness` (`git show m1-probe-harness:probes/harness/app/src/main/java/com/claudesk/companion/probe/HidProbe.kt`); WearMouse (Apache-2.0) only where useful, with the notice kept.
- API 34+ requires `BLUETOOTH_CONNECT` to be granted before `startForeground(…, FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)`.
- New dependency: `androidx.datastore:datastore-preferences` (exact pin in the version catalog); the permission guard checks it adds nothing.
- Logging: tag `Companion`; no addresses, names or report bytes (repo hygiene + the WP4 logcat concern).
- Every on-device script that taps the phone sources `scripts/lib-adb-guard.sh` and calls `guard` before each tap; no `input text`/`keyevent`.
- Claudesk checks run against `../claudesk-scratch` only.
- `[PRIOR: never-trade-mac-security-for-convenience]` agrees with sending only to `pairedMac` and with no Mac-side setting changes (rule 2: taken, higher confidence).
- `[PRIOR: input-device-first]` agrees with a one-line strip plus a small panel, rather than a status screen.

## Elicitation

**Asked:** none. The arch and WBS settled everything that is the operator's to decide and costly to reverse (thread model, wake buffering with a 3 s drop, Mac-initiated pairing, lifecycle shape, descriptor shape, code provenance).

**Assumed (each cheap to change; flag any that's wrong):**
1. Idle stop time defaults to **10 min** after the UI is gone (WBS example), stored in DataStore, no UI yet.
2. **AC Pan is included** in the mouse report (one descriptor entry; macOS handles it for common mice). Dropped in WP5 if the Mac misreads it.
3. HidService in WP3 takes **key/chord/wait/pointer items**, not text; `sendText` + `KeyMapper` are WP4, so the mapping isn't built twice.
4. `pairedMac` = the first Computer-class host that connects during a Pair-a-Mac window, **or an already bonded Mac on its first connection** when nothing is stored yet (so the M1 bond is adopted without re-pairing).
5. Outside a pairing window, a connection from any other host is **disconnected**, and no reports go to it.
6. **Forget this Mac** clears the stored address only and tells the operator how to remove the bond on both sides (no hidden `removeBond`).
7. **Disconnect** holds until Connect is tapped or the app process starts fresh; it doesn't undo itself when the app comes back to the foreground.
8. Bluetooth off → `Error(bluetooth off)` with a button that asks Android to turn it on; the service registers when Bluetooth comes on.
9. `POST_NOTIFICATIONS` is asked for at start, but a denial doesn't block the service (the notification just doesn't show).
10. The debug buttons live on the Keyboard & mouse screen in debug builds only.
11. The Mac panel opens from the strip, and pairing/forget/disconnect live there, not on a separate screen.
12. The wake retry fires at ~1.5 s if the link isn't up (one retry inside the 3 s timeout).

**Decided at Phase 1 verify-human (operator, 2026-12-11):**
13. The link **stays connected while idle** (option A). Our link doesn't idle off; M1's idle-off was the off-the-shelf app. The wake path runs after Mac sleep or range loss, and is tested in Phase 2 via Disconnect → type. Battery gets a look in the WP6 soak.

## Open Questions

- [x] None block planning. The phone-initiated connect from our own code is a risk handled by ordering (an early Phase 1 device check), not a research spike.

## Work Tree

Phasing: the riskiest unknown (a phone-initiated `connect` from our own code waking the idle link) is on the device in Phase 1, before any UI beyond a status line is built. Phase 2 is lifecycle and the strip; Phase 3 is pairing from scratch and the first Claudesk chords.

**Mac-side rule (all phases; revised 2026-12-11 by the operator, now in CLAUDE.md "The Mac is shared"):** the operator works on the Mac alongside other agents. The agent avoids taking the Mac's focus and avoids making the phone type, chord or paste onto the Mac. If it is really needed, it pauses for the operator's greenlight and says how long it needs the Mac (`scripts/lib-mac-focus.sh` refuses without `MAC_GREENLIGHT=1`). So every check that lands keys on the Mac is **operator-run at verify-human**. The agent's side uses the phone (adb, logcat, uiautomator) and read-only Mac reads (`ioreg`, `system_profiler`). (Original rule: the agent drove a scratch TextEdit document. It took focus 5 times on 2026-12-11 and one "hello" went to an unknown window.)

- [x] Phase 1: Descriptor, HidService core, wake on demand, first on-device typing
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0; the new JVM tests cover the descriptor bytes (AC1–AC3), the report builders' clamping, the key/chord item expansion into down/up report pairs (AC7), and the `WakeController` cases of AC16.
  - CLI: `aapt2 dump permissions` on the debug APK (via `check-manifest-permissions.sh`) lists `BLUETOOTH_CONNECT`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `POST_NOTIFICATIONS` and nothing off the allowlist (no `INTERNET`, `BLUETOOTH_SCAN`, location).
  - CLI (state-changing, phone: installs the debug app, grants `BLUETOOTH_CONNECT`/`POST_NOTIFICATIONS` with `pm grant`): after `relaunch com.claudesk.companion.debug`, `adb shell dumpsys activity services com.claudesk.companion.debug` shows `HidService` running in the foreground with type `connectedDevice`; logcat `Companion` shows `HID registerApp ok=true`, `HID app registered plugged=…` and the state reaching `Registered` (corrected 2026-12-11: on this phone `dumpsys bluetooth_manager`'s HidDeviceService section never lists apps).
  - CLI: the strip's text (from `uiautomator dump`) reads the live state (`Registered` / `Connected`), not the old placeholder.
  - CLI (state-changing, Mac: brings a scratch TextEdit document to the front): with the Mac adopted as `pairedMac` and the link idle (≥ 2 min with no input, `hid conn state=disconnected` in logcat), `guard` + tap **Type "hello"** → within 5 s `osascript` reads `hello` from the scratch TextEdit document, and logcat has exactly one `HID wake requested → connected in <N> ms` line for that tap (AC23 minus pairing-from-scratch, AC25).
  - CLI: `ioreg -r -c IOHIDDevice` captured during a send shows one Bluetooth-transport device with usage pairs (1,6) and (1,2) (AC24).
  - CLI: `adb logcat -d -s 'Companion:*'` over the whole run contains no Bluetooth address pattern (`([0-9A-F]{2}:){5}[0-9A-F]{2}`), no bonded-device name read from the phone at runtime, and no report bytes (AC15).
  - CLI: tapping **⌘⇧O** and **⌘↵** with the scratch TextEdit document in front reaches the Mac (logcat `sent` lines; the TextEdit text unchanged by ⌘↵); proves the chord path without touching Claudesk.
  **Alignment questions:**
  - Happy path: the first tap after the link has idled, Type "hello" in the TextEdit window. Does the ~1 s late arrival feel acceptable for a first key after idle?
  - Assumed #4 in action: the Mac you paired in M1 was adopted as the remembered Mac without re-pairing. Still what you want (as opposed to forcing a fresh "Pair a Mac" once)?
  - (decision, added at verify-self 2026-12-11) Our link stays connected while idle (>11 min seen), unlike M1's off-the-shelf app. Keep it up (no wake delay; wake only after Mac sleep or range loss), or disconnect after N idle minutes (battery; every first key after that pays ~1.4 s)?
  - [x] P1.1 `HidDescriptor` (pure, `hid/`): the keyboard + mouse (with AC Pan) descriptor bytes and the report builders; JVM tests, byte-exact.
  - [x] P1.2 `HidItem` (key, chord, wait, pointer) and its pure expansion into report steps (down/up pairs with the inter-report gap); `HidState` sealed type. JVM tests.
  - [x] P1.3 `WakeController` (pure, clock-injected): connect on first input while disconnected, buffer in order, one retry at ~1.5 s, drop at the wake timeout (3 s), flush on connected, no double connect, late connection after a drop flushes nothing; it emits the wake-log text. JVM tests.
  - [x] P1.4 `Settings` on DataStore (`pairedMac`, `wakeTimeoutMs`, `idleStopMinutes`), exact pin in the version catalog.
  - [x] P1.5 `HidService`: foreground `connectedDevice` service + notification; one HID `HandlerThread` owning the proxy, `registerApp`, `connect`, `sendReport` and the callbacks; `state: StateFlow<HidState>`; the queue runs items through `WakeController`; reports only to the connected `pairedMac`; adopt a bonded Computer-class Mac on its first connection when nothing is stored; proxy bind timeout → `Error(no HID device role)`; logging by device class only. Starting point `HidProbe.kt` (tag `m1-probe-harness`).
  - Build notes (2026-12-11): the debug buttons are gated at runtime on `FLAG_DEBUGGABLE` (the existing `ProbeClip`/probe-switch convention), not a `debug` source set: release builds compile them but never show them. `HidHub` (process-wide object) carries state, notice and `send` so the UI needs no bound service. Settings live in `settings/CompanionSettings.kt`.
  - [x] P1.6 Manifest (service, permissions), runtime `BLUETOOTH_CONNECT` + `POST_NOTIFICATIONS` request at activity start, service start after the grant; the strip shows `HidState` in words; debug-only (`debug` source set) **Type "hello"**, **⌘⇧O**, **⌘↵** buttons on the Keyboard & mouse screen.
  - [x] P1.7 `scripts/lib-mac-focus.sh` (`mac_focus_scratch` opens/activates a scratch TextEdit doc under `tmp/`; `mac_guard` aborts with exit 3 unless TextEdit's scratch doc is frontmost) and a device driver `scripts/check-hid-hello.sh` that uses both guards (phone `guard` + `mac_guard`) before each tap, reads the doc back with `osascript`, and checks the wake line. Pinned by `check-adb-input-safety.sh` (extend its pins: any script tapping a button that sends HID must call `mac_guard`) with a self-test.
  - [x] verify-auto
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK` (ktlint, lint with warnings as errors, unit tests, assembleDebug; merged-manifest guard `checked 5 requested permission(s)`: BLUETOOTH_CONNECT, FOREGROUND_SERVICE, FOREGROUND_SERVICE_CONNECTED_DEVICE, POST_NOTIFICATIONS + the AndroidX receiver permission; no INTERNET/SCAN/location; input-safety pins `3 input-sending script(s) checked, 1 HID-button script(s)` OK)
    — evidence: JUnit results `hid.HidDescriptorTest` 8/8, `hid.HidItemTest` 9/9, `hid.WakeControllerTest` 14/14, 0 failures
    — evidence: `bash scripts/test-check-adb-input-safety.sh` → `49 passed, 0 failed` (adds rule 6 + lib-mac-focus stubs); `bash scripts/test-check-hid-hello.sh` → `13 passed, 0 failed`; `bash probes/test-check-probes.sh` → `68 passed, 0 failed`
    — re-run after F9b (2026-12-11): `zsh -lc './scripts/verify-auto.sh'` → exit 0 `verify-auto: OK`; `bash scripts/test-check-adb-input-safety.sh` → `52 passed, 0 failed` (adds the MAC_GREENLIGHT refusals); `bash scripts/test-check-hid-hello.sh` → `14 passed, 0 failed` (adds dropped-input); `bash probes/test-check-probes.sh` → `68 passed, 0 failed`; live `check-hid-hello.sh` without a greenlight → exit 4, the Mac untouched
  - [x] verify-self
    - Rerun after F9b (2026-12-11 12:03–12:07, phone-only + read-only Mac reads; no focus taken, no HID sent):
    - First pass (2026-12-11): the phone's Bluetooth was off (BLE_ON only since boot); the operator turned it on, the agent reinstalled to restart the service and reran.
    - [x] VS1 verify-auto + JVM tests — evidence: `./scripts/verify-auto.sh` → 0; hid tests 8/9/14, 0 failures
    - [x] VS2 merged-manifest permissions — evidence: aapt2 → BLUETOOTH_CONNECT, FOREGROUND_SERVICE, FOREGROUND_SERVICE_CONNECTED_DEVICE, POST_NOTIFICATIONS + androidx receiver perm; guard OK
    - [x] VS3 foreground + registration — evidence: `dumpsys activity services` → `isForeground=true … types=0x00000010`; logcat `HID registerApp ok=true`, `HID app registered plugged=computer`, `HID state Registered`. Note: on this stack `dumpsys bluetooth_manager`'s HidDeviceService section is always empty, so registration is read from the callback (outcome wording to fix).
    - [x] VS4 strip shows live state — evidence: uiautomator → 'Registered — Mac not connected' (earlier 'Bluetooth is off')
    - [x] VS5 adoption + phone-initiated wake (agent half) — evidence: tmp/rv-logcat.txt `HID pairedMac adopted (plugged) host=computer` 1 ms after `HID app registered plugged=computer`; `HID connect requested ok=true` → `HID conn state=connected` → exactly one `HID wake requested → connected in 1447 ms`, no failure/drop line. Typed half ("hello" lands) → verify-human.
      - F9b fix (2026-12-11): adopt the stack's plugged Computer-class host when nothing is stored; log dropped input; check-hid-hello.sh's date quoting fixed, and it fails on dropped input (self-test 14/14).
      - Re-verify (agent, 11:55–11:56) — evidence: logcat `HID app registered plugged=computer` → `HID pairedMac adopted (plugged) host=computer`; tap → `HID connect requested ok=true` → `HID conn state=connected host=computer` → `HID wake requested → connected in 1447 ms`; no send failure. **The phone-initiated wake works.**
      - **Open:** "hello" did NOT appear in the scratch TextEdit document. TextEdit was in front at tap time (mac_guard passed); afterwards the front app was Claudesk. Either focus moved during the 1.4 s wake (the keys went elsewhere: the operator was asked to look for a stray "hello"), or the Mac drops the first reports right after a fresh connection (cf. WP1's first-connect gotcha). This is the operator's verify-human check now; if it fails there, the fix is a settle delay between CONNECTED and the flush.
    - [x] VS6 ioreg keyboard + mouse during a send — evidence: tmp/rv-ioreg.txt (captured 11:56 during the wake) → `"Transport" = "Bluetooth"`, `"VendorID" = 224` (0x00E0), `DeviceUsagePairs` = (1,6) keyboard, (1,2) mouse, (1,1) pointer
    - [x] VS7 no address/name/bytes in logcat — evidence: 0 matches over both streamed logs (coverage limited: connection/wake lines never ran; re-check on rerun)
    - [ ] VS8 ⌘⇧O / ⌘↵ reach the Mac  <!-- status: UNVERIFIED: undrivable — types on the shared Mac; operator-run at verify-human (CLAUDE.md "The Mac is shared"). Buttons on screen; chord JVM tests pass. -->
    - [x] VS7 rerun — evidence: 0 address matches in tmp/rv-logcat.txt, tmp/vs3-logcat.txt and logcat -d; no device names (checked against the names read at runtime); no byte dumps; hosts only as `host=computer`
    - [x] VS4 rerun — evidence: uiautomator 12:03 and 12:07 → "Connected to the Mac"
    - [ ] VS9 link idles off by itself  <!-- status: FAILED-expectation (decision, not a code fault): connected at 11:56:06 and still connected at 12:07 with no input (logcat stream 12:03–12:07, strip, Mac system_profiler "Connected"). M1 WP1's idle-off was the off-the-shelf app's behaviour, not the Mac's. Consequence: the wake path runs only when the Mac drops the link (sleep, range), and AC25's "after 2+ min idle" can't be reproduced by waiting. Operator decides at verify-human: keep the link up, or the app disconnects after N idle minutes. -->
    - [x] align: first key after idle — evidence: none yet (no wake happened); recapture on rerun
    - [x] align: Assumed #4 adoption — evidence: stack reports `plugged=computer` at registration, Mac lists the phone paired "Not Connected", Mac never connected on its own; adoption needs either the plugged host or a Mac-side connect
  - [x] verify-human — operator 2026-12-11
    - [x] P1.verify-human.1 (happy path, operator-run) Type "hello" → arrives on the Mac ("it works"). Note: the operator first typed in the "Type here" field with Gboard, and nothing reached the Mac. That is expected: the WP2 bridge only logs until WP4.2, but its focused label "Typing goes to the Mac" is misleading until then (see Discoveries).
    - [x] P1.verify-human.2 (operator-run) ⌘⇧O → Claudesk's Prompt panel opened ("yes, good"). ⌘↵ waits for Phase 3.
    - [x] P1.verify-human.3 (b) Assumed #4 adoption from the plugged host: operator "yes".
    - [x] P1.verify-human.4 (decision) idle link: operator chose **A, keep it connected** (look at battery in the WP6 soak). The wake path is exercised in Phase 2 via Disconnect → type.
  - [x] verify-codify
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last 53s cold / 6s warm; the guard self-tests run in about a minute)
    — new tests: `HostPolicyTest` (6: adopt the plugged/connecting computer when nothing is stored, accept the remembered Mac case-insensitively, reject or ignore others; this is the adoption the operator approved). `HostPolicy` was extracted from `HidService`, which now calls it; Phase 3 adds the pairing window. `HidStateTest` (2: the strip words seen on the device, unique error wording). Already covered: descriptor/items/wake (31), the guard pins + greenlight refusal (52), the driver log check incl. dropped input (14).
    — no integration boundary needing a CI test beyond these: the consuming surface is the Mac receiving keys over Bluetooth, which no CI test can reach. It was operator-verified at P1.verify-human.1/.2.
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 (5 s), 62 JVM tests, 0 failures; `bash probes/test-check-probes.sh` → 68/68 on retry (see Test Triage: one flaky fixture)

- [x] Phase 2: Lifecycle, failed-wake notice, connection strip + Mac panel
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes. Disconnect, idle stop and failed-wake handling are AC17–AC21.
  - Requirements unchanged: yes, with one change: decision A (the link stays up) means "first key after a wake" is exercised via Disconnect → Connect (outcome added).
  - Solution still feasible: yes. Phase 1 proved register/connect/send from our own code.
  - No superior alternative discovered: yes.
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: verify-auto green; JVM tests cover the idle-stop countdown decisions (start on UI gone, cancel on return, stop at the limit) and the strip's state-to-text mapping.
  - CLI (state-changing, phone: a debug-only `--ei idleStopSec 20` override, cleared afterwards): send the app to the background (`am start` of the launcher home intent), wait 25 s → `dumpsys activity services` no longer lists `HidService`, and `dumpsys bluetooth_manager` no longer lists our app registered (AC18, AC20). Returning within the limit keeps it running.
  - CLI: `guard` + tap **Disconnect** in the Mac panel → service stopped, app unregistered (AC19, AC20); the strip reads `Off` with a **Connect** button; bringing the app back to the front does not restart it; tapping **Connect** registers again.
  - (operator-run at verify-human, types on the Mac) First key after a wake: Disconnect → Connect (link down), then Type "hello" into a harmless field → arrives once, after ~1–1.5 s, with one `connected in N ms` wake line (AC25; also settles the 11:56 "hello" that went missing right after a wake).
  - CLI (state-changing, phone notification): the ongoing notification has a **Disconnect** action (`dumpsys notification --noredact` shows it); firing it stops the service.
  - CLI (state-changing, phone: a debug-only `--es fakePairedMac 00:00:00:00:00:01` override, original restored afterwards; nothing can reach the Mac because the fake address never connects): tap Type "hello" → after ~3 s logcat has `HID wake failed after <N> ms (dropped <k> reports)`, the strip shows `Not connected — input discarded` with **Reconnect**, and a connection afterwards delivers nothing stale (logcat: no send after the drop) (AC14).
  - CLI (state-changing, phone: `adb shell cmd bluetooth_manager disable`, re-enabled afterwards; the phone's other Bluetooth links drop meanwhile): the strip shows `Bluetooth is off` with a turn-on button; after `enable`, the service registers again without a restart (assumed #8).
  - CLI (state-changing, phone: `pm revoke … BLUETOOTH_CONNECT`, re-granted afterwards): relaunch → strip shows the permission error with an ask-again button, no crash in logcat (AC9).
  - CLI: `scripts/check-ui-safe-area.sh com.claudesk.companion.debug "<strip text>"` passes with the strip and with the Mac panel open (AC21).
  **Alignment questions:**
  - Assumed #11 in action: the Mac panel opens from the strip and holds Pair a Mac / Forget / Disconnect·Connect. Is this where you want them?
  - Assumed #7 in action: Disconnect stays off when you come back to the app, until you tap Connect. Still what you want?
  - Assumed #1 in action: the service stops 10 min after you leave the app (shown here with a 20 s override). Is 10 min right?
  - Build notes (2026-12-11): `HidHub` gains `userStopped` (process-lifetime), `uiVisible`, `disconnect/connect/reconnect` and the debug overrides (`DebugOverrides.kt`: `idleStopSec`, `fakePairedMac`, memory only). The service tracks Bluetooth on/off with a receiver and re-registers when Bluetooth comes on. The strip is in `ui/ConnectionStrip.kt`, with its pure view mapping in `ui/StripView.kt` (`StripViewTest`). `WakeController.onReconnect` drives Reconnect (a failure logs `dropped 0 reports`). A Disconnect immediately followed by Connect can't have its state overwritten by the old service's teardown. Pair a Mac / Forget are disabled in the panel until Phase 3. Gate: 76 JVM tests, 0 failures.
  - [x] P2.1 `IdleStopPolicy` (pure) + wiring to activity start/stop; debug-only `idleStopSec` override.
  - [x] P2.2 Disconnect / Connect (panel + notification action); clean teardown on every stop path (`unregisterApp`, `closeProfileProxy`, thread quit).
  - [x] P2.3 Failed-wake notice + Reconnect in the strip; debug-only `fakePairedMac` override.
  - [x] P2.4 Bluetooth off / on (adapter state receiver) and permission-denied states with their buttons.
  - [x] P2.5 The connection strip + Mac panel UI (Pair a Mac and Forget present but wired in Phase 3); safe-area check.
  - [x] P2.6 (F12 rework, operator 2026-12-11) block, don't buffer: `LinkController` replaces `WakeController` (proactive connect when the app registers, the UI returns, or the link drops while the UI is in front; ready = CONNECTED + 300 ms settle; input refused with "nothing sent", never queued; one retry and a 3 s connect timeout → "Couldn't reach the Mac" + Reconnect). Debug buttons are enabled only when ready. Settle measured, passively (no keys sent; Mac read-only ioreg): setProtocol 8–16 ms, Mac HID device 57–82 ms after CONNECTED in 3 trials. Wake log now "HID connect requested → ready in N ms" / "HID connect failed after N ms". Removed WakeController + its test (superseded by LinkControllerTest 15). `check-hid-hello.sh` log check updated (self-test 14/14). Debug `--ez hidConnect true` connects without keys. Device check: Disconnect → Connect → "ready in 1451 ms", Type "hello" disabled until ready.
  - [x] verify-auto
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 `verify-auto: OK` (ktlint, lint with warnings as errors: `ContextCompat.registerReceiver` with NOT_EXPORTED and the API 33 guard pass; 76 JVM tests; merged-manifest guard still 5 permissions; input-safety pins OK)
    — evidence: `IdleStopPolicyTest` 6/6, `WakeControllerTest` 16/16 (adds the Reconnect cases), `StripViewTest` 6/6, 0 failures
    — re-run after F9b: `zsh -lc './scripts/verify-auto.sh'` → exit 0, 80 JVM tests 0 failures (`UiPresenceTest` 3/3, `StripViewTest` 7/7); `bash scripts/test-check-ui-safe-area.sh` → 14 passed, 0 failed
    — re-run after the F12 rework: `zsh -lc './scripts/verify-auto.sh'` → exit 0, 79 JVM tests 0 failures (`LinkControllerTest` 15/15 replaces WakeControllerTest; StripViewTest 7/7 on the new notices); manifest guard 5 permissions; `test-check-hid-hello.sh` 14/14; `test-check-adb-input-safety.sh` 52/52
  - [x] verify-self
    - Run 2026-12-11 12:33–12:40 (phone only; nothing sent to the Mac; Bluetooth cycled; restored afterwards). Log: tmp/p2-vs-logcat.txt
    - [x] V2.1 verify-auto + JVM tests — evidence: gate exit 0; IdleStopPolicyTest 6/6, StripViewTest 6/6, 76 tests 0 failures
    - [x] V2.2 idle stop — evidence (rerun after F9b, 12:45–12:48, tmp/p2rv2-logcat.txt): two clear-task relaunches in front + 32 s → still running, 0 idle-stop lines; HOME → 12:47:21 "stopping (idle)" 20 s after leaving, "unregistered and proxy closed"; return → restarted; back within the limit → kept. The "Not registered → Connect" offer is covered by StripViewTest only (that state never showed on the device)
    - [x] V2.3 Disconnect / Off holds / Connect — evidence: 12:33:30 "stopping (user disconnect)" … "unregistered and proxy closed"; relaunch → strip "Off — keyboard link stopped" + Connect, 0 HidService; Connect → "registerApp ok=true", Registered
    - [ ] V2.4 first key after a wake  <!-- status: UNVERIFIED: undrivable — types on the shared Mac; operator-run at verify-human -->
    - [x] V2.5a notification Disconnect action present — evidence: dumpsys notification → actions={ [0] "Disconnect" -> PendingIntent … startService }
    - [ ] V2.5b firing the notification action stops the service  <!-- status: UNVERIFIED: undrivable — a tap in the system notification shade (outside the app; the adb guard forbids it); operator-run -->
    - [x] V2.6 failed wake + Reconnect, nothing stale — evidence: 12:34:17 "HID wake failed after 3009 ms (dropped 10 reports)", strip notice + Reconnect (tmp/p2-notice.png); Reconnect → "failed after 3006 ms (dropped 0 reports)"; after clearing + re-register: 0 send lines. Note: clearing over adb needs `--es fakePairedMac "''"` (a bare "" is dropped).
    - [x] V2.7 Bluetooth off/on — evidence: disable → "Error(reason=BluetoothOff)", strip "Bluetooth is off" + "Turn on"; enable → re-registered in the same process (pid unchanged). Glitch: a second `registerApp ok=false` → `Error(RegisterFailed)` for ~10 ms before Registered (two proxy connections). F9b fix: one proxy request per service + a duplicate-proxy guard + a 5 s fallback; re-verified: a Bluetooth off/on cycle → one `registerApp ok=true`, no RegisterFailed; rerun 12:48:47: the same, same pid, strip "Bluetooth is off" + "Turn on" while off; regression: Disconnect/Off holds/Connect still pass after the visibility change
    - [x] V2.8 permission denied — evidence: revoke + user-fixed → relaunch → "Bluetooth permission needed" + "Allow", no service, crash buffer empty; restored
    - [x] V2.9 safe area — evidence (rerun): panel open "Disconnect" "Pair a Mac" → OK (10 nodes, scrim exempt); strip Off / Bluetooth is off / Registered → OK (tmp/p2rv2-safe-*.txt)
    - [x] align: Mac panel placement — evidence: tmp/p2-panel.png, tmp/p2-strip.png
    - [x] align: Disconnect holds until Connect (process lifetime) — evidence: relaunch kept Off; Connect restored
    - [x] align: 10 min idle stop (20 s override shown) — evidence: 12:36:46 "stopping (idle)"; return within the limit kept it
    - **Rerun after the F12 rework (13:10–13:15, tmp/p2rw-logcat.txt; nothing sent to the Mac, the stand-in Mac never connected):**
    - [x] VR1 gate — evidence: verify-auto exit 0; LinkControllerTest 15/15, StripViewTest 7/7
    - [x] VR2 blocking while connecting (stand-in Mac) — evidence: `HID state Connecting` → `connect failed after 3003 ms` / Reconnect → `3012 ms`; dump during the window: "Connecting to the Mac…", Type "hello"/⌘⇧O/⌘↵ enabled=false; after: "Couldn't reach the Mac" + Reconnect, buttons still disabled; 0 ready/refused/sent lines
    - [x] VR3 proactive connect (real Mac, no input) — evidence: `connect requested ok=true` → `ready in 1068 ms`, strip "Connected to the Mac", buttons enabled=true; ioreg 1 Bluetooth HID device (vendor 224, (1,6),(1,2)); HOME + return: the link stayed up
    - [x] VR4 idle stop regression — evidence: `stopping (idle)` ~21 s after HOME; return → `ready in 2666 ms`; two relaunches in front + 30 s → nothing
    - [x] VR5 Disconnect regression — evidence: Off + Connect, buttons disabled, relaunch keeps Off; Connect → `ready in 702 ms`
    - [x] VR6 Bluetooth off/on — evidence: "Bluetooth is off" + Turn on, buttons disabled; enable → one `registerApp ok=true` → `ready in 3278 ms` (the Mac connected at ~2.97 s, just inside the 3 s timeout), no RegisterFailed
    - [x] VR7 safe area — evidence: "Couldn't reach the Mac" strip 20 nodes OK; "Connected to the Mac" 17 OK; panel open 10 OK
    - [x] VR8 log hygiene — evidence: 88 lines, 0 address/hex/name matches
    - [x] align: blocking in action — evidence: tmp/p2rw-connecting.png, tmp/p2rw-failed.png (greyed buttons, strip text)
    - [x] align: connect timings — evidence: ready in 702 / 1068 / 2666 / 3278 ms
  - [x] verify-human — operator 2026-12-11
    - [x] P2.verify-human.1 (happy path, operator-run) first key after a reconnect: after the F12 rework, Type "hello" stays greyed while connecting, then the whole "hello" arrives. Operator: "all good. pass". (The first attempt failed with a half-typed "hello", which drove the block-not-buffer rework and the prior.)
    - [x] P2.verify-human.2 (operator-run) the notification's Disconnect action → strip "Off — keyboard link stopped"; then Connect — operator: ok
    - [x] P2.verify-human.3 (a) Mac panel from the strip's "Mac" button holds Disconnect·Connect / Pair a Mac / Forget: where you want them? — operator: ok
    - [x] P2.verify-human.4 (a) Disconnect holds until Connect (or a fresh app process): still what you want? — operator: ok
    - [x] P2.verify-human.5 (a) idle stop 10 min after leaving the app: right value? — operator: ok
    - [x] P2.verify-human.6 (decision) connect timeout: operator chose **A, 5 s** (`LinkController.DEFAULT_TIMEOUT_MS`, arch updated)
  - [x] verify-codify
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` 53 s cold / 2–6 s warm; the guard self-tests about a minute)
    — already pinned by tests written in build and its back-loops: block-not-buffer incl. the half-typed case (`LinkControllerTest` "nothing refused while connecting is sent later", "input while settling is refused"), proactive connect, retry, timeout, idle stop (`IdleStopPolicyTest`), the relaunch ordering (`UiPresenceTest`), strip mapping incl. Reconnect/Connect (`StripViewTest`), the scrim exemption (`test-check-ui-safe-area.sh`).
    — new: `LinkControllerTest` pins the operator's defaults (5 s timeout, 300 ms settle, 1.5 s retry).
    — no CI-reachable consuming-surface test: the surface is the Mac receiving keys over Bluetooth (operator-verified, P2.verify-human.1).
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, 80 JVM tests 0 failures; `bash probes/test-check-probes.sh` → 68/68

- [x] Phase 3: Pairing from scratch, Forget, host policy, first Claudesk chords
  **Relevance check (before Phase 3):** requester still needs it: yes (AC10–AC12, AC23, AC26); requirements unchanged: yes, plus the rework's blocking applies to the chords too; feasible: yes; no better alternative: yes. **Verdict:** proceed.
  **Observable outcomes:**
  - CLI: verify-auto green; the merged manifest now adds `BLUETOOTH_ADVERTISE` and still nothing off the allowlist; JVM tests cover `HostPolicy` (accept `pairedMac`; adopt the first Computer-class host inside a pairing window or when nothing is stored; disconnect any other host).
  - CLI (state-changing, phone: grants `BLUETOOTH_ADVERTISE`): `guard` + tap **Pair a Mac** → the system discoverable prompt appears (`uiautomator dump` shows it; the agent does not answer it), and our panel shows the pairing instructions.
  - CLI (state-changing, phone DataStore): **Forget this Mac** → logcat `pairedMac cleared`; Type "hello" then drops at once with `No Mac paired` (no wake attempt); the panel tells the operator how to remove the bond on both sides.
  - CLI (operator-driven pairing from scratch, agent reading): after the operator removes the bond on both sides and pairs via Pair a Mac, logcat shows the new `pairedMac` adopted (by device class), and the agent's first Type "hello" (scratch TextEdit in front) arrives on the first try (AC23); `ioreg` shows keyboard + mouse (AC24).
  - CLI: `adb logcat` over the phase still has no address, name or report bytes (AC15).
  **Alignment questions:**
  - Happy path, pairing from scratch: remove the bond on the phone and the Mac, tap Pair a Mac, connect from the Mac's Bluetooth settings, confirm the codes. Was it one step, and did "hello" arrive straight away?
  - Happy path, first Claudesk chords (operator-driven: the agent can't see which Claudesk workspace has focus, and this session runs inside Claudesk): focus a workspace in `../claudesk-scratch`, tap ⌘⇧O → the Prompt panel opens; type a word on the Mac, tap ⌘↵ → the draft is sent (AC26).
  - Assumed #6 in action: Forget clears only the remembered Mac and tells you to remove the bond yourself on both sides. Acceptable?
  - Assumed #5 in action: any other computer that connects outside a pairing window is disconnected. Still what you want?
  - Build notes (2026-12-11): Forget also turns off automatic adoption (`autoAdopt` in DataStore), or the next start would re-adopt the still-bonded Mac and quietly undo the Forget; after that, only the pairing window adopts (HostPolicyTest +4). Pair a Mac = `BLUETOOTH_ADVERTISE` (now in the manifest, on the allowlist), then `ACTION_REQUEST_DISCOVERABLE` 120 s; the window adopts the first computer that connects and replaces the old Mac. The panel shows the steps (pairing / paired / timed out / forget + how to remove the bond on both sides). The strip shows "No Mac paired" with "Pair a Mac" (StripViewTest +2). Docs: CLAUDE.md (scripts, the greenlight-only driver), arch (wake-log wording, host policy).
  - [x] P3.1 `HostPolicy` (pure) + wiring in the connection callback (other hosts disconnected; adoption rules).
  - [x] P3.2 Pair a Mac: `BLUETOOTH_ADVERTISE` request, `ACTION_REQUEST_DISCOVERABLE`, a pairing window for the discoverable duration, instructions in the panel.
  - [x] P3.3 Forget this Mac + the "No Mac paired" drop path + bond-removal instructions.
  - [x] P3.4 Docs: CLAUDE.md (WP3 status, the Mac-side focus rule, new scripts), arch.md if anything diverged.
  - [x] P3.5 (F12, operator rule 2026-12-11) a confirmation dialog before Forget this Mac ("Forget this Mac?" / Cancel / Forget in the error colour). Audit: the only destructive action in WP3 (Disconnect is undone by Connect; Pair a Mac already has Android's own Allow/Deny prompt). Build check: Forget → dialog (tmp/p3c/confirm.png), Cancel → closed, 0 `pairedMac cleared` lines; safe area OK.
  - [x] verify-auto
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 `verify-auto: OK`; merged-manifest guard `checked 6 requested permission(s)`: BLUETOOTH_ADVERTISE added, still no INTERNET/SCAN/location; HostPolicyTest 10/10, StripViewTest 9/9, 0 failures
    — re-run after the F12 confirm dialog: `zsh -lc './scripts/verify-auto.sh'` → exit 0, `verify-auto: OK`
  - [x] verify-self (2026-12-11, phone only; nothing sent to the Mac; tmp/p3-logcat.txt)
    - [x] V3.1 gate + manifest — evidence: verify-auto exit 0; aapt2: BLUETOOTH_CONNECT, BLUETOOTH_ADVERTISE, FOREGROUND_SERVICE(_CONNECTED_DEVICE), POST_NOTIFICATIONS (+ the androidx receiver perm); HostPolicyTest 10/10, StripViewTest 9/9
    - [x] V3.2 Pair a Mac → the system prompt — evidence: guarded taps Mac → Pair a Mac → `com.android.settings/.bluetooth.RequestPermissionActivity` "…make your phone visible … for 120 seconds" Deny/Allow (tmp/p3-discoverable.png); not answered; a clear-task relaunch removed it; Pair a Mac / Forget enabled (tmp/p3-panel.png)
    - [ ] V3.3 Forget this Mac  <!-- status: UNVERIFIED: destructive — changes the operator's real Mac pairing; operator-run at verify-human -->
    - [ ] V3.4 pairing from scratch + first hello + ioreg  <!-- status: UNVERIFIED: undrivable — needs the operator's hands on the Mac's Bluetooth settings and types on the shared Mac -->
    - [x] V3.5 log hygiene — evidence: 12 lines, 0 address/hex/name matches (pairing/forget lines not exercised yet)
    - [x] V3.6 safe area, panel open — evidence: "Pair a Mac" "Forget this Mac" → 10 nodes OK
    - **Rerun after the F12 confirm dialog (13:5x; never tapped Forget; the pairing is intact):**
    - [x] V3.7 Forget opens a confirmation — evidence: dump has "Forget this Mac?", "Cancel", "Forget"; 0 `pairedMac cleared` lines while it's open
    - [x] V3.8 Cancel and tapping outside both forget nothing — evidence: dialog closed, the strip "Connected to the Mac", Forget still enabled, 0 cleared lines
    - [x] V3.9 safe area with the dialog open — evidence: exit 0 (6 nodes). Caveat: the guard measured against the dialog window (960x1607), not the display; the dialog sits mid-screen (y 914–1545), so the result holds, but the guard has a gap (backlog SURFACE-2026-12-11-SAFE-AREA-GUARD-DIALOG-ROOT)
  - [x] verify-human — operator 2026-12-11
    - [x] P3.verify-human.1 (happy path, operator-run) pairing from scratch: operator "all good". Evidence (tmp/p3-human-logcat.txt): `HID pairedMac cleared (forget; auto-adopt off)` → `HID pairing window open 120s` → `HID pairedMac adopted (pairing) host=computer` → `HID link ready (Mac-initiated)`; ioreg: one Bluetooth HID device, (1,6); 0 addresses in the log. AC10–AC12, AC23, AC24 met.
    - [x] P3.verify-human.6 the confirmation dialog before Forget: operator "good". Prior `confirm-destructive-actions` recorded.
    - [x] P3.verify-human.2 (operator-run) ⌘⇧O / ⌘↵ in ../claudesk-scratch (AC26) — operator "ok": ⌘⇧O opened the Prompt panel, ⌘↵ sent the draft in ../claudesk-scratch (AC26)
    - [x] P3.verify-human.3 (b) Assumed #6: Forget clears only the app's memory + tells you how to remove the bond — operator "yes"
    - [x] P3.verify-human.4 (decision) Forget also turns off automatic adoption (only Pair a Mac adopts afterwards) — operator "keep"
    - [x] P3.verify-human.5 (b) Assumed #5: any other computer that connects outside a pairing window is disconnected — operator "yes"
  - [x] verify-codify
    Test scope: full — last phase
    — already pinned: HostPolicyTest 10 (pairing window, replacement, no re-adoption after Forget), StripViewTest 9 ("No Mac paired" → Pair a Mac). The confirmation dialog is Compose UI with no instrumented harness in this project; it was verified on the device (V3.7–V3.9) and by the operator.
    — new: test-check-adb-input-safety "a doc checker that only mentions a label is not a driver" (53/53).
    — full run found a late regression (Phase 1's rule 6 SIGPIPE race) and the root cause of the self-test flakes (pipefail + `grep -q` in check-probes.sh); both fixed (see Test Triage).
    — evidence (after the fixes): clean build + `zsh -lc './scripts/verify-auto.sh'` → exit 0 in 8 s, 86 JVM tests 0 failures; `check-adb-input-safety.sh` 12/12 identical; `bash probes/test-check-probes.sh` → 68/68 three times in a row (the 2b and wp5-p1 flakes didn't recur)

## Current Node
- **Path:** Feature > finalize (complete) → archived
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** all logged to backlog.md / backlog-quality-findings.md

## Discoveries
[LATE-REGRESSION-2026-12-11] Phase 1 — check-adb-input-safety.sh (gate) — rule 6's `code | grep -q` under pipefail made the HID-button scan nondeterministic (a SIGPIPE race); it passed every earlier gate run by luck and was caught by the last-phase full run.
[SURFACED-2026-12-11] Phase 1 verify-human — the Keyboard & mouse "Type here" field says "Typing goes to the Mac" when focused, but until WP4.2 it only logs (the operator typed and nothing arrived). Fix with WP4.2 (or relabel if WP4 slips).
[SURFACED-2026-12-11] Phase 1 verify-self — our HID link doesn't idle off (connected 11+ min); M1's idle-off was the off-the-shelf app. Operator chose to keep it up; the WP6 soak's "failed wakes" count needs a forced drop (Disconnect, Mac sleep, range) to measure anything.

## Test Triage — probes/test-check-probes.sh "build output / local.properties / binary files skipped"
Classification: Flaky test (the failure is unrelated to the new code and inconsistent across runs)
Confidence: high that it's flaky (3 failures in ~12 full runs, passes on retry; the same fixture run in isolation passed 6/6); the root cause is not identified
Evidence: test 2b in probes/test-check-probes.sh (M1 hygiene scan) fails only inside the full self-test sequence; Phase 1 touched no hygiene-scan code
Action: no test or code modified; passed on retry; logged as backlog SURFACE-2026-12-11-FLAKY-HYGIENE-FIXTURE-2B

## Code-Quality Review

## Code-Quality Review — m2-wp3-hidservice
(reviewer: code-quality-reviewer, ship 9742d4e, 2026-12-11; 0 CRITICAL, 6 MAJOR, 5 MINOR; drive_mode autopilot → all auto-backlogged, see backlog-quality-findings.md `# m2-wp3-hidservice — 2026-12-11`)

### Strengths
- The link and host decisions are pure, tested modules (LinkController action lists, HostPolicy, IdleStopPolicy, UiPresence, stripView), each with an injected clock. The tests encode real field regressions (the half-typed hello, stale settle ticks).
- Scheduled ticks check the time and the phase when they fire, so a stale tick does no harm.
- Comments explain why, backed by measured evidence (57–82 ms → the 300 ms settle; the presence counter; one proxy request).
- Logging respects privacy by design (device class only, no report contents; check-hid-hello fails on any address).
- The design change is recorded in arch.md and design-priors; the Mac-focus rule has both a lib and offline pins.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [CLAUDE.md:46,138,164] CLAUDE.md still describes the buffer design and lists `ReportQueue`, not the hid/ package. — Every session loads it; it could bring back the forbidden queue.
- [HidService.kt settings mirror fields] Writers on two threads (the DataStore collectors and the HID thread). — Breaks the confinement claim; Forget can be briefly undone.
- [HidService.kt / HidHub.kt] HidHub.state ownership is checked only in teardown. — Old-instance writes can land after a new instance attaches.
- [HidService.kt:158-160,574] Batched Thread.sleep in one handler message. — Blocks callbacks and ticks; WP4/WP5 will hit it.
- [HidService.kt, 5 sites] The "link gone" reset is copied by hand; teardown omits link.onDisconnected. — Needs a dropLink() helper.
- [HostPolicy.kt:29] The pairing window doesn't recognise the remembered address; the old Mac can use up the window. — A behavioural gap with no test.

**MINOR**
- [LinkController.kt:82-86,120] The timeout is read twice (latent stuck-in-Connecting).
- [StripView.kt:36] Reconnect is chosen by matching the notice text.
- [HidItem.kt:72; LinkControllerTest.kt:58] Leftover wake/buffer wording.
- [HidService.kt:159] A post after quit drops silently.
- [HidService.kt:244-250] rebind/pairingTimeout aren't deduplicated.

### Assessment
Solid, carefully reasoned work: the decisions that matter are pure and well tested, and the buffer→block change is documented with a clear trail. The debt sits in HidService itself (the confinement gaps, the copied reset, the special-cased state ownership, batched sleeps), none of which is breaking today, but WP4/WP5 will add more paths through the same thread. The highest-leverage fixes are cheap. The HostPolicy pairing gap is the one behavioural issue worth a test before WP4 relies on Pair a Mac.

### If you disagree
Mark a finding `[DISMISSED]` in this section before feature-finalize archives the WIP.

## Test Triage — WakeControllerTest (deleted in the Phase 2 F12 rework)
Classification: Obsolete test (the new feature intentionally supersedes what the test checked)
Confidence: high
Evidence: the operator replaced buffer-and-flush with block-not-buffer at P2.verify-human.1 (prior visible-block-over-silent-buffer); WakeController's buffering and flush-on-connect behaviour no longer exists
Action: deleted WakeController.kt and WakeControllerTest.kt; LinkControllerTest (16 tests) covers the replacement, including the opposite assertion (nothing refused is ever sent later)

## Test Triage — check-adb-input-safety.sh in the gate (Phase 3 full run)
Classification: Code regression (the test is correct; new code broke it)
Confidence: high
Evidence: Phase 1's rule 6 tests `code "$f" | grep -qF -- "$l"` under `set -o pipefail`: grep -q exits at the first match, the writer gets SIGPIPE, and pipefail makes the pipeline fail, so whether a match counts depends on timing (2 of 8 runs counted probes/check-probes.sh, a doc checker that only mentions ⌘⇧O in a regex, as an HID-button driver)
Action: read each script once into a variable and grep the variable (no pipe into grep -q); rule 6 now applies only to scripts that send input or source a guard lib; a self-test case for a doc checker that names a label; re-run 10× to check determinism

## Test Triage — probes/test-check-probes.sh "wp5-p1 on the real notes passes" (Phase 3 full run)
Classification: Flaky test (the failure is unrelated to the new code and inconsistent across runs); root cause found, the same pipefail + `grep -q` SIGPIPE race
Confidence: high
Evidence: probes/check-probes.sh:201 `head -5 "$notes" | grep -qx 'state: complete'` under `set -uo pipefail`; the standalone `check-probes.sh --complete wp5-p1` passes, and it fails only intermittently
Action: replaced every `| grep -q…` in check-probes.sh with `| grep … >/dev/null` (grep reads all its input, so no SIGPIPE); no test file changed; re-run the suite 3× to check

## Retrospect
- **What changed in our understanding:** "Connected" isn't "ready": the Mac drops HID reports for about 60–80 ms after Bluetooth CONNECTED (measured passively: setProtocol at 8–16 ms, the Mac's HID device at 57–82 ms), so buffer-and-flush delivers half-typed input. Our own HID link doesn't idle off (M1's idle-off was the off-the-shelf app). The Mac never connects to a newly registered HID app by itself, so the bonded Mac had to be adopted from the stack's "plugged" host. The Mac is shared with other agents, so agent checks must not take its focus or type on it.
- **Assumptions that held:** one HID thread with atomic items; the descriptor (the harness keyboard + AC Pan); Mac-initiated pairing; the pure, clock-injected decision modules (they made the redesign cheap: LinkController replaced WakeController with no service rewrite); the permission allowlist (BLUETOOTH_ADVERTISE was already on it).
- **Assumptions that were wrong:** "wake on demand buffers input" (arch, 2026-12-09) → block, don't buffer; "the link idles off and wakes in ~1 s" → it stays up; "adopt the Mac on its first connection" → it never connects by itself; a 3 s connect timeout → 5 s (a connect took 2.97 s after a Bluetooth restart); a single UI-visibility flag → a count (relaunch ordering); the agent typing into a scratch TextEdit was acceptable → it isn't on a shared Mac.
- **Approach delta:** Phase 2 gained a full rework (LinkController, proactive connect, settle, disabled controls) and Phase 3 a confirmation dialog, both from verify-human. The agent-side Mac checks moved to read-only instruments plus operator-run typed checks (the MAC_GREENLIGHT gate). The last-phase full run found a SIGPIPE race in the guard pins (pipefail + `grep -q`) that had passed every earlier gate by luck; fixing it also fixed the wp5-p1 self-test flake. Two new design priors: `visible-block-over-silent-buffer`, `confirm-destructive-actions`.

## Communicate
> **Feature complete:** M2 WP3 (HidService) has shipped. The phone registers as the Mac's Bluetooth keyboard + mouse, connects by itself while the app is open, keeps input disabled until the Mac can actually take keys, and handles pairing, Forget (with a confirmation), Disconnect, idle stop and Bluetooth/permission problems on the connection strip. See it in the debug app's Keyboard & mouse screen (Type "hello", ⌘⇧O, ⌘↵ and the strip's Mac panel). Requester = operator — closure notice for self-record.

