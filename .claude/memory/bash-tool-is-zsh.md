---
name: bash-tool-is-zsh
description: On this Mac the Bash tool runs zsh, not bash; unquoted $var doesn't word-split and PIPESTATUS is absent; /bin/bash is 3.2
metadata:
  type: reference
---

The Bash tool's shell on this machine is **zsh**. Two consequences silently broke scripts in WP1 (2026-12-07):
- An unquoted `$files` holding a space-separated list is **one word**, so `for f in $files` ran once over the whole string, and a name-hygiene scan reported a false "hits=0".
- `${PIPESTATUS[0]}` is empty (zsh uses lowercase `pipestatus`).

Run anything bash-shaped under `bash <<'EOF' … EOF` (or `bash -c`). That bash is macOS's **3.2**: no `mapfile`/`readarray`, no `${x,,}`, no associative arrays. Use `while IFS= read -r x; do arr+=("$x"); done < <(...)`. Project scripts under `probes/` carry `#!/usr/bin/env bash` and are written for 3.2.

**Check a scan's denominator** (e.g. print `files=N names=M`) before trusting a "0 hits" result.
