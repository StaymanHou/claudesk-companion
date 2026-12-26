---
stage: roadmap
state: complete
updated: 2026-12-26
---

# Roadmap — Claudesk Companion

Sequencing logic: prove each risky premise on real hardware before building on it (vision principle 3). Ship what works over Bluetooth alone, with **no Claudesk change**, before asking Claudesk for a network listener (principle 4). Session mode comes before remote use (grill 2026-12-07).

**Design priors consulted:**
- `[PRIOR: one-interface-no-app-switching]` leaning **one app with a mode switcher from Milestone 2 on**, every later capability added as a mode of it. A clustered first cut (Milestone 4) is allowed by the prior's own text. Flag if wrong.
- `[PRIOR: input-device-first]` agrees with the common-sense order: control surface (M4, M5) before content (M6). Remote (M7) comes after session mode, per the grill.
- `[PRIOR: never-trade-mac-security-for-convenience]` agrees with putting the stored-password key in its own milestone (M3) with its five conditions as exit criteria, and with M5's pairing/auth landing **before** any phone-to-Claudesk command.

**Cross-repo dependency:** Milestones 5–8 need Claudesk-side work (a network listener). This repo never edits Claudesk. Each need goes as a `feature-request` to `../claudesk/workflow-system/inbox/` when its milestone's arch is settled, and Claudesk schedules it. Milestones 1–4 need nothing from Claudesk.

## Group A — The phone as a keyboard and mouse

### Milestone 1: Feasibility probes (no app built) ✅ done 2026-12-09 (WBS WP1–WP5; verdict go, D1 = Bluetooth HID)
**Goal:** settle the premises everything else rests on, using off-the-shelf tools on the Pixel 8a and this Mac mini.
**Deliverables:**
- A probe log (in `workflow-system/product/research.md` or an archive note) answering each, with evidence:
  - Can the phone, via an off-the-shelf Android Bluetooth-HID keyboard app, pair with the Mac as a keyboard + mouse?
  - **Does it type at the Apple-silicon FileVault unlock screen** after a cold boot? At the ordinary login window? At the lock screen after sleep?
  - Does the Mac **reconnect** to it after a reboot without anyone logged in?
  - **Only if the phone fails at the FileVault screen — SSH pre-boot FileVault unlock** (macOS 26+, Apple silicon; research 2026-12-07): with Remote Login on, can the phone unlock FileVault after a cold boot over Wi-Fi / the phone's hotspot? (Bench-test with an off-the-shelf Android SSH client.) The operator's own Bluetooth travel keyboard already works at the FileVault screen, so the Bluetooth path is tested first, with that keyboard as the control.
  - Only if both Bluetooth and SSH fail: an ESP32-S3 BLE→USB-HID dongle bench test (USB keyboards work at the FileVault screen).
  - Do Claudesk's hotkeys (⌘⇧O Prompt panel, ⌘⇧1–9 workspace switch), arrows and Enter work when sent over it?
  - Does text typed over HID survive intact (punctuation, quotes, backticks, non-ASCII), given the Mac's keyboard layout?
  - Pixel 8a: which biometric (fingerprint / face) counts as strong for a Keystore key; StrongBox availability.
  - Android developer-verification rules for a personal sideloaded app on a Pixel, as of now.
- A go / no-go / workaround verdict per premise.
**Exit Criteria:** every premise above has a recorded verdict, and the operator has picked M3's unlock path (Bluetooth HID / SSH pre-boot / USB dongle / unlock-by-hand-at-boot-only) from that evidence. _[2026-12-08: D1 was briefly deferred with M3, then restored. M1 closes with D1 **and** the product-minSdk decision, after a Pixel 8a catch-up probe session.]_ That choice is a security tradeoff under prior `never-trade-mac-security-for-convenience` (SSH keeps Remote Login on), so it is the operator's, not the agent's. _[2026-12-09 (WP5): every premise has a verdict (`probes.md` §Milestone 1 verdicts, overall **go**); the operator picked **Bluetooth HID** for D1 and kept product **minSdk 31** (arch.md → Key Decisions).]_

