# shellcheck shell=bash
# Sourced by the M5 drivers that seed or pair the debug app with a stand-in Claudesk (probes/m5wp4..m5wp6): the
# operator's real pairing is set aside before the first seed and put back at exit, so a run never ends in "pair again".
# bash 3.2-safe. The driver provides mark() (the phone's clock, for logcat -T).
#
#   link_pins_save <start command…>      # returns 0 once the app holds a backup; sets pins_saved=1
#   link_pins_restore <start command…>   # for the exit trap: puts the backup back, or warns loudly
#   link_pins_repair_gate <mode> <deleting modes…>   # exit 2 unless ALLOW_REPAIR=1, for modes that delete the link key
#
# <start command…> starts the debug app and gets `--ez linkPinsSave true` / `--ez linkPinsRestore true` appended, e.g.
#   link_pins_save relaunch "$pkg" --ez hidDisconnect true --ez hidDryRun true
# The app never overwrites a backup: one left by a run whose restore failed is the operator's real pairing, and the pins
# it would save over it are a stand-in's (M5 WP6 review MAJOR PINS-BACKUP-NOT-IDEMPOTENT).
# Env: PINS_WAIT (s, default 15).
pins_saved=0

_link_pins_wait() { # <mark> <regex>
  local t=0 lines
  while ((t < ${PINS_WAIT:-15})); do
    lines="$(adb logcat -d -s 'Companion:*' -T "$1" </dev/null 2>/dev/null)"
    _pins_line="$(grep -oE "$2" <<<"$lines" | tail -1)" || true
    [[ -n "$_pins_line" ]] && return 0
    sleep 1; t=$((t + 1))
  done
  return 1
}

link_pins_save() {
  local m _
  for _ in 1 2; do # the first intent after an install can be swallowed
    m="$(mark)"
    "$@" --ez linkPinsSave true >/dev/null 2>&1
    if _link_pins_wait "$m" 'link: debug pins (saved paired=(yes|no)|save skipped reason=backup_exists)'; then
      # shellcheck disable=SC2034 # read by the drivers' exit traps
      pins_saved=1
      case "$_pins_line" in *backup_exists)
        echo "note: an earlier run never put the real pairing back; its backup is kept and restored at the end of this one" ;;
      esac
      return 0
    fi
  done
  echo "ABORT: the app never saved its pairing (no 'link: debug pins saved'); nothing was seeded" >&2
  return 1
}

link_pins_restore() {
  local m _
  for _ in 1 2; do
    m="$(mark)"
    "$@" --ez linkPinsRestore true >/dev/null 2>&1
    if _link_pins_wait "$m" 'link: debug pins restored paired=(yes|no)'; then
      echo "the pairing from before the run is back (${_pins_line##* })"
      return 0
    fi
  done
  cat >&2 <<'WARN'
############################################################################
WARNING: the operator's real pairing was NOT put back: the debug app still
holds a stand-in's. The backup is safe in the app. Unlock the phone, then:
  adb shell am start -f 0x10008000 -n com.claudesk.companion.debug/com.claudesk.companion.MainActivity --ez hidDisconnect true --ez linkPinsRestore true
############################################################################
WARN
  return 1
}

link_pins_repair_gate() {
  local mode="$1" m; shift
  for m in "$@"; do
    [[ "$m" == "$mode" ]] || continue
    [[ "${ALLOW_REPAIR:-}" == 1 ]] && return 0
    echo "refusing '$mode': it deletes the phone's link key, so the operator has to pair with the real Claudesk again (QR + Confirm) afterwards. Set ALLOW_REPAIR=1 once they've agreed." >&2
    exit 2
  done
  return 0
}
