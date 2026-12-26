# Backlog

**The SURFACE-2026-12-25 items below are Milestone 8** (`workflow-system/product/wbs.md`, WP2–WP5); each is deleted here when it ships.

## SURFACE-2026-12-25-LINK-RETRY-WIFI-WHEN-UNREACHABLE
- **Source:** operator, dogfooding the release app (2026-12-25)
- **Target level:** task:plan
- **Type:** new-work
- **Summary:** When Claudesk can't be reached on Wi-Fi, the strip should also offer **Retry Wi-Fi**, so a tap tries again at once.
- **Context:** In that state (`LinkState.AskLeg`, `LINK_ASK_LEG`) `linkView` offers Scan code, plus Use tailnet when there is a tailnet address, while Wi-Fi is retried in the background. Retry Wi-Fi exists (`LinkHub.retryWifi()`) but is shown only after the tailnet has failed.
- **Suggested action:** offer the existing Retry Wi-Fi in that state too. The line has two button slots (`action`, `action2`) and this makes three choices, so the layout needs a decision.
- **Priority:** high
- **Status:** open, planned in Milestone 8

## SURFACE-2026-12-25-KEYS-FOLLOW-PANEL-TOGGLE
- **Source:** operator, dogfooding the release app (2026-12-25)
- **Target level:** feature:spec
- **Type:** new-work
- **Summary:** Some existing Companion keys should act on the left or right panel according to the ◧/◨ toggle, as the scroll strip does.
- **Context:** Today the toggle (`CompanionController.scrollPanel`) only picks what the scroll strip moves. The typing keys and arrows go to the workspace's focus record in Claudesk (terminal or Prompt), whatever the toggle says. Related: SURFACE-2026-12-23-RIGHT-PANEL-NAVIGATION (the Docs list and the other right-panel tabs).
- **Decided (operator, 2026-12-26):** all of them, one target; design in arch → "Milestone 8 design detail".
- **Suggested action:** The link's `keys` request goes by Claudesk's focus record, so sending keys to a chosen panel probably needs a Claudesk change; check `companion-link.md` §F first.
- **Priority:** high
- **Status:** open, planned in Milestone 8

## SURFACE-2026-12-25-PROJECT-PICKER-ON-PHONE
- **Source:** operator, dogfooding the release app (2026-12-25)
- **Target level:** feature:spec
- **Type:** new-work
- **Summary:** Show Claudesk's project picker (New workspace) on the phone, for use over the tailnet, when the Mac's screen isn't in view.
- **Context:** The "+" tile opens the picker on the Mac, and ↑ ↓ ⏎ Esc work it through the link's `picker` request (up / down / enter / cancel). The phone shows only that the picker is open, not its rows or the highlighted one, so from another place the operator picks blind.
- **Suggested action:** spec it with a `feature-request` to Claudesk: the phone needs the picker's rows, and probably a way to open a chosen one, neither of which the companion code uses today. Decide whether the list also shows on Wi-Fi.
- **Priority:** high
- **Status:** open, planned in Milestone 8

## SURFACE-2026-12-25-PICKER-NEW-OR-EXISTING-FOLDER
- **Source:** operator, dogfooding the release app away from home (2026-12-25)
- **Target level:** feature:spec (with SURFACE-2026-12-25-PROJECT-PICKER-ON-PHONE, as its second step)
- **Type:** new-work
- **Summary:** From the phone's workspace picker, start a project in a **new folder**, or open an **existing folder** that isn't in Claudesk's project list yet. Away from home there is no way to do either today.
- **Scope (operator):** simplified. Not a replica of the desktop experience, and not something that takes forever to deliver; if it can't be kept simple, it isn't wanted.
- **Context:** On the Mac, "Open Folder…" is the native macOS folder dialog, then a sheet with agent, profile, model and drive mode (`ProjectPicker.tsx`, `NewProjectSheet.tsx`). The link can't work that dialog, so this needs new Claudesk commands. Claudesk's `add_project(path, initial)` already adds a folder with default settings when `initial` is left out.
- **Proposed simple version (agent, not yet agreed):** a short list of projects folders, set on the Mac; the phone shows them as a choice and remembers the last one used. New folder = type or dictate a name, and Claudesk creates it there and opens it. Existing folder = a flat list of the chosen folder's subfolders not yet in the project list; tap to open. Default settings, no sheet. Left out: browsing the whole disk, nested folders, rename, delete, git clone. Claudesk builds the path itself and accepts only a plain folder name, so the phone can't reach outside the listed folders.
- **Answered (operator, 2026-12-25):** projects are in several places, but mostly in two folders, one for work and one personal. Their paths stay out of this public repo; they are set in Claudesk on the Mac.
- **Suggested action:** put it in the same Claudesk `feature-request` as the picker list.
- **Priority:** high
- **Status:** open, planned in Milestone 8

