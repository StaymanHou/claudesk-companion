---
stage: vision
state: complete
updated: 2026-12-12
---

# Vision — Claudesk Companion

## Vision

### Core problem

The operator carries a portable workstation (an Apple-silicon Mac mini, FileVault on, no auto-login) between the work office, the home office, and the road. At the two offices the setup is plug-and-go: a monitor, a wired keyboard and mouse. **Away from them** (travel, conferences) the kit grows: a portable monitor plus a Bluetooth keyboard, a Bluetooth mouse, and a wired or Bluetooth headset with a mic. Each piece is one more thing to pack, charge, pair, and lose, and most of the day's work in those settings is driving **Claudesk** (the operator's "cockpit for parallel Claude Code sessions", sibling repo `../claudesk`) rather than general computing.

A second, smaller problem: in a conference room the operator may want to leave the Mac mini in another room and still see which Claudesk workspace is waiting on them, and answer it.

### Proposed solution

**One Android app** (first device: the operator's Pixel 8a) that replaces the travel keyboard, mouse and headset, and gives Claudesk a pocket-sized control surface. Inspired by Work Louder's *Codex Micro* hardware controller (agent keys lit by each agent's state, push-to-talk, accept/new-chat command keys, a joystick) and by the official Claude mobile app + Claude Code Remote Control, but borrowing the **concepts**, not copying either.

One interface with **two modes**, switched in one tap, and a key that opens a full session:

1. **Keyboard & mouse mode.** The phone presents itself to the Mac as a Bluetooth keyboard + pointing device (Android's Bluetooth HID-device API), so it works with **no software on the Mac** and **before login**. Typing uses the phone's own keyboard; pointing uses an on-screen laptop-style trackpad with dedicated Left/Right click buttons. Includes a **biometric password key**: the Mac login password is stored on the phone, encrypted and gated behind a fingerprint/face check, and typed as keystrokes at the login or FileVault screen. Includes a **one-press "launch Claudesk"** macro.
2. **Companion mode** (the core). A Codex-Micro-style control surface for Claudesk:
   - **Agent keys**: one per open workspace, showing the workspace name + its status dot (idle / running / awaiting input / background work, the same states Claudesk's filmstrip shows); press one to bring that workspace to center stage.
   - **Dictation key**: phone-side speech-to-text (the Pixel's recognizer), streamed into the focused workspace's Prompt panel as the operator speaks, so they read it on the Mac and correct it by dictating.
   - **Prompt key**: focus the Prompt panel for typed input.
   - **Arrow keys + Enter**: navigate the workspace picker and CC's own option menus (e.g. `AskUserQuestion`).
3. **Session** (later). One workspace's Claude Code session, readable and typeable on the phone. **Since 2026-12-24 this opens in the official Claude app** through Remote Control, one tap on the **RC** key in Companion, instead of a view or a mode we build. Not the right panel (editor/diff/docs).

Two channels sit under them:

- **HID channel (Bluetooth)**: one-way keystrokes and pointer moves. Works pre-login and with nothing installed on the Mac. Much of companion mode can ride on Claudesk's **existing hotkeys** (⌘⇧O Prompt panel, ⌘⇧1–9 workspace switch), so a first version needs no Claudesk change.
- **Claudesk channel (network)**: a two-way link to a new Claudesk-side listener. Required for anything that flows **back** to the phone (status dots, session content) and for anything beyond Bluetooth range. Local network first; **remote over Tailscale is its own later milestone.**

### Why now

Claudesk's status channel (hook-driven, four states) and its Prompt panel already exist, so the companion's most valuable surfaces have a backend to attach to. The physical Codex Micro shows the control-surface concept works for agent-driving, and it is sold out; a phone is already in the operator's pocket.

## Target Audience

**Primary (and for now only): the single operator** — the same person who drives Claudesk across 20+ rotating projects, on a Pixel 8a, carrying a FileVault-encrypted Mac mini. A retired OnePlus phone is available as a test device.

Implications:
- Android only. No iOS.
- Design for **one phone paired to one Mac**. Multi-Mac or multi-user pairing is not a goal.
- The companion is a Claudesk companion. Keyboard & mouse mode works with any Mac app, but companion and session modes assume Claudesk is the app being driven.

**Distribution (settled 2026-12-07 grill):** a personal tool. Sideloaded APK signed with the operator's own release key (kept safe, never rotated: a key change forces an uninstall, which wipes the stored password and pairing). `adb install` during development; GitHub releases + Obtainium optional for updates on the road. No Play Store. The repo stays private/local for now, but docs never carry real hostnames, Tailscale names or device names, so going public later costs nothing.

## Success Metrics

- **Travel kit shrinks** to Mac mini + portable monitor + phone (+ cables). Measured: a multi-day trip or conference with no Bluetooth keyboard, mouse or headset packed, and no moment where one was needed.
- **Cold start to first prompt**: Mac powered on → FileVault/login unlocked via the biometric key → Claudesk running → a dictated prompt landing in a workspace, all from the phone, in **under ~2 minutes** and without touching the Mac.
- **Status parity**: the phone's agent keys agree with Claudesk's filmstrip at all times (same states, same workspace set), the same "all surfaces agree" bar Claudesk holds its filmstrip, menu-bar and PiP to.
- **Dictation lands where it should**: a dictated prompt reaches the focused workspace's Prompt panel intact (no dropped/mangled characters) in the operator's normal technical vocabulary.
- **The operator keeps using it**: the companion is the default travel input for Claudesk after the first trip, not a demo.

## Core Principles

1. **An input device first; a condensed output device second — when the Mac's screen is in view.** The Mac's screen stays the primary display. The phone shows only what an input device needs (status, a selection, a mode); the session view is an occasional mode, and the right panel (editor, diff, docs) stays on the Mac. **In remote use** (Mac out of sight) the phone may show content, but still only one workspace's CC session, never the right panel. So **session mode ships before, or with, the remote milestone**: without it a remote operator cannot read an `AskUserQuestion`'s options.
2. **One app, one interface.** Keyboard & mouse, companion, and session modes live in one app and one tap apart. The operator should never have to switch apps (or pair a different device) to move between them. A rough, clustered first version is fine; the end state is integrated. **Exception (operator, 2026-12-24):** reading or answering a full session opens the Claude app.
3. **Feasibility before features.** Every risky premise is proven on real hardware before anything is built on it: the phone as a Bluetooth keyboard at the FileVault unlock screen, HID typing of dictated text, the trackpad feel. Off-the-shelf apps are acceptable instruments for the first probes.
4. **Reuse Claudesk before extending it.** If an existing Claudesk hotkey or surface does the job over the HID channel, use it. Ask Claudesk for a new listener or API only where something must flow back to the phone or work out of Bluetooth range.
5. **The network channel is a remote shell; secure it as one.** Claudesk runs Claude Code in yolo mode, so anything that can inject text into a session can run commands on the Mac. The listener requires explicit pairing and authentication, is never reachable from an open network, and its remote form goes over Tailscale only.
   **Stored login password (accepted 2026-12-07 grill, under five conditions):** (1) encrypted under a hardware-backed Keystore key (StrongBox on the Pixel 8a); (2) a fresh strong-biometric check on **every** use, no validity window; (3) the key is invalidated on new biometric enrollment; (4) excluded from Android/Google backup; (5) typed only over the HID link to the paired Mac, and **never followed by an automatic Enter**, so a mis-aimed press cannot submit the password into whatever has focus.
6. **Borrow concepts, copy nothing.** The Codex Micro and the Claude mobile app are references for *what* to offer (agent keys with status, push-to-talk, a session view), not for names, art or layout.
7. **Claudesk owns Claudesk.** This repo never edits the Claudesk repo. Anything the companion needs from Claudesk goes as a message to `../claudesk/workflow-system/inbox/` (the workflow system's cross-workspace inbox convention), and Claudesk replies the same way.

## Non-goals

- iOS, tablets, Wear OS.
- A general remote-desktop client (screen streaming of the Mac). Session mode shows one CC session, not the desktop.
- The phone as an audio device (a mic for the Mac's own dictation). Dictation is recognized on the phone and sent as text.
- Right-panel surfaces (editor, diff, docs, search) on the phone.
- Replacing the official Claude mobile app or Claude Code Remote Control wholesale. (Revised 2026-12-24: the companion hands a full session to the Claude app rather than rebuilding it; see design prior `one-interface-no-app-switching`.)
- A copy of the Codex Micro's control set. Its rotary dial (thinking depth) and joystick-to-skills mapping are not adopted; the button set is a starting point, tuned by use.

## Known feasibility unknowns (feed roadmap + research)

- **Does a phone-as-Bluetooth-keyboard work at the Apple-silicon FileVault unlock screen?** The whole biometric-login story depends on it. First probe: an off-the-shelf HID keyboard app on the Pixel 8a, paired to this Mac mini, then reboot.
- **Reconnect behaviour** after a Mac reboot: does the Mac reconnect to the phone as a keyboard without a prior login?
- **HID typing limits**: keyboard-layout dependence and non-ASCII characters when dictated text is typed as keystrokes, versus delivered over the network channel.
- **Biometric class on the Pixel 8a**: fingerprint is strong-class; whether face unlock is allowed to release a Keystore key.
- **Android developer verification for sideloaded apps** (announced by Google, regional rollout from 2026): what it requires of a personal, `adb`-installed or self-distributed APK on a certified Pixel.
- **Conference networks** often isolate clients from each other; the local network channel may need the Mac on the phone's hotspot or Tailscale even when both are in the same room.

## Cross-workspace collaboration

This repo (`claudesk-companion`) and Claudesk (`../claudesk`) are separate workspaces with separate sessions. They talk only through the workflow system's inbox convention: one self-contained message file in the other repo's `workflow-system/inbox/`, with `from:`, `kind:` (`feature-request` / `bug-report` / `question` / `note`), `date:`, `summary:`. The receiver decides the routing and replies the same way. The expected first message is a **feature-request to Claudesk** for the network listener (status stream + focus + prompt delivery), sent when the roadmap reaches the milestone that needs it.

## Grill record (2026-12-07)

**Asked:** audience + distribution (personal; sideloaded, own release key); remote vs. session mode (session mode first; `input-device-first` scoped to Mac-in-view); stored password (yes, five conditions). **Assumed:** private/local repo with identifier hygiene; Codex Micro is a reference, not a spec; the ~2-minute cold-start target is a placeholder; stack (native Kotlin vs. cross-platform, incl. Tauri-for-Android reusing Claudesk's React) is a research/arch call; dictation falls back to HID typing when Claudesk is unreachable; the companion drives Claudesk workspaces whatever their agent (Claudesk's CC-first stance).
