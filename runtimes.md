---
shape: runtime-registry
updated: 2026-12-26
---

# Runtime Registry

## ./scripts/verify-auto.sh
- **Last:** 17s (2026-12-18), warm, new probe source set (M5 WP1 P1). **Timeout kept at the cold figure** (53s cold, 2026-12-09: the first product build on this host). A warm run with small changes takes ~2–20s. Run as `zsh -lc './scripts/verify-auto.sh'`.
- **Use timeout:** 140000
- **History:**
  - 17s — 2026-12-18
  - 2s — 2026-12-18 (warm; timeout kept at the cold figure)
  - 4s — 2026-12-16 (warm, M4 WP4 Phase 2 codify, 706 tests)
  - 5s — 2026-12-16 (warm, M4 WP3 Phase 2 codify, 656 tests)
  - 5s — 2026-12-16 (warm, M4 WP3 Phase 1 codify, 633 tests; timeout kept at the cold figure)
  - 26s — 2026-12-13
  - 20s — 2026-12-12 (after `gradlew clean`, M2 WP6 last-phase codify)
  - 15s — 2026-12-12 (after `gradlew clean`, M2 WP5 Phase 3 codify, 451 tests; timeout kept at the cold figure)
  - 19s — 2026-12-11 (M2 WP4 Phase 3 codify, full gate after source changes; warm)
  - 8s — 2026-12-11 (after `gradlew clean`, M2 WP3 ship; Gradle caches warm)
  - 6s — 2026-12-11 (warm; timeout kept at the cold figure)
  - 53s — 2026-12-09 (cold)

## zsh -lc './gradlew assembleRelease'
- **Last:** 23s (2026-12-12), warm Gradle daemon and caches (M2 WP6). Run `scripts/check-release-signing.sh` after it.
- **Use timeout:** 140000 (kept at the gate's cold figure)
- **History:**
  - 24s — 2026-12-13
  - 23s — 2026-12-12

## bash probes/test-check-probes.sh
- **Last:** 87s (2026-12-26, beside the gate), all guard self-tests (140). `POOL=8` was slower on this host (83s), so keep 4. It prints its slowest parts. Since M5 WP7 it runs the drivers' self-tests in a pool of 4 (`POOL=`) beside five groups of numbered cases, then the three timing-sensitive ones side by side; before that it was 568s in series. Never start a second copy.
- **Use timeout:** 191000
- **History:**
  - 87s — 2026-12-26 (beside the gate)
  - 63s — 2026-12-24 (M6 WP2, beside the gate)
  - 62s — 2026-12-24 (paydown WP8 and WP9)
  - 78s — 2026-12-24 (paydown WP5, beside the gate)
  - 74s — 2026-12-24 (paydown WP4: test-tls-echo from 64s to 12s)
  - 84s — 2026-12-24 (paydown WP3: the stand-in test split into groups)
  - 115s — 2026-12-24 (beside the gate)
  - 114s — 2026-12-24 (paydown WP2)
  - 123s — 2026-12-24 (beside a phone driver)
  - 116s — 2026-12-24
  - 112s — 2026-12-23
  - 147s — 2026-12-23 (beside the gate and a phone driver)
  - 126s — 2026-12-23
  - 125s — 2026-12-23
  - 117s — 2026-12-23
  - 116s — 2026-12-23
  - 153s — 2026-12-23
  - 568s — 2026-12-21
  - 509s — 2026-12-21
  - 501s — 2026-12-21
  - 452s — 2026-12-19 (M5 WP4 P5 codify, 98 cases)
  - 439s — 2026-12-19 (M5 WP4 P1 verify-self, 96 cases)
  - 401s — 2026-12-18 (M5 WP3 P3 codify, 96 cases)
  - 429s — 2026-12-18 (M5 WP3 P2 verify-self, 96 cases)
  - 400s — 2026-12-18 (M5 WP3 P1 verify-self, 95 cases)
  - 374s — 2026-12-18 (M5 WP3 P1 build, 95 cases)
  - 343s — 2026-12-18 (M21 reply fold, 93 cases)
  - 316s — 2026-12-18 (M5 WP1 P5 codify, 93 cases)
  - 318s — 2026-12-18 (M5 WP1 P5 verify-self, 89 cases)
  - 309s — 2026-12-18 (M5 WP1 P5, 89 cases)
  - 288s — 2026-12-18 (M5 WP1 P2 codify, 88 cases)
  - 274s — 2026-12-18 (M5 WP1 P1 codify, 87 cases)
  - 257s — 2026-12-18
  - 252s — 2026-12-18
  - over 300s — 2026-12-18 (chained with `check-probes.sh` under a 300 s Bash timeout, below this entry's own; backgrounded, unmeasured)
  - 236s — 2026-12-16
  - 246s — 2026-12-16
  - 232s — 2026-12-16
  - 220s — 2026-12-16
  - 172s — 2026-12-16
  - 196s — 2026-12-15
  - 192s — 2026-12-15
  - 146s — 2026-12-13
  - 268s — 2026-12-13 (uncached m4wp2-p2 guard)
  - 117s — 2026-12-13
  - 118s — 2026-12-13
  - 114s — 2026-12-12
  - 114s — 2026-12-12
  - 112s — 2026-12-12
  - 102s — 2026-12-12
  - 110s — 2026-12-12

## cd probes/harness && ./gradlew assembleDebug
- **Last:** 144s (2026-12-08), cold: first-ever build on this host (43s wrapper/plugin resolution + 101s dependency download and build). A warm rebuild takes ~20s.
- **Use timeout:** 276000
- **History:**
  - 144s — 2026-12-08 (cold)
- **Archived 2026-12-09 (WP5.4):** the harness left the tree (tag `m1-probe-harness`). Kept as the first measurement of a cold Android Gradle build on this host, a starting estimate for M2's `./gradlew assembleDebug`.

## bash probes/m4wp3/drive-companion.sh all com.claudesk.companion.debug <out>
- **Last:** 317s (2026-12-16), Pixel 8a, dry run: dry + swipe + scroll (skipped while the strip is off) + usage + mode + disabled. Phase 2's run without `usage` took ~180–285 s.
- **Use timeout:** 536000
- **History:**
  - 317s — 2026-12-16

## bash probes/m5wp4/drive-link.sh all <out>
- **Last:** 341s (2026-12-21), WP5 Phase 1's re-verify run (18 modes incl. `many`/`reset`, 71 checks; the phone unlocked, Tailscale on). Run it in the background.
- **Use timeout:** 572000
- **History:**
  - 341s — 2026-12-21
  - 191s — 2026-12-19

## bash probes/m6wp2/drive-rc.sh all <out>
- **Last:** 206s (2026-12-24), Pixel 8a, Tailscale on. Run it in the background.
- **Use timeout:** 369000
- **History:**
  - 206s — 2026-12-24

## bash probes/m5wp6/drive-companion-link.sh all <out>
- **Last:** 554s (2026-12-24), Pixel 8a, Tailscale on. Run it in the background.
- **Use timeout:** 600000
- **History:**
  - 554s — 2026-12-24

## bash probes/m5wp8/drive-dictation-link.sh all <out>
- **Last:** 460s (2026-12-24), Pixel 8a, Tailscale on. Run it in the background.
- **Use timeout:** 600000
- **History:**
  - 460s — 2026-12-24
