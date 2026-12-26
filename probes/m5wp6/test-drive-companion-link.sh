#!/usr/bin/env bash
# Self-test for probes/m5wp6/drive-companion-link.sh and its nodes.py, against a stub `adb` (no phone, no stand-in).
# It pins:
#   1. usage: no mode or an unknown mode → exit 2, no adb call; PORT 47823/47824 (Claudesk's own) → exit 2;
#   2. two phones without ANDROID_SERIAL → exit 2; a locked phone → exit 5; the release app in front → exit 5; each
#      before any install or intent;
#   3. nodes.py: a merged tile's tag, its children's text as its name, a key's state read from its clickable parent,
#      the notice's text; a missing or broken dump → exit 2 (never "nothing on screen");
#   4. (static) taps only through dry_tap (no bare `input`), starts only through relaunch, every relaunch with
#      --ez hidDisconnect true and --ez hidDryRun true (except the exit trap's, which turns the dry run off and holds
#      the link off); the stand-in binds the one tailnet address; link_up ABORTs unless the stand-in logged the
#      phone's authenticated connection and is never called inside $(…); `all` runs every listed mode.
# Exit 0 = all cases pass.
# shellcheck disable=SC2319
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
drv="$here/drive-companion-link.sh"
pass=0 failn=0
d="$(mktemp -d "${TMPDIR:-/tmp}/m5wp6-drive-test.XXXXXX")"
trap 'rm -rf "$d"' EXIT
mkdir -p "$d/bin"
printf 'apk' >"$d/app.apk"
cat >"$d/bin/adb" <<'STUB'
#!/usr/bin/env bash
echo "$*" >>"$STUB_DIR/calls"
case "$1" in
  devices)
    echo "List of devices attached"
    for ((i = 1; i <= ${STUB_DEVICES:-1}; i++)); do printf 'SERIAL%s\tdevice\n' "$i"; done
    exit 0 ;;
  shell) shift ;;
  *) exit 0 ;;
esac
case "$*" in
  "dumpsys window")
    echo "  mCurrentFocus=Window{1 u0 ${STUB_FRONT:-com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity}}"
    [[ "${STUB_LOCKED:-0}" == 1 ]] && echo "    isKeyguardShowing=true" || echo "    isKeyguardShowing=false" ;;
esac
exit 0
STUB
chmod +x "$d/bin/adb"

