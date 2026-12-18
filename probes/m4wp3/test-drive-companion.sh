#!/usr/bin/env bash
# Self-test for probes/m4wp3/drive-companion.sh's helpers (companion_nodes.py, logcheck.py) on fixtures,
# and for the driver's own safety shape. No device. Exit 0 = all pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
pass=0 failn=0
scratch="$(mktemp -d "${TMPDIR:-/tmp}/drive-companion-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
expect() { # <name> <want-exit> <got-exit>
  if [[ "$2" == "$3" ]]; then echo "ok   - $1"; pass=$((pass + 1)); else echo "FAIL - $1 (want exit $2, got $3)"; failn=$((failn + 1)); fi
}
P=com.claudesk.companion.debug

# ---------- companion_nodes.py ----------
ui() { # <enabled> <height> [skip-usage]: a dump with every key of keys.tsv as a clickable node (flat)
  local y=0
  {
    echo '<?xml version="1.0"?><hierarchy rotation="0">'
    while IFS=$'\t' read -r usage desc _; do
      [[ "$usage" == "${3:-}" ]] && continue
      y=$((y + 200))
      printf '<node package="%s" content-desc="%s" clickable="true" enabled="%s" bounds="[10,%d][110,%d]"/>\n' "$P" "$desc" "$1" "$y" $((y + $2))
    done <"$here/keys.tsv"
    echo '<node package="other.app" content-desc="Workspace 1" clickable="true" enabled="true" bounds="[0,0][9,9]"/>'
    echo '</hierarchy>'
  } >"$scratch/ui.xml"
}
nodes() { python3 -I "$here/companion_nodes.py" "$scratch/ui.xml" "$P" "$here/keys.tsv" "$@" >"$scratch/out" 2>"$scratch/err"; }
nested() { # <parent-enabled> <parent-clickable>: Compose 1.13's shape: an unlabelled control (same bounds) around the labelled node
  local y=0
  {
    echo '<?xml version="1.0"?><hierarchy rotation="0">'
    while IFS=$'\t' read -r usage desc _; do
      y=$((y + 200))
      printf '<node package="%s" content-desc="" clickable="%s" enabled="%s" bounds="[10,%d][110,%d]">' "$P" "$2" "$1" "$y" $((y + 140))
      printf '<node package="%s" content-desc="%s" clickable="false" enabled="true" bounds="[10,%d][110,%d]"/></node>\n' "$P" "$desc" "$y" $((y + 140))
    done <"$here/keys.tsv"
    echo '</hierarchy>'
  } >"$scratch/ui.xml"
}

ui true 140; nodes enabled 126; expect "every key enabled and tall enough passes" 0 $?
[[ $(wc -l <"$scratch/out") -eq $(grep -c . "$here/keys.tsv") ]]; expect "it prints one centre per key (keys.tsv rows)" 0 $?
grep -q '^agent3 60 ' "$scratch/out"; expect "centres are the node's middle" 0 $?
ui true 100; nodes enabled 126; expect "a key shorter than 48 dp caught" 1 $?
ui false 140; nodes enabled 126; expect "a disabled key caught when enabled is wanted" 1 $?
ui false 140; nodes disabled 1; expect "all disabled passes the no-link check" 0 $?
ui true 140; nodes disabled 1; expect "an enabled key caught when disabled is wanted" 1 $?
ui true 140 tokB; nodes enabled 126; expect "a missing key caught" 1 $?
grep -q "tokB: no node described 'Type B'" "$scratch/err"; expect "the missing key is named" 0 $?
nested true true; nodes enabled 126; expect "Compose shape: label child + enabled clickable parent passes enabled" 0 $?
nested false false; nodes disabled 1; expect "Compose shape: parent disabled passes disabled (the label child's enabled=true is ignored)" 0 $?
nested false true; nodes enabled 126; expect "Compose shape: a disabled parent caught when enabled is wanted" 1 $?
nested true true; nodes disabled 1; expect "Compose shape: an enabled parent caught when disabled is wanted" 1 $?
nested true false; nodes enabled 126; expect "Compose shape: an enabled but unclickable control caught" 1 $?
nested true true
sed -i '' 's/<node package="com.claudesk.companion.debug" content-desc="" clickable="true" enabled="true" bounds="\[10,/<node package="com.claudesk.companion.debug" content-desc="" clickable="true" enabled="true" bounds="[0,/' "$scratch/ui.xml"
nodes enabled 126; expect "Compose shape: a control wider than its label (touch target widened under 48 dp) passes" 0 $?
grep -q 'bounds="\[0,' "$scratch/ui.xml"; expect "(fixture: the controls really are wider)" 0 $?
clipped() { # <right-edge cut px> <enabled>: the control's right edge cut by a neighbour's widened touch area
  local y=0
  {
    echo '<?xml version="1.0"?><hierarchy rotation="0">'
    while IFS=$'\t' read -r usage desc _; do
      y=$((y + 200))
      printf '<node package="%s" content-desc="" clickable="true" enabled="%s" bounds="[0,%d][%d,%d]">' "$P" "$2" "$y" $((110 - $1)) $((y + 140))
      printf '<node package="%s" content-desc="%s" clickable="false" enabled="true" bounds="[10,%d][110,%d]"/></node>\n' "$P" "$desc" "$y" $((y + 140))
    done <"$here/keys.tsv"
    echo '</hierarchy>'
  } >"$scratch/ui.xml"
}
clipped 10 true; nodes enabled 126; expect "Compose shape: a control clipped 10 px by a neighbour's touch area passes enabled (⌘Z beside ⋯)" 0 $?
clipped 10 false; nodes disabled 1; expect "Compose shape: the clipped control's disabled state is read (not the label's enabled=true)" 0 $?
clipped 40 true; nodes enabled 126; expect "Compose shape: a control covering under 75 % of its label isn't taken as the control" 1 $?
python3 -I "$here/companion_nodes.py" "$scratch/ui.xml" "$P" "$here/keys.tsv" sideways 1 >/dev/null 2>&1; expect "bad usage exits 2" 2 $?

