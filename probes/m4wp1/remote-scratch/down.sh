#!/usr/bin/env bash
# Remove the M4 WP1 probe ssh host (container and image). The throwaway key in tmp/m4wp1-remote/ stays unless --keys.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
docker rm -f m4wp1-remote-scratch >/dev/null 2>&1
docker rmi m4wp1-remote-scratch >/dev/null 2>&1
[[ "${1:-}" == --keys ]] && rm -rf "$here/../../../tmp/m4wp1-remote"
echo "removed"
