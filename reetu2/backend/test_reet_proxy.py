#!/usr/bin/env python3
"""Tests for the Reet AI OpenAI-compatible proxy.

Runs with the standard library only:

    cd reetu2/backend
    python3 -m unittest -v test_reet_proxy

A local fake upstream is used, so no real provider keys or network access are
required.
"""

from __future__ import annotations

import json
import os
import sys
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import reet_proxy as proxy  # noqa: E402


# ---------------------------------------------------------------------------
# Fake upstream provider
# ---------------------------------------------------------------------------

class FakeUpstreamHandler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    received: list[dict] = []

    def log_message(self, fmt: str, *args) -> None:  # silence test output
        pass

    def _read_json(self) -> dict:
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length) if length else b"{}"
        body = json.loads(raw.decode("utf-8"))
        type(self).received.append(
            {
                "path": self.path,
                "headers": {key.lower(): value for key, value in self.headers.items()},
                "body": body,
            }
        )
        return body

    def _start_sse(self) -> None:
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Connection", "close")
        self.end_headers()
        self.close_connection = True

    def _write(self, text: str) -> None:
        self.wfile.write(text.encode("utf-8"))
        self.wfile.flush()

    def do_POST(self) -> None:  # noqa: N802
        body = self._read_json()

        if self.path.startswith("/v1/chat/completions") or self.path == "/openai":
            if not body.get("stream"):
                data = {
                    "id": "fake-openai",
                    "object": "chat.completion",
                    "choices": [
                        {
                            "index": 0,
                            "message": {"role": "assistant", "content": "Non-stream hello"},
                            "finish_reason": "stop",
                        }
                    ],
                    "usage": {"prompt_tokens": 3, "completion_tokens": 4, "total_tokens": 7},
                }
                raw = json.dumps(data).encode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(raw)))
                self.end_headers()
                self.wfile.write(raw)
                return
            self._start_sse()
            self._write('data: {"choices":[{"delta":{"content":"Hello "}}]}\n\n')
            self._write('data: {"choices":[{"delta":{"content":"from fake"},"finish_reason":"stop"}]}\n\n')
            self._write("data: [DONE]\n\n")
            return

        if "streamGenerateContent" in self.path:
            self._start_sse()
            self._write(
                "data: " + json.dumps(
                    {
                        "candidates": [
                            {"content": {"parts": [{"text": "Hi "}]}, "finishReason": "STOP"}
                        ],
                        "usageMetadata": {"promptTokenCount": 5, "candidatesTokenCount": 2},
                    }
                ) + "\n\n"
            )
            self._write(
                "data: " + json.dumps(
                    {"candidates": [{"content": {"parts": [{"text": "there"}]}}]}
                ) + "\n\n"
            )
            return

        if self.path.endswith("/messages"):
            self._start_sse()
            self._write(
                "event: message_start\n"
                'data: {"type":"message_start","message":{"usage":{"input_tokens":5}}}\n\n'
            )
            self._write(
                "event: content_block_delta\n"
                'data: {"type":"content_block_delta","delta":{"text":"Claude says hi"}}\n\n'
            )
            self._write(
                "event: message_delta\n"
                'data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},'
                '"usage":{"output_tokens":3}}\n\n'
            )
            self._write("event: message_stop\ndata: {\"type\":\"message_stop\"}\n\n")
            return

        self.send_response(404)
        self.send_header("Content-Length", "0")
        self.end_headers()


class FakeUpstream:
    def __init__(self) -> None:
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), FakeUpstreamHandler)
        self.port = self.server.server_address[1]
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)

    def __enter__(self) -> "FakeUpstream":
        self.thread.start()
        return self

    def __exit__(self, *exc: object) -> None:
        self.server.shutdown()
        self.server.server_close()


# ---------------------------------------------------------------------------
# Proxy test harness
# ---------------------------------------------------------------------------