# ---------- node_box.py ----------
printf '<?xml version="1.0"?><hierarchy><node package="%s" content-desc="" bounds="[0,100][300,400]"><node package="%s" content-desc="Dictate" bounds="[10,110][290,390]"/></node><node package="%s" content-desc="Scroll strip" bounds="[5,5][9,9]"/></hierarchy>\n' "$P" "$P" "$P" >"$scratch/ui.xml"
[[ "$(python3 -I "$here/node_box.py" "$scratch/ui.xml" "$P" Dictate)" == "0 100 300 400" ]]; expect "node_box: the control (unlabelled parent holding the label) is reported" 0 $?
[[ "$(python3 -I "$here/node_box.py" "$scratch/ui.xml" "$P" "Scroll strip")" == "5 5 9 9" ]]; expect "node_box: a node with no such parent reports itself" 0 $?
python3 -I "$here/node_box.py" "$scratch/ui.xml" "$P" Nothing >/dev/null; expect "node_box: no such node exits 1" 1 $?
printf '<?xml version="1.0"?><hierarchy><node package="%s" content-desc="" bounds="[0,0][1080,2000]"><node package="%s" content-desc="Scroll strip" bounds="[79,900][236,1800]"/></node></hierarchy>\n' "$P" "$P" >"$scratch/ui.xml"
[[ "$(python3 -I "$here/node_box.py" "$scratch/ui.xml" "$P" "Scroll strip")" == "79 900 236 1800" ]]; expect "node_box: a big layout container around the label is not the control" 0 $?
python3 -I "$here/node_box.py" "$scratch/ui.xml" other.app Dictate >/dev/null; expect "node_box: another package's node doesn't count" 1 $?

# ---------- logcheck.py ----------
C='I Companion: HID dry-run: 1 items (keys=0 chords=1 waits=0 pointers=0)'
K='I Companion: HID dry-run: 1 items (keys=1 chords=0 waits=0 pointers=0)'
press() { local u="$1" k="$2"; shift 2; printf '%s\n' "$@" >"$scratch/log"; python3 -I "$here/logcheck.py" "$scratch/log" press "$u" "$k" 2>/dev/null; }
press agent3 chord "$C" 'I Companion: companion key=agent3'; expect "a chord, then the press: ok" 0 $?
press tok1 key "$K" 'I Companion: companion key=tok1'; expect "a key, then the press: ok" 0 $?
press agent3 chord "$K" 'I Companion: companion key=agent3'; expect "the wrong kind caught" 1 $?
press send chord2 "$C" "$C" 'I Companion: companion key=send'; expect "chord2: two chords then the press: ok" 0 $?
press send chord2 "$C" 'I Companion: companion key=send'; expect "chord2: only one chord caught" 1 $?
press send chord2 "$C" "$K" 'I Companion: companion key=send'; expect "chord2: a key among them caught" 1 $?
press agent3 chord "$C" "$C" 'I Companion: companion key=agent3'; expect "two sends for one press caught" 1 $?
press agent3 chord 'I Companion: companion key=agent3'; expect "a press with no send caught" 1 $?
press agent3 chord "$C"; expect "no press line yet → 3 (keep waiting)" 3 $?
press agent3 chord 'I Companion: companion key=agent3 refused'; expect "a refused press isn't a press" 3 $?
press agent1 chord "$C" 'I Companion: companion key=agent10'; expect "agent1 doesn't match agent10" 3 $?
printf '%s\n' 'I Companion: something else' >"$scratch/log"; python3 -I "$here/logcheck.py" "$scratch/log" quiet; expect "quiet: no send passes" 0 $?
printf '%s\n' "$K" >"$scratch/log"; python3 -I "$here/logcheck.py" "$scratch/log" quiet; expect "quiet: a send caught" 1 $?
python3 -I "$here/logcheck.py" "$scratch/log" press agent3 sideways >/dev/null 2>&1; expect "bad usage exits 2" 2 $?