## SURFACE-2026-12-25-DICTATE-TAP-SHOWS-PROMPT-TAB
- **Source:** operator, dogfooding the release app (2026-12-25)
- **Target level:** feature:plan
- **Type:** new-work
- **Summary:** Tapping Dictate should switch Claudesk's right panel to the **Prompt** tab at once, not when the first words arrive.
- **Context:** Today the tab changes only with the first `deliver_text` (`linkBridge.ts`: it fronts the Prompt when that workspace is at center stage). An empty `deliver_text` is a no-op by design, and there is no command to show the Prompt.
- **Needs Claudesk:** yes, a small command that shows the Prompt tab, like the existing `show_docs`. No ⌘⇧O over Bluetooth instead (prior `companion-talks-to-claudesk-not-the-os`).
- **Suggested action:** add the command to the same Claudesk `feature-request` as the picker; the phone sends it when a dictation starts. Dictation must start whether or not it succeeds.
- **Priority:** high
- **Status:** open, planned in Milestone 8

## SURFACE-2026-12-25-SEND-FOCUSES-LEFT-PANEL
- **Source:** operator, dogfooding the release app (2026-12-25)
- **Target level:** feature:plan
- **Type:** new-work
- **Summary:** After dictating and swiping up to send, the focus should move to the **left panel** (the Claude Code terminal) by itself.
- **Context:** `deliver_text` sets the workspace's focus record to the Prompt, and nothing in the link's `send_prompt` route sets it back, so the keys pressed next (1-5, A-C, ⏎, arrows) still go to the Prompt. After a send the phone also opens the Docs tab (`showDocs`, operator 2026-12-16 and 2026-12-23).
- **Assumed (agent; the operator can correct):** the Docs tab still opens on the right, only the focus moves; the phone's ◧/◨ toggle goes to ◧ too; a refused send moves nothing.
- **Needs Claudesk:** preferably: `send_prompt` moves the focus to the terminal itself once it succeeds. The phone could send `focus_workspace` after a send instead, with no Claudesk change, but that also brings Claudesk's window to the front and switches to that workspace, even if the operator has moved on.
- **Suggested action:** put it in the same Claudesk `feature-request`. Plan with SURFACE-2026-12-25-KEYS-FOLLOW-PANEL-TOGGLE: both decide where keys land.
- **Priority:** high
- **Status:** open, planned in Milestone 8

