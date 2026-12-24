---
stage: research
state: complete
updated: 2026-12-18
---

# Research

**Milestone Focus:** Milestone 5, the Claudesk link (local). The link gives live status on the agent keys, focus a workspace, deliver text to the Prompt panel, run `/clear` and `/session-restore` in a workspace, and scroll a panel. It runs over a paired, authenticated channel. The open decision is **D2, the transport**. Inputs: roadmap M5, arch → "Forward compatibility", backlog SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS, SURFACE-2026-12-17-DICTATION-OTHER-LANGUAGES-ZH, SURFACE-2026-12-16-SCROLL-STRIP-DEFERRED-TO-M5 and SURFACE-2026-12-16-SCROLL-THE-RIGHT-PANEL-TOO.

Confidence labels: **HIGH** = official docs or our own measurement; **MED** = consistent secondary sources; **LOW** = one anecdote or inference, to be probed.

**Design priors consulted:**
- `[PRIOR: never-trade-mac-security-for-convenience]` agrees with the common-sense default. Prefer a transport with **no network listener at all**; failing that, Tailscale only. Rule out a LAN listener on conference or hotel Wi-Fi.
- `[PRIOR: works-offline-over-marginal-accuracy]` fires on the transport, because its axis is the network dependency and its why names isolated or absent conference Wi-Fi. It leans toward a **Bluetooth** carrier for the local case, with Tailscale's internet dependency left to M7, where it is unavoidable. Flag if wrong.
- `[PRIOR: one-interface-no-app-switching]`: the link lives inside the one app, under the existing foreground service. No Tailscale app is required for local use (Tailscale arrives at M7).
- `[PRIOR: wait-for-the-claudesk-link-over-focus-dependent-workarounds]`: this is the milestone those deferred features were waiting for. Clear/Restore, project-picker arrows and panel scroll become link calls, not keystrokes.

## Findings

### Claudesk side, as it exists (read from `../claudesk`, v0.11.3, 2026-12-18) — HIGH
- **Status already exists in the right shape.** The broadcaster emits `WorkspaceStatusUpdate { workspace_id, state: Idle|Running|AwaitingInput|BackgroundWork, last_event_at, attention? }` from CC hooks over a Unix socket, never from PTY parsing. The filmstrip, PiP and tray read colour through one funnel (`display_state` in Rust, `displayStateFor` in TS), which applies the verify-human **overlay** (blue). **The phone must read the display state, not the raw `state`**, or it will disagree with the filmstrip on every verify-human pause (exit criterion "status parity").
- **Claudesk has no network listener today.** Its only sockets are the hook Unix socket and a `tauri-plugin-mcp-bridge` held to `localhost_only`. Remote workspaces use outbound `ssh -M` masters. So an M5 listener is a **new attack surface in a yolo-mode cockpit**, and vision principle 5 applies in full: anything that can deliver text can run commands on the Mac.
- **Claudesk is Developer-ID signed, notarized, hardened-runtime** (since v0.5.2). A TCC grant (Bluetooth, Input Monitoring) therefore attaches to a stable identity and survives updates.
- **The DTO convention is snake_case end to end.** The phone's protocol types should mirror Claudesk's serde names verbatim, as Claudesk's own frontend does.

### D2 — the four candidate transports

| | (A) vendor HID channel on the existing link | **(B) BLE GATT beside HID** | (C) LAN / hotspot TCP | (D) Tailscale, even locally |
|---|---|---|---|---|
| New Android permissions | none | **none** (`BLUETOOTH_CONNECT`/`_ADVERTISE` held) | `INTERNET` + **runtime `ACCESS_LOCAL_NETWORK`** (target SDK 37) | `INTERNET` (+ maybe `ACCESS_LOCAL_NETWORK`, unknown for 100.64/10) |
| Network listener on the Mac | none | **none** | yes, on whatever Wi-Fi the Mac is on | yes, bound to the tailnet interface |
| Works offline / with client-isolated Wi-Fi | yes | **yes** | only on the phone's hotspot | **no**: new connections need the control plane, relays need internet |
| Mac-side permission | **Input Monitoring** (likely) | Bluetooth (TCC prompt) | none for a listener (MED) | none beyond the Tailscale app |
| New pairing | none (reuses the HID bond) | an app-level pairing (+ optional LE bond) | app-level pairing | app-level pairing + tailnet |
| Carries to M7 (remote) | no | no | partly (same protocol over TCP) | yes |
| Biggest risk | changing the HID descriptor touches the M3 FileVault path | Pixel coexistence with Classic HID is untested | open-network listener; Android 17 permission; isolation | internet dependency; Android's one-VPN limit |