def make_config(
    upstream_port: int,
    *,
    token: str = "",
    rate_limit: int = 60,
    memory_file: str = "",
) -> proxy.ProxyConfig:
    if not memory_file:
        fd, memory_file = tempfile.mkstemp(prefix="reet_mem_test_", suffix=".json")
        os.close(fd)
        os.unlink(memory_file)
    return proxy.ProxyConfig(
        {
            "client_token": token,
            "rate_limit_per_minute": rate_limit,
            "memory_file": memory_file,
            "providers": {
                "openai-main": {
                    "type": "openai",
                    "base_url": f"http://127.0.0.1:{upstream_port}/v1",
                    "api_key": "sk-test",
                    "model_map": {"gpt-test": "gpt-upstream"},
                },
                "gemini-main": {
                    "type": "gemini",
                    "base_url": f"http://127.0.0.1:{upstream_port}/gemini",
                    "api_key": "gem-test",
                },
                "claude-main": {
                    "type": "anthropic",
                    "base_url": f"http://127.0.0.1:{upstream_port}/anthropic",
                    "api_key": "ant-test",
                },
                "groq-main": {
                    "type": "groq",
                    "base_url": f"http://127.0.0.1:{upstream_port}/v1",
                    "api_key": "gsk-test",
                    "default_model": "llama-3.3-70b-versatile",
                },
                "free-main": {
                    "type": "free",
                    "base_url": f"http://127.0.0.1:{upstream_port}/openai",
                    "default_model": "openai-fast",
                },
            },
        }
    )


class ProxyHarness:
    def __init__(self, config: proxy.ProxyConfig) -> None:
        self.server = proxy.make_server("127.0.0.1", 0, config)
        self.port = self.server.server_address[1]
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)

    def start(self) -> "ProxyHarness":
        self.thread.start()
        return self

    def stop(self) -> None:
        self.server.shutdown()
        self.server.server_close()

    def url(self, path: str) -> str:
        return f"http://127.0.0.1:{self.port}{path}"

    def post(
        self,
        body: dict,
        *,
        provider: str = "",
        token: str = "",
        timeout: float = 10,
    ) -> tuple[int, str]:
        return self.request("POST", "/v1/chat/completions", body, provider=provider, token=token, timeout=timeout)

    def request(
        self,
        method: str,
        path: str,
        body: dict | None = None,
        *,
        provider: str = "",
        token: str = "",
        timeout: float = 10,
    ) -> tuple[int, str]:
        headers = {"Content-Type": "application/json"}
        if provider:
            headers["X-Reet-Provider"] = provider
        if token:
            headers["Authorization"] = f"Bearer {token}"
        data = json.dumps(body).encode("utf-8") if body is not None else None
        request = urllib.request.Request(
            self.url(path),
            data=data,
            headers=headers,
            method=method,
        )
        try:
            with urllib.request.urlopen(request, timeout=timeout) as response:
                return response.status, response.read().decode("utf-8")
        except urllib.error.HTTPError as error:
            return error.code, error.read().decode("utf-8")


CHAT_BODY = {
    "model": "gpt-test",
    "stream": True,
    "messages": [
        {"role": "system", "content": "Be brief."},
        {"role": "user", "content": "Hello"},
    ],
}


# ---------------------------------------------------------------------------
# Unit tests
# ---------------------------------------------------------------------------

class PayloadTests(unittest.TestCase):
    def test_openai_messages_split_system_prompt(self) -> None:
        system, turns = proxy.openai_to_text_messages(
            [
                {"role": "system", "content": "Rules"},
                {"role": "user", "content": "Hi"},
                {"role": "assistant", "content": "Hello"},
            ]
        )
        self.assertEqual(system, "Rules")
        self.assertEqual(
            turns,
            [
                {"role": "user", "text": "Hi"},
                {"role": "assistant", "text": "Hello"},
            ],
        )

    def test_openai_content_parts_are_joined(self) -> None:
        text = proxy.join_text_parts(
            [
                {"type": "text", "text": "one"},
                {"type": "image_url", "image_url": {"url": "data:..."}},
                {"type": "text", "text": "two"},
            ]
        )
        self.assertEqual(text, "one\ntwo")

    def test_gemini_payload_maps_roles_and_generation(self) -> None:
        payload = proxy.gemini_payload(
            {
                "temperature": 0.2,
                "max_tokens": 50,
                "messages": [
                    {"role": "system", "content": "Sys"},
                    {"role": "user", "content": "Hi"},
                    {"role": "assistant", "content": "Yo"},
                ],
            }
        )
        self.assertEqual(payload["systemInstruction"], {"parts": [{"text": "Sys"}]})
        self.assertEqual(payload["contents"][0], {"role": "user", "parts": [{"text": "Hi"}]})
        self.assertEqual(payload["contents"][1], {"role": "model", "parts": [{"text": "Yo"}]})
        self.assertEqual(payload["generationConfig"], {"temperature": 0.2, "maxOutputTokens": 50})

    def test_anthropic_payload_starts_with_user(self) -> None:
        payload = proxy.anthropic_payload(
            {"messages": [{"role": "assistant", "content": "Yo"}, {"role": "user", "content": "Hi"}]}
        )
        self.assertEqual(payload["messages"][0]["role"], "user")
        self.assertEqual(payload["messages"][1]["role"], "assistant")
        self.assertEqual(payload["model"], "")

    def test_model_map(self) -> None:
        config = make_config(1)
        provider = config.providers["openai-main"]
        self.assertEqual(provider.upstream_model("gpt-test"), "gpt-upstream")
        self.assertEqual(provider.upstream_model("gpt-other"), "gpt-other")

    def test_missing_provider_is_rejected(self) -> None:
        with self.assertRaises(ValueError):
            proxy.ProxyConfig({"providers": {}})