## SURFACE-2026-12-13-RESTORE-PIXEL-DEV-SETTINGS
- **Source:** feature:build (M4 WP2 Phase 2), operator request
- **Target level:** product:finalize (the **final** roadmap milestone's cycle close; that came on 2026-12-24, when M7 closed with M6)
- **Type:** gap
- **Summary:** For development, the operator turned **off** Developer options → *Verify apps over USB* on the Pixel 8a (2026-12-13), after Play Protect's "Send app for a security check?" dialog silently blocked a driver's `adb install` for ~30 min. USB debugging is on as well. Both are loosened only while development lasts.
- **Context:** the Pixel is the operator's main phone too. Operator: "when we reach the final milestone, remind me to turn it back on and disable the usb debugging". Memory `restore-pixel-security-at-final-milestone`.
- **Suggested action:** at the final milestone's `/product-finalize`, remind the operator to (1) turn *Verify apps over USB* back on and (2) turn USB debugging off (and Wireless debugging, if on). The operator changes both settings; the agent never does.
- **Priority:** medium
- **Status:** deferred — reminded the operator 2026-12-24; open until they say both are changed (or that development goes on)

## SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT
- **Source:** feature:build (M4 WP6 Phase 2, 2026-12-17)
- **Target level:** product:wbs (M4 acceptance; read at M5 planning)
- **Type:** gap
- **Summary:** M4's exit criterion, one real working (or conference) day driving Claudesk from the release app with prompts by dictation and no headset or physical keyboard, hadn't happened when WP6 closed. The release build is installed and live: a2357a4 on 2026-12-17, then **7341f63 (WP7–WP9) on 2026-12-18** (`probes.md` §M4 acceptance). M4 is **go, provisional** (operator, 2026-12-18: closed before the day) until the operator reports the day.
- **What to collect when the day happens:**
  - the Usage view's **Copy** (⋯ → Usage → Copy: one `name count` line per key, zeros included). **It is cumulative since the first release run (2026-12-17)**: take a baseline Copy before the day, or read the day as a difference;
  - what was missed or awkward, and any moment a keyboard or headset was needed;
  - notable mishearings, for `VocabularyFixups`;
  - optionally, the passive capture's counts if it was still streaming: `probes/m4wp6/run-2026-12-18/companion.log` (gitignored, started 11:12 on 2026-12-18; the 2026-12-17 one died with the Mac's restart). Use `grep -c 'companion key='` and the `dictation:` / `text: N keys` lines: key names and counts only, never dictated text.
- **Suggested action:** record the report in `probes.md` §M4 acceptance (day, used / never touched, missed, dictation notes) and set the verdict to go, final (or name the fix). Feed the button-set part into SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS. Stop the capture when done if it's still running.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M4 closed 2026-12-18)

## SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS
- **Source:** feature:build (M4 WP6 task 6.4, 2026-12-17); rewritten 2026-12-23 after M5 WP7 built the M5 layout
- **Target level:** product:wbs
- **Type:** new-work
- **Summary:** Revisit Companion's key set once real use has been counted: drop or demote the keys nobody touches, and add what was missed.
- **Context:** The key set is M5 WP7's layout A (arch → "Phone side"). Every key has a usage count (⋯ → Usage → Copy), including the eight short replies. Candidates never tried: Stage (⇧⌘↵) and hold-to-talk on Dictate.
- **Suggested action:** read the Usage Copy from SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT, or from SURFACE-2026-12-24-M5-DOGFOOD-DAY-VERDICT, and propose the changes.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M5 closed 2026-12-24): waits for the Usage Copy

## SURFACE-2026-12-19-LINK-KEY-UNLOCKED-DEVICE-REQUIRED
- **Source:** feature:build (M5 WP4 Phase 3, device run)
- **Target level:** product:arch
- **Type:** gap
- **Summary:** The link key's `setUnlockedDeviceRequired(true)` (arch → Pairing and authentication; Claudesk's M21 ask) made every TLS handshake fail with keystore2 `Required super decryption key is not in memory … Error::Rc(LOCKED)` while the phone counted as unlocked (`dumpsys trust`: `deviceLocked=0`, no trust agent trusted), twice after the operator's ordinary unlocks; after a lock + PIN unlock the link came up in 143 ms.
- **Context:** If the operator's usual unlock (face, fingerprint, Active Unlock) doesn't restore the unlocked-device super key, the link stays down all day until a PIN unlock. The app currently reads the failure as a network error (`SSLHandshakeException`) and would retry with backoff, never saying why. WP1's probe keys didn't set the flag, so this was untested.
- **Decided 2026-12-19 (operator: "test, then decide", then **A** at Phase 3 verify-human):** PIN, fingerprint and face each unlocked the key in a test; the two failures didn't reproduce. The flag stays; a refused key is now classified `Refused(key_locked)` (no backoff retry), built in M5 WP4 Phase 3 (P3.8).
- **Suggested action (remaining):** in the dogfood capture (SURFACE-2026-12-24-M5-DOGFOOD-DAY-VERDICT), count `key_locked` refusals and the `why=` chains, to learn which unlocks leave the key locked. (The strip's words and the arch line shipped in M5 WP4 Phase 5.)
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M5 closed 2026-12-24): read with the dogfood capture

