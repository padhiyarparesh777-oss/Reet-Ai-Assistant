#!/usr/bin/env python3
"""Reet AI proxy.

A dependency-free (Python standard library only) OpenAI-compatible gateway that
keeps provider API keys on the server. The Android app can talk to it instead of
calling OpenAI / Gemini / Anthropic directly:

    [Reet AI app] --(OpenAI SSE, X-Reet headers)--> [this proxy] --> [provider]

Supported upstreams:
  * OpenAI and any OpenAI-compatible server (passthrough)
  * Google Gemini (native streamGenerateContent, translated to OpenAI SSE)
  * Anthropic Messages API (native SSE, translated to OpenAI SSE)

Run:
    python3 reet_proxy.py --host 0.0.0.0 --port 8787 --config providers.json

The config file holds provider base URLs and either inline keys or env var names:

    {
      "client_token": "optional-shared-secret",
      "client_token_env": "REET_CLIENT_TOKEN",
      "providers": {
        "openai": {
          "type": "openai",
          "base_url": "https://api.openai.com/v1",
          "api_key_env": "OPENAI_API_KEY"
        },
        "gemini": {
          "type": "gemini",
          "base_url": "https://generativelanguage.googleapis.com/v1beta",
          "api_key_env": "GEMINI_API_KEY"
        }
      }
    }

Never commit real keys. Use environment variables in production, terminate TLS at
a reverse proxy (Caddy, nginx, Cloudflare) and set a client token.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import defaultdict, deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any, Iterable

MAX_BODY_BYTES = 2 * 1024 * 1024
DEFAULT_TIMEOUT = 180
MAX_TERMINAL_OUTPUT_BYTES = 64 * 1024
DEFAULT_TERMINAL_TIMEOUT = 30
MAX_TERMINAL_TIMEOUT = 120
MAX_TERMINAL_COMMAND_CHARS = 4000

# Server-side defense-in-depth mirror of the Android TermuxCommandPolicy:
# root/ADB/Shizuku escalation and system tampering are refused even when the
# local API is called directly with the bearer token.
_BLOCKED_TERMINAL_PATTERNS: list[tuple[re.Pattern[str], str]] = [
    (
        re.compile(r"(?<![\w-])(?:su|sudo|tsu|magisk|supersu|superuser|ksu|kernel-su)(?![\w-])", re.I),
        "Root/su privilege escalation is not allowed.",
    ),
    (
        re.compile(r"(?<![\w-])(?:adb|shizuku|rish)(?![\w-])", re.I),
        "ADB/Shizuku/Rish commands are not allowed.",
    ),
    (
        re.compile(r"(?:^|[;&|()\n]\s*)(?:/\S*/)?(?:setenforce|fastboot|mkfs(?:\.\w+)?|fdisk|parted|debuggerd)\b", re.I),
        "System/security tampering command refused.",
    ),
    (
        re.compile(r"\b(?:reboot|shutdown|poweroff|halt)\b", re.I),
        "Device power commands are not allowed.",
    ),
    (
        re.compile(
            r"\b(?:pm|cmd|am)\s+(?:(?:package|activity|user|appops|device_config|window|display|input|media|notification|overlay|permission|role|shortcut|statusbar|storage|telephony|connectivity)\s+)?(?:install|uninstall|clear|grant|revoke|disable|enable|hide|unhide|suspend|unsuspend|force-stop|kill|set-|start|broadcast|device_config|appops)\b",
            re.I,
        ),
        "Package/activity/system control shell commands are not allowed.",
    ),
    (
        re.compile(r"\b(?:settings\s+put|appops\s+set|device_policy|dpm\s+|service\s+call)\b", re.I),
        "Privileged Android shell commands are not allowed.",
    ),
    (
        re.compile(r"\bmount\s+(?:-[a-zA-Z]+\s+)*-[a-zA-Z]*o\s+remount\b|\bremount\b", re.I),
        "System partition remount is not allowed.",
    ),
    (
        re.compile(
            r"(?:>>?|\btee\b(?:\s+-a)?|\bdd\s+[^\n]*\bof=)\s*\S*(?:/system/|/vendor/|/product/|/data/system/|/data/adb/|/dev/block/|/proc/sys/|/sys/)",
            re.I,
        ),
        "Writing to system partitions or raw block devices is not allowed.",
    ),
    (
        re.compile(r"\b(?:rm)\s+(?:-[a-zA-Z]*[rR][a-zA-Z]*f|-[a-zA-Z]*f[a-zA-Z]*[rR])\s+(?:--no-preserve-root\s+)?/(?:\s|$|\*)", re.I),
        "Root filesystem delete refused.",
    ),
    (
        re.compile(r"\bdd\s+[^\n]*\bof=/dev/(?:block|mmcblk|sda|sdb|nvme)", re.I),
        "Raw block device write is not allowed.",
    ),
]


def validate_terminal_command(command: str) -> str | None:
    """Return a refusal reason, or None when the command passes the safety policy."""
    normalized = command.replace("\r\n", "\n").replace("\r", "\n").strip()
    if not normalized:
        return "Terminal command is empty."
    if len(normalized) > MAX_TERMINAL_COMMAND_CHARS:
        return f"Terminal command is too long (max {MAX_TERMINAL_COMMAND_CHARS} characters)."
    if any(ord(ch) < 32 and ch not in "\n\t" for ch in normalized):
        return "Terminal command contains unsupported control characters."
    for pattern, reason in _BLOCKED_TERMINAL_PATTERNS:
        if pattern.search(normalized):
            return reason
    return None


def _is_within_root(path: str, root: str) -> bool:
    if not root:
        return False
    try:
        return os.path.commonpath([path, root]) == root
    except ValueError:
        return False


def resolve_terminal_cwd(requested_cwd: str, config_cwd: str) -> tuple[str, str | None]:
    """Resolve a requested working directory and confine it to approved roots.

    Mirrors the Android `TermuxCommandPolicy` workdir allowlist as defense in
    depth for the local token-protected Termux API.
    """
    expanded = os.path.expanduser(requested_cwd.strip() or config_cwd)
    resolved = os.path.realpath(expanded)
    if not os.path.isdir(resolved):
        return resolved, f"Working directory does not exist: {resolved}"
    roots = [
        os.path.realpath(os.path.expanduser("~")),
        os.path.realpath(config_cwd),
        os.path.realpath("/data/data/com.termux/files/home"),
        os.path.realpath("/data/user/0/com.termux/files/home"),
        os.path.realpath("/data/data/com.termux/files/usr/tmp"),
        os.path.realpath("/sdcard"),
        os.path.realpath("/storage/emulated/0"),
    ]
    if not any(_is_within_root(resolved, root) for root in roots):
        return resolved, "Working directory is outside the allowed Termux/shared-storage roots."
    return resolved, None

OPENAI_TYPES = {"openai", "groq", "free", "openai_compatible", "custom"}
GEMINI_TYPES = {"gemini", "google"}
ANTHROPIC_TYPES = {"anthropic", "claude"}


# ---------------------------------------------------------------------------
# Configuration
# ---------------------------------------------------------------------------

class Provider:
    def __init__(self, provider_id: str, raw: dict[str, Any]):
        self.id = provider_id
        self.type = str(raw.get("type", "openai")).strip().lower()
        self.base_url = str(raw.get("base_url", "")).rstrip("/")
        if not self.base_url:
            raise ValueError(f"provider {provider_id!r} is missing base_url")
        self.model_map = dict(raw.get("model_map") or {})
        self.default_model = str(raw.get("default_model", ""))
        self.timeout = int(raw.get("timeout_seconds", DEFAULT_TIMEOUT))
        key = str(raw.get("api_key", "")).strip()
        env_name = str(raw.get("api_key_env", "")).strip()
        if not key and env_name:
            key = os.environ.get(env_name, "").strip()
        self.api_key = key
        self.extra_headers = {
            str(k): str(v) for k, v in (raw.get("headers") or {}).items()
        }

    def upstream_model(self, model: str) -> str:
        if model in self.model_map:
            return str(self.model_map[model])
        return model or self.default_model


class ProxyConfig:
    def __init__(
        self,
        raw: dict[str, Any],
        token_override: str | None = None,
        terminal_enabled_override: bool | None = None,
        allow_empty_providers: bool = False,
    ):
        providers_raw = raw.get("providers") or {}
        if not isinstance(providers_raw, dict) or (not providers_raw and not allow_empty_providers):
            raise ValueError("config must contain a non-empty 'providers' object")
        self.providers: dict[str, Provider] = {}
        for provider_id, entry in providers_raw.items():
            self.providers[provider_id] = Provider(provider_id, entry)
        token = token_override if token_override is not None else str(raw.get("client_token", ""))
        if not token:
            env_name = str(raw.get("client_token_env", "")).strip()
            if env_name:
                token = os.environ.get(env_name, "")
        self.client_token = token.strip()
        self.rate_limit = int(raw.get("rate_limit_per_minute", 60))
        self.memory_file = str(raw.get("memory_file") or os.path.join(os.path.dirname(__file__), "reet_memories.json"))
        self.terminal_enabled = (
            bool(terminal_enabled_override)
            if terminal_enabled_override is not None
            else bool(raw.get("terminal_enabled", False))
        )
        self.terminal_cwd = str(raw.get("terminal_cwd") or os.path.expanduser("~"))

    def find(self, provider_id: str, provider_type: str) -> Provider | None:
        if provider_id:
            return self.providers.get(provider_id)
        normalized = provider_type.strip().lower()
        if not normalized:
            return next(iter(self.providers.values()), None)
        for provider in self.providers.values():
            if provider.type == normalized:
                return provider
        for provider in self.providers.values():
            if normalized in GEMINI_TYPES and provider.type in GEMINI_TYPES:
                return provider
            if normalized in ANTHROPIC_TYPES and provider.type in ANTHROPIC_TYPES:
                return provider
            if normalized in OPENAI_TYPES and provider.type in OPENAI_TYPES:
                return provider
        return None


class MemoryStore:
    """Persistent thread-safe JSON store for /v1/memories cloud sync."""

    def __init__(self, file_path: str) -> None:
        self.file_path = Path(file_path)
        self._lock = threading.Lock()
        self._items: dict[str, dict[str, Any]] = {}
        self._load()

    def _load(self) -> None:
        if not self.file_path.exists():
            return
        try:
            data = json.loads(self.file_path.read_text(encoding="utf-8"))
            if isinstance(data, list):
                for item in data:
                    if isinstance(item, dict) and item.get("doc_id") and item.get("fact"):
                        self._items[str(item["doc_id"])] = dict(item)
        except Exception:  # noqa: BLE001
            self._items = {}

    def _save(self) -> None:
        self.file_path.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.file_path.with_suffix(".tmp")
        ordered = sorted(self._items.values(), key=lambda entry: int(entry.get("updated_at") or 0), reverse=True)
        tmp.write_text(json.dumps(ordered, ensure_ascii=False, indent=2), encoding="utf-8")
        tmp.replace(self.file_path)

    def list_all(self) -> list[dict[str, Any]]:
        with self._lock:
            return sorted(self._items.values(), key=lambda entry: int(entry.get("updated_at") or 0), reverse=True)

    def upsert_many(self, items: list[dict[str, Any]]) -> int:
        saved = 0
        with self._lock:
            for raw in items:
                if not isinstance(raw, dict):
                    continue
                doc_id = str(raw.get("doc_id") or "").strip()
                fact = str(raw.get("fact") or "").strip()
                if not doc_id or not fact:
                    continue
                existing = self._items.get(doc_id)
                updated_at = int(raw.get("updated_at") or int(time.time() * 1000))
                if existing and int(existing.get("updated_at") or 0) > updated_at:
                    continue
                self._items[doc_id] = {
                    "doc_id": doc_id,
                    "fact": fact[:500],
                    "category": str(raw.get("category") or "general")[:64],
                    "keywords": str(raw.get("keywords") or "")[:500],
                    "source": str(raw.get("source") or "cloud")[:32],
                    "created_at": int(raw.get("created_at") or updated_at),
                    "updated_at": updated_at,
                }
                saved += 1
            self._save()
        return saved

    def delete(self, doc_id: str) -> bool:
        with self._lock:
            removed = self._items.pop(doc_id, None)
            if removed is not None:
                self._save()
                return True
            return False


def load_config(path: str) -> ProxyConfig:
    with open(path, "r", encoding="utf-8") as handle:
        return ProxyConfig(json.load(handle))


# ---------------------------------------------------------------------------
# Small helpers
# ---------------------------------------------------------------------------

def chunk_payload(model: str, text: str, finish_reason: str | None = None) -> dict[str, Any]:
    return {
        "id": "chatcmpl-reet-proxy",
        "object": "chat.completion.chunk",
        "created": int(time.time()),
        "model": model,
        "choices": [
            {
                "index": 0,
                "delta": ({"content": text} if text else {}),
                "finish_reason": finish_reason,
            }
        ],
    }


def usage_payload(model: str, prompt_tokens: int, completion_tokens: int) -> dict[str, Any]:
    return {
        "id": "chatcmpl-reet-proxy",
        "object": "chat.completion.chunk",
        "created": int(time.time()),
        "model": model,
        "choices": [],
        "usage": {
            "prompt_tokens": prompt_tokens,
            "completion_tokens": completion_tokens,
            "total_tokens": prompt_tokens + completion_tokens,
        },
    }


def sse_line(payload: dict[str, Any] | str) -> bytes:
    if isinstance(payload, str):
        return f"data: {payload}\n\n".encode("utf-8")
    return f"data: {json.dumps(payload, ensure_ascii=False)}\n\n".encode("utf-8")


def iter_sse_data(response: Any) -> Iterable[str]:
    for raw in response:
        line = raw.decode("utf-8", errors="replace").strip()
        if not line or not line.startswith("data:"):
            continue
        data = line[len("data:"):].strip()
        if data:
            yield data


def join_text_parts(content: Any) -> str:
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        parts = []
        for part in content:
            if isinstance(part, dict) and part.get("type") == "text":
                parts.append(str(part.get("text", "")))
        return "\n".join(part for part in parts if part)
    return ""


def openai_to_text_messages(messages: list[dict[str, Any]]) -> tuple[str, list[dict[str, str]]]:
    """Split an OpenAI message list into (system prompt, user/assistant turns)."""
    system_parts: list[str] = []
    turns: list[dict[str, str]] = []
    for message in messages:
        role = str(message.get("role", "user"))
        text = join_text_parts(message.get("content"))
        if role == "system":
            if text:
                system_parts.append(text)
            continue
        if role not in {"user", "assistant"}:
            role = "user"
        if turns and turns[-1]["role"] == role:
            turns[-1]["text"] = (turns[-1]["text"] + "\n" + text).strip()
        else:
            turns.append({"role": role, "text": text})
    return "\n\n".join(system_parts), turns


def upstream_request(
    url: str,
    payload: dict[str, Any],
    headers: dict[str, str],
    timeout: int,
) -> Any:
    data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    request = urllib.request.Request(
        url,
        data=data,
        headers={"Content-Type": "application/json", "Accept": "text/event-stream", **headers},
        method="POST",
    )
    return urllib.request.urlopen(request, timeout=timeout)


# ---------------------------------------------------------------------------
# Gemini translation
# ---------------------------------------------------------------------------

def resolve_terminal_shell() -> list[str]:
    termux_bash = "/data/data/com.termux/files/usr/bin/bash"
    if os.path.isfile(termux_bash) and os.access(termux_bash, os.X_OK):
        return [termux_bash, "-lc"]
    antigem_bash = "/data/user/0/ai.antigem/files/usr/bin/bash"
    if os.path.isfile(antigem_bash) and os.access(antigem_bash, os.X_OK):
        return [antigem_bash, "-lc"]
    bash = shutil.which("bash")
    if bash:
        return [bash, "-lc"]
    sh = shutil.which("sh") or "/bin/sh"
    return [sh, "-c"]


def _data_uri_parts(url: str) -> tuple[str, str] | None:
    if not url.startswith("data:") or ";base64," not in url:
        return None
    header, b64_data = url.split(";base64,", 1)
    mime = header[5:].strip() or "image/jpeg"
    if not b64_data:
        return None
    return mime, b64_data


def _openai_content_to_gemini_parts(content: Any) -> list[dict[str, Any]]:
    if isinstance(content, str):
        return [{"text": content}] if content else []
    if not isinstance(content, list):
        return []
    parts: list[dict[str, Any]] = []
    for item in content:
        if not isinstance(item, dict):
            continue
        kind = item.get("type")
        if kind == "text":
            txt = str(item.get("text", ""))
            if txt:
                parts.append({"text": txt})
        elif kind == "image_url":
            img = item.get("image_url")
            raw_url = str(img.get("url", "")) if isinstance(img, dict) else str(img or "")
            parsed = _data_uri_parts(raw_url)
            if parsed:
                mime, b64_data = parsed
                parts.append({"inlineData": {"mimeType": mime, "data": b64_data}})
    return parts


def _openai_content_to_anthropic_blocks(content: Any) -> list[dict[str, Any]]:
    if isinstance(content, str):
        return [{"type": "text", "text": content}] if content else []
    if not isinstance(content, list):
        return []
    blocks: list[dict[str, Any]] = []
    for item in content:
        if not isinstance(item, dict):
            continue
        kind = item.get("type")
        if kind == "text":
            txt = str(item.get("text", ""))
            if txt:
                blocks.append({"type": "text", "text": txt})
        elif kind == "image_url":
            img = item.get("image_url")
            raw_url = str(img.get("url", "")) if isinstance(img, dict) else str(img or "")
            parsed = _data_uri_parts(raw_url)
            if parsed:
                mime, b64_data = parsed
                blocks.append(
                    {
                        "type": "image",
                        "source": {"type": "base64", "media_type": mime, "data": b64_data},
                    }
                )
    return blocks


def gemini_payload(body: dict[str, Any]) -> dict[str, Any]:
    system_parts: list[str] = []
    contents: list[dict[str, Any]] = []
    for message in body.get("messages") or []:
        role = str(message.get("role", "user"))
        raw_content = message.get("content")
        if role == "system":
            text = join_text_parts(raw_content)
            if text:
                system_parts.append(text)
            continue
        gem_role = "model" if role == "assistant" else "user"
        parts = _openai_content_to_gemini_parts(raw_content)
        if not parts:
            parts = [{"text": join_text_parts(raw_content)}]
        if contents and contents[-1]["role"] == gem_role:
            contents[-1]["parts"].extend(parts)
        else:
            contents.append({"role": gem_role, "parts": parts})
    generation: dict[str, Any] = {}
    if isinstance(body.get("temperature"), (int, float)):
        generation["temperature"] = body["temperature"]
    if isinstance(body.get("max_tokens"), int):
        generation["maxOutputTokens"] = body["max_tokens"]
    payload: dict[str, Any] = {"contents": contents}
    if generation:
        payload["generationConfig"] = generation
    system_prompt = "\n\n".join(system_parts)
    if system_prompt:
        payload["systemInstruction"] = {"parts": [{"text": system_prompt}]}
    tools_raw = body.get("tools")
    if isinstance(tools_raw, list) and tools_raw:
        decls = []
        for t in tools_raw:
            fn = t.get("function") if isinstance(t, dict) else None
            if not isinstance(fn, dict) or not fn.get("name"):
                continue
            decl: dict[str, Any] = {
                "name": fn["name"],
                "description": str(fn.get("description") or ""),
            }
            if isinstance(fn.get("parameters"), dict):
                decl["parameters"] = fn["parameters"]
            decls.append(decl)
        if decls:
            payload["tools"] = [{"functionDeclarations": decls}]
    return payload


def translate_gemini_stream(response: Any, model: str) -> Iterable[bytes]:
    output_chars = 0
    prompt_tokens = 0
    output_tokens = 0
    finished = False
    for data in iter_sse_data(response):
        try:
            event = json.loads(data)
        except json.JSONDecodeError:
            continue
        if isinstance(event.get("error"), dict):
            err_msg = str(event["error"].get("message") or "Upstream Gemini error")
            yield sse_line({"error": {"message": err_msg, "type": "upstream_error"}})
            yield sse_line("[DONE]")
            return
        usage = event.get("usageMetadata") or {}
        prompt_tokens = int(usage.get("promptTokenCount") or prompt_tokens)
        output_tokens = int(usage.get("candidatesTokenCount") or output_tokens)
        for candidate in event.get("candidates") or []:
            for part in (candidate.get("content") or {}).get("parts") or []:
                text = str(part.get("text") or "")
                if text:
                    output_chars += len(text)
                    yield sse_line(chunk_payload(model, text))
            if candidate.get("finishReason") and not finished:
                finished = True
    if not finished:
        yield sse_line(chunk_payload(model, "", "stop"))
    if prompt_tokens or output_tokens or output_chars:
        yield sse_line(
            usage_payload(
                model,
                prompt_tokens or max(1, output_tokens),
                output_tokens or max(1, output_chars // 4),
            )
        )
    yield sse_line("[DONE]")


# ---------------------------------------------------------------------------
# Anthropic translation
# ---------------------------------------------------------------------------

def anthropic_payload(body: dict[str, Any]) -> dict[str, Any]:
    system_parts: list[str] = []
    messages: list[dict[str, Any]] = []
    for message in body.get("messages") or []:
        role = str(message.get("role", "user"))
        raw_content = message.get("content")
        if role == "system":
            text = join_text_parts(raw_content)
            if text:
                system_parts.append(text)
            continue
        ant_role = "assistant" if role == "assistant" else "user"
        blocks = _openai_content_to_anthropic_blocks(raw_content)
        if not blocks:
            blocks = [{"type": "text", "text": join_text_parts(raw_content)}]
        if messages and messages[-1]["role"] == ant_role:
            messages[-1]["content"].extend(blocks)
        else:
            messages.append({"role": ant_role, "content": blocks})
    if messages and messages[0]["role"] == "assistant":
        messages.insert(0, {"role": "user", "content": [{"type": "text", "text": "(continue)"}]})
    payload: dict[str, Any] = {
        "model": "",
        "max_tokens": int(body.get("max_tokens") or 2048),
        "messages": messages,
        "stream": True,
    }
    if isinstance(body.get("temperature"), (int, float)):
        payload["temperature"] = body["temperature"]
    system_prompt = "\n\n".join(system_parts)
    if system_prompt:
        payload["system"] = system_prompt
    tools_raw = body.get("tools")
    if isinstance(tools_raw, list) and tools_raw:
        ant_tools = []
        for t in tools_raw:
            fn = t.get("function") if isinstance(t, dict) else None
            if not isinstance(fn, dict) or not fn.get("name"):
                continue
            ant_tools.append(
                {
                    "name": fn["name"],
                    "description": str(fn.get("description") or ""),
                    "input_schema": fn.get("parameters") or {"type": "object", "properties": {}},
                }
            )
        if ant_tools:
            payload["tools"] = ant_tools
    return payload


def translate_anthropic_stream(response: Any, model: str) -> Iterable[bytes]:
    prompt_tokens = 0
    output_tokens = 0
    finished = False
    for data in iter_sse_data(response):
        try:
            event = json.loads(data)
        except json.JSONDecodeError:
            continue
        event_type = event.get("type")
        if event_type == "message_start":
            usage = (event.get("message") or {}).get("usage") or {}
            prompt_tokens = int(usage.get("input_tokens") or prompt_tokens)
        elif event_type == "content_block_delta":
            text = ((event.get("delta") or {}).get("text")) or ""
            if text:
                yield sse_line(chunk_payload(model, text))
        elif event_type == "message_delta":
            usage = event.get("usage") or {}
            output_tokens = int(usage.get("output_tokens") or output_tokens)
            if not finished:
                finished = True
                stop_reason = (event.get("delta") or {}).get("stop_reason") or "stop"
                yield sse_line(chunk_payload(model, "", "stop" if stop_reason else "stop"))
        elif event_type == "error":
            message = ((event.get("error") or {}).get("message")) or "Anthropic error"
            yield sse_line({"error": {"message": message, "type": "upstream_error"}})
            yield sse_line("[DONE]")
            return
    if not finished:
        yield sse_line(chunk_payload(model, "", "stop"))
    if prompt_tokens or output_tokens:
        yield sse_line(usage_payload(model, prompt_tokens, output_tokens))
    yield sse_line("[DONE]")


# ---------------------------------------------------------------------------
# HTTP handler
# ---------------------------------------------------------------------------

class RateLimiter:
    def __init__(self, per_minute: int):
        self.per_minute = per_minute
        self.hits: dict[str, deque[float]] = defaultdict(deque)

    def allow(self, key: str) -> bool:
        if self.per_minute <= 0:
            return True
        now = time.time()
        bucket = self.hits[key]
        while bucket and now - bucket[0] > 60:
            bucket.popleft()
        if len(bucket) >= self.per_minute:
            return False
        bucket.append(now)
        return True


class ReetProxyHandler(BaseHTTPRequestHandler):
    server_version = "ReetProxy/1.0"
    protocol_version = "HTTP/1.1"

    # Injected by make_server.
    config: ProxyConfig
    limiter: RateLimiter
    memory_store: MemoryStore

    def log_message(self, fmt: str, *args: Any) -> None:
        sys.stderr.write("[reet-proxy] %s - %s\n" % (self.address_string(), fmt % args))

    # -- HTTP plumbing ----------------------------------------------------

    def send_json(self, status: int, payload: dict[str, Any]) -> None:
        data = json.dumps(payload).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def send_error_json(self, status: int, message: str, kind: str = "invalid_request_error") -> None:
        self.send_json(status, {"error": {"message": message, "type": kind}})

    def read_body(self) -> bytes | None:
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            self.send_error_json(400, "Invalid Content-Length.")
            return None
        if length <= 0:
            self.send_error_json(400, "Request body is empty.")
            return None
        if length > MAX_BODY_BYTES:
            self.send_error_json(413, "Request body is too large.")
            return None
        return self.rfile.read(length)

    def require_auth(self) -> bool:
        expected = self.config.client_token
        if not expected:
            return True
        header = self.headers.get("Authorization", "")
        bearer = header[len("Bearer "):].strip() if header.lower().startswith("bearer ") else ""
        token = bearer or self.headers.get("X-Reet-Client-Token", "").strip()
        if token != expected:
            self.send_error_json(401, "Missing or invalid proxy token.", "authentication_error")
            return False
        return True

    def client_key(self) -> str:
        header = self.headers.get("Authorization", "")
        if header:
            return header
        return self.headers.get("X-Reet-Client-Token", "") or self.client_address[0]

    # -- Routes -----------------------------------------------------------

    def do_GET(self) -> None:  # noqa: N802 (http.server API)
        path = self.path.split("?")[0].rstrip("/")
        if path in {"/health", "/v1/health"}:
            self.send_json(
                200,
                {
                    "ok": True,
                    "service": "reet-ai-proxy",
                    "terminal_enabled": self.config.terminal_enabled,
                    "providers": [
                        {"id": provider.id, "type": provider.type}
                        for provider in self.config.providers.values()
                    ],
                },
            )
            return
        if path in {"/v1/terminal/info", "/terminal/info"}:
            if not self.require_auth():
                return
            if not self.config.terminal_enabled:
                self.send_error_json(403, "Termux Terminal API is disabled on this server.", "permission_error")
                return
            self.send_json(
                200,
                {
                    "ok": True,
                    "shell": resolve_terminal_shell()[0],
                    "cwd": self.config.terminal_cwd,
                    "timeout_default_s": DEFAULT_TERMINAL_TIMEOUT,
                    "timeout_max_s": MAX_TERMINAL_TIMEOUT,
                },
            )
            return
        if path in {"/v1/terminal/exec", "/terminal/exec"}:
            if not self.require_auth():
                return
            if not self.config.terminal_enabled:
                self.send_error_json(403, "Termux Terminal API is disabled on this server.", "permission_error")
                return
            raw = self.read_body()
            if raw is None:
                return
            try:
                body = json.loads(raw.decode("utf-8"))
            except (UnicodeDecodeError, json.JSONDecodeError):
                self.send_error_json(400, "Request body must be valid JSON.")
                return
            if not isinstance(body, dict):
                self.send_error_json(400, "Request body must be a JSON object.")
                return
            command = str(body.get("command") or "").strip()
            if not command:
                self.send_error_json(400, "`command` is required.")
                return
            blocked = validate_terminal_command(command)
            if blocked:
                self.send_error_json(403, blocked, "permission_error")
                return
            requested_cwd = str(body.get("cwd") or self.config.terminal_cwd).strip()
            resolved_cwd, cwd_error = resolve_terminal_cwd(requested_cwd, self.config.terminal_cwd)
            if cwd_error:
                outside = "outside" in cwd_error
                self.send_error_json(
                    403 if outside else 400,
                    cwd_error,
                    "permission_error" if outside else "invalid_request_error",
                )
                return
            try:
                timeout_s = max(5, min(MAX_TERMINAL_TIMEOUT, int(body.get("timeout_seconds") or DEFAULT_TERMINAL_TIMEOUT)))
            except (TypeError, ValueError):
                timeout_s = DEFAULT_TERMINAL_TIMEOUT
            shell_cmd = resolve_terminal_shell() + [command]
            started = time.monotonic()
            try:
                proc = subprocess.run(
                    shell_cmd,
                    cwd=resolved_cwd,
                    capture_output=True,
                    timeout=timeout_s,
                )
                stdout_raw = proc.stdout or b""
                stderr_raw = proc.stderr or b""
                truncated = len(stdout_raw) > MAX_TERMINAL_OUTPUT_BYTES or len(stderr_raw) > MAX_TERMINAL_OUTPUT_BYTES
                stdout_text = stdout_raw[:MAX_TERMINAL_OUTPUT_BYTES].decode("utf-8", errors="replace")
                stderr_text = stderr_raw[:MAX_TERMINAL_OUTPUT_BYTES].decode("utf-8", errors="replace")
                duration_ms = int((time.monotonic() - started) * 1000)
                self.send_json(
                    200,
                    {
                        "ok": proc.returncode == 0,
                        "exit_code": proc.returncode,
                        "stdout": stdout_text,
                        "stderr": stderr_text,
                        "cwd": resolved_cwd,
                        "duration_ms": duration_ms,
                        "truncated": truncated,
                    },
                )
            except subprocess.TimeoutExpired as exc:
                duration_ms = int((time.monotonic() - started) * 1000)
                stdout_text = (exc.stdout or b"")[:MAX_TERMINAL_OUTPUT_BYTES].decode("utf-8", errors="replace")
                stderr_text = (exc.stderr or b"")[:MAX_TERMINAL_OUTPUT_BYTES].decode("utf-8", errors="replace")
                self.send_json(
                    200,
                    {
                        "ok": False,
                        "exit_code": 124,
                        "stdout": stdout_text,
                        "stderr": (stderr_text + f"\nCommand timed out after {timeout_s}s.").strip(),
                        "cwd": resolved_cwd,
                        "duration_ms": duration_ms,
                        "truncated": False,
                    },
                )
            return
        if path in {"/v1/memories", "/memories"}:
            if not self.require_auth():
                return
            self.send_json(200, {"ok": True, "memories": self.memory_store.list_all()})
            return
        self.send_error_json(404, "Unknown route.", "not_found")

    def do_DELETE(self) -> None:  # noqa: N802 (http.server API)
        path = self.path.split("?")[0].rstrip("/")
        if path.startswith("/v1/memories/") or path.startswith("/memories/"):
            if not self.require_auth():
                return
            doc_id = urllib.parse.unquote(path.rsplit("/", 1)[-1])
            deleted = self.memory_store.delete(doc_id)
            if deleted:
                self.send_json(200, {"ok": True, "deleted": doc_id})
            else:
                self.send_error_json(404, "Memory not found.", "not_found")
            return
        self.send_error_json(404, "Unknown route.", "not_found")

    def do_POST(self) -> None:  # noqa: N802 (http.server API)
        path = self.path.split("?")[0].rstrip("/")
        if path in {"/v1/terminal/exec", "/terminal/exec"}:
            if not self.require_auth():
                return
            if not self.config.terminal_enabled:
                self.send_error_json(403, "Termux Terminal API is disabled on this server.", "permission_error")
                return
            raw = self.read_body()
            if raw is None:
                return
            try:
                body = json.loads(raw.decode("utf-8"))
            except (UnicodeDecodeError, json.JSONDecodeError):
                self.send_error_json(400, "Request body must be valid JSON.")
                return
            if not isinstance(body, dict):
                self.send_error_json(400, "Request body must be a JSON object.")
                return
            command = str(body.get("command") or "").strip()
            if not command:
                self.send_error_json(400, "`command` is required.")
                return
            blocked = validate_terminal_command(command)
            if blocked:
                self.send_error_json(403, blocked, "permission_error")
                return
            requested_cwd = str(body.get("cwd") or self.config.terminal_cwd).strip()
            resolved_cwd, cwd_error = resolve_terminal_cwd(requested_cwd, self.config.terminal_cwd)
            if cwd_error:
                outside = "outside" in cwd_error
                self.send_error_json(
                    403 if outside else 400,
                    cwd_error,
                    "permission_error" if outside else "invalid_request_error",
                )
                return
            try:
                timeout_s = max(5, min(MAX_TERMINAL_TIMEOUT, int(body.get("timeout_seconds") or DEFAULT_TERMINAL_TIMEOUT)))
            except (TypeError, ValueError):
                timeout_s = DEFAULT_TERMINAL_TIMEOUT
            shell_cmd = resolve_terminal_shell() + [command]
            started = time.monotonic()
            try:
                proc = subprocess.run(
                    shell_cmd,
                    cwd=resolved_cwd,
                    capture_output=True,
                    timeout=timeout_s,
                )
                stdout_raw = proc.stdout or b""
                stderr_raw = proc.stderr or b""
                truncated = len(stdout_raw) > MAX_TERMINAL_OUTPUT_BYTES or len(stderr_raw) > MAX_TERMINAL_OUTPUT_BYTES
                stdout_text = stdout_raw[:MAX_TERMINAL_OUTPUT_BYTES].decode("utf-8", errors="replace")
                stderr_text = stderr_raw[:MAX_TERMINAL_OUTPUT_BYTES].decode("utf-8", errors="replace")
                duration_ms = int((time.monotonic() - started) * 1000)
                self.send_json(
                    200,
                    {
                        "ok": proc.returncode == 0,
                        "exit_code": proc.returncode,
                        "stdout": stdout_text,
                        "stderr": stderr_text,
                        "cwd": resolved_cwd,
                        "duration_ms": duration_ms,
                        "truncated": truncated,
                    },
                )
            except subprocess.TimeoutExpired as exc:
                duration_ms = int((time.monotonic() - started) * 1000)
                stdout_text = (exc.stdout or b"")[:MAX_TERMINAL_OUTPUT_BYTES].decode("utf-8", errors="replace")
                stderr_text = (exc.stderr or b"")[:MAX_TERMINAL_OUTPUT_BYTES].decode("utf-8", errors="replace")
                self.send_json(
                    200,
                    {
                        "ok": False,
                        "exit_code": 124,
                        "stdout": stdout_text,
                        "stderr": (stderr_text + f"\nCommand timed out after {timeout_s}s.").strip(),
                        "cwd": resolved_cwd,
                        "duration_ms": duration_ms,
                        "truncated": False,
                    },
                )
            return
        if path in {"/v1/memories", "/memories"}:
            if not self.require_auth():
                return
            raw = self.read_body()
            if raw is None:
                return
            try:
                body = json.loads(raw.decode("utf-8"))
            except (UnicodeDecodeError, json.JSONDecodeError):
                self.send_error_json(400, "Request body must be valid JSON.")
                return
            items = body.get("memories") if isinstance(body, dict) else None
            if not isinstance(items, list):
                self.send_error_json(400, "`memories` must be a JSON array.")
                return
            saved = self.memory_store.upsert_many(items)
            self.send_json(200, {"ok": True, "saved": saved, "memories": self.memory_store.list_all()})
            return
        if path not in {"/v1/chat/completions", "/chat/completions"}:
            self.send_error_json(404, "Unknown route.", "not_found")
            return
        if not self.require_auth():
            return
        if not self.limiter.allow(self.client_key()):
            self.send_error_json(429, "Too many requests. Try again in a minute.", "rate_limit_error")
            return

        raw = self.read_body()
        if raw is None:
            return
        try:
            body = json.loads(raw.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError):
            self.send_error_json(400, "Request body must be valid JSON.")
            return
        if not isinstance(body, dict):
            self.send_error_json(400, "Request body must be a JSON object.")
            return
        messages = body.get("messages")
        if not isinstance(messages, list) or not messages:
            self.send_error_json(400, "`messages` must be a non-empty array.")
            return

        provider_id = self.headers.get("X-Reet-Provider-Id", "").strip()
        provider_type = self.headers.get("X-Reet-Provider", "").strip()
        provider = self.config.find(provider_id, provider_type)
        if provider is None:
            self.send_error_json(
                404,
                "No matching provider is configured on this proxy. "
                "Add the provider id to the server config.",
                "provider_not_found",
            )
            return

        model = str(body.get("model") or provider.default_model).strip()
        if not model:
            self.send_error_json(400, "`model` is required.")
            return
        upstream_model = provider.upstream_model(model)
        stream = body.get("stream", True) is not False

        try:
            if provider.type in GEMINI_TYPES:
                self.proxy_gemini(provider, upstream_model, body, model, stream)
            elif provider.type in ANTHROPIC_TYPES:
                self.proxy_anthropic(provider, upstream_model, body, model, stream)
            else:
                self.proxy_openai(provider, upstream_model, body, model, stream)
        except urllib.error.HTTPError as error:
            detail = ""
            try:
                detail = error.read().decode("utf-8", errors="replace")[:1200]
            except Exception:  # noqa: BLE001
                pass
            message = f"Upstream returned HTTP {error.code}."
            if detail:
                message = f"{message} {detail}"
            self.send_error_json(error.code if 400 <= error.code < 600 else 502, message, "upstream_error")
        except (urllib.error.URLError, TimeoutError, OSError) as error:
            self.send_error_json(502, f"Could not reach the upstream provider: {error}", "upstream_error")
        except Exception as error:  # noqa: BLE001
            self.send_error_json(500, f"Proxy error: {error}", "server_error")

    # -- Upstream proxies -------------------------------------------------

    def provider_headers(self, provider: Provider) -> dict[str, str]:
        headers = dict(provider.extra_headers)
        headers.update({"User-Agent": "ReetAI-Proxy/1.0"})
        return headers

    def begin_sse(self) -> None:
        self.close_connection = True
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Accel-Buffering", "no")
        self.send_header("Connection", "close")
        self.end_headers()

    def write_chunks(self, chunks: Iterable[bytes]) -> None:
        for chunk in chunks:
            self.wfile.write(chunk)
            self.wfile.flush()

    def proxy_openai(
        self,
        provider: Provider,
        upstream_model: str,
        body: dict[str, Any],
        model: str,
        stream: bool,
    ) -> None:
        payload = dict(body)
        payload["model"] = upstream_model
        payload["stream"] = stream
        headers = self.provider_headers(provider)
        if provider.api_key:
            headers["Authorization"] = f"Bearer {provider.api_key}"
        url = provider.base_url
        if not url.endswith("/chat/completions") and not url.endswith("/openai"):
            url = f"{url}/chat/completions"
        response = upstream_request(url, payload, headers, provider.timeout)

        if not stream:
            raw = response.read()
            self.send_json(200, json.loads(raw.decode("utf-8")))
            return

        self.begin_sse()
        try:
            for raw in response:
                line = raw.decode("utf-8", errors="replace")
                if line.startswith("data:") or line.strip() == "":
                    self.wfile.write(line.encode("utf-8"))
                    self.wfile.flush()
        finally:
            response.close()
        self.wfile.write(b"data: [DONE]\n\n")
        self.wfile.flush()

    def proxy_gemini(
        self,
        provider: Provider,
        upstream_model: str,
        body: dict[str, Any],
        model: str,
        stream: bool,
    ) -> None:
        payload = gemini_payload(body)
        url = (
            f"{provider.base_url}/models/{urllib.parse.quote(upstream_model, safe='')}"
            f":{'streamGenerateContent?alt=sse' if stream else 'generateContent'}"
        )
        headers = self.provider_headers(provider)
        if provider.api_key:
            headers["x-goog-api-key"] = provider.api_key
        response = upstream_request(url, payload, headers, provider.timeout)

        if not stream:
            data = json.loads(response.read().decode("utf-8"))
            text = ""
            for candidate in data.get("candidates") or []:
                for part in (candidate.get("content") or {}).get("parts") or []:
                    text += str(part.get("text") or "")
            usage = data.get("usageMetadata") or {}
            self.send_json(
                200,
                {
                    "id": "chatcmpl-reet-proxy",
                    "object": "chat.completion",
                    "created": int(time.time()),
                    "model": model,
                    "choices": [
                        {
                            "index": 0,
                            "message": {"role": "assistant", "content": text},
                            "finish_reason": "stop",
                        }
                    ],
                    "usage": {
                        "prompt_tokens": int(usage.get("promptTokenCount") or 0),
                        "completion_tokens": int(usage.get("candidatesTokenCount") or 0),
                        "total_tokens": int(usage.get("totalTokenCount") or 0),
                    },
                },
            )
            return

        self.begin_sse()
        try:
            self.write_chunks(translate_gemini_stream(response, model))
        finally:
            response.close()

    def proxy_anthropic(
        self,
        provider: Provider,
        upstream_model: str,
        body: dict[str, Any],
        model: str,
        stream: bool,
    ) -> None:
        payload = anthropic_payload(body)
        payload["model"] = upstream_model
        payload["stream"] = stream
        url = f"{provider.base_url}/messages"
        headers = self.provider_headers(provider)
        headers["anthropic-version"] = "2023-06-01"
        if provider.api_key:
            headers["x-api-key"] = provider.api_key
        response = upstream_request(url, payload, headers, provider.timeout)

        if not stream:
            data = json.loads(response.read().decode("utf-8"))
            text = "".join(
                str(block.get("text") or "")
                for block in data.get("content") or []
                if block.get("type") == "text"
            )
            usage = data.get("usage") or {}
            self.send_json(
                200,
                {
                    "id": "chatcmpl-reet-proxy",
                    "object": "chat.completion",
                    "created": int(time.time()),
                    "model": model,
                    "choices": [
                        {
                            "index": 0,
                            "message": {"role": "assistant", "content": text},
                            "finish_reason": "stop",
                        }
                    ],
                    "usage": {
                        "prompt_tokens": int(usage.get("input_tokens") or 0),
                        "completion_tokens": int(usage.get("output_tokens") or 0),
                        "total_tokens": int(usage.get("input_tokens") or 0)
                        + int(usage.get("output_tokens") or 0),
                    },
                },
            )
            return

        self.begin_sse()
        try:
            self.write_chunks(translate_anthropic_stream(response, model))
        finally:
            response.close()


def make_server(
    host: str,
    port: int,
    config: ProxyConfig,
) -> ThreadingHTTPServer:
    handler = type(
        "ConfiguredReetProxyHandler",
        (ReetProxyHandler,),
        {
            "config": config,
            "limiter": RateLimiter(config.rate_limit),
            "memory_store": MemoryStore(config.memory_file),
        },
    )
    return ThreadingHTTPServer((host, port), handler)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Reet AI OpenAI-compatible & Termux Terminal API proxy")
    parser.add_argument("--host", default=os.environ.get("REET_PROXY_HOST", "127.0.0.1"))
    parser.add_argument("--port", type=int, default=int(os.environ.get("REET_PROXY_PORT", "8787")))
    parser.add_argument(
        "--config",
        default=os.environ.get("REET_PROXY_CONFIG", os.path.join(os.path.dirname(__file__), "providers.json")),
    )
    parser.add_argument("--token", default=None, help="Override shared bearer token")
    parser.add_argument(
        "--enable-terminal",
        action="store_true",
        help="Enable /v1/terminal/exec and /v1/terminal/info API routes",
    )
    parser.add_argument(
        "--terminal-only",
        action="store_true",
        help="Run local Termux Terminal API without requiring a providers.json file",
    )
    args = parser.parse_args(argv)

    try:
        if args.terminal_only:
            config = ProxyConfig(
                raw={"providers": {}, "terminal_enabled": True},
                token_override=args.token or os.environ.get("REET_CLIENT_TOKEN", ""),
                terminal_enabled_override=True,
                allow_empty_providers=True,
            )
        else:
            with open(args.config, "r", encoding="utf-8") as handle:
                raw_cfg = json.load(handle)
            config = ProxyConfig(
                raw_cfg,
                token_override=args.token,
                terminal_enabled_override=True if args.enable_terminal else None,
            )
    except (OSError, ValueError, json.JSONDecodeError) as error:
        print(f"Could not load config: {error}", file=sys.stderr)
        return 2
    if config.terminal_enabled and not config.client_token:
        print(
            "ERROR: Termux Terminal API requires a bearer token. Set --token, "
            "REET_CLIENT_TOKEN or client_token in providers.json.",
            file=sys.stderr,
        )
        return 2
    if not config.client_token:
        print(
            "WARNING: no client token configured. Anyone who can reach this port can spend "
            "your provider credits. Set client_token / REET_CLIENT_TOKEN.",
            file=sys.stderr,
        )

    server = make_server(args.host, args.port, config)
    print(
        f"Reet AI proxy listening on http://{args.host}:{args.port} "
        f"with {len(config.providers)} provider(s)",
        file=sys.stderr,
    )
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nStopping.", file=sys.stderr)
    finally:
        server.server_close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
