# Closed milestones: facts, tools and rules in detail

Moved word for word from the root `CLAUDE.md` on 2026-12-24 (it was 61k characters against a 40k limit). The rules that still bind every session are summarised there under "Current Milestone"; look here for how something was built or which driver and debug extra to use. Dates are absolute; a file or flag named here may have moved since.

**Milestone 6: session handoff to the Claude app** (closed 2026-12-24, **go**; archive `workflow-system/product/archive/milestone-6-session-handoff-to-the-claude-app/`). The **RC** key: one tap turns on Remote Control in the center-stage workspace and opens that session in the Claude app.
- Evidence: `probes.md` §M6 Remote Control trial, §M6 WP3 (the real Claudesk). First use in a Claude config opens Claude Code's consent dialog on the Mac; accept it, then tap again.
- Checks: `probes/m6wp2/drive-rc.sh outcomes|look|away` against the stand-in (`fake-claudesk.py --fault remote-session=…`); needs Tailscale on for the run.
- After a dictation, Companion's keys go to the Prompt editor: tap the workspace's tile before answering a question in the terminal.

**Milestone 7: remote over Tailscale** (closed 2026-12-24 with M6, **no build of its own**, operator): RC works over the internet, and the tailnet leg carries Companion. Its one-hour trial from another room wasn't run.

