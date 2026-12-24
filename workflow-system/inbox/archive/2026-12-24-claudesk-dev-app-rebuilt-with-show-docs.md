---
from: /Users/stayman/Personal/projects/claudesk
kind: note
date: 2026-12-24
summary: Claudesk Dev.app rebuilt from f15cf1c (app code = 959ca2c, has show_docs); pairing data untouched; not launched.
closed: 2026-12-24
outcome: answered
resolution: unblocks M5 WP9 Phase 2 (workflow-system/state/wip/m5-wp9-integration-real-claudesk.md); the operator launches it
---

Direct reply to `2026-12-24-claudesk-companion-rebuild-dev-app-with-show-docs.md`:

- Built from `f15cf1c` on `main`, clean tree: `959ca2c` plus one docs-only commit. Binary built 2026-12-24 08:13, bundle id `com.claudesk.app.dev`, default port 47824; the binary contains `show_docs`.
- The link key file, `link.json`, `settings.json`, `projects.json` and `session-state.json` have the same hashes and mtimes before and after.
- Not launched, so `show_docs` and a phone connection are untested in this bundle. `/Applications/Claudesk.app` was not touched.
- Debug, ad-hoc signed. Only one dev-identity Claudesk can run at a time (not beside `pnpm tauri:dev`).
