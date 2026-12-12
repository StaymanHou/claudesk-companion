#!/usr/bin/env bash
# Self-test for scripts/check-vault-selftest.sh --check-log (saved logcat fixtures; no device). Exit 0 = all pass.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
check="$here/check-vault-selftest.sh"
pass=0 failn=0
scratch="$(mktemp -d "${TMPDIR:-/tmp}/check-vault-selftest-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT
log="$scratch/log.txt"

expect() { # <name> <want-exit> <got-exit>
  if [[ "$2" == "$3" ]]; then echo "ok   - $1"; pass=$((pass + 1)); else
    echo "FAIL - $1 (want exit $2, got $3)"; failn=$((failn + 1)); fi
}
line() { printf '12-12 10:00:0%s.000  1234  5678 I Companion: %s\n' "$1" "$2" >>"$log"; }
# The line the Pixel logged at WP2 verify-self (2026-12-12), with one field swappable.
good() { # [sed-expression]
  local l='vault self-test security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG invalidateOnEnroll=true unlockedDeviceRequired=true unauthenticatedUse=refused refusedBy=IllegalBlockSizeException deleted=true'
  [[ $# -eq 1 ]] && l="$(sed -e "$1" <<<"$l")"
  printf '%s' "$l"
}

: >"$log"; line 1 'debug hidDisconnect=true'; line 2 "$(good)"
"$check" --check-log "$log" >/dev/null 2>&1; expect "the Pixel's WP2 line passes" 0 $?
: >"$log"; line 1 "$(good 's/IllegalBlockSizeException/UserNotAuthenticatedException/')"
"$check" --check-log "$log" >/dev/null 2>&1; expect "refusedBy=UserNotAuthenticatedException passes" 0 $?
: >"$log"; line 1 "$(good 's/unauthenticatedUse=refused refusedBy=IllegalBlockSizeException/unauthenticatedUse=allowed/')"
"$check" --check-log "$log" >/dev/null 2>&1; expect "an unauthenticated use allowed fails" 1 $?
: >"$log"; line 1 "$(good 's/security=STRONGBOX/security=TEE/')"
"$check" --check-log "$log" >/dev/null 2>&1; expect "a TEE key fails" 1 $?
: >"$log"; line 1 "$(good 's/refusedBy=IllegalBlockSizeException/refusedBy=InvalidKeyException/')"
"$check" --check-log "$log" >/dev/null 2>&1; expect "a refusal by a non-authentication exception fails" 1 $?
: >"$log"; line 1 "$(good 's/refusedBy=IllegalBlockSizeException/refusedBy=IllegalBlockSizeExceptionX/')"
"$check" --check-log "$log" >/dev/null 2>&1; expect "refusedBy matches the whole name only" 1 $?
: >"$log"; line 1 "$(good 's/perUse=true/perUse=false/')"
"$check" --check-log "$log" >/dev/null 2>&1; expect "a key valid for a time window fails" 1 $?
: >"$log"; line 1 "$(good 's/deleted=true/deleted=false/')"
"$check" --check-log "$log" >/dev/null 2>&1; expect "a throwaway key left behind fails" 1 $?
: >"$log"; line 1 "$(good)"; line 2 "$(good)"
"$check" --check-log "$log" >/dev/null 2>&1; expect "two self-test lines fail" 1 $?
: >"$log"; line 1 'debug hidDisconnect=true'
"$check" --check-log "$log" >/dev/null 2>&1; expect "no self-test line is an environment error" 2 $?
"$check" --check-log "$scratch/missing" >/dev/null 2>&1; expect "a missing capture is an environment error" 2 $?
"$check" --check-log >/dev/null 2>&1; expect "--check-log without a file is a usage error" 2 $?
"$check" a b >/dev/null 2>&1; expect "two arguments are a usage error" 2 $?

echo "test-check-vault-selftest: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
