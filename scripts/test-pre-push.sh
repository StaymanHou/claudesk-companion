#!/usr/bin/env bash
# Self-test of scripts/git-hooks/pre-push with real pushes to a scratch bare repo; the names check and adb are stubs.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
d="$(mktemp -d "${TMPDIR:-/tmp}/pre-push.XXXXXX")"; trap 'rm -rf "$d"' EXIT
pass=0 failn=0
ok() { if [[ "$2" == 0 ]]; then pass=$((pass + 1)); else failn=$((failn + 1)); echo "FAIL - $1"; sed 's/^/       /' "$d/out"; fi; }
mkdir -p "$d/bin" "$d/w/scripts/git-hooks" "$d/w/probes"
cp "$here/git-hooks/pre-push" "$d/w/scripts/git-hooks/"
cat >"$d/w/probes/check-probes.sh" <<'S'
#!/usr/bin/env bash
echo "$*" >>"$STUB_DIR/checked"; exit "${STUB_CHECK:-0}"
S
cat >"$d/bin/adb" <<'S'
#!/usr/bin/env bash
echo "List of devices attached"; [[ -n "${STUB_PHONE:-}" ]] && printf 'X1\t%s\n' "$STUB_PHONE"; exit 0
S
chmod +x "$d/w/probes/check-probes.sh" "$d/bin/adb"
g() { git -C "$d/w" -c user.name=t -c user.email=t@t "$@"; }
git init -q --bare "$d/remote"; git init -q -b main "$d/w"
g config core.hooksPath scripts/git-hooks; g remote add origin "$d/remote"; g add -A; g commit -q -m one
export STUB_DIR="$d" PATH="$d/bin:$PATH"
unset PUSH_WITHOUT_PHONE
push() { : >"$d/checked"; g push -q "$@" >"$d/out" 2>&1; }
remote() { git -C "$d/remote" rev-parse -q --verify "$1" 2>/dev/null; }

STUB_PHONE=device STUB_CHECK=1 push origin main; [[ $? != 0 && -z "$(remote main)" ]]; ok "a failed check stops the push" $?
push origin main; [[ $? != 0 && -z "$(remote main)" && ! -s "$d/checked" ]]; ok "no phone stops the push" $?
STUB_PHONE=unauthorized push origin main; [[ $? != 0 && -z "$(remote main)" ]]; ok "a phone that hasn't allowed debugging counts as none" $?
PUSH_WITHOUT_PHONE=1 STUB_CHECK=1 push origin main; [[ $? != 0 && -z "$(remote main)" ]]; ok "the override skips the phone, never the check" $?
STUB_PHONE=device push origin main; [[ $? == 0 && "$(remote main)" == "$(g rev-parse main)" ]]; ok "a passing check lets it through" $?
[[ "$(cat "$d/checked")" == "--pushing $(g rev-parse main)" ]]; ok "the check is told which commit goes out" $?
g commit -q --allow-empty -m two; g tag -a v1 -m v1
PUSH_WITHOUT_PHONE=1 push origin main v1; [[ $? == 0 && "$(remote v1)" == "$(g rev-parse v1)" ]]; ok "the override pushes a branch and a tag" $?
[[ "$(cat "$d/checked")" == *"--pushing $(g rev-parse main)"* && "$(cat "$d/checked")" == *"--pushing $(g rev-parse v1)"* ]]; ok "both are checked" $?
STUB_CHECK=1 push origin :v1; [[ $? == 0 && -z "$(remote v1)" ]]; ok "deleting a remote tag needs no check" $?
echo "test-pre-push: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
