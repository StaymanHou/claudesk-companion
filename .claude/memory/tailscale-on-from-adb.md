---
name: tailscale-on-from-adb
description: Turn the Pixel's Tailscale VPN on/off from adb with Tailscale's IPNReceiver broadcast, and check it via dumpsys connectivity / tun0
metadata:
  type: reference
---

The Pixel's Tailscale VPN (needed for the link's tailnet leg in `probes/m5wp4/drive-link.sh` runs) can be switched from adb, no tap:

- on: `adb shell am broadcast -a com.tailscale.ipn.CONNECT_VPN -n com.tailscale.ipn/.IPNReceiver </dev/null`
- off: same with `com.tailscale.ipn.DISCONNECT_VPN`
- check: `adb shell dumpsys connectivity </dev/null | grep '^  NetworkAgentInfo' | grep -c 'ni{VPN'` ≥ 1 (a `ni{VPN CONNECTED` agent), or `adb shell ip -o addr </dev/null | grep -c tun0`. (A plain `grep VPN` over dumpsys matches NOT_VPN capability strings and lies.)

Worked 2026-12-19 (M5 WP4): it came up in ~6 s with the launcher still in front, nothing surfaced. **It changes the phone's routing**, so use it only when a run needs the tailnet leg, and only if no other VPN holds the slot (Android runs one VPN at a time; see the Pixel VPN note in CLAUDE.md's M5 facts). Related: [[operator-may-hold-the-phone]], [[operator-time-lead-with-agent-evidence]].
