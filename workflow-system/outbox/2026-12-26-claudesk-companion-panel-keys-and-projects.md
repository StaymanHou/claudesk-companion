---
from: ~/Personal/projects/claudesk-companion
kind: feature-request
date: 2026-12-26
summary: Companion link additions for our Milestone 8: keys that name their panel, a show_prompt command, focus back to the terminal after a phone Send, and listing, opening and creating projects from the phone.
---

# Companion link: panel-aware keys, and projects from the phone

## Why

The operator has used the phone app for real since 2026-12-24 and hit two kinds of friction:

- **Keys land where they don't expect.** After a dictated prompt is sent, the phone's keys still go to the Prompt, and the Prompt tab appears only once the first words arrive.
- **Away from the Mac they can't start a project.** `new_workspace` opens your picker, whose rows they can't see, and Open Folder is a macOS dialog the link can't work.

Protocol stays **v1**: everything below is an addition that a phone or a Claudesk without it ignores. We read your code at `c91623e`. **Part A and Part B can ship separately**; A is small and used on every prompt, so please do it first.

## Part A: focus and keys

1. **`hello.features`**: an optional list of strings. `"key_panel"` when A3 and A4 are in, `"projects"` when Part B is. The phone has no other way to know, since `commands` is per workspace.
2. **`run_command {command: "show_prompt"}`**, listed in `commands`. It fronts that workspace's Prompt tab and sets its key target to the Prompt, as `deliver_text` does today, with no text. Like `show_docs`, it neither promotes the workspace nor activates the window. The phone sends it the moment a dictation starts.
3. **`keys` takes an optional `panel`: `"left"` | `"right"`.** `left` = the CC terminal, `right` = the Prompt, whatever the key target says. `right` while the Prompt isn't the front tab → `surface_absent`. Absent = today's rule. While the picker is open nothing changes.
4. **`focus` gains `right_tab`**, the center-stage workspace's front right tab: `prompt` | `docs` | `editor` | `diff` | `terminal` | `other`. Sent on every change, like the rest of `focus`. The phone uses it to disable keys that would do nothing.
5. **After a successful `send_prompt`, move that workspace's key target to the terminal**, and its real focus too when it is at center stage. No promotion, no window activation. A refused send moves nothing. The phone still sends `show_docs` afterwards, which leaves the target alone.

## Part B: projects from the phone

The phone shows its own list. Your picker needn't be open, and shouldn't open. Everything the phone names is an **opaque id you hand out**, good until the next list or the end of the connection. **No path goes over the link.**

| Phone → Claudesk | Then |
|---|---|
| `list_projects {}` | `result`, then a push `projects {req_id, items: [{project_id, name, hint, open, remote, note?}], roots: [{root_id, name}], truncated}` |
| `list_folders {root_id}` | `result`, then a push `folders {req_id, root_id, items: [{folder_id, name}], truncated}` |
| `open_project {project_id}` | `result`, then `project_open` |
| `open_folder {folder_id}` | `result`, then `project_open` |
| `create_folder {root_id, name}` | `result`, then `project_open` |
| `answer_trust {workspace_id, trust: bool}` | `result` |

- **`project_open`** is `{req_id, state: "opened", workspace_id, asks_trust}` or `{req_id, state: "failed", message}`. Exactly one per accepted request, within 30 s, echoing its `req_id`; `message` in plain words the phone can show. It is the `remote_session` shape, for the same reason: opening can outlast your ~7 s request deadline. The phone gives up at 45 s and never retries by itself.
- **`items`** in your picker's own order (`orderPickerRows`). `hint` = the parent folder's name, `open` = a workspace already has it, `note` = the row's announced action in a few words, if any.
- **`open_project`** does what a click on the row does, auto-resume included. An already open project is brought to center stage, as `focus_workspace` does. If the open would need an answer on the Mac (the SSH Reconnect / End question), or is refused (a missing profile), send `failed` and say so: today that is a toast the operator can't see, and `picker enter` has already answered ok.
- **`roots`** are the operator's projects folders, a **new setting** on the Mac (add and remove; they have two to start with). Never settable from the phone.
- **`list_folders`**: direct subfolders that aren't in the project list. No hidden ones, no nesting.
- **`open_folder` / `create_folder`** add the project with default settings (`add_project` with no `initial`) and open it without auto-resume, as Open Folder does.
- **`create_folder` names:** 1 to 100 characters after trimming; no `/`, `:` or control characters; no leading dot; already there → refused, saying so. You build the path. Please make sure the result really sits directly inside the root (symlinks included).
- **Lists** stay under the 64 KiB line limit; cut them and set `truncated`.

### The folder-trust question

Your `autoResumeFire.ts` records that Claude Code opens a never-trusted folder on "trust this folder?" with the default **No, exit**. From another room the operator can't see it, and a blind Return ends the session. So:

- `project_open.asks_trust` is true when that question is showing or about to.
- The phone asks "Trust this folder?" and sends `answer_trust` only on a tap. You give the answer in the terminal, only while the question is really showing; otherwise `surface_absent`. `trust: false` may simply leave the question open.

### macOS permission

Desktop, Documents, Downloads and iCloud Drive can raise a macOS permission prompt on first access, which nobody can answer from away. Please read a projects folder once when it is added in settings, so any prompt appears then. (We didn't test this.)

### Logs

Counts and outcomes only: no project, folder or root names.

## Not asked for

Agent, model, profile or drive mode on the phone, browsing the disk, nested folders, rename, delete, git clone, a filter, or working your picker's rows remotely. The operator wants this simple; if one of the points above makes it much bigger, tell us and we will cut it.

## Done looks like

In the running app, with a scratch workspace and a scratch projects folder:

- **A:** `show_prompt` fronts the Prompt with nothing typed. With the target on the Prompt, `keys {panel: "left"}` reaches the terminal, and the other way round. With Docs in front, `keys {panel: "right"}` is refused and `right_tab` reads `docs`. After `send_prompt`, plain `keys` reach the terminal; after a refused one they still reach the Prompt.
- **B:** the list matches your picker. Opening a listed project, an unlisted folder and a new folder each gives one `opened`. A duplicate name, `../x` and `a/b` are refused and nothing is created. A never-trusted folder reports `asks_trust`, and `answer_trust {trust: true}` leaves a running session. An unknown or stale id is refused.

## Please tell us

- anything you'd shape differently; our phone side isn't built yet, and we build against a stand-in meanwhile;
- how you detect the trust question, and what you do about the bypass-permissions warning if it can appear there too;
- which build has Part A, and which has Part B.
