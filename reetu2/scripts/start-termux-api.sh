#!/usr/bin/env bash
set -euo pipefail

# Starts the local authenticated Reet AI Termux Terminal HTTP API on 127.0.0.1:8787
# Usage:
#   REET_CLIENT_TOKEN="my-secret" bash scripts/start-termux-api.sh
# Or pass token as first arg:
#   bash scripts/start-termux-api.sh my-secret
# If no token is given, a random per-run token is generated and printed once.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_DIR="$(cd "${SCRIPT_DIR}/../backend" && pwd)"
TOKEN="${1:-${REET_CLIENT_TOKEN:-}}"
if [ -z "${TOKEN}" ]; then
  TOKEN="$(python3 -c 'import secrets; print(secrets.token_hex(16))')"
fi
PORT="${REET_PROXY_PORT:-8787}"

echo "Starting Reet Termux Terminal API on http://127.0.0.1:${PORT}"
echo "Save this token in Reetu2 -> Settings -> Developer Tools -> Termux Terminal:"
echo "Token: ${TOKEN}"
exec python3 "${BACKEND_DIR}/reet_proxy.py" --terminal-only --host 127.0.0.1 --port "${PORT}" --token "${TOKEN}"
