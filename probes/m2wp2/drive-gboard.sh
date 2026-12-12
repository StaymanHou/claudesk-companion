#!/usr/bin/env bash
# M2 WP2 probe driver: RETIRED at M2 WP4 (2026-12-11).
#
# It drove Gboard against the WP2 app's logging bridge and its debug switches (sentinel,
# visible-password variation) to build the call-log table in probes.md (§M2 WP2, evidence in
# probes/m2wp2/calls-2026-12-09.log). WP4 removed those switches, and the bridge now types on the Mac,
# so running the WP2 taps against a current build with the link up would type into whatever has the
# Mac's focus. The driver as it ran is kept with the build it ran against:
#
#   git show 646a112:probes/m2wp2/drive-gboard.sh     # read it
#   git worktree add ../wp2 646a112                   # re-run it: build + install the WP2 app from there
#
# Exit code: always 2 (retired).
echo "probes/m2wp2/drive-gboard.sh is retired; the WP2 driver is at commit 646a112 (see this file's header)" >&2
exit 2