run() { # <expected exit> <name> <args…>
  local want="$1" name="$2"; shift 2
  rm -f "$d/calls"
  PATH="$d/bin:$PATH" STUB_DIR="$d" APK="$d/app.apk" STAMP="$d/stamp" bash "$drv" "$@" >"$d/out" 2>&1
  local got=$?
  if [[ "$got" == "$want" ]]; then echo "ok   - $name"; pass=$((pass + 1)); else
    echo "FAIL - $name (want exit $want, got $got)"; sed -n 's/^/       /;1,15p' "$d/out"; failn=$((failn + 1)); fi
}
ok() { if [[ "$2" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1"; failn=$((failn + 1)); fi; }
untouched() { if grep -E 'install|am start' "$d/calls" >/dev/null 2>&1; then return 1; fi; return 0; }

run 2 "usage: no mode → exit 2"
[[ ! -s "$d/calls" ]]; ok "usage: no adb call" $?
run 2 "usage: unknown mode → exit 2" bogus "$d/o"
PORT=47823 run 2 "PORT 47823 (Claudesk prod) → exit 2" tiles "$d/o"
PORT=47824 run 2 "PORT 47824 (Claudesk dev) → exit 2" tiles "$d/o"
[[ ! -s "$d/calls" ]]; ok "… before any adb call" $?
STUB_DEVICES=2 run 2 "two phones without ANDROID_SERIAL → exit 2" tiles "$d/o"
untouched; ok "… before any install or intent" $?
STUB_LOCKED=1 run 5 "a locked phone → exit 5" tiles "$d/o"
untouched; ok "… before any install or intent" $?
STUB_FRONT=com.claudesk.companion/com.claudesk.companion.MainActivity run 5 "the release app in front → exit 5" tiles "$d/o"
untouched; ok "… before any install or intent" $?

# --- nodes.py ---
P=com.claudesk.companion.debug
cat >"$d/ui.xml" <<EOF
<hierarchy>
<node package="$P" clickable="false" enabled="true" bounds="[0,0][1080,2400]">
  <node package="$P" resource-id="tile-2-running-center" content-desc="Workspace 2" clickable="true" enabled="true" bounds="[100,200][300,400]">
    <node package="$P" text="beta" bounds="[110,250][290,300]"/>
  </node>
  <node package="$P" resource-id="tile-4-empty" content-desc="Workspace 4" clickable="false" enabled="false" bounds="[500,200][700,400]"/>
  <node package="$P" clickable="true" enabled="false" bounds="[0,500][400,540]">
    <node package="$P" content-desc="Focus Claudesk" bounds="[0,500][400,540]"/>
  </node>
  <node package="$P" clickable="false" enabled="false" bounds="[0,560][400,600]">
    <node package="$P" content-desc="Workspace new" enabled="true" bounds="[0,560][400,600]"/>
  </node>
  <node package="$P" clickable="false" enabled="false" bounds="[834,600][939,650]">
    <node package="$P" content-desc="Shortcut ⌘Z" enabled="true" bounds="[844,600][949,650]"/>
  </node>
  <node package="$P" resource-id="companion-notice" bounds="[420,500][1000,540]">
    <node package="$P" text="That isn't available." bounds="[420,500][900,540]"/>
  </node>
  <node package="$P" content-desc="Scroll strip" enabled="true" bounds="[42,1200][178,1700]">
    <node package="$P" text="▲&#10;&#10;▼" bounds="[90,1400][130,1500]"/>
  </node>
  <node package="com.other.app" resource-id="tile-9-idle" content-desc="Workspace 9" enabled="true" bounds="[0,0][1,1]"/>
</node>
</hierarchy>
EOF
nodes="$(python3 -I "$here/nodes.py" "$d/ui.xml" "$P")"; rc=$?
[[ $rc == 0 ]]; ok "nodes.py: a dump reads (exit $rc)" $?
grep -F $'tile-2-running-center\tWorkspace 2\tbeta\tenabled\t200 300' <<<"$nodes" >/dev/null; ok "nodes.py: a merged tile: tag, description, its child's text as the name, enabled, centre" $?
grep -F $'tile-4-empty\tWorkspace 4\t-\tdisabled' <<<"$nodes" >/dev/null; ok "nodes.py: an empty tile reads disabled" $?
grep -F -e $'-\tFocus Claudesk\t-\tdisabled' <<<"$nodes" >/dev/null; ok "nodes.py: a key's state comes from its clickable parent (disabled)" $?
grep -F $'companion-notice\t-\tThat isn\'t available.' <<<"$nodes" >/dev/null; ok "nodes.py: the notice's text" $?
grep -F $'Shortcut ⌘Z\t-\tdisabled' <<<"$nodes" >/dev/null; ok "nodes.py: a key's wrapper clipped by a neighbour (⌘Z beside ⋯) still gives the key's state" $?
# M5 WP6 verify-self: a disabled key's wrapper loses `clickable` but keeps enabled="false"; its inner node says enabled.
grep -F $'Workspace new\t-\tdisabled' <<<"$nodes" >/dev/null; ok "nodes.py: a disabled key's non-clickable wrapper (enabled=false) wins over its inner node" $?
grep -Fx -e $'-\tScroll strip\t▲ ▼\tenabled\t110 1450' <<<"$nodes" >/dev/null; ok "nodes.py: a caption with line breaks stays on one line" $?
if grep -F 'tile-9-idle' <<<"$nodes" >/dev/null; then false; else true; fi; ok "nodes.py: another app's nodes are ignored" $?
python3 -I "$here/nodes.py" "$d/missing.xml" "$P" >/dev/null 2>&1; [[ $? == 2 ]]; ok "nodes.py: a missing dump → exit 2" $?
printf '<hierarchy><node' >"$d/broken.xml"
python3 -I "$here/nodes.py" "$d/broken.xml" "$P" >/dev/null 2>&1; [[ $? == 2 ]]; ok "nodes.py: a broken dump → exit 2" $?

# --- lib-link-pins.sh (M5 WP7): the backup is saved once, restored at exit, and a failed restore is loud ---
cat >"$d/pins.sh" <<'EOF2'
. "$LIB"
mark() { echo "01-01 00:00:00.000"; }
adb() { cat "$STUB_LOG"; }
app() { echo "$*" >>"$STUB_CALLS"; }
case "$1" in
  save) link_pins_save app start; rc=$?; echo "saved=$pins_saved"; exit $rc ;;
  restore) link_pins_restore app start ;;
  gate) link_pins_repair_gate "$2" strip all; echo passed ;;
