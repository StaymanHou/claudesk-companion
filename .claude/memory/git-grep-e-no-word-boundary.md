---
name: git-grep-e-no-word-boundary
description: On this Mac `git grep -E` silently ignores `\b` (matches nothing); use `git grep -P`/`-w` or /usr/bin/grep -rn, above all for scrubs
metadata:
  type: project
---

On this Mac, `git grep -E` does not support `\b`: a pattern containing it matches **nothing**, with exit 1 and no error. Checked 2026-12-13: `git grep -E '\bChangelog\b' -- CHANGELOG.md` → exit 1; the same with `-P`, or `-w 'Changelog'`, matches.

**Why:** In the M3 WP5 review scrub (removing the real password's length from the committed record), `git grep -E "\b13/13\b|…"` missed the hit in `backlog.md`; only `/usr/bin/grep -rn "13/13"` found it. A silent miss in a security sweep leaves the secret in place while looking clean.

**How to apply:** For any scrub or "is it gone?" check, use `/usr/bin/grep -rn <literal>` (the Bash tool's `grep` is ugrep) or `git grep -P` / `git grep -w`, never `git grep -E '\b…'`. Treat a zero-hit result from an `-E` pattern with `\b` as unverified. Related: [[bash-tool-is-zsh]].
