---
shape: runtime-registry
updated: 2026-12-21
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
- **Last:** 568s (2026-12-21), all guard self-tests (102), M5 WP6 Phase 4 codify (+ the companion-link driver's self-test); run it in the background. ⚠️ 1.5× + 60 s is past the Bash tool's 600 s cap, so the timeout is clamped: a run past 600 s auto-backgrounds (wait for its notification, never start a second copy). At ~570 s it is close to the cap: split it or run it as `run_in_background`.
- **Use timeout:** 600000
- **History:**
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

## bash probes/m4wp5/drive-dictation.sh dry com.claudesk.companion.debug <out>
- **Last:** 62s (2026-12-16), Pixel 8a, dry run: p07.pcm (36 s of audio) fed in real time, stop tap at 70 %, 10 s quiet check after idle.
- **Use timeout:** 153000
- **History:**
  - 62s — 2026-12-16

## bash probes/m4wp5/drive-dictation.sh all com.claudesk.companion.debug <out>
- **Last:** 175s (2026-12-16), Pixel 8a, dry run: dry (with the listening/idle checks) + drop + left.
- **Use timeout:** 323000
- **History:**
  - 175s — 2026-12-16

## bash probes/m5wp4/drive-link.sh all <out>
- **Last:** 341s (2026-12-21), WP5 Phase 1's re-verify run (18 modes incl. `many`/`reset`, 71 checks; the phone unlocked, Tailscale on). Run it in the background.
- **Use timeout:** 572000
- **History:**
  - 341s — 2026-12-21
  - 191s — 2026-12-19
