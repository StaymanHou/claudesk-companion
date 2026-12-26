---
stage: research
state: complete
updated: 2026-12-26
---

# Research

**Milestone Focus:** Milestone 8, dogfood wave 1. The unknowns are what Claudesk's link and picker can already do, not which library to pick. Read at Claudesk `c91623e` (2026-12-24).

### Recommended Stack
- **No new library, no new permission.** The picker is a bottom sheet in the existing Compose/Material 3 set, as the Mac, Claudesk and password sheets are.
- **Protocol stays v1, additions only.** Both sides already ignore unknown fields, commands and message types.

### Findings (source read)
1. **Retry Wi-Fi: phone only.** `LinkHub.retryWifi()` exists; `linkView` offers it only once the tailnet has failed.
2. **The phone can't tell what a Claudesk build supports.** `commands` is per workspace. `hello` has a version and an identity, no feature list, and the picker commands belong to no workspace. A feature list in `hello` is needed so an older Claudesk hides the new controls.
3. **Dictate → Prompt tab: missing.** Only a non-empty `deliver_text` fronts the Prompt (`linkBridge.ts`); an empty one is a no-op by design.
4. **After a Send the key target stays the Prompt.** Nothing in the `send_prompt` route calls `noteFocus(…, "terminal")`. `focus_workspace` would, but it also promotes the workspace and brings the window to the front.
5. **`keys` can't name a panel.** They follow the per-workspace key target (`terminal` or `prompt`). `scroll` does take a panel.
6. **The picker's rows never leave the Mac.** `picker` moves a highlight and opens it. Its `enter` answers ok **before** the open has succeeded (`open: (path) => void handleOpenRecent(path)`); a refusal is a toast on the Mac, which a remote operator can't see.
7. **Opening a row can need an answer on the Mac:** an SSH project may ask Reconnect / End / Cancel, and its check runs over the network, so it can outlast the link's ~7 s request deadline. A local row can be refused when its profile is missing.
8. **Rows are keyed by full path**, and the desktop's order is already one function (`orderPickerRows`).
9. **Adding a folder with defaults exists:** `add_project(path, initial: null)`. Creating a folder, listing subfolders, and a list of projects folders in settings don't.
10. **A folder opened this way must not auto-resume:** the desktop's Open Folder path passes `"no-fire"` on purpose; a listed row's click does resume.

### Trade-offs
- **Phone-owned picker (list, then open by id) vs. mirroring the Mac's picker:** a list the phone shows by itself needs no picker open on the Mac, survives a slow link, and can't open a row other than the one tapped. Mirroring reuses more, but couples the phone to the Mac's filter and highlight. **List and open by id.**
- **Opaque ids vs. paths:** the phone needs only a name and a folder hint. Ids keep path-building on the Mac.
- **Answer on completion vs. result now + outcome push:** opening can outlast the deadline, so follow the `remote_session` shape (result at once, one outcome push echoing `req_id`).

### Risks
- **Claudesk's build is the critical path** for five of the six items.
- **macOS folder permission:** Desktop, Documents, Downloads and iCloud Drive are privacy-protected, and the first access shows a prompt on the Mac, which can't be answered from away. The operator's two main folders are outside those. Claudesk should read a projects folder once when it is added in settings, so any prompt appears then. (Confidence: medium; the exact prompt behaviour of a non-sandboxed app wasn't confirmed.)
- **Bottom sheet + text field + keyboard insets** have a history of bugs, mostly old reports; the password sheet already does this on the Pixel. Check with `check-ui-safe-area.sh` with the keyboard up.
- **Line limit 64 KiB each way:** lists need a cap.

### References
- https://eclecticlight.co/2025/11/08/explainer-permissions-privacy-and-tcc/
- https://eclecticlight.co/2026/04/20/privacy-how-locations-are-protected/
- https://developer.apple.com/forums/thread/678819
- https://issuetracker.google.com/issues/407420304
- https://slack-chats.kotlinlang.org/t/16001216/hey-i-m-confused-by-modalbottomsheet-and-window-inset-consum
- `../claudesk`: `src/companion/linkBridge.ts`, `src/components/picker/ProjectPicker.tsx`, `src-tauri/src/companion_link/protocol.rs`, `src-tauri/src/config_store/commands.rs`, `workflow-system/product/arch/companion-link.md` §E–F
