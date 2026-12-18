---
shape: runtime-registry
updated: 2026-12-18
---

# Runtime Registry

## ./scripts/verify-auto.sh
- **Last:** 53s (2026-12-09), cold: the first product build on this host (Gradle 9.9.3 wrapper already cached by the M1 harness; the ktlint-gradle and JUnit downloads included). A warm run with small changes takes ~2–20s. Run as `zsh -lc './scripts/verify-auto.sh'`.
- **Use timeout:** 140000
- **History:**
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
- **Last:** 236s (2026-12-16), all guard self-tests (84), M4 WP5 Phase 2 codify.
- **Use timeout:** 414000
- **History:**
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

## bash probes/check-probes.sh
- **Last:** over 300s (2026-12-18), not measured exactly: the full probe-notes hygiene scan outlasted the 300 s timeout passed to the Bash call and was moved to the background, where it finished OK. Time it on the next run and record it as `Ns`.
- **Use timeout:** 600000
- **History:**
  - over 300s (unmeasured) — 2026-12-18

