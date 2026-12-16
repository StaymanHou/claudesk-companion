#!/usr/bin/env bash
# Build and start the M4 WP1 probe ssh host on 127.0.0.1:${M4WP1_SSH_PORT:-2222}, with a throwaway key in the
# repo's gitignored tmp/m4wp1-remote/. Idempotent. Prints the ssh alias block for ~/.ssh/config.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../../.." && pwd)"
port="${M4WP1_SSH_PORT:-2222}"
st="$root/tmp/m4wp1-remote"
mkdir -p "$st"
[[ -f "$st/id_ed25519" ]] || ssh-keygen -q -t ed25519 -N '' -C m4wp1-probe -f "$st/id_ed25519"
docker build -q -t m4wp1-remote-scratch "$here" >/dev/null
docker rm -f m4wp1-remote-scratch >/dev/null 2>&1 || true
docker run -d --name m4wp1-remote-scratch -p "127.0.0.1:$port:22" m4wp1-remote-scratch >/dev/null
# A rebuilt image has new host keys. This known_hosts file belongs to the probe alias only, so reset it.
rm -f "$st/known_hosts"
docker exec -i m4wp1-remote-scratch sh -c 'cat >/home/scratch/.ssh/authorized_keys && chown scratch:scratch /home/scratch/.ssh/authorized_keys && chmod 600 /home/scratch/.ssh/authorized_keys' <"$st/id_ed25519.pub"
cat <<CFG
Host claudesk-scratch-remote
  HostName 127.0.0.1
  Port $port
  User scratch
  IdentityFile $st/id_ed25519
  IdentitiesOnly yes
  UserKnownHostsFile $st/known_hosts
  StrictHostKeyChecking accept-new
CFG
