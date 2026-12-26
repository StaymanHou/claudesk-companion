# Code-quality findings

Full bodies of findings auto-backlogged by `feature-review-quality`. Each feature gets a `# <feature> — <date>` section; `backlog.md` carries one pointer per feature. On resolve, delete the body here **and** its pointer stub in `backlog.md`, in the same commit as the `**Backlog resolved:**` CHANGELOG line.

# m8-wp2-retry-wifi — 2026-12-26

## SURFACE-2026-12-26-QUALITY-OPEN-PANEL-COPIES-DUMP
- **Severity:** MINOR · **Priority:** low
- **Where:** `probes/lib-companion-link.sh`, `open_panel` and `dump`
- **Finding:** `open_panel` repeats `dump`'s delete, dump, pull and parse sequence; only the node it waits for and the number of tries differ, so a fix for blank or stale dumps must be made twice.
- **Suggested action:** one helper that takes the node to wait for; re-run `drive-companion-link.sh retry` on the phone.
