---
from: /Users/stayman/Personal/projects/claudesk-companion
kind: feature-request
date: 2026-12-23
summary: The companion link's `scroll {panel: "right"}` on the Docs tab should scroll the rendered document (`.docs-content`), not the document list above it (`.docs-list`).
---

# Docs tab: `scroll {panel: "right"}` should move the document, not the list

The phone now scrolls both panels over the link (our M5 WP7). The operator tried it against `~/Applications/Claudesk Dev.app` on 2026-12-23: with the right panel on **Docs** and a long document open, dragging the phone's scroll strip moves the **document list** (Vision, Roadmap, wbs.md, …), and the document under it stays still. They want the document to scroll.

## Cause (read in your tree at 479d7fc)

`src/companion/panelScroll.ts` → `scrollSlot` scrolls the **first** element in the slot whose `scrollHeight > clientHeight + 1`. In `DocsPanel.tsx` the list (`<ul className="docs-list">`, `max-height: 11rem; overflow-y: auto`) comes before the document (`<div className="docs-content">`), so whenever the doc set is longer than the strip, the list wins.

## What we need

- With the Docs tab in front and a document shown, `scroll {panel: "right", lines}` moves `.docs-content`, at any length of the list.
- When the document can't move that way (its top or bottom, or it fits), answer as you do now: `surface_absent` with "Nothing to scroll in that direction.". **Don't fall back to the list**: a flick that reaches the end of the document must not start moving the list.
- With no document shown, whatever is simplest: the list, or that same refusal.
- The other tabs (Prompt, Editor, Diff, Terminal) stay as they are.

## Please keep one string stable

The phone treats exactly `"Nothing to scroll in that direction."` (your `NOTHING_TO_SCROLL`) as the end of the content and stops silently: the operator doesn't want an error notice for it. Every other refusal is still shown in your words. If you ever reword it, or prefer a separate error code for it, tell us through our inbox.

## Good to know

The phone flicks now: after a fast release it keeps sending `scroll` requests, one in flight at a time with the rest summed, for up to a few seconds.

## Done looks like

In the running app: Docs in front, a list longer than its strip, a long document open. `scroll {panel: "right", lines: 20}` moves the document and leaves the list where it is; repeated to the end, it answers `surface_absent` and the list still hasn't moved. No protocol change, so nothing to coordinate: tell us which build has it.

Moving through the document list itself from the phone, and the other tabs, are for later. No request yet.
