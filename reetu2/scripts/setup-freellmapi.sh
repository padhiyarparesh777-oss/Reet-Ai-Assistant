#!/usr/bin/env bash
# Local FreeLLMAPI setup/run helper for Reetu2.0.
# Installs outside the app git checkout and never prints or commits secrets.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd -P)"
UPSTREAM_REPO="${FREELMAPI_REPO_URL:-https://github.com/tashfeenahmed/freellmapi.git}"
DEFAULT_DIR="${FREELMAPI_DIR:-$HOME/freellmapi}"
DEFAULT_PORT="${FREELMAPI_PORT:-3001}"

STAGE_DIR=""

cleanup() {
  if [[ -n "${STAGE_DIR:-}" && -d "$STAGE_DIR" ]]; then
    rm -rf -- "$STAGE_DIR"
  fi
}
trap cleanup EXIT

usage() {
  cat <<'EOF'
Usage:
  setup-freellmapi.sh setup  [--zip FILE] [--dir DIR] [--port PORT]
  setup-freellmapi.sh start  [--dir DIR]
  setup-freellmapi.sh stop   [--dir DIR]
  setup-freellmapi.sh status [--dir DIR]

Runs the FreeLLMAPI OpenAI-compatible server locally for Reetu2.0.
  setup   Extract the provided archive (or clone upstream when --zip is omitted)
          into a fresh directory, install npm deps, build the server, and write
          .env with a random ENCRYPTION_KEY, PORT and loopback HOST. Existing
          non-empty install directories are never overwritten.
  start   Start the server in the background on 127.0.0.1:<port>, wait for
          /livez and request a Termux wake lock when available.
  stop    Stop the server started by this helper and release the wake lock.
  status  Show PID/process state and GET /livez.

Defaults: --dir "$HOME/freellmapi", --port 3001.
Install directory must be outside the Reetu2.0 git checkout.
EOF
}

