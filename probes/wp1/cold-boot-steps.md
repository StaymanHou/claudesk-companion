# WP1.2 Cold boot at the FileVault screen (operator-run)

The Mac reboots, so **the agent's session ends**. Read this through once, ideally on the phone or on paper, then run it. Afterwards, tell the agent the results (or fill in the table below and let it read this file).

**Never type the real password through the phone app.** The phone types only throwaway characters. You unlock with the travel keyboard.

## Before

1. Make sure the travel keyboard and the phone app are both paired with the Mac and both currently connected. (The agent has already checked the phone with `probes/wp1/bt-snapshot.sh`.)
2. Keep the travel keyboard powered on and the phone app open on its keyboard screen, screen awake, both within a metre of the Mac.
3. Save your work, then quit the Claude Code session if you like (the agent can write a handoff first).
4. Have a clock ready: you'll measure seconds from power-on to the phone being usable.

## Cold boot

5. Apple menu → **Shut Down** (a full shutdown, not Restart). Wait 10 s after the screen goes dark.
6. Press the power button. **Start the timer.**
7. At the FileVault screen (the password field):
   - **(i) Control:** type 3–4 characters on the **travel keyboard**. Do dots appear? Then delete them all (Backspace).
   - **(ii) Subject:** on the phone app, type 3–4 characters (e.g. `asdf`). Do dots appear? Note the seconds since power-on when it first worked. If nothing happens, wait up to 60 s and retry a few times, then note the time you gave up. Also note whether the phone app shows itself as **connected**.
   - Delete any dots the phone typed (Backspace, from either device).
   - **(iii) Unlock** by typing the real password on the **travel keyboard**.
8. After logging in, note whether the phone reconnected by itself (useful for Phase 3).

## Lock screen after sleep

9. Once logged in: Apple menu → **Sleep**. Wait 30 s.
10. Wake the Mac (travel keyboard key or power button). At the lock screen, type 3–4 characters **from the phone**. Do dots appear? After how many seconds? Clear them, then unlock as usual (Touch ID, or the password on the travel keyboard).

## Results (fill in or tell the agent)

| Check | Result |
|---|---|
| Travel keyboard make/model (no device name) | |
| (i) Control: travel keyboard dots appear (y/n) | |
| (ii) Subject: phone dots appear (y/n) | |
| Phone app shown as connected at FileVault (y/n) | |
| Seconds from power-on to phone usable (or "gave up at N s") | |
| (iii) Unlocked with | travel keyboard |
| After login: phone reconnected by itself (y/n) | |
| Lock screen after sleep: phone dots appear (y/n) | |
| Seconds after wake until the phone typed | |