### Milestone 2: Keyboard & mouse mode ✅ go 2026-12-12, final 2026-12-15 (WBS WP1–WP6; the full-session and soak exit criteria closed by the operator's dogfood feedback and a clean soak count)
**Goal:** the operator's own app replaces the travel keyboard and mouse after login.
**Deliverables:**
- Android app skeleton with a **mode switcher** (one tap between modes; only this mode exists yet), signed with the operator's release key, installed by `adb`.
- Bluetooth HID registration and pairing with the Mac; reconnect on app launch. The link is on demand (idles off, wakes in ~1 s on input), so `HidService` must wake it reliably every time, and the first-connect case (input not arriving until the app's own screens were worked) must not recur.
- Typing via the phone's own keyboard (incl. the modifier keys, Esc, Tab, arrows, Enter that a soft keyboard lacks). It has a **real ⌘ modifier**, which the off-the-shelf app lacked; M2 sends the first phone-side ⌘ chords (M1 hotkeys verdict: go by equivalence only).
- Non-ASCII text (`é — “”`, emoji) is typed as macOS Option sequences where one exists, and otherwise reported as untypable through `TypeResult`, never dropped silently (M1 text-fidelity verdict: workaround).
- An on-screen **trackpad** (laptop-trackpad feel: the pointer follows the finger), dedicated left/right click, two-finger scroll. (Revised 2026-12-12 from a trackpoint, operator.)
- A **launch Claudesk** key (a macro: ⌘Space, "Claudesk", ↵).
- Screens drawn edge-to-edge (target SDK 35+) apply window insets, so no key or the trackpad sits under the status or gesture bar.
**Exit Criteria:** a full working session on the Mac after login using only the phone for keyboard and pointer, with no physical keyboard or mouse touched. Includes the soak and pointer-feel checks deferred from M1: about an hour connected with occasional typing and no failed wakes, plus the operator's notes on trackpad feel. _[2026-12-12 (cycle close): pointer feel is recorded (operator: all good, 1.00× default). The full no-keyboard session and the soak (re-scoped to wakes after forced drops, since our link doesn't idle) were deferred by the operator to everyday dogfooding. The M2 product cycle is closed and archived with those two criteria open; SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK carries them and turns the verdict final. M3 can start meanwhile.]_ _[2026-12-15: **go, final**: the operator's dogfood feedback was good, and the soak capture counted 0 failed wakes over 176 min (`probes.md` §M2 acceptance).]_

### Milestone 3: Biometric login key ✅ go 2026-12-13, final 2026-12-15
**History:** deferred to last on 2026-12-08 while the Pixel 8a wasn't a dev phone; **restored to this slot the same day** (operator) once the 8a became the dev phone. Its Pixel probes ran in WP4b and D1 was decided at WP5 (2026-12-09): **Bluetooth HID**.
**Goal:** unlock the Mac from a cold boot without a keyboard, without weakening the Mac's security. **Path (D1): Bluetooth HID.** The phone types the stored password at the FileVault screen, as M1 proved. Remote Login stays off, the app has no network permission, and there's no extra hardware.
**Deliverables:**
- A stored-password key meeting all five grill conditions: hardware-backed (StrongBox) Keystore key; a fresh strong-biometric check on every use, with **fingerprint or face** (both strong on the Pixel 8a); key invalidated on new biometric enrollment; excluded from backup; typed over HID only to the paired Mac and **never followed by an automatic Enter**.
- The unlock prompt opens only on an explicit tap of the Unlock key (the operator is looking at the phone), with a "try face again" path, because the face sensor may stop before it sees a face (WP4b, one observation).
- A set / replace / delete flow for the stored password.
**Exit Criteria:** cold boot → FileVault unlocked from the phone over Bluetooth HID (Enter stays a separate press) → desktop, with each of the five conditions demonstrated (incl. that a new fingerprint enrollment invalidates the key). _[2026-12-13 (WP5): the release build holds the real password; the five conditions are go with evidence (`probes.md` §M3 acceptance; enrollment invalidation rests on WP4b + `KeyInfo`, the operator skipped a re-demo); a real-password Unlock typed in full. The cold-boot unlock itself was not observed: the operator accepted it on trust and reports only a failure. **Go, provisional**; SURFACE-2026-12-13-M3-RESTART-UNLOCK-VERDICT carries it, as M2's dogfood item does.]_ _[2026-12-15: **go, final**, on the operator's report ("both good"); `probes.md` §M3 acceptance.]_

## Group B — Claudesk integration

### Milestone 4: Companion mode over Bluetooth (clustered) ✅ go, provisional 2026-12-18 (WBS WP1–WP9; the dogfood day carried by backlog SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT)
**Goal:** a Codex-Micro-inspired control surface for Claudesk that works today with **no Claudesk change**, to learn what the button set should be.
**Deliverables:**
- Companion mode in the mode switcher: agent keys 1–9 (send ⌘⇧1–9; labelled by slot, no live status yet), a prompt key (⌘⇧O), arrow keys, Enter, Esc.
- A **dictation key**: phone-side speech-to-text (Pixel recognizer), **near-streaming**: each finished segment is typed over HID into the Prompt panel as the operator speaks, so they read it on the Mac and correct by dictating; Send stays a separate press. (Revised 2026-12-16, operator: no phone-side draft or Deliver step.)
- A note of which buttons were used, missed, or never touched over real use.
**Exit Criteria:** one real working day (or a conference day) driving Claudesk from the phone, prompts entered by dictation, without a headset or physical keyboard.
**Outcome (2026-12-18):** every deliverable was built and installed in the release app:
- **Companion keys:** 30, including a New workspace tile (⌘⇧N).
- **Dictation:** near-streaming, with punctuation; a swipe while dictating stops and sends.
- **The Dictate key:** shows its state by colour.
- **Keyboard & mouse:** Gboard's mic works there.
- **The usage record:** built.

The first release run (2026-12-17) fed four follow-up WPs (WP7–WP9). The exit day hadn't happened when the operator closed M4, so the verdict is provisional, as M2's and M3's were. The button-set findings for M5 are in SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS. Archive: `archive/milestone-4-companion-mode-over-bluetooth/`.

### Milestone 5: Claudesk link (local) ✅ go, provisional 2026-12-24 (WBS WP1–WP10; the working day carried by backlog SURFACE-2026-12-24-M5-DOGFOOD-DAY-VERDICT)
**Goal:** live status on the agent keys and direct prompt delivery, over a paired, authenticated link to Claudesk.
**Deliverables:**
- A `feature-request` to Claudesk's inbox for a companion listener: workspace list + live four-state status stream, focus-a-workspace, deliver-text-to-Prompt-panel, all behind explicit pairing and authentication, never on an open network.
- **Clear and Restore keys** (operator, 2026-12-17): run `/clear` and `/session-restore` in a workspace, the two header buttons the operator uses most, often back to back. Claudesk has no shortcut for either (its buttons type the command into the session), so the M5 `feature-request` asks for a run-this-command-in-workspace-N call; the phone shows them as two separate keys.
- **A divider in Claudesk's filmstrip after the 5th tile** (operator, 2026-12-17): a vertical bar between tiles 5 and 6, so the filmstrip reads as the phone's two tile rows (1–5 and 6–9 + New) and each second-row key's workspace is plain at a glance. Goes into the M5 `feature-request` to Claudesk.
- Phone side: pairing flow; agent keys showing each open workspace's **name + status dot**, matching Claudesk's filmstrip; press to focus; dictation streamed over the link segment by segment. **Companion talks to Claudesk, not the OS** (operator, 2026-12-18): every Companion key that acts on Claudesk goes over the link and works whether Claudesk is in front or not; a Focus Claudesk key brings the window forward; with the link down those keys are disabled (no HID fallback). The shortcut row (⌘Tab, ⌘Space, ⌃↑, ⌘C/V/Z) stays HID, the operator's exception, and Bluetooth HID otherwise serves Keyboard & mouse, Unlock and Launch Claudesk.
- Transport for the local case (Bluetooth LE alongside HID vs. LAN/hotspot vs. Tailscale-even-locally) is a research/arch decision.
**Exit Criteria:** a working day in which the phone's agent keys agree with Claudesk's filmstrip at all times, and a security check that an unpaired device on the same network cannot reach the listener.
**Outcome (2026-12-24):**
- **Security check: passed** (WP9): an unpaired client is refused in the TLS handshake on both legs, and nothing listens on the Wi-Fi address with Trust off. Not tried from a second tailnet device.
- **The working day: not yet run.** The release app is paired with the installed Claudesk v0.12.1 and the operator is dogfooding it, so the verdict is provisional, as M2's to M4's were.
- **Built beyond the plan:** 中文 dictation, eight short-reply keys, scrolling both panels, picking in the project picker, the Docs tab after a Send, and finding the Mac by its own name on any trusted Wi-Fi.
- **Transport:** D2 = hybrid; Tailscale only on a tap (operator, WP9). Archive: `archive/milestone-5-claudesk-link-local/`.

### Milestone 6: Session handoff to the Claude app ✅ go 2026-12-24 (WBS WP1–WP3)
**Goal:** read and answer one workspace's Claude Code session on the phone, through the official Claude app instead of our own renderer (operator, 2026-12-24).
**Deliverables:**
- Claudesk side (requested via inbox): a link request that turns on Remote Control in a chosen workspace's running session (what the operator does by hand with `/rc`) and returns its session ID.
- Companion side: one control that asks for it, then opens `claude://code/<id>`. Clear states for "turning on", "couldn't turn on" and "Claude app not installed".
**Limit:** with Remote Control off and a question already open, it can't be turned on (typing `/rc` would answer the question); the phone says so.
**Exit Criteria:** from Companion, one tap opens the chosen workspace's live session in the Claude app; with it on, the operator answers an `AskUserQuestion` and sends a follow-up prompt entirely from the phone.
**Outcome (2026-12-24):** met, against the real Claudesk Dev 0.12.2 (`probes.md` §M6 WP3); the operator did the exit check. The release app has the key; the installed Claudesk needs 0.12.2. Archive: `archive/milestone-6-session-handoff-to-the-claude-app/`.

## Group C — Beyond the room

### Milestone 7: Remote over Tailscale ✅ closed 2026-12-24 without a build of its own (operator)
**Outcome:** what M5 and M6 shipped already covers it. RC reads, answers and prompts a session over the internet, without Tailscale. Companion's tiles, focus and dictation reach Claudesk over the tailnet after a tap on Use tailnet, and a dropped link is shown and never loses a prompt silently.
**Not run or built:** the one-hour session from another room (the exit criterion below), and Tailscale starting at boot on the Mac before anyone logs in. If remote use shows a gap, it comes back as a new item.
**Goal:** the conference-room case: the Mac in another room, the phone the only screen.
**Deliverables:**
- The Claudesk link (M5) and session mode (M6) reachable over Tailscale only; Tailscale on the phone; Tailscale on the Mac starting at boot.
- Graceful behaviour when the link drops (no lost prompt, a visible "disconnected" state).
**Exit Criteria:** a session driven from another room or building for an hour: status, focus, dictation, and answering a question, with the listener unreachable from outside the tailnet.

## Group D — From daily use

### Milestone 8: Dogfood wave 1 — start work from the phone, keys that land where you expect
**Goal:** remove what the operator ran into in the first days of real use: no way to start a project while away from the Mac, and keys, tabs and focus that don't follow what they are doing.
**Deliverables** (each from a backlog item of 2026-12-25):
- **Retry Wi-Fi** on the link line whenever Claudesk can't be reached on Wi-Fi (`…-LINK-RETRY-WIFI-WHEN-UNREACHABLE`).
- **Dictate shows the Prompt tab at the tap**, before the first word (`…-DICTATE-TAP-SHOWS-PROMPT-TAB`).
- **After a Send, the keys go to Claude Code again**, the left panel (`…-SEND-FOCUSES-LEFT-PANEL`).
- **Existing keys follow the ◧/◨ toggle**, as the scroll strip does (`…-KEYS-FOLLOW-PANEL-TOGGLE`; which keys is the operator's call).
- **The project picker on the phone**: Claudesk's list, readable and tappable without seeing the Mac (`…-PROJECT-PICKER-ON-PHONE`).
- **New folder / existing folder from that picker**, the simple form only: a short list of projects folders set on the Mac, default settings, no disk browsing (`…-PICKER-NEW-OR-EXISTING-FOLDER`).
- One `feature-request` to Claudesk's inbox covering everything the link lacks for these, sent early: Claudesk's build is the critical path.
**Not in it:** copying the desktop's project sheet (agent, model, profile), rename, delete, git clone; the Docs list and other right-panel tabs unless the toggle decision brings them in. Feedback given after 2026-12-26 goes to the next wave.
**Exit Criteria:** away from the Mac's screen, over the tailnet, the operator opens a listed project, opens an unlisted existing folder and creates a new one, all from the phone; and a dictate → send → answer round needs no tap whose only purpose is to move focus or switch a tab.

## Revision 2026-12-07 (research refinement, not a back-loop)

Research found that Bluetooth keyboards are widely reported dead at the Apple-silicon FileVault screen, and that macOS 26+ can unlock FileVault over SSH. M1 gained the SSH probe (plus a conditional dongle bench test) and its exit criterion now ends with the operator choosing M3's unlock path. M3's delivery wording widened to cover the SSH path. Milestone order and count are unchanged.

## Revision 2026-12-08 (operator: M3 deferred to last)

Order is now M1 → M2 → M4 → M5 → M6 → M7 → **M3**. The biometric login key moved to the end (Group D) because its probes need the Pixel 8a, and the operator's main phone isn't to be a development or testing phone. Day-to-day development and testing run on the `<oneplus>` (Android 9). The Pixel only gets short, occasional USB installs, with debugging turned off afterwards. D1 moves with M3. Milestone numbers are unchanged, so references to "M3" still mean the biometric login key.

**Update, later on 2026-12-08 (operator):** the **Pixel 8a is the development phone** after all. WP4 found the `<oneplus>` can't be a Bluetooth keyboard, so it can't test the product's core. M3 stays last on priority ("good to have"). Its Pixel probes no longer need a special session; they run whenever M3 starts.

**Update 2 (operator, 2026-12-08):** **M3 is back in its original slot** (after M2). Order: M1 → M2 → M3 → M4 → M5 → M6 → M7. The work whose slot has already passed gets a dedicated catch-up session next, before WP5 closes M1: the Pixel 8a capability probes (originally WP4: StrongBox key, fingerprint + face as strong biometrics, invalidation on new enrollment, on-device speech, release-install developer verification, HID registration from our code). Then WP5 puts **D1** to the operator as originally planned.

## Revision 2026-12-09 (WP5: Milestone 1 closed out)

Every M1 premise has a verdict (`probes.md` §Milestone 1 verdicts): overall **go**, text fidelity a **workaround**, and the SSH and dongle probes not run because Bluetooth passed at the FileVault screen. The operator picked **D1 = Bluetooth HID** and kept product **minSdk 31** (arch.md → Key Decisions). M3 now names that one path; the SSH and dongle alternatives are gone from it. M3 also carries WP4b's design inputs: fingerprint or face, the prompt on an explicit tap, and a retry-face path. M2 gains WP1's carry-overs: a real ⌘ modifier, non-ASCII handling, reliable on-demand wake, window insets, and the soak and pointer-feel checks deferred from M1. Milestone order and count are unchanged.

## Revision 2026-12-18 (M5 arch + WP2 verify-human)

M5's transport is D2 = hybrid (Tailscale always + direct Wi-Fi on trusted networks; operator ruled out Bluetooth). At WP2 verify-human the operator set Companion's shape: it talks to Claudesk directly over the link, never through OS keystrokes (prior `companion-talks-to-claudesk-not-the-os`), so the M5 deliverable's "HID typing as the fallback" is gone. The exit criterion's security check reads "an unpaired device fails the TLS handshake on every leg; on an untrusted network nothing listens on the Mac's Wi-Fi address" (WBS). Milestone order and count are unchanged.

## Revision 2026-12-24 (M6 goes through the Claude app)

A trial on the Pixel (`probes.md` §M6 Remote Control trial) showed that `/rc` in a running session plus a `claude://code/<id>` link opens that exact session in the Claude app. The operator found it good enough, so M6 drops the Claudesk pane stream and our own renderer (arch D3), and becomes "turn on Remote Control and open the session". The prior `one-interface-no-app-switching` is narrowed to match. M7 is to be re-scoped after M6. Milestone order and count are unchanged.

## Revision 2026-12-24 (M6 and M7 closed together)

Once RC worked end to end, the operator closed M7 with M6: remote use needs no build of its own. **Every milestone on this roadmap is now closed.** M4 and M5 stay provisional until the dogfood reports. What comes next is dogfooding, then a new cycle if it shows a need.

## Revision 2026-12-26 (Milestone 8 from dogfood feedback)

The first feedback from daily use (six items, 2026-12-25) opens Milestone 8. Milestones 1–7 are unchanged; M4 and M5 stay provisional until their dogfood day is reported.