# ---------- usage_counts.py ----------
U() { python3 -I "$here/usage_counts.py" "$@"; }
{
  echo '<?xml version="1.0"?><hierarchy rotation="0">'
  printf '<node package="%s" content-desc="%s" bounds="[0,0][9,9]"/>\n' "$P" "Usage agent1 0" "$P" "Usage agent2 3" "$P" "Usage tokA 1"
  printf '<node package="other.app" content-desc="Usage agent9 7" bounds="[0,0][9,9]"/>\n'
  printf '<node package="%s" content-desc="Usage" bounds="[0,0][9,9]"/>\n' "$P"
  echo '</hierarchy>'
} >"$scratch/sheet.xml"
U sheet "$scratch/sheet.xml" "$P" >"$scratch/s.txt"; expect "sheet: rows read" 0 $?
[[ "$(tr '\n' ';' <"$scratch/s.txt")" == "agent1 0;agent2 3;tokA 1;" ]]; expect "sheet: our rows only, in order; the title and another app's node ignored" 0 $?
echo '<?xml version="1.0"?><hierarchy rotation="0"></hierarchy>' >"$scratch/empty.xml"
U sheet "$scratch/empty.xml" "$P" >/dev/null; expect "sheet: no rows → 1 (sheet not up yet)" 1 $?
# A DataStore Preferences file: PreferenceMap { map<string, Value> preferences = 1 }, Value.integer = 3, .string = 5.
python3 -I - "$scratch/settings.pb" <<'PY'
import sys
def v(n):
    out = b""
    while True:
        b = n & 0x7F; n >>= 7
        if n: out += bytes([b | 0x80])
        else: return out + bytes([b])
def ld(f, b): return v(f << 3 | 2) + v(len(b)) + b
def entry(k, val): return ld(1, ld(1, k.encode()) + ld(2, val))
data = entry("usage.agent2", v(3 << 3) + v(300)) + entry("lastMode", ld(5, b"Companion")) + entry("usage.tokA", v(3 << 3) + v(1))
open(sys.argv[1], "wb").write(data)
PY
U store "$scratch/settings.pb" >"$scratch/st.txt"; expect "store: the file parses" 0 $?
[[ "$(tr '\n' ';' <"$scratch/st.txt")" == "agent2 300;tokA 1;" ]]; expect "store: usage.* ints only (a multi-byte varint, lastMode skipped), sorted" 0 $?
printf '\x0a\x40\x0a' >"$scratch/bad.pb"; U store "$scratch/bad.pb" >/dev/null 2>&1; expect "store: a truncated file → 1" 1 $?
printf 'agent1 0\nagent2 3\ntokA 1\n' >"$scratch/b.txt"
printf 'agent1 0\nagent2 5\ntokA 2\n' >"$scratch/a.txt"
U diff "$scratch/b.txt" "$scratch/a.txt" agent2=2 tokA=1 >/dev/null; expect "diff: +2 / +1, rest unchanged passes" 0 $?
printf 'agent1 1\nagent2 5\ntokA 2\n' >"$scratch/a.txt"
U diff "$scratch/b.txt" "$scratch/a.txt" agent2=2 tokA=1 >"$scratch/d.txt"; expect "diff: another count moved caught" 1 $?
grep -q '^agent1: want 0, got 1$' "$scratch/d.txt"; expect "diff: names what moved" 0 $?
printf 'agent1 0\nagent2 4\ntokA 2\n' >"$scratch/a.txt"
U diff "$scratch/b.txt" "$scratch/a.txt" agent2=2 tokA=1 >/dev/null; expect "diff: a press lost caught" 1 $?
printf 'agent2 5\ntokA 2\n' >"$scratch/a.txt"
U diff "$scratch/b.txt" "$scratch/a.txt" agent2=2 tokA=1 >/dev/null; expect "diff: a row gone caught" 1 $?
U >/dev/null 2>&1; expect "usage_counts: bad usage exits 2" 2 $?

# ---------- the driver's shape ----------
d="$(grep -vE '^[[:space:]]*#' "$here/drive-companion.sh")"
grep -qE '(^|[^[:alnum:]_])input[[:space:]]+(tap|motionevent)' <<<"$d"; expect "the driver never taps directly (only dry_tap)" 1 $?
grep -qE 'hidDryRun true' <<<"$d"; expect "the driver runs the dry run" 0 $?
grep -qE 'logcat -d' <<<"$d"; expect "mid-run assertions read logcat -d" 0 $?
grep -qE '(^|[^[:alnum:]_])(hid_tap|hid_move|mac_)' <<<"$d"; expect "the driver touches nothing on the Mac" 1 $?

echo "test-drive-companion: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