# ---------------------------------------------------------------------------
# HTTP integration tests
# ---------------------------------------------------------------------------

class ProxyHttpTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.upstream = FakeUpstream().__enter__()
        cls.proxy = ProxyHarness(make_config(cls.upstream.port)).start()

    @classmethod
    def tearDownClass(cls) -> None:
        cls.proxy.stop()
        cls.upstream.__exit__(None, None, None)

    def setUp(self) -> None:
        FakeUpstreamHandler.received.clear()

    def test_health(self) -> None:
        with urllib.request.urlopen(self.proxy.url("/health"), timeout=5) as response:
            payload = json.loads(response.read())
        self.assertTrue(payload["ok"])
        self.assertEqual(payload["service"], "reet-ai-proxy")
        self.assertEqual(len(payload["providers"]), 5)

    def test_unknown_route(self) -> None:
        with self.assertRaises(urllib.error.HTTPError) as ctx:
            urllib.request.urlopen(self.proxy.url("/v1/images"), timeout=5)
        self.assertEqual(ctx.exception.code, 404)

    def test_openai_stream(self) -> None:
        status, text = self.proxy.post(CHAT_BODY, provider="openai")
        self.assertEqual(status, 200)
        self.assertIn("Hello ", text)
        self.assertIn("from fake", text)
        self.assertIn("data: [DONE]", text)
        self.assertTrue(FakeUpstreamHandler.received)
        sent = FakeUpstreamHandler.received[-1]
        self.assertEqual(sent["body"]["model"], "gpt-upstream")
        self.assertEqual(sent["headers"].get("authorization"), "Bearer sk-test")

    def test_openai_non_stream(self) -> None:
        body = dict(CHAT_BODY)
        body["stream"] = False
        status, text = self.proxy.post(body, provider="openai")
        self.assertEqual(status, 200)
        payload = json.loads(text)
        self.assertEqual(payload["choices"][0]["message"]["content"], "Non-stream hello")

    def test_groq_stream_passthrough(self) -> None:
        body = {
            "model": "llama-3.3-70b-versatile",
            "stream": True,
            "messages": [{"role": "user", "content": "Hi"}],
        }
        status, text = self.proxy.post(body, provider="GROQ")
        self.assertEqual(status, 200)
        self.assertIn("Hello ", text)
        sent = FakeUpstreamHandler.received[-1]
        self.assertEqual(sent["body"]["model"], "llama-3.3-70b-versatile")
        self.assertEqual(sent["headers"].get("authorization"), "Bearer gsk-test")

    def test_gemini_stream_is_translated(self) -> None:
        body = {
            "model": "gemini-2.5-flash",
            "stream": True,
            "messages": [{"role": "user", "content": "Hi"}],
        }
        status, text = self.proxy.post(body, provider="gemini")
        self.assertEqual(status, 200)
        self.assertIn("Hi ", text)
        self.assertIn("there", text)
        self.assertIn("chat.completion.chunk", text)
        self.assertIn("data: [DONE]", text)
        sent = FakeUpstreamHandler.received[-1]
        self.assertIn("/gemini/models/gemini-2.5-flash:streamGenerateContent", sent["path"])
        self.assertEqual(sent["headers"].get("x-goog-api-key"), "gem-test")

    def test_anthropic_stream_is_translated(self) -> None:
        body = {
            "model": "claude-sonnet-4-5",
            "stream": True,
            "messages": [{"role": "user", "content": "Hi"}],
        }
        status, text = self.proxy.post(body, provider="anthropic")
        self.assertEqual(status, 200)
        self.assertIn("Claude says hi", text)
        self.assertIn("data: [DONE]", text)
        sent = FakeUpstreamHandler.received[-1]
        self.assertEqual(sent["headers"].get("x-api-key"), "ant-test")
        self.assertEqual(sent["body"]["model"], "claude-sonnet-4-5")

    def test_free_openai_direct_endpoint_preserves_path(self) -> None:
        body = {
            "model": "openai-fast",
            "stream": True,
            "messages": [{"role": "user", "content": "Hi"}],
        }
        status, text = self.proxy.post(body, provider="free")
        self.assertEqual(status, 200)
        self.assertIn("Hello ", text)
        self.assertIn("from fake", text)
        sent = FakeUpstreamHandler.received[-1]
        self.assertEqual(sent["path"], "/openai")
        self.assertNotIn("authorization", sent["headers"])
        self.assertEqual(sent["body"]["model"], "openai-fast")

    def test_unknown_provider(self) -> None:
        status, text = self.proxy.post(CHAT_BODY, provider="missing")
        self.assertEqual(status, 404)
        self.assertEqual(json.loads(text)["error"]["type"], "provider_not_found")

    def test_invalid_body(self) -> None:
        status, text = self.proxy.post({"model": "x", "messages": []}, provider="openai")
        self.assertEqual(status, 400)
        self.assertIn("messages", text)

    def test_memories_roundtrip_and_delete(self) -> None:
        status, text = self.proxy.request(
            "POST",
            "/v1/memories",
            {
                "memories": [
                    {
                        "doc_id": "mem_reet_1",
                        "fact": "Reet lives in Vadodara near junction",
                        "category": "reet",
                        "keywords": "reet vadodara junction",
                        "source": "manual",
                        "created_at": 1000,
                        "updated_at": 2000,
                    }
                ]
            },
        )
        self.assertEqual(status, 200)
        self.assertEqual(json.loads(text)["saved"], 1)

        status, text = self.proxy.request("GET", "/v1/memories")
        self.assertEqual(status, 200)
        memories = json.loads(text)["memories"]
        self.assertEqual(len(memories), 1)
        self.assertEqual(memories[0]["doc_id"], "mem_reet_1")

        status, _ = self.proxy.request("DELETE", "/v1/memories/mem_reet_1")
        self.assertEqual(status, 200)
        status, text = self.proxy.request("GET", "/v1/memories")
        self.assertEqual(json.loads(text)["memories"], [])

    def test_terminal_disabled_returns_403(self) -> None:
        status, text = self.proxy.request("GET", "/v1/terminal/info")
        self.assertEqual(status, 403)
        self.assertEqual(json.loads(text)["error"]["type"], "permission_error")

    def test_gemini_payload_preserves_images_and_tools(self) -> None:
        payload = proxy.gemini_payload(
            {
                "messages": [
                    {
                        "role": "user",
                        "content": [
                            {"type": "text", "text": "Inspect this"},
                            {"type": "image_url", "image_url": {"url": "data:image/png;base64,AQID"}},
                        ],
                    }
                ],
                "tools": [
                    {
                        "type": "function",
                        "function": {
                            "name": "open_app",
                            "description": "Open an app",
                            "parameters": {"type": "object", "properties": {"app": {"type": "STRING"}}},
                        },
                    }
                ],
            }
        )
        parts = payload["contents"][0]["parts"]
        self.assertEqual(parts[0]["text"], "Inspect this")
        self.assertEqual(parts[1]["inlineData"]["mimeType"], "image/png")
        self.assertEqual(payload["tools"][0]["functionDeclarations"][0]["name"], "open_app")

    def test_translate_gemini_stream_forwards_upstream_error(self) -> None:
        class _FakeResp:
            def __iter__(self):
                return iter([b'data: {"error": {"message": "Quota exceeded"}}\n', b"\n"])

        out = b"".join(proxy.translate_gemini_stream(_FakeResp(), "gemini-test")).decode("utf-8")
        self.assertIn("Quota exceeded", out)
        self.assertNotIn('"finish_reason": "stop"', out)


class TerminalApiTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        raw = {
            "client_token": "term-secret",
            "terminal_enabled": True,
            "terminal_cwd": os.getcwd(),
            "providers": {},
        }
        cls.config = proxy.ProxyConfig(raw, allow_empty_providers=True)
        cls.proxy = ProxyHarness(cls.config).start()

    @classmethod
    def tearDownClass(cls) -> None:
        cls.proxy.stop()

    def test_terminal_requires_token(self) -> None:
        status, _ = self.proxy.request("GET", "/v1/terminal/info")
        self.assertEqual(status, 401)

    def test_terminal_refuses_root_adb_and_system_tampering(self) -> None:
        for command in (
            "su -c id",
            "sudo ls",
            "adb shell ls",
            "shizuku --help",
            "pm uninstall com.example",
            "cmd package clear com.example",
            "am force-stop com.example",
            "settings put global adb_enabled 0",
            "mount -o remount,rw /system",
            "rm -rf /",
            "reboot",
        ):
            status, text = self.proxy.request(
                "POST",
                "/v1/terminal/exec",
                {"command": command},
                token="term-secret",
            )
            self.assertEqual(status, 403, f"Expected refusal for {command}: {text}")
            self.assertEqual(json.loads(text)["error"]["type"], "permission_error")

    def test_terminal_refuses_cwd_outside_allowed_roots(self) -> None:
        for cwd in ("/", "/etc", os.path.dirname(os.getcwd()) if os.getcwd() == "/" else "/proc"):
            status, text = self.proxy.request(
                "POST",
                "/v1/terminal/exec",
                {"command": "pwd", "cwd": cwd},
                token="term-secret",
            )
            self.assertEqual(status, 403, f"Expected cwd refusal for {cwd}: {text}")
            self.assertEqual(json.loads(text)["error"]["type"], "permission_error")

    def test_terminal_only_requires_non_empty_token(self) -> None:
        from unittest import mock

        with mock.patch.dict(os.environ, {"REET_CLIENT_TOKEN": ""}):
            self.assertEqual(proxy.main(["--terminal-only"]), 2)
            self.assertEqual(proxy.main(["--terminal-only", "--token", ""]), 2)

    def test_terminal_info_and_exec(self) -> None:
        status, info_text = self.proxy.request("GET", "/v1/terminal/info", token="term-secret")
        self.assertEqual(status, 200)
        info = json.loads(info_text)
        self.assertTrue(info["ok"])

        status, exec_text = self.proxy.request(
            "POST",
            "/v1/terminal/exec",
            {"command": "echo hello-reet-termux"},
            token="term-secret",
        )
        self.assertEqual(status, 200)
        res = json.loads(exec_text)
        self.assertTrue(res["ok"])
        self.assertEqual(res["exit_code"], 0)
        self.assertIn("hello-reet-termux", res["stdout"])

        status, err_text = self.proxy.request(
            "POST",
            "/v1/terminal/exec",
            {"command": "exit 7"},
            token="term-secret",
        )
        self.assertEqual(status, 200)
        err_res = json.loads(err_text)
        self.assertFalse(err_res["ok"])
        self.assertEqual(err_res["exit_code"], 7)


class AuthAndLimitTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.upstream = FakeUpstream().__enter__()
        cls.config = make_config(cls.upstream.port, token="secret-token", rate_limit=2)
        cls.proxy = ProxyHarness(cls.config).start()

    @classmethod
    def tearDownClass(cls) -> None:
        cls.proxy.stop()
        cls.upstream.__exit__(None, None, None)

    def test_missing_token(self) -> None:
        status, text = self.proxy.post(CHAT_BODY, provider="openai")
        self.assertEqual(status, 401)
        self.assertEqual(json.loads(text)["error"]["type"], "authentication_error")

    def test_wrong_token(self) -> None:
        status, _ = self.proxy.post(CHAT_BODY, provider="openai", token="nope")
        self.assertEqual(status, 401)

    def test_valid_token_and_rate_limit(self) -> None:
        first, _ = self.proxy.post(CHAT_BODY, provider="openai", token="secret-token")
        second, _ = self.proxy.post(CHAT_BODY, provider="openai", token="secret-token")
        third, text = self.proxy.post(CHAT_BODY, provider="openai", token="secret-token")
        self.assertEqual(first, 200)
        self.assertEqual(second, 200)
        self.assertEqual(third, 429)
        self.assertEqual(json.loads(text)["error"]["type"], "rate_limit_error")


if __name__ == "__main__":
    unittest.main(verbosity=2)