**Milestone 5: the Claudesk link (local)** (opened 2026-12-18; **closed 2026-12-24, go, provisional**; archive `workflow-system/product/archive/milestone-5-claudesk-link-local/`). A paired, mutually authenticated link to Claudesk gives:
- live **name + status dot** on the agent tiles, matching the filmstrip;
- dictation delivered as text into a named workspace (so **中文** works);
- new link-only keys: **Clear, Restore, scroll both panels, arrow-picking in the project picker**;
- **Companion talks to Claudesk, not the OS** (operator, 2026-12-18; prior `companion-talks-to-claudesk-not-the-os`): every Companion key that acts on Claudesk is a link call, so it works whether Claudesk is in front or not. Keys (arrows, ⏎, Esc, tokens) land wherever Claudesk has focus inside the workspace, the CC terminal or the Prompt editor (`keys`), and a **Focus Claudesk** key brings the window forward (an agent tile does too). With the link down those keys are **disabled, never sent as keystrokes**.
  - **The shortcut row (⌘Tab, ⌘Space, ⌃↑, ⌘C/V/Z) is the one HID exception.**
  - Bluetooth HID otherwise serves Keyboard & mouse, Unlock and Launch Claudesk. Plan and research: the M5 archive; design: `arch.md` → "Milestone 5 design detail". Exit: a working day with the tiles agreeing with the filmstrip, plus the security check (an unpaired device fails the TLS handshake on every leg; on an untrusted network nothing listens on the Mac's Wi-Fi address).
- **D2 = hybrid** (operator, 2026-12-18):
  - Claudesk listens on its **tailnet address always**, and on its **Wi-Fi address only on networks marked trusted** in Claudesk (keyed by gateway MAC + subnet; the SSID would need Location Services), **never `0.0.0.0`**.
  - **The phone asks the Wi-Fi network where the Mac is every time; else a QR code; the tailnet only on a tap** (operator, 2026-12-24, WP9: the Mac's address changes "even just between home and office", "drop the remembered addresses", "it should NOT switch to Tailscale by itself"). `Mdns` looks up the Mac's own `.local` name (learned while connected, never logged); then the last code's address; then the strip offers Retry Wi-Fi and the Claudesk panel Scan code / Use tailnet (since M8 WP2) while Wi-Fi is retried quietly. A code without `code=` only updates the address (no exchange, same `fp`). Tailscale stays **off** on the phone day to day: turn it off again after a driver needed it. One attempt at a time: Claudesk keeps only the newer of two connections from the same phone. Detail: arch → D2.
  - **No Bluetooth for the link.**
- **Pairing:** Claudesk shows a QR code (address(es), its certificate fingerprint, a 2-minute single-use code); the phone scans it with Google's code scanner, and the operator clicks **Confirm** on the Mac. Then **mutual TLS 1.3 with pinned certificates**. One phone ↔ one Claudesk; Unpair confirms first.
- **WPs:**
  - **WP1 probe** — ✅ done 2026-12-18, verdicts in `probes.md` §M5 WP1:
    - only the Wi-Fi leg needs `ACCESS_LOCAL_NETWORK` (the tailnet leg doesn't);
    - ~~Bonjour first~~ **no Bonjour in Claudesk** (its M21 dropped it); since WP9 the phone looks the Mac up by the `.local` name macOS itself announces, never by a stored `hello.lan`;
    - the link key is StrongBox;
    - the code scanner stays (no `CAMERA`; its Google telemetry transport accepted, operator);
    - Mandarin is `cmn-Hans-CN` (both recognizers refuse `zh-CN`), 5.8 % CER = go.
    - Tools: the **`probe` build type** (`com.claudesk.companion.probe`, `app/src/probe/`; **removed in WP4 Phase 3**; to recover it follow the recipe in `probes/m5wp1/drive-link.sh`'s header: the source, the build type and its `probeImplementation` line from commit 476ea9e; the WP1 probe app is uninstalled). Driver: `probes/m5wp1/drive-link.sh wifi|tailnet|discover|scanner|scan <out>` (phone unlocked; `MOBILE_DATA=off` for tailnet), with `tls-echo.py` (one address, mutual TLS, pinned). Zh: `LANG_TAG=cmn-Hans-CN bash probes/m4wp2/run-probe.sh caps|download|dictate …` + `score-cer.py`.
  - **WP2: the `feature-request` to Claudesk** — ✅ sent 2026-12-18 (commit 43b08e7): `workflow-system/outbox/2026-12-18-claudesk-companion-m5-companion-link.md`. **Claudesk's reply** (read 2026-12-18, archived in `workflow-system/inbox/archive/`): taken as its milestone **M21**, protocol v1 adopted with 11 changes, all folded into arch → "Protocol v1 (as adopted by Claudesk M21)" and WP3–WP9. A direct follow-up got `hello.lan` accepted and requests confirmed in arrival order (except after a `timeout` error). No ⌘⇧M Pair Phone key (operator). Claudesk will send a note when its dev build (port 47824, `identity = "dev"`) can be paired: WBS 9.1b;
  - **WP3: the stand-in listener** — ✅ done 2026-12-18: `probes/m5wp3/fake-claudesk.py` speaks protocol v1 as Claudesk adopted it (limits, error codes, per-workspace key target, fixture timelines incl. a restart, faults, unpair) and pairs like Claudesk §D (`--pair`: QR + `payload.uri`, mode 600; `--confirm yes` for agent runs). Bind the Mac's tailnet address, `--port` of your choice (never 47823/47824). Usage: its header; client: `link-client.py`; self-test: `test-fake-claudesk.sh` (in the guard suite). Pairing mode accepts an unpinned certificate through libssl's verify hook (`ctypes`, self-checked);
  - **WP4: link core** — ✅ done 2026-12-19 (commit eda6365; `workflow-system/state/archive/m5-wp4-link-core.md`; its review's 3 MAJOR + 8 MINOR are backlogged, best fixed as WP5's first phase):
    - the M5 permissions (`INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_LOCAL_NETWORK`), `LinkKey`, pins, `LinkHub` and the strip's second line (`Link: tailnet` / `Link: Wi-Fi`, `Claudesk link: off|connecting…|not paired`, `Link refused: …`, ` (dev build)` for `identity=dev`; the Wi-Fi grant's notice + Allow);
    - **a locked link key reads `Refused(key_locked)`** ("unlock the phone with your PIN"), not a network error; the next UI return retries;
    - **the link outlives the UI only while `HidService`'s foreground service runs** (a paired Mac): Android 17 cuts a background app's network otherwise, so it drops `ui=away` and reconnects in ~0.1 s on return (operator: keep as built; revisit at M7);
    - driver: `bash probes/m5wp4/drive-link.sh export|tailnet|wifi|both|lan-learn|drop|silent|pong|version|pair-again|request|idle|restart|local-network|many|reset|strip|all <out>` (phone unlocked, Tailscale on; `all` ~6 min, run it in the background; `strip` stays last in `all`, since it deletes the link key), self-test `test-drive-link.sh`;
    - debug extras: `--es linkSeed <payload uri>`, `--ez linkExportCert true`, `--ez linkForget true` (pins + key), `--es linkStaleLan <host:port>` (as if the Mac had moved), `--ez linkOff true`, `--ez linkReconnect true`, `--es linkRequest activate|keys-over-limit|picker-bad|focus-ws1` (stand-in only), `--es uiMode KeyboardMouse|Companion` (pick a mode without a tap);
  - **WP5: pairing** — ✅ done 2026-12-21 (ship 8f167c2; `workflow-system/state/archive/m5-wp5-pairing.md`; the operator paired the Pixel with Claudesk's dev build for real, WBS 9.1b handshake half; its review's 3 MAJOR + 5 MINOR are backlogged, best fixed as WP6's first phase):
    - **Phase 1** fixed WP4's review: `LinkHub` → `LinkEngine` behind `LinkDeps`/`LinkChannel`, every control task guarded (`link: control error err=<Class>`, then a retry); a first-read TLS error is "pair again" only for an **alert** (BoringSSL's `*_ALERT_*`), a reset is the network; the Wi-Fi Allow opens the app's settings once Android stops asking; `slot: null` from the 10th workspace is kept.
    - **Pairing:** the strip's link line offers **Pair** (not paired) and **Claudesk** (the panel: Pair again and Unpair, each confirmed). Google's scanner → `LinkHub.pairUri` → `PairingFlow`: **one leg at a time** (Wi-Fi first, since WP9; the tailnet only if that failed before `pair` was sent: every attempt spends the code), `pair {code, phone_label}` (= `Build.MODEL`, operator-approved), and on `result ok` the pins are stored and **the same connection becomes the link**. A failed re-pair keeps the old pins. Unpair sends `unpair {}` when up, then deletes the pins and the link key.
    - Drivers: `bash probes/m5wp5/drive-pair.sh ok|declined|wrong|not-pairing|unreachable|mismatch|replace|unpair|all <out>` (intents only, under 2 min for `all`), `drive-panel.sh panel <out>` (dry_tap; never screenshots the scanner, which shows the camera), `drive-allow.sh denied <out>`; self-tests `test-drive-{pair,panel,allow}.sh`.
    - Debug extras: `--es pairPayload <uri>` (the scan bypassed, the real flow), `--ez pairCancel true`; `--ez linkForget true` now unpairs.
  - **WP6: live tiles + keys + Focus Claudesk** — ✅ done 2026-12-21 (ship 3068624; `workflow-system/state/archive/m5-wp6-companion-over-the-link.md`): Phase 1 fixed WP5's review, split `LinkHub.kt`, takes a Wi-Fi-only QR (`ts=` optional) and starts a request's 10 s clock at the head of the line (Claudesk's serial ~7 s deadline); Phase 2 the tiles (name + dot, outline on center stage), New, Focus Claudesk and the Claudesk line (Focus Claudesk + notice / key target); Phase 3 the keys. Driver: `bash probes/m5wp6/drive-companion-link.sh tiles|keys-tiles|down|surface|nine|keys|target|commands|picker|phrases|scroll|hold|legs|all <out>` (stand-in only; the operator's real pairing is set aside and put back at exit; `dry_tap`), self-test `test-drive-companion-link.sh`. Claudesk's standalone dev build for real checks: `~/Applications/Claudesk Dev.app` (port 47824; one dev-identity Claudesk at a time);
  - **WP7: Clear, Restore, eight short replies, the project picker, the scroll strip for both panels** — ✅ done 2026-12-23 (ship 2479d87; `workflow-system/state/archive/m5-wp7-link-only-keys.md`; its review findings were fixed in WP8), in layout A (as-built: arch → "Phone side"). Clear needs a second tap within 3 s; Restore shows only with Workflow features on in Claudesk; to try it, `../claudesk-scratch/restore-test` (`reset.sh` re-seeds its handoff);
  - **WP8: dictation over the link + 中文** — ✅ done 2026-12-23 (ship cfe19ab; `workflow-system/state/archive/m5-wp8-dictation-over-the-link.md`; as-built: arch → "Dictation over the link" and "Languages"). Dictate pins the center-stage workspace; keys, text and Send share one ordered queue; hold Dictate (idle) for English / 中文; after a Send the phone asks for that workspace's Docs tab (`show_docs`, Claudesk ≥ v0.12.1);
  - **WP9: the real Claudesk** — ✅ done 2026-12-24 (ship e12f60f, review fixes 3291fd0; `workflow-system/state/archive/m5-wp9-integration-real-claudesk.md`; verdicts in `probes.md` §M5 WP9): the security exit check passes on both legs and with Trust off; pairing, dictation, Send and the Docs tab work on the real dev build; the phone finds the Mac by name (above).
    - `probes/m5wp9/check-refusals.sh open|closed tailnet|wifi --port 47824` (Claudesk's Phone sheet closed; a live QR accepts unpinned certificates); `drive-real.sh wifi|moved|tailnet <out>` (Claudesk Dev up with a scratch workspace on center stage; it sends one harmless prompt; `tailnet` needs Tailscale on, `moved` needs it off).
    - While a phone is paired, Claudesk's sheet offers Unpair and (since Claudesk `3b377ea`) **Show address code**: a QR with no `code=` that only gives the phone the Mac's address (scanned OK 2026-12-24; untested on a network that blocks multicast).
    - A device check that waits for a link state line must allow for the state already being there: an unchanged state logs nothing.
  - **WP10: acceptance** — **go, provisional** (operator, 2026-12-24; `probes.md` §M5 acceptance): the release app is paired with the installed Claudesk v0.12.1 and in daily use. The working day is owed: SURFACE-2026-12-24-M5-DOGFOOD-DAY-VERDICT. Capture: `probes/m5wp10/day.sh start|stop|count` (read-only).
  - Order: WP2 + WP1 → WP3 → WP4 → WP5 → WP6 → WP7 → WP8 → WP9 → WP10.
- **Facts (2026-12-18):**
  - Tailscale runs on the Mac, on a tailnet with ~27 peers, so **mutual TLS is the real gate on the tailnet leg**.
  - **Tailscale is installed on the Pixel** (WP1, 2026-12-18). Android runs one VPN at a time, so Pixel VPN must not hold always-on. Away from home the tailnet leg is slower (~300 ms relayed on the hotspot, ~400 ms on cellular); with no upstream, an already-up Tailscale goes direct after one timeout.
  - Target SDK 37 blocks local-network TCP without `ACCESS_LOCAL_NETWORK`, and a missing grant shows up as a **timeout**, not an error. The tailnet leg is exempt (WP1).
- **M5 rules:**
  - **No addresses, device names, fingerprints, pairing codes or dictated text in logs**: the leg (`tailnet`/`wifi`) and counts only.
  - **Never bind a listener (probe or stand-in) to `0.0.0.0`**: one named address only.
  - **`deliver_text` never sends;** `send_prompt` only on a separate press.
  - **Dictation is link-only:** it goes to the workspace pinned at the tap, whatever has the Mac's focus. A leg drop ends it, and a segment with no clear answer says "May have arrived — check the Mac:". The HID dictation path (`TextRun`, ⌘⇧O) is gone since WP8.
  - Claudesk-side work only goes through the inbox (WP2); reading `../claudesk` stays read-only.
- The M4 dogfood day (SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT) is still owed. It isn't an M5 WP, and its Usage Copy feeds WP7.1 if it lands first.

**Milestone 4: Companion mode over Bluetooth** (closed 2026-12-18, **go, provisional**: the dogfood day is carried by the backlog item above; archive `workflow-system/product/archive/milestone-4-companion-mode-over-bluetooth/`, design `…/arch-m4-design-detail.md`). Companion drives Claudesk through its hotkeys over HID:
- 30 keys (agent tiles ⌘⇧1–9 + New ⌘⇧N, tokens, ⏎, arrows, shortcut row);
- **Dictate**: near-streaming. Each segment goes into the Prompt panel as it is finished (one `deliver_text` since M5 WP8); the operator corrects by dictating; **never an automatic Send**. A swipe up = Send, or, while dictating, stop then send. The key colour shows the state (red = errors only); punctuation comes from `EXTRA_ENABLE_FORMATTING`.
- **Still-live facts and rules:**
  - An agent key focuses that workspace's **CC terminal**, so the nav keys answer `AskUserQuestion` directly.
  - Return in the Prompt editor is a newline.
  - **No dictated or typed text in logcat:** key names and counts only (`companion key=agent3`, `text: N keys`).
  - New debug extras go in `src/debug`, their switches in `DebugHooks` (`src/main` only reads them; the gate checks).
  - The mic runs only while Companion is in front (no microphone FGS).
  - `RECORD_AUDIO` is asked at the first Dictate tap.
  - While dictating, the tiles, New, Clear, Restore and Esc are off; the shortcut row stays on (M5 WP8).
  - A product correction from the operator goes into arch/WBS/roadmap/CLAUDE.md the same session (memory `propagate-design-corrections-immediately`).
- **Tools:**
  - **Recognizer probe:** `bash probes/m4wp2/run-probe.sh caps|dictate …` (installs only a changed APK; aborts on a Play Protect dialog or a probe that never starts). Audio: `bash probes/m4wp2/make-audio.sh`.
  - **Drivers** (dry run only):
    - `probes/m4wp3/drive-companion.sh dry|usage|mode|disabled|all` (HID keys and the usage sheet);
    - `bash probes/m5wp8/drive-dictation-link.sh gates|english|chinese|stopsend|pinned|tapcancel|left|drop|refused|swipe|all <out>` (M5 WP8; needs Tailscale on the phone; the stand-in only).
  - **Greenlit Mac-side:** `probes/m4wp1/drive-focus.sh` (reads Claudesk's focus through its accessibility tree via `ax-focus.sh`). `probes/m4wp1/remote-scratch/` is a Docker ssh host for a throwaway remote workspace.
  - **Debug extras:**
    - `--es dictationAudio <file in files/speech/>`;
    - `--es dictationLang en-US|cmn-Hans-CN` (M5 WP8; saved like the operator's own choice);
    - `--ei imeInputType/imeOptions N` (negative resets).
- **WP history:** `workflow-system/product/archive/milestone-4-companion-mode-over-bluetooth/wbs.md`.

**Milestone 3: Biometric login key** (closed 2026-12-13, **go**; final 2026-12-15 on the operator's report.) The release app holds the operator's **real** password, and a real Unlock typed it in full. Archive: `workflow-system/product/archive/milestone-3-biometric-login-key/`. Design: `workflow-system/product/archive/milestone-3-biometric-login-key/arch-m3-design-detail.md`. Evidence: `probes.md` §M3 acceptance.
- **Vault:** get it only from `VaultHub`, call it off the main thread; sealed results, never throws.
  - Two key/file slots, so a cancelled Replace keeps the old password. An unreadable blob reads as `Invalidated`.
  - The prompt is `BiometricGate` (`Class3(CryptoObject)`, no PIN fallback; "Try face again" sits behind "Verify another way" on API 37.2).
  - Set, Replace and Unlock run through `secrets/PromptFlow` on `VaultThreads`, never a screen's scope.
- **Unlock key** (`ui/keyboard/UnlockKey.kt`): password stored + link ready → the prompt; link down → disabled; nothing stored → the sheet.
  - `hid/SecretRun` types one `HidItem.Secret` (press, 12 ms, release, 12 ms, 40 ms) and stops at the first failed `sendReport`. Other input is refused while it types.
  - After a full run the key reads **"⏎ Log in"** for 60 s (prior `next-step-under-the-thumb`).
- **Debug checks:**
  - `scripts/check-vault-selftest.sh` (`--ez vaultSelfTest true` with `--ez hidDisconnect true`; a debug start with no action and no extras, like Android's own after an install, leaves the HID service off);
  - `probes/m3wp3/drive-sheet.sh sheet com.claudesk.companion.debug <out>`;
  - `probes/m3wp4/drive-unlock.sh keys|empty|capture`: debug app only, banner-gated, refuses the release app.
  - The debug app shows as "Companion DEBUG" on the launcher.
- **M3 rules:**
  - **The real password never reaches the agent**, a probe, a test, a log or a commit. Device checks use a dummy the operator types.
  - **Logs carry counts only.** For the real password the count is its length, so record only "full" or "short", never the number.
  - **Never test Unlock on the logged-in Mac:** the password would land in whatever has focus.
  - The agent can't pass a biometric, so prompt checks are verify-human.

**Milestone 2: Keyboard & mouse mode** (closed 2026-12-12, **go**; final 2026-12-15 on dogfood feedback and a clean soak count). Archive: `workflow-system/product/archive/milestone-2-keyboard-and-mouse-mode/`. Design: `workflow-system/product/archive/milestone-2-keyboard-and-mouse-mode/arch-m2-design-detail.md`.
- **Link:** the app connects by itself and counts the link **ready** 300 ms after CONNECTED. Input is **blocked, never buffered**; one retry, 5 s timeout, idle stop 10 min after the UI leaves. Pair a Mac / Forget (confirmed).
- **Typing:** Gboard → our `InputConnection` → `ImeTranslator` → `HidHub`.
  - `KeyMapper` covers ASCII + the Mac's whole U.S. Option layer. Anything else is named on the strip ("Not sent: 🙂").
  - Sticky ⌘ ⌥ ⌃ ⇧, Esc, Tab, arrows, ⌫, ⏎, and Launch Claudesk. **Since WP4 a Gboard tap with the link up types on the Mac**, so device checks that tap keys run in the dry run.
- **Trackpad, not trackpoint:** one finger moves the pointer, two fingers scroll, a tap on the pad does nothing, and clicks come from the Left/Right buttons (hold Left + move = drag). Pointer speed 0.25–4×.
- **⚠️ Any gesture loop that sends input (key repeat, pointer) must cancel in a `finally`** (WP4 review CRITICAL; `KeyRepeat.during`, `PointerController`).
- **Debug extras on MainActivity:**
  - `--ez hidConnect true`;
  - `--ei idleStopSec N`;
  - `--es fakePairedMac 00:00:00:00:00:01` (clear with `"''"`; it drops a live link to the real Mac);
  - `--ez hidDryRun true|false` (nothing reaches the Mac; each send logs a summary);
  - `--ez hidDisconnect true|false`.
- **Device checks:**
  - `probes/m2wp4/drive-keyboard.sh dry` (or `MAC_GREENLIGHT=1 … mac|launch`);
  - `probes/m2wp5/drive-pointer.sh dry|disabled|speed` (or `MAC_GREENLIGHT=1 … mac`);
  - `probes/m2wp6/soak.sh start|stop|count`: a soak passes on `failed_wakes=0 connecting_at_end=0 send_failed=0`. The capture in `probes/m2wp6/run-2026-12-12/` is gitignored.

**Milestone 1** (feasibility probes, closed 2026-12-09, **go**; evidence in `probes.md`; archive `workflow-system/product/archive/milestone-1-feasibility-probes/`):
- ASCII over HID is faithful, but non-ASCII needs Option sequences.
- The link is on demand (~1 s wake).
- Our code gets the HID role on the Pixel.
- A release `adb install` shows no developer-verification prompt.
- Edge-to-edge is enforced on API 37.
