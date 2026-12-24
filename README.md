# Claudesk Companion

An Android app that turns a phone into the keyboard, trackpad and control surface for a Mac running [Claudesk](https://github.com/StaymanHou/Claudesk), the macOS cockpit for parallel Claude Code sessions.

The idea: travel with a Mac mini, a portable monitor and a phone, and leave the keyboard, mouse and headset at home.

> **A personal project, shared as is.** It is built for one person and tested on one phone, a Pixel 8a. There is no Play Store listing and no ready-made APK: you build it and install it yourself.

## What it does

**Keyboard & mouse mode** works with any Mac and needs nothing installed on it.
- The phone is a Bluetooth keyboard and a laptop-style trackpad, with left and right click and two-finger scroll.
- You type with the phone's own keyboard. ⌘, ⌥, ⌃, Esc, Tab and the arrows have their own keys.
- **Launch Claudesk** opens Claudesk through Spotlight.
- **Unlock** types your stored Mac password at the login screen, after a fingerprint or face check. It never presses Enter for you.

**Companion mode** talks to Claudesk directly.
- **Workspace tiles** show each open workspace with its name and live status. Tap one to switch to it.
- **Dictate** turns speech into text on the phone, in English or Mandarin, and puts it in Claudesk's Prompt panel as you talk. Sending is always a separate gesture.
- **Answer keys:** arrows, Return, Esc, numbers, letters and short replies.
- **Clear, Restore, New workspace** and scrolling for both panels.
- **RC** turns on Claude Code's Remote Control for the selected workspace and opens that session in the official Claude app.

## What you need

- A phone with **Android 12 or later** that can act as a Bluetooth keyboard. Not every phone can: a OnePlus 3 could not.
- For Companion mode, **Claudesk 0.12.0 or later** on the Mac. RC needs **0.12.2 or later** and the Claude app on the phone.
- A way for the phone to reach the Mac: a Wi-Fi network you have marked as trusted in Claudesk, or [Tailscale](https://tailscale.com) on both.
- To build: a Mac with **JDK 17 or later** and the **Android SDK** (`platform-tools`, the Android 37 platform and `build-tools;37.0.0`), with `ANDROID_HOME` set.

## Build and install

Turn on USB debugging on the phone, connect it, then:

```bash
git clone https://github.com/StaymanHou/claudesk-companion.git
cd claudesk-companion
./gradlew installDebug
```

This installs the debug build, which is a complete app. A release build (`./gradlew assembleRelease`) needs your own signing key: set `CLAUDESK_RELEASE_STORE_FILE`, `CLAUDESK_RELEASE_STORE_PASSWORD`, `CLAUDESK_RELEASE_KEY_ALIAS` and `CLAUDESK_RELEASE_KEY_PASSWORD` in `~/.gradle/gradle.properties`.

## Pair it

There are two separate pairings. Do the ones you need.

**With the Mac, as a Bluetooth keyboard:** in the app, open the connection line at the top and tap **Pair a Mac**. Then connect to the phone in the Mac's Bluetooth settings.

**With Claudesk:** in Claudesk, open **Pair Phone…** (⌘⇧M). In the app, tap **Pair with Claudesk**, scan the code, then confirm on the Mac.

The first time you use RC, Claude Code may ask on the Mac whether to allow Remote Control. Accept it there, then tap RC again.

## Security

- **A paired phone is as powerful as your keyboard.** Claudesk does not ask you to confirm what it sends. Unpair a lost phone in Claudesk's Pair Phone sheet, and remove it from the Mac's Bluetooth settings.
- The link to Claudesk uses mutual TLS 1.3 with pinned certificates. Tailscale is only used after you tap for it.
- The Mac password is optional. If you store it, it stays on the phone, encrypted with a key in the phone's secure hardware. Every use needs your fingerprint or face, and enrolling a new one makes the stored password unusable.
- With RC, the session is available through Anthropic's Remote Control until you disconnect it or the session ends.

## Working on it

```bash
./scripts/verify-auto.sh    # lint, unit tests, debug build and the project's own guards
```

[`CLAUDE.md`](CLAUDE.md) has the project's rules and setup notes, and [`docs/reference/code-map.md`](docs/reference/code-map.md) maps the code. The design and the test evidence are in [`workflow-system/product/`](workflow-system/product/).

## License

[MIT](LICENSE)