esac
EOF2
pins() { : >"$d/pcalls"; LIB="$here/../lib-link-pins.sh" STUB_LOG="$d/plog" STUB_CALLS="$d/pcalls" PINS_WAIT=1 bash "$d/pins.sh" "$@" >"$d/pout" 2>&1; }
echo 'I Companion: link: debug pins saved paired=yes' >"$d/plog"; pins save; rc=$?
[[ $rc == 0 ]] && grep -F 'saved=1' "$d/pout" >/dev/null && grep -Fx 'start --ez linkPinsSave true' "$d/pcalls" >/dev/null; ok "pins: saved" $?
echo 'I Companion: link: debug pins save skipped reason=backup_exists' >"$d/plog"; pins save; rc=$?
[[ $rc == 0 ]] && grep -F 'saved=1' "$d/pout" >/dev/null && grep -F 'earlier run never put' "$d/pout" >/dev/null; ok "pins: an existing backup counts as saved, and says so" $?
: >"$d/plog"; pins save; rc=$?
[[ $rc == 1 ]] && grep -F 'saved=0' "$d/pout" >/dev/null; ok "pins: no answer to the save → fails" $?
pins restore; rc=$?
[[ $rc == 1 ]] && grep -F "real pairing was NOT put back" "$d/pout" >/dev/null && grep -F -- '--ez linkPinsRestore true' "$d/pout" >/dev/null; ok "pins: no answer to the restore → a loud warning with the recovery" $?
[[ "$(wc -l <"$d/pcalls" | tr -d ' ')" == 2 ]]; ok "pins: … after one retry" $?
echo 'I Companion: link: debug pins restored paired=yes' >"$d/plog"; pins restore; ok "pins: restored" $?
pins gate strip; [[ $? == 2 ]]; ok "pins: a key-deleting mode without ALLOW_REPAIR → exit 2" $?
ALLOW_REPAIR=1 pins gate strip && pins gate tailnet; ok "pins: … passes with ALLOW_REPAIR=1, and other modes always pass" $?
grep -F 'if (file.exists() && !pairedSince) return false' "$here/../../app/src/debug/java/com/claudesk/companion/PinsBackup.kt" >/dev/null; ok "static: the app overwrites a pins backup only after a real re-pair" $?

# --- static ---
all="$d/all.sh"; cat "$here/../lib-companion-link.sh" "$drv" >"$all"  # the driver runs both
src="$(grep -vE '^[[:space:]]*#' "$all")"
if grep -E '(^|[^_[:alnum:]])input[[:space:]]+(tap|text|keyevent|swipe|motionevent)' >/dev/null <<<"$src"; then false; else true; fi
ok "static: no bare adb input (taps are dry_tap's)" $?
if grep -E 'am start' >/dev/null <<<"$src"; then false; else true; fi
ok "static: no direct am start (relaunch only)" $?
rel="$(grep -E '^[[:space:]]*relaunch "\$pkg"' <<<"$src" | grep -v -- '--ez hidDryRun false')"
[[ -n "$rel" ]] && ! grep -vF -- '--ez hidDisconnect true' <<<"$rel" >/dev/null && ! grep -vF -- '--ez hidDryRun true' <<<"$rel" >/dev/null
ok "static: every relaunch carries --ez hidDisconnect true and --ez hidDryRun true" $?
grep -E 'link_pins_restore relaunch "\$pkg" --ez hidDisconnect true --ez hidDryRun false' <<<"$src" >/dev/null &&
  grep -E 'relaunch "\$pkg" --ez hidDisconnect true --ez hidDryRun false --ez linkOff true' <<<"$src" >/dev/null &&
  grep -E '^[[:space:]]*trap cleanup EXIT' <<<"$src" >/dev/null