## SURFACE-2026-12-19-FAKE-CLAUDESK-SELFTEST-FLAKY-IN-SUITE
- **Source:** feature:build (M5 WP4 Phase 3); reworded 2026-12-24 (paydown WP3)
- **Target level:** product:wbs
- **Type:** tech-debt
- **Summary:** very rarely, a correct pairing in `probes/m5wp3/test-fake-claudesk.sh` ends with `closed reason=eof (no result)`: the stand-in closed the connection without answering.
- **Context:** seen three times: once unnamed (2026-12-19), and twice on 2026-12-24, in "neither of those spent the code" and in "a Wi-Fi-only code pairs" (which uses the default 10 s pair wait, so the short wait isn't the cause). Not reproduced in 230 repeats of the exchange under load, nor in three whole copies at once. Only the stand-in and its test client take part, so it isn't the app. A fourth failure the same day was a different case, "a stdin n declines": the test client died with a Python error at its start (the suite cut the reason off; it now shows 15 lines). That case starts its server without the retry the others have, so a taken port or a slow start is the first thing to check. It passed alone right after.
- **Suggested action:** a failing case now prints the last lines of the server's log, and an `openssl` failure has its own line. On the next failure, read the reason there and fix that.
- **Priority:** low
- **Status:** deferred: waits for the next occurrence

## SURFACE-2026-12-19-LINK-NEEDS-HID-FGS-IN-BACKGROUND
- **Source:** feature:verify-self → build (M5 WP4 Phase 4, F9b)
- **Target level:** product:arch
- **Type:** gap
- **Summary:** Android 17 blocks a backgrounded app's network (`dumpsys netpolicy`: firewall rule `<uid>-background-default`, blocked reason `APP_BACKGROUND`) a few seconds after the UI leaves, unless a foreground service holds the process. The link's 10-minute idle stop (arch → `LinkHub`: "inside the existing process, no new foreground-service type") therefore holds only while `HidService`'s `connectedDevice` FGS runs. Measured: with the FGS (a paired Mac, even unreachable) the link stayed up until the idle stop closed it; without it (HID disconnected, no paired Mac, Bluetooth off) it dropped `SocketException` 6.6–10 s after the UI left, logged `ui=away`, not retried until the UI returned (up again in ~100 ms).
- **Context:** In everyday use the HID service is up, so nothing changes. It matters when HID is off and for M7 (remote over Tailscale, Mac out of Bluetooth range: the HID FGS still runs while a Mac is paired). The cost of the gap is a ~100 ms reconnect and a fresh snapshot on return, never a wrong action.
- **Suggested action:** keep as-built (recommended: the reconnect on return is ~100 ms and the strip will say "connecting…"); revisit if dogfooding shows stale tiles after a return. The alternative is for `LinkHub` to hold `HidService`'s FGS (same `connectedDevice` type, so arch's "no new type" stands) while the link is up. Operator question at WP4 Phase 4 verify-human; arch's `LinkHub` line now states the dependency.
- **Priority:** low
- **Decided 2026-12-19 (operator, WP4 Phase 4 verify-human): A, keep as built.** The link holds no foreground service of its own.
- **Status:** deferred: revisit if dogfooding, including remote use, shows stale tiles after a return (M7 closed 2026-12-24 without a build)

## SURFACE-2026-12-23-RIGHT-PANEL-NAVIGATION
- **Source:** feature:verify-human (M5 WP7 Phase 3)
- **Target level:** product:wbs
- **Type:** new-work
- **Summary:** From the phone, pick a document in the Docs tab's list (the panel's top half), and later work the other right-panel tabs (Prompt, Editor, Diff, Terminal).
- **Context:** The scroll strip moves the document only. The operator, 2026-12-23: "how to interact with the top half can be something we tackle later. I don't need to use it that often. and how to interact with the other tabs can be even much much later." Both need new Claudesk link commands.
- **Suggested action:** weigh the Docs list at the next milestone's planning; leave the other tabs until asked.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M5 closed 2026-12-24)

