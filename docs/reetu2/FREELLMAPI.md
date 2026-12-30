# FreeLLMAPI local backend for Reetu2.0

Reetu2.0 can use **[FreeLLMAPI](https://github.com/tashfeenahmed/freellmapi)** (MIT) as an optional
local AI backend. FreeLLMAPI is a Node/TypeScript OpenAI-compatible router that aggregates free
model providers behind one endpoint and one Unified API Key:

- API base URL (app default): `http://127.0.0.1:3001/v1`
- Dashboard / first-run setup: `http://127.0.0.1:3001`
- Authentication: `Authorization: Bearer <Unified API Key>` (`freellmapi-…` from the dashboard)
- Routing models: `auto`, `auto:fast`, `auto:smart`, `auto:cheap`, `auto:reliable`, `auto:balanced`
- Responses include `X-Routed-Via` and `X-Fallback-Trail` headers showing which free provider answered

Nothing in the app repo vendors FreeLLMAPI, its `node_modules`, `.env`, database, or API keys.
The server is installed outside the git checkout (default `$HOME/freellmapi`) and runs on loopback
only.

---

## 1. How Reetu2.0 integrates it

- **Dedicated provider type:** `ProviderType.FREELLMAPI` → preset provider id `freellmapi`,
  label **FreeLLMAPI (Local)**, base URL `http://127.0.0.1:3001/v1`, model `auto`.
- **Built-in provider row:** `ProviderRepository.defaults()` adds the FreeLLMAPI row on a fresh
  install or database upgrade. It requires a key, so it is **unusable and skipped** until you paste
  the Unified API Key. The default active model remains keyless `free::openai-fast`
  (**Free AI Fast · Free Default**); existing failover behavior and `backend/reet_proxy.py` are
  unchanged.
- **Model picker:** `ModelCatalog` exposes `auto` and the five strategy aliases as
  `freellmapi::auto`, `freellmapi::auto:fast`, `freellmapi::auto:smart`,
  `freellmapi::auto:cheap`, `freellmapi::auto:reliable`, `freellmapi::auto:balanced`.
  A custom model id from `GET /v1/models` can also be typed in the provider editor.
- **Transport:** `ProviderFactory` maps FreeLLMAPI to the existing `OpenAiCompatibleProvider`
  (SSE streaming + native `tool_calls`), sending the saved Unified API Key as a Bearer token.
  Tool calling through `auto:fast` was verified against the router (`get_battery` tool call).
- **Network security:** `res/xml/network_security_config.xml` already allows cleartext HTTP only
  for `localhost` and `127.0.0.1`, so loopback FreeLLMAPI works while all other endpoints stay
  HTTPS-only.
- **Failover:** with a saved key and FreeLLMAPI enabled, it joins Reetu2.0's provider chain as a
  normal keyed provider. Selecting a FreeLLMAPI model as **Active model** puts it first; if it
  fails before emitting any text, the next usable provider (for example Free AI) is tried.
- **Backend proxy:** the Python backend proxy is a separate, global setting. Keep **Backend proxy
  OFF** while using local FreeLLMAPI, otherwise requests are sent to that remote proxy instead of
  the local server.

Alias mapping inside FreeLLMAPI:

| Reetu2.0 model id | FreeLLMAPI routing intent |
| --- | --- |
| `auto` | Active chain / default balanced preset |
| `auto:fast` | Fastest available model (`fastest` strategy) |
| `auto:smart` | Smartest available model (`smartest` strategy) |
| `auto:cheap` | Budget-leaning balanced routing |
| `auto:reliable` | Reliability-first routing |
| `auto:balanced` | Balanced speed and quality routing |

The app advertises FreeLLMAPI models as streaming, tool-calling and text/file-input capable; vision
(image input) is not advertised because the router may choose a text-only model.

---

## 2. Requirements (Android / Termux)

- Termux from F-Droid (do not mix Play Store and F-Droid packages)
- Node.js **22.13 or newer** (Node 24 LTS recommended) with npm — needed by FreeLLMAPI's built-in
  `node:sqlite` driver on Android
- `unzip` when installing from the provided archive, or `git` when cloning upstream
- ~1 GB free storage for dependencies and build output
- Battery optimization disabled for Termux and, ideally, the Termux:API add-on for `termux-wake-lock`

```bash
pkg update
pkg upgrade -y
pkg install -y nodejs-lts unzip git
node --version   # expect v22.13+ (v24 LTS recommended)
```

The helper script enforces Node >= 20.18 (the upstream package engine), warns below 22.13 and
clearly fails if the runtime is older.

---

## 3. Set up the local server

From the repository root:

```bash
bash reetu2/scripts/setup-freellmapi.sh setup --zip /path/to/freellmapi-main.zip
```

What `setup` does:

1. Checks Node/npm, extracts the archive into a fresh temporary staging directory and leaves the
   original archive untouched. Without `--zip` it shallow-clones
   `https://github.com/tashfeenahmed/freellmapi.git`. Override with `FREELMAPI_REPO_URL` if needed.
2. Refuses to overwrite an existing non-empty install directory and refuses any install path inside
   the Reetu2.0 git checkout. Default target is `$HOME/freellmapi`; change with `--dir DIR`.
3. Creates `$TARGET/.env` (mode `600`, never printed) with:
   - `ENCRYPTION_KEY` — freshly generated random 64-hex-character key (encrypts stored provider keys)
   - `PORT=3001` (or `--port PORT`)
   - `HOST=127.0.0.1` (loopback only)
4. Runs `npm install --no-audit --no-fund`.
5. Compiles the server with `node node_modules/typescript/bin/tsc -p server/tsconfig.json`.
   Invoking `tsc` through `node` avoids the Termux `/usr/bin/env` shebang failure on
   `node_modules/.bin/*` scripts.
6. Prints the next steps without revealing any secret.

Examples:

```bash
# default install at $HOME/freellmapi on port 3001, from upstream clone
bash reetu2/scripts/setup-freellmapi.sh setup

# custom directory and port from the supplied archive
bash reetu2/scripts/setup-freellmapi.sh setup --zip "$HOME/uploads/freellmapi-main.zip" \
  --dir "$HOME/freellmapi" --port 3001
```

### Optional `better-sqlite3` warning

FreeLLMAPI uses Node's built-in SQLite on Android. An npm warning/failure for the optional
`better-sqlite3` package is harmless as long as `setup` finishes building `server/dist/index.js`.
If npm asks to approve install scripts, approve the `esbuild` script (or re-run `npm install
--no-audit --no-fund`) and run `setup` again in a clean directory.

---

## 4. Start, check and stop the server

```bash
bash reetu2/scripts/setup-freellmapi.sh start
bash reetu2/scripts/setup-freellmapi.sh status
bash reetu2/scripts/setup-freellmapi.sh stop
```

- `start` launches `node server/dist/index.js` in the background with `HOST=127.0.0.1` and the
  `.env` port, writes `$TARGET/freellmapi.pid`, logs to `$TARGET/freellmapi.log`, waits up to 30 s
  for `GET /livez`, and requests `termux-wake-lock` when available. It prints the dashboard URL and
  app setup steps. Running `start` again is safe and reports the existing PID.
- `status` shows PID/process state, `GET /livez` output and the log path.
- `stop` kills only the recorded `server/dist/index.js` process (stale or unrelated PIDs are not
  killed), removes the PID file and calls `termux-wake-unlock` when available.

The server binds to `127.0.0.1` only. Do not change `HOST` to `0.0.0.0` unless you intentionally
expose the admin dashboard and API keys on a trusted network.

---

## 5. First-run dashboard and Unified API Key

On the phone where the server runs, open `http://127.0.0.1:3001` in the browser:

1. Complete first-run setup to create the local dashboard account. On loopback, FreeLLMAPI also
   prints a one-time setup code in the server log for hardening.
2. Open the API Key / dashboard section and copy the **Unified API Key** (`freellmapi-…`).
3. Optionally add keys for individual free providers to increase quota. Several keyless free
   providers are enabled automatically.
4. Keep the key private. Store it only in Reetu2.0's Android Keystore-backed provider editor; never
   put it in git, shell profiles, screenshots, or docs.

The dashboard account, unified key, provider keys, SQLite database and `.env` live only under the
install directory (for example `$HOME/freellmapi/server/data/` and `$TARGET/.env`).

---

## 6. Configure Reetu2.0

1. Open **Settings → AI providers & models**.
2. Tap **FreeLLMAPI (Local)** (status shows **Needs key** until configured).
3. Confirm Base URL `http://127.0.0.1:3001/v1` and Model id `auto` (or `auto:fast` / `auto:smart` /
   `auto:cheap` / `auto:reliable` / `auto:balanced`).
4. Paste the Unified API Key into **API key** and tap **Test connection**.
   - Success: `Connected. FreeLLMAPI (Local) answered.`
   - Failure text is shown verbatim (for example HTTP 401 for a wrong key or connection refused
     when the local server is stopped); nothing is faked.
5. Tap **Save**. Then under **Model & failover**, choose the active model
   **FreeLLMAPI Auto · FreeLLMAPI (Local)** (or another alias) if you want FreeLLMAPI as primary.
6. Ensure the global **Backend proxy** toggle is OFF.

The **Clear saved key** action removes the key from Android Keystore; the provider row stays with
its saved URL/model and shows **Needs key** again.

---

## 7. Verify the local API (optional)

```bash
curl -sS http://127.0.0.1:3001/livez
# {"status":"ok",...}

KEY='freellmapi-...'   # paste your Unified API Key locally; do not commit it
curl -sS http://127.0.0.1:3001/v1/models -H "Authorization: Bearer $KEY"
# 367+ models including "auto", "auto-route" and "auto:*" aliases

curl -sS -N http://127.0.0.1:3001/v1/chat/completions \
  -H "Authorization: Bearer $KEY" \
  -H 'Content-Type: application/json' \
  --data '{"model":"auto","stream":true,"max_tokens":16,
           "messages":[{"role":"user","content":"Reply OK"}]}'
# SSE chunks ending with data: [DONE]; headers X-Routed-Via / X-Fallback-Trail
```

Without the Authorization header, `/v1/models` and `/v1/chat/completions` return HTTP 401.

Local verification performed during integration (2026-12-26):

- `GET /livez` → HTTP 200 `status=ok`.
- `POST /api/auth/setup` + `GET /api/settings/api-key` → local dashboard account and unified key.
- `GET /v1/models` with Bearer key → HTTP 200, 367 models including `auto`/`auto-route`; without
  key → HTTP 401.
- `POST /v1/chat/completions` with `model: "auto"` → HTTP 200 real completion (`"OK FREELLM"`),
  routed via `kilo/kilo-auto/free` after one failed fallback attempt.
- `auto:fast` streaming → HTTP 200 `text/event-stream`, real SSE content, `[DONE]`; tool-calling
  request returned a `get_battery` tool call via `ovh/gpt-oss-20b`.
- Additional aliases `auto:smart`, `auto:reliable`, `auto:cheap`, `auto:balanced` returned HTTP 200
  real replies.

The Reetu2.0 APK/provider integration is covered by JVM unit tests in CI
(`ProviderChainAndMemoryTests.freeLlmApiProviderRequiresKeyAndFollowsSelectedModel` and
`ReetUnitTests.freeLlmApiDefaultPresetCatalogAndLocalTransport`). On-device install and manual
provider testing are listed in `docs/reetu2/DELIVERY_REPORT.md`.

---

## 8. Security and privacy

- **Loopback only:** server listens on `127.0.0.1`; Android network security config allows cleartext
  only for `localhost` / `127.0.0.1`.
- **No secrets in repo:** `.env`, `node_modules`, `server/dist`, `server/data/freeapi.db`, dashboard
  session tokens and API keys stay in the external install directory. The helper script refuses to
  install inside the git checkout and never prints `ENCRYPTION_KEY`.
- **Encrypted at rest:** FreeLLMAPI encrypts provider keys with `ENCRYPTION_KEY`; Reetu2.0 stores its
  copy of the unified key in Android Keystore AES-GCM (`SecretsStore`), never in SQLite or backups.
- **No privilege bypass:** no root, ADB, Shizuku or Android TTS.
- **Upstream:** FreeLLMAPI is MIT-licensed by Tashfeen Ahmed; review upstream license and behavior
  before redistributing.

---

## 9. Troubleshooting

| Symptom | Fix |
| --- | --- |
| `node:sqlite` unavailable / server exits at boot | Update Termux Node: `pkg install -y nodejs-lts`; Node >= 22.13 is required on Android. |
| `tsc` not found / `node_modules/.bin/tsc` fails with `/usr/bin/env` | Use the helper: it runs `node node_modules/typescript/bin/tsc -p server/tsconfig.json` directly. |
| `setup` says directory is not empty | Pick a new `--dir` or delete the old install manually. Setup never overwrites existing files. |
| Port 3001 already in use | Run `status`, stop the old server, or recreate the install with `--port <port>` and use the matching base URL in the app. |
| App Test connection says HTTP 401 | Copy the current **Unified API Key** from the dashboard again; keys change if the server database is reset. |
| App says connection refused / timeout | The local server is not running: run `start` and check `status`; keep the Termux wake lock and battery optimization disabled. |
| App is not reaching the local server even though `/livez` works | Turn OFF **Backend proxy** in app settings; verify provider Base URL is `http://127.0.0.1:3001/v1` and Model id is `auto`. |
| `better-sqlite3` install warning | Harmless optional dependency on Android; `node:sqlite` is used. Ensure `server/dist/index.js` exists. |
| Dashboard unreachable from another device | Expected: server binds to loopback only. Use a trusted private VPN/tunnel only if you accept the key-exposure risk. |
| FreeLLMAPI replies fail for a specific model | Upstream free providers rate-limit or change; use `auto` so FreeLLMAPI falls back, or add provider keys. Reetu2.0 shows real error messages, never fake replies. |

---

## 10. Updating and uninstalling

Updating FreeLLMAPI: stop the server, replace/update the source in the external install directory
(for example `git pull --ff-only` then `npm install --no-audit --no-fund` and
`node node_modules/typescript/bin/tsc -p server/tsconfig.json`), then run `start`. Keep the existing
`.env` so encrypted provider keys remain decryptable.

Uninstalling: run `stop`, remove the install directory (for example `rm -rf "$HOME/freellmapi"`),
and disable or remove the FreeLLMAPI row in **Settings → AI providers & models**.
