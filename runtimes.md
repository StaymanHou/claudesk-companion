---
shape: runtime-registry
updated: 2026-12-09
---

# Runtime Registry

## cd probes/harness && ./gradlew assembleDebug
- **Last:** 144s (2026-12-08), cold: first-ever build on this host (43s wrapper/plugin resolution + 101s dependency download and build). A warm rebuild takes ~20s.
- **Use timeout:** 276000
- **History:**
  - 144s — 2026-12-08 (cold)
- **Archived 2026-12-09 (WP5.4):** the harness left the tree (tag `m1-probe-harness`). Kept as the first measurement of a cold Android Gradle build on this host, a starting estimate for M2's `./gradlew assembleDebug`.
