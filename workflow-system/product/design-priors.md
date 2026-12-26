---
stage: design-priors
state: complete
updated: 2026-12-26
---

# Design Priors — Claudesk Companion

Terse, transferable statements of how the operator resolves recurring **product-design** tradeoffs, each paired with its *why*. Directional and overridable, never decisive. See `~/.claude/CLAUDE.md` → "Design priors (GLOBAL)" for the consult/capture contract.

<!-- Fields: slug (heading), axis, lean, inferred-why, corrected-why (only when it differs), date.
     All three below: the operator confirmed the inferred why as stated (2026-12-07), so no corrected-why. -->

## input-device-first
- **axis:** what the phone's screen is spent on: controls vs. content
- **lean:** controls, **when the Mac's screen is in view**. The phone shows only what an input device needs (status, a selection, a mode); detail and content stay on the Mac's screen. A content view (session mode) is a secondary, occasional mode. **Scope (narrowed 2026-12-07 grill):** in remote use (Mac out of sight) the phone may show content, but only one workspace's CC session, never right-panel surfaces.
- **inferred-why:** the operator almost always has the Mac's monitor in front of them, so phone screen space is worth more as controls than as a second, smaller copy of content.
- **date:** 2026-12-07

## one-interface-no-app-switching
- **axis:** where a new capability lives: a mode of the one app vs. a separate app or device
- **lean:** a mode of the one app, one tap from the others. Never a second app, a second paired device, or a "go use the other tool for that" step, even when that would be cheaper to build. A rough first version may be clustered; the end state is integrated. **Scope (narrowed 2026-12-24, operator):** controls stay in the one app; reading or answering a full session may open the Claude app, as long as one tap lands in that exact session.
- **inferred-why:** juggling devices and apps is exactly the friction the product exists to remove.
- **source of the narrowing:** operator, after a trial on the Pixel (`probes.md` §M6 Remote Control trial): the official app was "good enough", so building our own session view isn't worth it.
- **date:** 2026-12-07

## never-trade-mac-security-for-convenience
- **axis:** convenience vs. the Mac's security posture
- **lean:** a convenience feature must not weaken how the Mac is secured (no auto-login, no unauthenticated or open-network listener, no plain-text secrets). Get the convenience another way: biometrics, explicit pairing, Tailscale.
- **inferred-why:** the Mac holds sensitive work and travels to untrusted places (conferences, hotels).
- **date:** 2026-12-07

## visible-block-over-silent-buffer
- **axis:** what happens to input when the path to the Mac isn't ready (connecting, dropped, not yet accepting keys)
- **lean:** block it visibly (controls disabled, the state shown, "nothing sent" when a key is refused). Never queue keystrokes to deliver later.
- **inferred-why:** half-delivered or late keystrokes landing in a Claude Code session (possibly a yolo-mode one) cost more than a visible "not yet", and retyping is cheap.
- **source:** operator, M2 WP3 Phase 2 verify-human (2026-12-11), after a buffered "hello" arrived half-typed right after a reconnect: "the actual UX should block user from entering anything while it's still connecting". The operator confirmed the inferred why by recording it as written.
- **date:** 2026-12-11

## confirm-destructive-actions
- **axis:** friction vs. safety for actions that can't be undone with one tap
- **lean:** an action that can't be undone with one tap (forgetting a pairing; later clearing the stored Mac password or wiping settings) asks for confirmation in a dialog first. Reversible actions (Disconnect/Connect) stay one tap.
- **inferred-why:** the app is used one-handed and on the move, so a stray tap is likely, and undoing a destructive action can mean re-pairing from scratch or re-entering a secret.
- **source:** operator, M2 WP3 Phase 3 verify-human (2026-12-11): "forgetting a pairing need a confirmation modal gate. same rule for anything destructive". The operator confirmed the inferred why as written ("good").
- **date:** 2026-12-11