- **(A) vendor HID channel.** Android delivers host output reports to `onInterruptData(device, reportId, data)` and the phone sends input reports through `sendReport`, so a vendor-defined collection *could* carry bytes both ways on the bonded, encrypted link we already have. *(HIGH: Android API.)* But Claudesk would have to open the phone's HID device itself. macOS gates opening keyboard-class devices behind **Input Monitoring**, a keylogging-class grant, and a combined keyboard+vendor device likely counts as a keyboard. *(MED: Apple DTS forum answers; LOW for our exact descriptor.)* Adding a collection also changes the HID descriptor that the Mac caches at pairing, which risks a re-pair and **touches the M3-proven FileVault typing path**. **Not recommended.** `[PRIOR: never-trade-mac-security-for-convenience]` counts against handing Claudesk Input Monitoring.
- **(B) BLE GATT next to HID: recommended.** The phone runs a GATT server and advertises while the app is in front, inside the existing `HidService` foreground service (type `connectedDevice`). Claudesk is the central, using **`btleplug` 0.12** (CoreBluetooth backend on macOS, central-only, actively maintained; 0.12.0 released 2026-03-08 with `mtu()`). *(HIGH: crate docs.)* The Android merged manifest gains **no permission**, so the `INTERNET` ban and its mechanical guard stand through M5. Claudesk needs `NSBluetoothAlwaysUsageDescription` in its Info.plist (Tauri `bundle.macOS.infoPlist`), or TCC silently denies with no prompt. *(MED: Apple protected-resources doc + bug reports.)* Throughput is ample for M5: status events, ~600-byte dictation segments, commands. Range is the same as the HID link, and M5 is the local case.
- **(C) LAN / hotspot TCP (WebSocket).** Apps that target SDK 37 (we do) start with **local network access blocked** and must hold the runtime `ACCESS_LOCAL_NETWORK` permission; a missing grant shows up as a TCP **timeout**, not an error. *(HIGH: Android docs.)* On the Mac, accepting an incoming connection seems exempt from Local Network privacy. *(MED: TN3179's table is for iOS; Eclectic Light for macOS.)* Conference and hotel Wi-Fi commonly isolates clients, so it would work only on the phone's hotspot. *(HIGH.)* And it puts a listener on whatever network the Mac joins, which is exactly what principle 5 forbids. **Rejected.**
- **(D) Tailscale, even locally.** It is secure by construction (WireGuard, tailnet-only bind) and is M7's transport anyway. But existing peers survive a control-plane outage on cached state, while **new connections can't be counted on offline**, and relays need internet. *(HIGH: Tailscale KB 1091.)* Android runs **one VPN at a time**, so an always-on VPN app blocks Tailscale. *(HIGH: Tailscale FAQ.)* Whether Android 17 treats 100.64/10 as "local network" is **undocumented**. *(LOW: one codeberg report.)* **Deferred to M7** as a second carrier for the same protocol.

### Authentication and pairing — transport-agnostic, so M7 only swaps the carrier
- **App-layer authenticated encryption on top of any carrier.** A BLE bond alone isn't enough: any app on the Mac can use the system's LE bond, and any device in range can advertise our service UUID. Claudesk must know it's talking to *our* phone app, and the phone must know it's talking to *the* Claudesk. **The Noise Protocol Framework** fits a message-based carrier such as GATT writes and notifications better than TLS does. **`snow`** is the Rust reference (unaudited, widely used). On the JVM, **`java-noise`** (jchambers) or **`noise-kotlin`** (unaudited, SHA-256/25519/ChaChaPoly only). Pin one suite on both sides, **`Noise_XXpsk3_25519_ChaChaPoly_SHA256`** (snow's default hash is BLAKE2s, which noise-kotlin lacks), and test with the spec's vectors in a pure-JVM unit test. *(MED: READMEs; the interop is inferred, not tested.)* **`XXpsk3` with an out-of-band secret** is an established device-pairing pattern: a MITM fails without the PSK, and no fingerprint comparison is needed. *(MED: Noise spec, sos-net, ap-noise.)* After pairing, both sides **pin each other's static key**, so later sessions need no PSK.
- **Where the one-time PSK comes from: an arch decision.** Candidates:
  1. **The phone types a random pairing secret over HID** into a Claudesk pairing sheet that Claudesk itself opens and focuses. There's no camera and nothing to type by hand, and it reuses the bonded HID link as the out-of-band channel. It is focus-dependent, but it's a one-off ceremony the operator watches, and the secret is useless outside a short pairing window. Under `[PRIOR: wait-for-the-claudesk-link-over-focus-dependent-workarounds]` this is a disclosure, not a blocker: the prior's axis is shipping features as keystroke workarounds, not bootstrapping the link itself.
  2. **Claudesk shows a QR code** and the phone scans it. That needs `CAMERA`, or Google's code-scanner module through Play services, which is a new dependency.
  3. **Claudesk shows a short code** that the operator types on the phone. A short code needs a PAKE (SPAKE2/CPace), which means more crypto to get right.
  4. **A short authentication string** compared on both screens. It needs a hash commitment to stop an attacker grinding ephemeral keys against 6 digits.

  Recommendation for arch: **(1)**, with **(3)** as the fallback.
- **Security exit check, reworded for a Bluetooth carrier:** "an unpaired device in range (a second phone, a laptop) can't open a session or read status." The roadmap's "an unpaired device on the same network" wording is a refinement for arch or WBS to carry, not a back-loop.

### Text delivery and Chinese dictation
- **Over the link, dictated text arrives as UTF-8 at Claudesk's Prompt panel**, which removes the HID blocker on Chinese recorded in SURFACE-2026-12-17-DICTATION-OTHER-LANGUAGES-ZH. ~~HID typing stays the fallback when the link is down (roadmap).~~ **Superseded 2026-12-18:** Companion has no HID fallback (prior `companion-talks-to-claudesk-not-the-os`; arch → M5 design detail). Under `[PRIOR: visible-block-over-silent-buffer]`, the fallback is a live switch, never a queue.
- **Recognizing zh-CN on the phone:** the on-device recognizer reports supported versus installed languages through `checkRecognitionSupport`, and missing models are fetched with `triggerModelDownload` (API 33+). A missing model raises `ERROR_LANGUAGE_UNAVAILABLE` (download needed); a language the recognizer can't handle at all raises `ERROR_LANGUAGE_NOT_SUPPORTED`. *(HIGH: Android API.)* **Whether the Pixel 8a's on-device recognizer has a zh-CN model is unverified.** *(LOW.)* A silent WP2-style probe (`say -v Tingting -o …` → `EXTRA_AUDIO_SOURCE`) settles it. `VocabularyFixups` and punctuation (`EXTRA_ENABLE_FORMATTING`) are English-tuned today.
- **Gboard voice typing in Chinese in Keyboard & mouse mode stays blocked.** That mode types into any Mac app over HID, and `KeyMapper` can't type CJK. Out of M5's scope; say so in the M5 plan.

### Libraries and APIs (current, 2026-12)
- **Android:** platform `BluetoothGattServer` + `BluetoothLeAdvertiser`, no library (same stance as HID). Noise: `java-noise` or `noise-kotlin` (arch picks after reading both licences; Apache-2.0/MIT only, per the M2 no-GPL decision). JSON: `kotlinx.serialization` (already in the Kotlin toolchain family; arch confirms it adds no permission). The merged manifest stays at the seven M4 permissions.
- **Claudesk (their call, proposed in the feature request):** `btleplug` 0.12 (central), `snow` (Noise), `serde_json` (already used). The link module subscribes to the existing status broadcaster like any other surface: a fourth subscriber beside the filmstrip, PiP and tray.
- **M7 (later):** the same framed Noise protocol over TCP on the tailnet interface. OkHttp 5.x (5.3.1 was the first stable 5.x; its `CertificatePinner` had a trailing-dot bypass CVE through 5.5.1) would be irrelevant if Noise runs over a plain socket. Decide at M7.

## Recommended Stack
- **D2 = BLE GATT**: the phone is the peripheral (GATT server in `HidService`); Claudesk is the central (`btleplug`). There is no network listener and no new Android permission, it works offline and on isolated Wi-Fi, and the M2–M4 HID link is untouched.
- **Noise `XXpsk3` (25519 / ChaChaPoly / SHA-256), pinned static keys after pairing:** app-layer mutual authentication and encryption that is independent of the carrier, so M7 adds Tailscale TCP as a second carrier for the same protocol.
- **Pairing secret typed by the phone over HID into a Claudesk pairing sheet** (fallback: a short code + PAKE).
- **The protocol mirrors Claudesk's snake_case DTOs:** the workspace list + `display_state` stream; `focus_workspace`; `deliver_text` (to the Prompt panel, caret at the end, never sends); `run_command(workspace, clear|session_restore)`; `scroll(panel, delta)`; picker navigation. A `LinkClaudeskActions : ClaudeskActions` behind the existing seam.
- **Dictation over the link** (~~with HID typing as the live fallback~~: superseded 2026-12-18, link-only); **zh-CN after a silent recognizer probe**.

## Trade-offs
- **BLE vs. Tailscale for local use:** BLE works offline and needs no listener, but it is a second carrier to build at M7. Tailscale is one carrier, but it fails exactly where the product travels (`[PRIOR: works-offline-over-marginal-accuracy]`).
- **BLE vs. the vendor HID channel:** BLE needs a new radio role and a Bluetooth TCC prompt on the Mac. The HID channel needs nothing new on the phone, but it costs Input Monitoring for Claudesk and risks the M3 FileVault path.
- **Noise vs. TLS:** Noise is small and message-oriented, with a PSK pattern made for pairing, but its JVM libraries are less audited. TLS is better trodden but stream-oriented and certificate-shaped, which fits GATT awkwardly.
- **HID-typed pairing secret vs. a QR code:** the HID secret needs no camera and no new dependency but is a focus-dependent one-off. A QR code is clean but adds `CAMERA` or Play services.

## Risks
- **The Pixel 8a running a BLE GATT server + advertising while the Classic HID link is live is untested.** Most dual-mode controllers time-share the radio, but HID latency (the trackpad) could suffer. *(LOW: inference.)* **Probe first**, M1-style, before arch hardens: advertise + notify at a status-like rate while `drive-pointer.sh dry` runs and the soak counter watches wakes.
- **macOS reconnect behaviour for a BLE peripheral with a rotating private address.** CoreBluetooth identifies peripherals by an opaque UUID, and Android rotates its address. Reconnection should be by service-UUID scan + Noise identity, never by address. *(MED.)*
- **Claudesk must accept the work:** a `btleplug` dependency, a Bluetooth TCC prompt, a link module, a pairing sheet, and the five call groups. Claudesk owns Claudesk, so the feature request proposes and Claudesk decides. If Claudesk rejects BLE, D2 reopens (this research's (D) or (C)).
- **Unaudited Noise libraries** on both sides. Mitigation: one pinned suite, spec test vectors in unit tests on both sides, and an interop test that runs the phone's JVM implementation against `snow`.
- **M6 bandwidth:** a CC-pane stream over BLE (tens of KB/s in practice with DLE and 2M PHY, *LOW*) may be thin. The carrier-agnostic protocol lets M6 move to TCP if BLE can't keep up. Flag for M6 research; it doesn't change M5.
- **Android 17 `ACCESS_LOCAL_NETWORK` and 100.64/10** is undocumented. It matters only at M7 (probe then). *Resolved by M5 WP1 (2026-12-18): the tailnet leg works without the grant (`probes.md` §M5 WP1).*
- **The M4 dogfood day is still owed** (SURFACE-2026-12-17-M4-DOGFOOD-DAY-VERDICT). The button-set findings for M5's key layout arrive with it, which feeds the WBS but not this transport decision.

## Known unknowns (carried to arch / probes)
1. Pixel 8a BLE peripheral + Classic HID coexistence, and its latency effect on the trackpad. *(probe)*
2. Whether the zh-CN on-device model is installed or installable on the Pixel 8a. *(silent probe)* *Resolved by M5 WP1: installable as `cmn-Hans-CN` (`zh-CN` is refused), mean CER 5.8 %.*
3. `btleplug` on a hardened-runtime, notarized Tauri app: the TCC prompt and the Info.plist key path in Tauri 2's bundle config. *(Claudesk's side; ask in the feature request)*
4. The Noise JVM library choice and licence. *(arch)*
5. The exact DTO set and Claudesk's appetite for the picker-navigation and scroll calls. *(the feature request, then Claudesk's reply)*

## References
- Android `BluetoothHidDevice` (`onInterruptData`, `sendReport`): https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice and https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice.Callback
- Android local network permission (target SDK 37, `ACCESS_LOCAL_NETWORK`): https://developer.android.com/privacy-and-security/local-network-permission
- Android `SpeechRecognizer` / `RecognitionSupport`: https://developer.android.com/reference/android/speech/SpeechRecognizer and https://developer.android.com/reference/android/speech/RecognitionSupport
- Android on-device speech recognition overview (secondary): https://xckevin.github.io/en/blog/android-on-device-speech-recognition/
- Apple DTS on Input Monitoring for HID devices: https://developer.apple.com/forums/thread/804793 ; vendor pages after the grant: https://developer.apple.com/forums/thread/852054 ; no auto-listing: https://developer.apple.com/forums/thread/828052
- CoreHID / communicating with HID devices: https://developer.apple.com/documentation/corehid/communicatingwithhiddevices
- Wine bug, `IOHIDManagerOpen` not permitted: https://list.winehq.org/mailman3/hyperkitty/list/wine-bugs@winehq.org/message/U2IK7D6RLDG2EE6LNJHB5VPJ3H67GZ74
- TN3179 Understanding local network privacy: https://developer.apple.com/documentation/technotes/tn3179-understanding-local-network-privacy
- Eclectic Light on macOS local network privacy: https://eclecticlight.co/2026/01/14/how-local-network-privacy-could-affect-you/ and https://eclecticlight.co/2026/10/22/local-network-privacy-is-getting-better/
- Apple protected resources (`NSBluetoothAlwaysUsageDescription`): https://developer.apple.com/documentation/bundleresources/protected-resources
- Missing Bluetooth usage key → silent deny (report): https://claudeissues.com/issue/58385-mcp-servers-crash-on-macos-when-accessing-bluetooth-missing-nsbluetoothalwaysusa
- btleplug 0.12.0: https://docs.rs/crate/btleplug/latest and changelog https://docs.rs/crate/btleplug/0.12.0/source/CHANGELOG.md
- peat-btle Apple notes (central vs. peripheral managers): https://docs.rs/crate/peat-btle/0.3.1/source/docs/platforms/APPLE.md
- Tailscale, coordination server down: https://tailscale.com/kb/1091/what-happens-if-the-coordination-server-is-down ; offline forum thread: https://forum.tailscale.com/t/does-tailscale-work-completely-offline/3522 ; netmap caching: https://tailscale.com/blog/netmap-caching
- Tailscale alongside other VPNs (Android one-VPN limit): https://tailscale.com/kb/1105/other-vpns
- Android 17 and tunnels / 100.64 question (report): https://codeberg.org/bg443/JetBird/issues/118 ; Tailscale CGNAT: https://tailscale.com/docs/reference/cgnat-interoperability
- Wi-Fi client isolation: https://www.purple.ai/en-us/blogs/wifi-client-isolation ; Android Wi-Fi sharing as a relay: https://kau.sh/blog/wifi-sharing-android/
- Noise Protocol Framework spec: https://noiseprotocol.org/noise.html ; snow: https://github.com/sphinx-cryptography/snow ; java-noise: https://www.github.com/jchambers/java-noise ; noise-kotlin: https://www.github.com/sander/noise-kotlin ; noise-mobile-rs: https://gh.r-mj.com/devdotbo/noise-mobile-rs
- XXpsk3 device pairing in practice: https://docs.rs/sos-net/0.17.5/src/sos_net/pairing/websocket.rs.html ; PSK rationale: https://docs.rs/ap-noise/0.6.0/src/ap_noise/psk.rs.html
- axum / tungstenite (M7 reference): https://docs.rs/crate/axum/0.8.9/source/src/extract/ws.rs and https://docs.rs/crate/tokio-tungstenite
- OkHttp changelog and the CertificatePinner CVE (M7 reference): https://square.github.io/okhttp/changelogs/changelog and https://www.vulncheck.com/advisories/okhttp-through-5.5.1-certificate-pinning-bypass-via-trailing-dot-hostname
- Claudesk internals read locally: `../claudesk/workflow-system/product/arch/status-channel-and-surfaces.md`, `security-posture.md`, `remote-workspaces.md`, `build-update-release.md`; `src-tauri/Cargo.toml`, `src-tauri/src/lib.rs` (mcp-bridge `localhost_only`).

## Revision 2026-12-18 (operator at /product-arch)

The operator **ruled out Bluetooth** for the link ("definitely not bluetooth") and chose **D2 = hybrid: Tailscale always + direct Wi-Fi on operator-trusted networks** (option C). That supersedes this research's BLE GATT recommendation and its "Tailscale deferred to M7". They also chose **QR pairing with a Confirm on the Mac**, using **Google's code scanner** (no `CAMERA`), over the HID-typed secret. With the QR carrying Claudesk's fingerprint out of band, arch replaced **Noise `XXpsk3` with mutual TLS 1.3 and pinned certificates**, so the cryptography stays in audited stacks. Two follow-ups were checked: macOS 14.4+ hides the Wi-Fi SSID without Location Services, so trusted networks are keyed by gateway MAC + subnet ([Apple forums 748505](https://developer.apple.com/forums/thread/748505)); and Google's code scanner needs no camera permission ([ML Kit code scanner](https://developers.google.com/ml-kit/code-scanner)). Tailscale Serve and binding to the tailnet address only: https://tailscale.com/docs/features/tailscale-serve. Keystore keys for TLS client authentication: https://developer.android.com/privacy-and-security/keystore. The Android 17 local-network questions above now matter for M5's Wi-Fi leg (and possibly the tailnet leg); they are WBS WP1 probes.