ok "static: the exit trap turns the dry run off and gives back the saved pairing (or holds the link off)" $?
save_at="$(grep -nE '^[[:space:]]*link_pins_save ' "$all" | cut -d: -f1)"
seed_at="$(grep -n -- '--es linkSeed' "$all" | grep -vE '^[0-9]+:[[:space:]]*#' | head -1 | cut -d: -f1)"
[[ -n "$save_at" && -n "$seed_at" && "$save_at" -lt "$seed_at" ]]
ok "static: the pairing is saved before the first stand-in seed (lines $save_at < $seed_at)" $?
binds="$(grep -oE -- '--bind [^ ]+' <<<"$src" | sort -u)"
[[ "$binds" == "$(printf -- '--bind "$addr"\n--bind "$lan"')" ]]
ok "static: the stand-in binds only the Mac's tailnet address and, for legs, its Wi-Fi address (named, never a wildcard)" $?
grep -F "conn open authenticated" <<<"$src" >/dev/null; ok "static: link_up checks the stand-in saw the phone's authenticated connection" $?
if grep -E '\$\(link_up' <<<"$src" >/dev/null; then false; else true; fi; ok "static: link_up is never called inside \$(…)" $?
retry="$(sed -n '/^mode_retry() {/,/^}/p' "$drv")"
# retry's stand-in listens on Wi-Fi only; its seed's ts= is the Mac's own tailnet address, kept in $ts.
if grep -E -- '--es linkSeed' <<<"$src" | grep -vF 'ts=$addr:$port' | grep -vF 'ts=$ts:$port&lan=$lan:$dead' >/dev/null; then false; else true; fi &&
  [[ "$(grep -cF 'ts=$ts:$port' <<<"$src")" == 1 ]] && grep -F 'local ts="$addr" addr="$lan"' <<<"$retry" >/dev/null
ok "static: the seed names only the Mac's own address and the stand-in's port" $?
grep -F "trap 'font_back; cleanup' EXIT" <<<"$retry" >/dev/null && grep -F 'pm grant' <<<"$retry" >/dev/null
ok "static: retry puts the font size back at exit, before the usual cleanup" $?
legs="$(sed -n '/^mode_legs() {/,/^}/p' "$drv")"
grep -F -- '--one-connection' <<<"$legs" >/dev/null && grep -F 'pm grant' <<<"$legs" >/dev/null &&
  grep -E 'grant0.*granted=false.*pm revoke' "$all" >/dev/null
ok "static: legs runs Claudesk's one-connection rule, grants local network and the exit trap revokes it again" $?
modes="$(sed -n 's/^MODES="\(.*\)"$/\1/p' "$drv")"
missing=""; for m in $modes; do grep -E "^mode_${m//-/_}\(\)" "$drv" >/dev/null || missing="$missing $m"; done
[[ -n "$modes" && -z "$missing" ]]; ok "static: every listed mode has its function (missing:${missing:- none})" $?

# shellcheck disable=SC2034 # root is read by the eval'd lines
ph="$(root="$here/../.."; eval "$(sed -n '/^PHRASES=() /,/^}/p' "$drv")"; printf '%s\n' "${PHRASES[@]}"; phrase_tokens 'Phrase continued on')"
[[ "$ph" == "$(awk -F'\t' '$1 ~ /^phrase/ { print $2 }' "$here/../m4wp3/keys.tsv")"$'\n<8>,<4>' ]]
ok "static: the driver's phrase keys are keys.tsv's (which a unit test pins to the app), and a long one splits into tokens" $?

echo "test-drive-companion-link: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