if [[ $# -gt 0 && ( "$1" == "-h" || "$1" == "--help" ) ]]; then
  usage
  exit 0
fi

CMD="setup"
if [[ $# -gt 0 && "$1" =~ ^(setup|start|stop|status)$ ]]; then
  CMD="$1"
  shift
fi

ZIP=""
TARGET="$DEFAULT_DIR"
PORT="$DEFAULT_PORT"
PORT_SET=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --zip)
      [[ $# -ge 2 ]] || { echo "Missing value for --zip" >&2; exit 2; }
      ZIP="$2"
      shift 2
      ;;
    --dir)
      [[ $# -ge 2 ]] || { echo "Missing value for --dir" >&2; exit 2; }
      TARGET="$2"
      shift 2
      ;;
    --port)
      [[ $# -ge 2 ]] || { echo "Missing value for --port" >&2; exit 2; }
      PORT="$2"
      PORT_SET=1
      shift 2
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "Unknown option: $1" >&2
      usage >&2
      exit 2
      ;;
  esac
done

log() { printf '[freellmapi] %s\n' "$*"; }
die() { printf '[freellmapi] Error: %s\n' "$*" >&2; exit 1; }

need_cmd() {
  command -v "$1" >/dev/null 2>&1 || die "$1 not found. ${2:-}"
}

validate_port() {
  [[ "$PORT" =~ ^[0-9]{1,5}$ ]] && (( PORT >= 1 && PORT <= 65535 )) ||
    die "Invalid port: $PORT"
}

check_node() {
  need_cmd node "Install Node.js first (Termux: pkg install -y nodejs-lts)."
  local version major minor
  version="$(node -p 'process.versions.node')"
  IFS=. read -r major minor _ <<< "$version"
  if (( major < 20 || (major == 20 && minor < 18) )); then
    die "Node.js >=20.18 is required (found $version). On Termux run: pkg install -y nodejs-lts"
  fi
  if (( major < 22 || (major == 22 && minor < 13) )); then
    log "Warning: Node $version found; Android/Termux needs Node >=22.13 for built-in node:sqlite (pkg install -y nodejs-lts)."
  fi
}

resolve_target() {
  local create_parent="$1" parent base physical=""
  [[ -n "$TARGET" && "$TARGET" != "/" ]] || die "Invalid install directory: '$TARGET'"
  parent="$(dirname -- "$TARGET")"
  base="$(basename -- "$TARGET")"
  if [[ "$create_parent" == "1" ]]; then
    mkdir -p -- "$parent"
  fi
  if [[ -d "$parent" ]]; then
    TARGET="$(cd -- "$parent" && pwd -P)/$base"
  fi
  if [[ -d "$TARGET" ]]; then
    physical="$(cd -- "$TARGET" && pwd -P)"
  elif [[ -d "$parent" ]]; then
    physical="$(cd -- "$parent" && pwd -P)/$base"
  fi
  if [[ -n "$physical" ]]; then
    case "$physical" in
      "$REPO_ROOT"|"$REPO_ROOT"/*)
        die "Install directory must be outside the git checkout ($REPO_ROOT). Default is $HOME/freellmapi."
        ;;
    esac
  fi
}

read_env_port() {
  local line port sq="'" dq='"'
  if [[ -f "$TARGET/.env" ]]; then
    line="$(grep -E '^[[:space:]]*PORT=' "$TARGET/.env" | tail -n 1 || true)"
    if [[ -n "$line" ]]; then
      port="${line#*=}"
      port="${port%%#*}"
      port="${port//[[:space:]]/}"
      port="${port//$sq/}"
      port="${port//$dq/}"
      if [[ "$port" =~ ^[0-9]{1,5}$ ]] && (( port >= 1 && port <= 65535 )); then
        PORT="$port"
      fi
    fi
  fi
}

current_pid() {
  if [[ ! -f "$TARGET/freellmapi.pid" ]]; then
    return 0
  fi
  tr -dc '0-9' < "$TARGET/freellmapi.pid" 2>/dev/null || true
}

server_running() {
  local pid cmdline
  pid="$(current_pid)"
  [[ -n "$pid" ]] || return 1
  kill -0 "$pid" 2>/dev/null || return 1
  if [[ -r "/proc/$pid/cmdline" ]]; then
    cmdline="$(tr '\0' ' ' < "/proc/$pid/cmdline" 2>/dev/null || true)"
    [[ "$cmdline" == *"server/dist/index.js"* ]] || return 1
  fi
  return 0
}

livez_ok() {
  node -e "fetch('http://127.0.0.1:${PORT}/livez',{signal:AbortSignal.timeout(1500)}).then(function(r){process.exit(r.ok?0:1)}).catch(function(){process.exit(1)})" >/dev/null 2>&1
}

print_next_steps() {
  cat <<EOF

Next steps:
  1. On this device open:  http://127.0.0.1:${PORT}
     Create the dashboard account on first run, then copy the Unified API Key.
     Provider keys, .env and the database stay under $TARGET — never commit them.
  2. In Reetu2.0 open: Settings → AI providers & models → FreeLLMAPI (Local)
     Base URL: http://127.0.0.1:${PORT}/v1   ·   Model id: auto
     Paste the unified key, tap Test connection, then Save.
  3. Pick FreeLLMAPI Auto · FreeLLMAPI (Local) in the model picker
     (or use auto:fast, auto:smart, auto:cheap, auto:reliable, auto:balanced).
     Keep the global Backend proxy OFF while using local FreeLLMAPI.
  4. Check/stop later:
       bash "$SCRIPT_DIR/setup-freellmapi.sh" status --dir "$TARGET"
       bash "$SCRIPT_DIR/setup-freellmapi.sh" stop   --dir "$TARGET"
  Guide: docs/reetu2/FREELLMAPI.md
EOF
}

setup_server() {
  check_node
  need_cmd npm "Install npm first (Termux: pkg install -y nodejs-lts)."
  validate_port
  if [[ -n "$ZIP" ]]; then
    [[ -f "$ZIP" ]] || die "Archive not found: $ZIP"
    need_cmd unzip "Install unzip first (Termux: pkg install -y unzip)."
  else
    need_cmd git "Install git first (Termux: pkg install -y git) or pass --zip FILE."
  fi
  resolve_target 1

  if [[ -e "$TARGET" && -n "$(ls -A -- "$TARGET" 2>/dev/null || true)" ]]; then
    die "$TARGET already exists and is not empty. Refusing to overwrite it; use another --dir or update it manually."
  fi

  local src=""
  mkdir -p -- "$TARGET"
  umask 077

  if [[ -n "$ZIP" ]]; then
    STAGE_DIR="$(mktemp -d "${TMPDIR:-$HOME}/freellmapi-stage.XXXXXX")"
    log "Extracting provided archive into a temporary staging directory (original archive untouched)..."
    unzip -q -- "$ZIP" -d "$STAGE_DIR"
    if [[ -f "$STAGE_DIR/package.json" ]]; then
      src="$STAGE_DIR"
    elif [[ -f "$STAGE_DIR/freellmapi-main/package.json" ]]; then
      src="$STAGE_DIR/freellmapi-main"
    else
      local pkg
      pkg="$(find "$STAGE_DIR" -maxdepth 3 -name package.json -print | head -n 1 || true)"
      [[ -n "$pkg" ]] || die "Could not find package.json inside $ZIP"
      src="$(dirname -- "$pkg")"
    fi
    if [[ ! -f "$src/package.json" ]] || ! grep -q '"workspaces"' "$src/package.json"; then
      die "Archive does not look like the FreeLLMAPI monorepo (package.json without workspaces)."
    fi
    cp -R "$src"/. "$TARGET"/
    rm -rf -- "$STAGE_DIR"
    STAGE_DIR=""
  else
    log "No --zip provided; cloning $UPSTREAM_REPO ..."
    git clone --depth 1 -- "$UPSTREAM_REPO" "$TARGET"
    if [[ ! -f "$TARGET/package.json" ]] || ! grep -q '"workspaces"' "$TARGET/package.json"; then
      die "Cloned source does not look like the FreeLLMAPI monorepo."
    fi
  fi

  local env_file="$TARGET/.env"
  if [[ -f "$env_file" ]]; then
    log ".env already exists; keeping it."
  else
    local enc_key
    enc_key="$(node -e "process.stdout.write(require('crypto').randomBytes(32).toString('hex'))")"
    [[ ${#enc_key} -eq 64 ]] || die "Could not generate ENCRYPTION_KEY."
    (
      umask 077
      printf 'ENCRYPTION_KEY=%s\nPORT=%s\nHOST=127.0.0.1\n' "$enc_key" "$PORT" > "$env_file"
    )
    chmod 600 "$env_file" 2>/dev/null || true
    log "Created $env_file with a random 64-char ENCRYPTION_KEY (not printed)."
  fi
  read_env_port

  log "Installing npm dependencies (may take a few minutes)..."
  (
    cd -- "$TARGET"
    npm install --no-audit --no-fund
  )
  [[ -f "$TARGET/node_modules/typescript/bin/tsc" ]] ||
    die "TypeScript compiler missing after npm install; check the npm output above."

  # Invoke tsc with node directly: node_modules/.bin shebangs may fail on Termux
  # when /usr/bin/env is unavailable.
  log "Building the FreeLLMAPI server with node + tsc..."
  (
    cd -- "$TARGET"
    node node_modules/typescript/bin/tsc -p server/tsconfig.json
  )
  [[ -f "$TARGET/server/dist/index.js" ]] ||
    die "Server build did not produce server/dist/index.js"

  log "FreeLLMAPI installed at $TARGET (loopback port $PORT)."
  print_next_steps
}

start_server() {
  if [[ -n "$ZIP" || "$PORT_SET" == "1" ]]; then
    die "start only accepts --dir; it reads PORT/HOST from $TARGET/.env"
  fi
  check_node
  resolve_target 0
  [[ -f "$TARGET/server/dist/index.js" ]] ||
    die "FreeLLMAPI is not built at $TARGET. Run setup first."
  [[ -f "$TARGET/.env" ]] ||
    die "Missing $TARGET/.env. Re-run setup or create .env with ENCRYPTION_KEY, PORT and HOST=127.0.0.1."
  read_env_port
  validate_port

  if server_running; then
    log "FreeLLMAPI already running (PID $(current_pid))."
  else
    rm -f -- "$TARGET/freellmapi.pid"
    local log_file="$TARGET/freellmapi.log"
    log "Starting FreeLLMAPI on http://127.0.0.1:${PORT} ..."
    (
      cd -- "$TARGET"
      if command -v nohup >/dev/null 2>&1; then
        HOST=127.0.0.1 PORT="$PORT" nohup node server/dist/index.js >> "$log_file" 2>&1 &
      else
        HOST=127.0.0.1 PORT="$PORT" node server/dist/index.js >> "$log_file" 2>&1 &
      fi
      echo $! > "$TARGET/freellmapi.pid"
    )

    local pid waited=0
    pid="$(current_pid)"
    while (( waited < 30 )); do
      if [[ -n "$pid" ]] && ! kill -0 "$pid" 2>/dev/null; then
        rm -f -- "$TARGET/freellmapi.pid"
        tail -n 20 -- "$log_file" >&2 || true
        die "FreeLLMAPI exited during startup. Full log: $log_file"
      fi
      if livez_ok; then
        break
      fi
      sleep 1
      waited=$((waited + 1))
    done
    if ! livez_ok; then
      tail -n 20 -- "$log_file" >&2 || true
      die "FreeLLMAPI did not answer /livez within 30s (PID ${pid:-unknown}). Check $log_file"
    fi
    log "FreeLLMAPI is up (PID $(current_pid), http://127.0.0.1:${PORT}/livez). Log: $log_file"
  fi

  if command -v termux-wake-lock >/dev/null 2>&1; then
    termux-wake-lock >/dev/null 2>&1 || true
    log "Termux wake lock requested; disable battery optimization for Termux if Android still suspends it."
  fi
  print_next_steps
}

stop_server() {
  if [[ -n "$ZIP" || "$PORT_SET" == "1" ]]; then
    die "stop only accepts --dir"
  fi
  resolve_target 0
  local pid cmdline waited=0
  pid="$(current_pid)"
  if [[ -z "$pid" ]] || ! kill -0 "$pid" 2>/dev/null; then
    rm -f -- "$TARGET/freellmapi.pid"
    log "FreeLLMAPI is not running (PID file cleaned up)."
  else
    cmdline=""
    if [[ -r "/proc/$pid/cmdline" ]]; then
      cmdline="$(tr '\0' ' ' < "/proc/$pid/cmdline" 2>/dev/null || true)"
    fi
    if [[ -n "$cmdline" && "$cmdline" != *"server/dist/index.js"* ]]; then
      rm -f -- "$TARGET/freellmapi.pid"
      log "PID $pid is not the FreeLLMAPI server; removed stale PID file without killing it."
    else
      kill "$pid" 2>/dev/null || true
      while [[ "$waited" -lt 10 ]] && kill -0 "$pid" 2>/dev/null; do
        sleep 1
        waited=$((waited + 1))
      done
      if kill -0 "$pid" 2>/dev/null; then
        kill -9 "$pid" 2>/dev/null || true
      fi
      rm -f -- "$TARGET/freellmapi.pid"
      log "FreeLLMAPI stopped (PID $pid)."
    fi
  fi
  if command -v termux-wake-unlock >/dev/null 2>&1; then
    termux-wake-unlock >/dev/null 2>&1 || true
  fi
}

status_server() {
  if [[ -n "$ZIP" || "$PORT_SET" == "1" ]]; then
    die "status only accepts --dir"
  fi
  resolve_target 0
  read_env_port
  if server_running; then
    log "Running (PID $(current_pid)) — http://127.0.0.1:${PORT}"
  elif [[ -f "$TARGET/freellmapi.pid" ]]; then
    log "Not running (stale PID file at $TARGET/freellmapi.pid)"
  else
    log "Not running"
  fi
  if command -v node >/dev/null 2>&1; then
    local health
    if health="$(node -e "fetch('http://127.0.0.1:${PORT}/livez',{signal:AbortSignal.timeout(3000)}).then(function(r){return r.text().then(function(t){process.stdout.write(t);process.exit(r.ok?0:1)})}).catch(function(){process.exit(1)})" 2>/dev/null)"; then
      log "GET /livez OK: $health"
    else
      log "GET /livez: unreachable at http://127.0.0.1:${PORT}"
    fi
  fi
  if [[ -f "$TARGET/freellmapi.log" ]]; then
    log "Log: $TARGET/freellmapi.log"
  fi
}

case "$CMD" in
  setup) setup_server ;;
  start) start_server ;;
  stop) stop_server ;;
  status) status_server ;;
esac
