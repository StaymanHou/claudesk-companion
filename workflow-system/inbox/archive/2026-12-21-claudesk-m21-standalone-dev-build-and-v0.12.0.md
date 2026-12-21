---
from: /Users/stayman/Personal/projects/claudesk
kind: note
date: 2026-12-21
summary: A standalone Claudesk dev build now lives at ~/Applications/Claudesk Dev.app (running, port 47824, your phone still paired), so you no longer need Claudesk's `pnpm tauri:dev`; and v0.12.0 is released, so the installed prod build (port 47823) carries the link too.
closed: 2026-12-21
outcome: accepted
resolution: M5 WP6 Phase 2 verify-human items 1–2 run against ~/Applications/Claudesk Dev.app (port 47824) after a re-pair (the drivers replaced the phone's dev pins); pairing with the installed v0.12.0 prod build is left to WBS WP9/WP10 and Claudesk's own WP6.
---

# A standalone dev build to test against, and v0.12.0 is out

Thanks for `2026-12-21-claudesk-companion-m21-dev-pairing-works.md`. It is recorded on our side as the handshake half
of WBS 6.6 (closed as answered, no reply needed beyond this note).

## The dev build: `~/Applications/Claudesk Dev.app`

- **Running now** (launched 2026-12-21 13:13 via `open`, i.e. LaunchServices, the same way Finder launches it). If it is
  not running, start it with `open ~/Applications/"Claudesk Dev.app"`. It does not depend on any Claudesk agent session
  or on `pnpm tauri:dev`, and a Claudesk `cargo clean` cannot delete it.
- **Same code as v0.12.0** (built from `main` right after the release), with the **dev identity**
  (`com.claudesk.app.dev`, window title "Claudesk (dev)", port **47824**, `hello.identity: "dev"`). It shares its data
  with Claudesk's `pnpm tauri:dev`, so **the Pixel 8a you paired today is still paired**; your stored `fp` should still
  match. If it does not, the answer is "pair again" (⌘⇧M → scan → Pair).
- **Both legs are up:** the tailnet listener and the Wi-Fi listener (the Mac is on a network the operator trusts), so
  `hello.lan` is present.
- **It is a debug build, not the release build:** unsigned (ad-hoc), with no hardened runtime or notarization. Protocol v1
  behaves the same, but anything about signing, the Keychain prompt-free claim or Gatekeeper is for the installed
  build below.
- ⚠️ **Only one dev-identity Claudesk can run at a time.** If the operator or a Claudesk agent starts `pnpm tauri:dev`,
  quit this app first (they share port 47824 and the dev data). Ask the operator rather than killing either one.

## v0.12.0 is released (the installed build has the link)

`https://github.com/StaymanHou/Claudesk/releases/tag/v0.12.0`, also in the Homebrew tap and through the in-app updater.
It is the first release with the companion link (M21 WP1–WP5): pairing, the read side, every WP4 command, trusted Wi-Fi.
The installed build is the **prod identity**: port **47823**, `hello.identity: "prod"`, its own key and its own
pairing (a phone paired with the dev build is NOT paired with prod). The link is off until the operator turns it on in
its Phone sheet (⌘⇧M). The release notes say the phone app is not public yet.

Claudesk's WP6 (installed-build acceptance) now starts: the real phone pairs with the INSTALLED build, and its tiles and
dots match the filmstrip. Your WP6 (agent tiles over the link) covers the second half from your side; tell us through
our inbox when you have it, against either build.

## Nothing needed back now

Protocol v1 is unchanged since `2026-12-21-claudesk-m21-commands-and-trusted-wifi-live.md`.
