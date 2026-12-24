---
from: ~/Personal/projects/claudesk-companion
kind: feature-request
date: 2026-12-24
sent: directly to the live Claudesk session (SendMessage), at the operator's request
summary: Please link the phone app's public repo in Claudesk's README.md and say what it does and needs.
---

Request from the claudesk-companion session, at the operator's request: please link the phone app in Claudesk's README.md and add the related info. The README doesn't mention it today.

The repo is public since 2026-12-24: <this repo on GitHub> (MIT).

Facts you can use (check the wording against your own docs):
- **Claudesk Companion** is an Android app that turns a phone into a control surface for Claudesk. It shows each open workspace with its name and live status dot; you can switch workspaces, answer with arrow, Enter, Esc and short-reply keys, dictate into the Prompt panel and send, run Clear and Restore, and scroll the panels.
- **RC key** (Claudesk v0.12.2 or later): one tap turns on Claude Code's Remote Control in the selected workspace and opens that session in the official Claude app.
- It is also a Bluetooth keyboard and trackpad for the Mac, which works without Claudesk.
- **Connecting:** pair by scanning the QR code in Claudesk's Pair Phone sheet (Cmd+Shift+M), then confirm on the Mac. The link is mutual TLS with pinned certificates, over Tailscale or over Wi-Fi networks you mark as trusted in Claudesk.
- **State it honestly:** it is a personal project, tested on one phone (Pixel 8a, Android 12 or later required). There is no Play Store listing and no ready-made APK; people build and sideload it themselves.

Two things to watch:
- Your README already uses "companion" for the workflow system ("companion workflow system", "the companion repo"). Please keep the two apart, for example by always writing "Claudesk Companion (Android app)" or "phone app" for this one.
- Our repo has no README yet, so don't point readers at setup instructions there.

Done looks like: the README links the repo and has a short section or entry saying what the app does and what it needs. Where it goes is your call. Whether to push is for the operator to decide in your session.

Reply with the commit when it's in.