## SURFACE-2026-12-24-M5-DOGFOOD-DAY-VERDICT
- **Source:** feature:ship (M5 WP10)
- **Target level:** product:wbs (M5 acceptance)
- **Type:** gap
- **Summary:** M5's exit criterion, a working day in which the phone's agent keys agree with Claudesk's filmstrip at all times, hadn't been run when WP10 closed. M5 is **go, provisional** (operator, 2026-12-24) until the operator reports.
- **What to collect:**
  - any tile whose name, order or dot was wrong, and when;
  - moving between home and office with Tailscale off (Wi-Fi with no tap; the office network needs Trust once); off Wi-Fi, the strip offers Use tailnet and never takes it (WBS 10.0);
  - any use from another room or building (RC, and Companion after Use tailnet): what worked and what was missing. M7 closed without its one-hour trial;
  - what was missed or awkward in the button set, and the Usage view's Copy, which also serves SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT;
  - the capture: `bash probes/m5wp10/day.sh stop probes/m5wp10/run-day` (started 2026-12-24 10:52; it dies with a Mac restart). A pass has `tailnet_untapped=0` (and any `tailnet_after_change` read by hand), `refused=0`, `control_errors=0`, and every drop recovered or explained.
- **Suggested action:** record the report in `probes.md` §M5 acceptance and set the verdict to go, final (or name the fix). Stop the capture.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M5 closed 2026-12-24): waits for the operator

## SURFACE-2026-12-26-M5WP1-DRIVE-LINK-SELFTEST-MOBILE-DATA
- **Source:** product:context (M8 planning), running `probes/test-check-probes.sh`
- **Target level:** task:plan
- **Type:** gap
- **Summary:** `probes/m5wp1/test-drive-link.sh` fails its three `MOBILE_DATA=off` checks (data restored on at exit), so `probes/test-check-probes.sh` reports 1 failure of 140.
- **Context:** the same three fail on a clean checkout of `503c015`, so it predates M8. The gate doesn't run this suite. The driver is M5 WP1's probe; nothing current uses it.
- **Lead:** in those cases the stand-in listener can't bind (`tls-echo: bind failed (OSError, errno 49)`, address not available), so it looks like the Mac's current addresses, not the driver's restore step. Likely cause (2026-12-26): Tailscale is stopped on the Mac, and `tailscale ip` still prints an address no interface holds. Not confirmed with it running.
- **Suggested action:** make the test bind an address that always exists, then see whether the three checks pass.
- **Priority:** low
- **Status:** open

## SURFACE-2026-12-26-COMPANION-KEYS-CRUSHED-AT-LARGEST-FONT
- **Source:** feature:verify-self (M8 WP2)
- **Target level:** task:plan
- **Type:** gap
- **Summary:** At Android's largest font size (2.0) the Companion token, phrase and arrow rows shrink to thin slivers with no label, and some shortcut labels are cut. The link line's "Can't reach Claudesk" wraps to four lines there, breaking "Claudesk".
- **Context:** seen with the link down, when the strip is at its tallest (`probes/m5wp6/run-2026-12-26-m8wp2/retry-largest-font.png`, local only). Not checked with the link up, nor on the build before M8 WP2. The operator uses 1.15, where every row is fine.
- **Suggested action:** only if the operator ever raises the font size: let the screen scroll, or cap the keys' font scale.
- **Priority:** low
- **Status:** open

## Buried

Not planned; kept for the record.

### SURFACE-2026-12-12-QUALITY-VAULT-NEWER-BY-MTIME
- **Source:** feature:review-quality (ship 7124209)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/secrets/PasswordVault.kt:68
- **Summary:** "Newer blob wins" uses file mtimes: equal times keep slot A (maybe the older one), and a phone clock change can flip the order. Crash recovery only; worst case the old password survives.
- **Suggested action:** a generation counter in the blob header (a v2 format) makes the choice deterministic.
- **Priority:** low
- **Status:** buried 2026-12-24 (backlog paydown): the fix changes the stored password's file format, for a crash-recovery case whose worst outcome is that the old password survives