## next-step-under-the-thumb
- **axis:** where the next step of a multi-step action sits: under the finger that just acted vs. wherever its control already lives
- **lean:** after a multi-step action on the phone (e.g. Unlock → biometric → password typed), the next step goes where the finger already is, one tap away: the control the operator just used turns into the next step for a short window. It is **never automatic**: the next step is always a separate, deliberate tap (the Mac's security posture and "no auto-Enter" are unchanged).
- **inferred-why:** the operator uses the phone one-handed while looking at the Mac, so every extra tap or reach (bringing up a keyboard, moving to another row) is friction at exactly the moment they want to be done.
- **source:** operator, M3 WP4 Phase 3 verify-human (2026-12-12): "UX wise, ⏎ is 2 taps away after the password is entered: tap type, then tap ⏎. can it be improved?" → chose "Unlock becomes ⏎ Log in for 60 s" over a strip button or an always-on ⏎ key. The operator confirmed recording it ("record the prior") with the inferred why as written.
- **date:** 2026-12-12

## works-offline-over-marginal-accuracy
- **axis:** a capability that can run on the phone alone vs. one that needs the network
- **lean:** prefer the path that works on the phone alone (offline-capable) unless the networked one is **clearly** better. A marginal gain in accuracy or polish doesn't justify a network dependency.
- **inferred-why:** the operator travels to conferences and hotels where Wi-Fi is bad, isolated or absent, so a feature that silently degrades or fails without a network fails exactly where the product is meant to be used.
- **source:** operator, M4 WP2 Phase 2 verify-human (2026-12-13). Asked "if dogfooding shows your own voice does better on the online recognizer, which wins?", they chose "stay on-device"; then at session-reflect they confirmed recording this prior with the inferred why as written ("Record it").
- **date:** 2026-12-13


## spoken-corrections-over-manual-edits
- **axis:** how dictated text gets corrected: by voice vs. by an edit step
- **lean:** correct by voice. While dictating, misrecognitions are fixed by saying the correction ("no, I meant …"), which the agent reads in the prompt. So dictation shows the text where the operator is already looking (the Mac's Prompt box) and adds **no required edit step**. When a keyboard happens to be at hand (office, home office), editing with it stays possible but optional; nothing in the flow assumes it.
- **inferred-why:** with no keyboard, an edit step is pure cost; Claude Code understands a spoken correction in context, so fixing the text by hand buys nothing.
- **corrected-why:** there are two use cases. **Travelling without a keyboard:** the operator dictates the correction. **At the office or home office:** they can still fall back to the keyboard if they really want to. The design serves the first and doesn't block the second.
- **source:** operator, M4 WP1 Phase 2 verify-human (2026-12-15): "when dictating, I don't fix anything by typing, I only fix by dictating the correction, when I see the wrong text being entered"; on the proposed prior: "largely good … two use cases" (above). Applied 2026-12-16: M4 dictation is near-streaming (arch → "Milestone 4 design detail" → Dictation; WBS WP4/WP5).
- **date:** 2026-12-15

## no-setup-only-keys
- **axis:** a control that only prepares another control's action vs. folding that preparation into the action
- **lean:** fold it in. A key whose only job is to set up another key's action (focus a field, open a panel, arm a mode) doesn't get its own key: the action does its own setup. E.g. Dictate focuses the Prompt editor itself, then listens; there is no separate Prompt key.
- **inferred-why:** on the phone every tap should finish something; a setup tap is friction and a step to forget.
- **source:** operator, M4 WP3 feature-spec review (2026-12-16): "what is that prompt button for? Shouldn't it just fold into dictation … why else would I press the prompt button?" The operator confirmed recording it with the inferred why as written.
- **date:** 2026-12-16

## group-keys-by-effect
- **axis:** how keys are arranged on a control surface: by what they do vs. by frequency or convention alone
- **lean:** keys that put characters into the text (token keys `1`–`5` `A`–`C`, ⏎) sit together; function keys (navigation, chords, Esc) sit apart; rarely used keys go out of the way, even if that leaves a gap.
- **inferred-why:** the hand learns one zone for "writing" and one for "steering", so a reach never lands on the other kind.
- **source:** operator, M4 WP3 feature-spec review (2026-12-16): "I'd like to have [Enter] sitting in the two rows where the number keys and alphabet keys sit, because they perform the same group of actions … adding characters into the prompt text box … unlike other things where they are functional keys"; Esc "doesn't have to be that prominent". The operator confirmed recording it with the inferred why as written.
- **date:** 2026-12-16

## red-means-error-only
- **axis:** colour semantics on the phone's UI: red as a general accent (recording, activity) vs. reserved for errors
- **lean:** red marks an error and nothing else. Routine states (listening, typing, waiting, busy) get other colours; the state seen most (listening) gets the strongest non-red one (blue).
- **inferred-why:** red should stay an unambiguous alarm at a glance; if routine states use it, a real error stops standing out.
- **source:** operator, M4 WP9 verify-human (2026-12-18), rejecting a red listening state: "can we avoid red? reserve it for errors only. I think listening would be the dominating state, so use blue for that." The operator confirmed recording it with the inferred why as written.
- **date:** 2026-12-18

## wait-for-the-claudesk-link-over-focus-dependent-workarounds
- **superseded-by:** `companion-talks-to-claudesk-not-the-os` (2026-12-18). It covered only the interim (wait for M5 rather than ship a focus-dependent HID workaround); the new prior states the end state. Kept for its history.
- **axis:** shipping a feature now as a Bluetooth-keystroke workaround vs. waiting for the M5 Claudesk link
- **lean:** when a feature can only be done over HID by relying on where the Mac's focus happens to be (typing a slash command, arrow-picking in a picker, a layout tweak that needs Claudesk), wait for the M5 link rather than ship the workaround. Hotkeys Claudesk already defines, whose effect doesn't depend on focus, are fine now.
- **inferred-why:** a focus-dependent keystroke can land in the wrong window, possibly another agent's prompt on the shared Mac; the link does the same thing reliably, so the workaround isn't worth its risk.
- **source:** operator, 2026-12-17 (M4 WP8 era): declined typing `/clear` / `/session-restore` over HID as focus-dependent and put Clear/Restore keys in the M5 Claudesk request; arrow-key picking in the project picker and a filmstrip divider after tile 5 likewise wait for M5 ("wait for M5, don't send now"). The operator confirmed recording it with the inferred why as written (2026-12-18).
- **date:** 2026-12-18

## companion-talks-to-claudesk-not-the-os
- **axis:** how Companion mode acts on Claudesk: keystrokes through macOS (Bluetooth HID) vs. direct calls into Claudesk over the link
- **lean:** Companion acts on Claudesk **directly over the link, never through OS keystrokes**, so it works whether Claudesk is in front or not. A **Focus Claudesk** key brings the window forward when the operator wants to look. **Bluetooth HID is for Keyboard & mouse mode** (with Unlock and Launch Claudesk). **One exception, by the operator's choice:** Companion's shortcut row (⌘Tab, ⌘Space, ⌃↑, ⌘C, ⌘V, ⌘Z) stays as HID keystrokes. Link down → Companion's Claudesk keys are disabled, never falling back to keystrokes.
- **inferred-why:** an OS keystroke lands wherever macOS focus happens to be, possibly another agent's prompt on the shared Mac; a direct call reaches the named workspace regardless of focus.
- **source:** operator, M5 WP2 verify-human (2026-12-18), rejecting "refuse or warn when Claudesk isn't in front": "I don't want the mobile app to send any keystrokes that pass through the operating system … control the desktop app whether it's focused or not, and maybe add a key to focus it … this whole Bluetooth thing would only be used for the keyboard and mouse mode." Shortcut row: "they can stay … the exception." The operator confirmed recording it with the inferred why as written ("record the design prior").
- **date:** 2026-12-18

## tailscale-only-by-choice
- **axis:** how the phone reaches the Mac when Wi-Fi doesn't work: switch to the VPN path automatically vs. leave that to the operator
- **lean:** never switch to Tailscale automatically. It is a rare, deliberate tap. Normal use must work on Wi-Fi alone, with Tailscale off, including after the Mac's address changes.
- **inferred-why:** the operator doesn't want a VPN running day to day.
- **source:** operator, M5 WP9 (2026-12-24), rejecting an automatic fallback: "it should NOT switch to Tailscale by itself … I don't want to keep it on in my day to day use. only in rare situation I'd use it." The operator confirmed recording it ("yes, record the design rule") with the inferred why as shown.
- **date:** 2026-12-24

## scroll-like-the-phone
- **axis:** how a touch surface that scrolls something on the Mac should feel: like the phone's own scrolling vs. like the laptop trackpad or a mouse wheel
- **lean:** like the phone's own. The content follows the finger, a flick keeps going with momentum, a press stops it at once, it moves fast enough to cross a long document, and reaching the end is silent (no notice).
- **inferred-why:** the thumb already knows how a phone scrolls; a strip on the phone that behaves differently has to be relearned each time.
- **source:** operator, M5 WP7 Phase 3 verify-human (2026-12-23), on the scroll strip that used the trackpad's steps: 2–3× faster, momentum after release, and a press stops it at once; after the change, "all good". Proposed at the M5 close; the operator confirmed recording it (2026-12-24, "record the prior"). It governs scrolling only: the pointer stays laptop-like (arch → "Trackpad, not trackpoint").
- **date:** 2026-12-24

## rare-controls-in-a-panel
- **axis:** where a rarely used control lives: always on screen vs. one tap away in a panel
- **lean:** in a panel. A status line stays one row, with at most the one action most likely wanted; the rest goes into its panel, so the keys keep their height.
- **inferred-why:** the space is worth more to the keys used all the time.
- **source:** operator, M8 WP2 verify-human (2026-12-26), on a link line with three buttons that took two extra rows: "adjust the UI to make it fit one row like the bluetooth row. if need to move things into a menu or something, so be it. I don't think this is accessed very often". The operator confirmed recording it with the inferred why as written.
- **date:** 2026-12-26

## simplified-not-replicated
- **axis:** a desktop feature brought to the phone: the whole of it vs. a simplified version
- **lean:** a simplified version that covers the need away from the Mac, with default settings. If it can't be kept simple, it isn't wanted.
- **inferred-why:** a full copy takes long to build and isn't what the operator needs when away from the Mac.
- **source:** operator, on starting projects from the phone (2026-12-25): "almost like a full replication … no, I don't want to go that far". The operator confirmed recording it with the inferred why as written (2026-12-26).
- **date:** 2026-12-26
