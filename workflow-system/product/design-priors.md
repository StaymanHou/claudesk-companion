---
stage: design-priors
state: in-progress
updated: 2026-12-07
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
- **lean:** a mode of the one app, one tap from the others. Never a second app, a second paired device, or a "go use the other tool for that" step, even when that would be cheaper to build. A rough first version may be clustered; the end state is integrated.
- **inferred-why:** juggling devices and apps is exactly the friction the product exists to remove.
- **date:** 2026-12-07

## never-trade-mac-security-for-convenience
- **axis:** convenience vs. the Mac's security posture
- **lean:** a convenience feature must not weaken how the Mac is secured (no auto-login, no unauthenticated or open-network listener, no plain-text secrets). Get the convenience another way: biometrics, explicit pairing, Tailscale.
- **inferred-why:** the Mac holds sensitive work and travels to untrusted places (conferences, hotels).
- **date:** 2026-12-07
