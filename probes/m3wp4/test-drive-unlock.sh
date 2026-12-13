#!/usr/bin/env bash
# Self-test for probes/m3wp4/drive-unlock.sh's offline parts (no device): its usage exits, and that it refuses
# the release app (which holds the real password) before making a single adb call. Exit 0 = all pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
pass=0 failn=0
scratch="$(mktemp -d "${TMPDIR:-/tmp}/test-drive-unlock.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT

expect() { # <name> <want> <got>
  if [[ "$2" == "$3" ]]; then echo "ok   - $1"; pass=$((pass + 1)); else
    echo "FAIL - $1 (want $2, got $3)"; failn=$((failn + 1)); fi
}

# A stub adb that only records its calls, first on PATH: the refusals must happen before any call.
mkdir -p "$scratch/bin"
printf '#!/usr/bin/env bash\necho "$*" >>"%s/adb-calls"\n' "$scratch" >"$scratch/bin/adb"
chmod +x "$scratch/bin/adb"
run() { PATH="$scratch/bin:$PATH" bash "$here/drive-unlock.sh" "$@" >/dev/null 2>&1; }

run; expect "no arguments is a usage error" 2 $?
run bogus com.claudesk.companion.debug "$scratch/o"; expect "an unknown mode is a usage error" 2 $?
run keys com.claudesk.companion "$scratch/o"; expect "the release app is refused" 2 $?
run capture com.claudesk.companion "$scratch/o"; expect "the release app is refused in capture too" 2 $?
run empty com.claudesk.companion "$scratch/o"; expect "the release app is refused in empty too (it would delete the real password)" 2 $?
[[ -s "$scratch/adb-calls" ]]; expect "no adb call before the refusals" 1 $?

echo "test-drive-unlock: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
