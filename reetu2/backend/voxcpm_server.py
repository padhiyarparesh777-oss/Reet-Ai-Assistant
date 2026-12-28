#!/usr/bin/env python3
"""OpenBMB/VoxCPM streaming HTTP/WAV TTS server for REET AI & JARVIS AI.

Wraps `voxcpm.VoxCPM` (https://github.com/OpenBMB/VoxCPM) using pure Python stdlib
HTTP + optional `voxcpm` model inference:

  - GET  /health          -> readiness, model id, sample_rate (48000 for VoxCPM2), voices
  - POST /v1/tts/stream   -> real-time chunked PCM16 stream:
                             8-byte header ("VCPM" + uint32 LE sample_rate) + raw LE int16 PCM chunks
  - POST /v1/tts          -> complete RIFF/WAV PCM16 response (compatible with OpenAI /v1/audio/speech)

Supports both VoxCPM2 Voice Design (`control_instruction`) and optional per-personality
reference audio cloning (`--reet-ref-wav` / `--jarvis-ref-wav`).
"""

from __future__ import annotations

import argparse
import hmac
import io
import json
import os
import re
import struct
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Any, Callable, Iterable, Optional

MAX_BODY_BYTES = 256 * 1024
STREAM_MAGIC = b"VCPM"

DEFAULT_PRESETS: dict[str, dict[str, str]] = {
    "reet_warm": {
        "agent": "REET",
        "gender": "female",
        "control": "A young warm gentle friendly Indian woman speaking naturally with soft caring emotional expression and clear diction",
    },
    "reet_sweet": {
        "agent": "REET",
        "gender": "female",
        "control": "A bright cheerful sweet young woman with playful affectionate energy and natural conversational flow",
    },
    "reet_calm": {
        "agent": "REET",
        "gender": "female",
        "control": "A soft calm gentle young woman speaking smoothly in a soothing intimate companion tone",
    },
    "jarvis_tactical": {
        "agent": "JARVIS",
        "gender": "male",
        "control": "A mature calm deep confident male AI assistant with composed analytical authority and crisp articulation",
    },
    "jarvis_deep": {
        "agent": "JARVIS",
        "gender": "male",
        "control": "A deep resonant authoritative male AI operating system voice speaking with steady deliberate clarity",
    },
    "jarvis_analytic": {
        "agent": "JARVIS",
        "gender": "male",
        "control": "A poised intelligent adult male assistant with balanced mid-deep timbre and precise professional delivery",
    },
}

_PAREN_RE = re.compile(r"[()（）]")


def clean_control_instruction(raw: str) -> str:
    return _PAREN_RE.sub("", str(raw or "")).strip()


def clean_target_text(raw: str) -> str:
    cleaned = _PAREN_RE.sub("", str(raw or ""))
    return re.sub(r"\s+", " ", cleaned).strip()


def resolve_voice_config(payload: dict[str, Any]) -> tuple[str, str]:
    """Enforces strict female-only voices for REET AI and male-only voices for JARVIS AI."""
    agent_raw = str(payload.get("agent") or "").strip().upper()
    voice_raw = str(payload.get("voice") or "").strip().lower()
    is_jarvis = agent_raw == "JARVIS" or (agent_raw != "REET" and voice_raw.startswith("jarvis"))

    default_id = "jarvis_tactical" if is_jarvis else "reet_warm"
    expected_gender = "male" if is_jarvis else "female"

    preset = DEFAULT_PRESETS.get(voice_raw)
    if preset and preset["gender"] == expected_gender:
        resolved_voice = voice_raw
        control = preset["control"]
    else:
        resolved_voice = default_id
        control = DEFAULT_PRESETS[default_id]["control"]

    custom_control = clean_control_instruction(str(payload.get("control_instruction") or ""))
    if custom_control:
        control = custom_control
    return resolved_voice, control


def build_voice_prompt(text: str, control_instruction: str) -> str:
    """Formats VoxCPM2 Voice Design input prompt: `(control_instruction)target_text`."""
    safe_text = clean_target_text(text)
    if not safe_text:
        raise ValueError("text must be non-empty")
    safe_control = clean_control_instruction(control_instruction)
    return f"({safe_control}){safe_text}" if safe_control else safe_text


def floats_to_pcm16_bytes(samples: Iterable[float]) -> bytes:
    """Converts [-1.0, 1.0] mono floats to little-endian 16-bit PCM bytes without external deps."""
    buf = io.BytesIO()
    for s in samples:
        v = float(s)
        if v < -1.0:
            v = -1.0
        elif v > 1.0:
            v = 1.0
        buf.write(struct.pack("<h", int(round(v * 32767.0))))
    return buf.getvalue()


def encode_wav_pcm16(pcm_bytes: bytes, sample_rate: int) -> bytes:
    data_len = len(pcm_bytes)
    riff_size = 36 + data_len
    header = struct.pack(
        "<4sI4s4sIHHIIHH4sI",
        b"RIFF",
        riff_size,
        b"WAVE",
        b"fmt ",
        16,
        1,  # PCM
        1,  # Mono
        sample_rate,
        sample_rate * 2,
        2,
        16,
        b"data",
        data_len,
    )
    return header + pcm_bytes


class VoxCpmEngineWrapper:
    """Thin adapter around real `voxcpm.VoxCPM` keeping the model warm and serialized safely."""

    def __init__(
        self,
        model_id: str = "openbmb/VoxCPM2",
        enable_denoiser: bool = False,
        optimize: bool = True,
        device: Optional[str] = None,
        reet_ref_wav: Optional[str] = None,
        reet_ref_text: Optional[str] = None,
        jarvis_ref_wav: Optional[str] = None,
        jarvis_ref_text: Optional[str] = None,
    ):
        from voxcpm import VoxCPM  # imported only when starting real inference server

        self.model_id = model_id
        self.model = VoxCPM.from_pretrained(
            hf_model_id=model_id,
            load_denoiser=enable_denoiser,
            optimize=optimize,
            device=device,
        )
        self.sample_rate = int(getattr(self.model.tts_model, "sample_rate", 48_000))
        self.refs = {
            "REET": (reet_ref_wav, reet_ref_text),
            "JARVIS": (jarvis_ref_wav, jarvis_ref_text),
        }
        self._lock = threading.Lock()

    def stream_chunks(
        self,
        *,
        text: str,
        agent: str,
        control_instruction: str,
        cfg_value: float = 2.0,
        inference_timesteps: int = 10,
        normalize: bool = False,
        denoise: bool = False,
        seed: Optional[int] = None,
    ) -> Iterable[bytes]:
        ref_wav, ref_text = self.refs.get(agent, (None, None))
        has_ref = bool(ref_wav and os.path.isfile(ref_wav))
        final_text = clean_target_text(text) if has_ref else build_voice_prompt(text, control_instruction)

        kwargs: dict[str, Any] = dict(
            text=final_text,
            cfg_value=float(cfg_value),
            inference_timesteps=int(inference_timesteps),
            normalize=bool(normalize),
            denoise=bool(denoise),
            seed=seed,
        )
        if has_ref:
            kwargs["reference_wav_path"] = ref_wav
            if ref_text:
                kwargs["prompt_wav_path"] = ref_wav
                kwargs["prompt_text"] = ref_text

        with self._lock:
            gen = self.model.generate_streaming(**kwargs)
            try:
                for chunk in gen:
                    arr = chunk
                    if hasattr(arr, "tolist") and hasattr(arr, "clip"):
                        import numpy as np  # local fast path when running real VoxCPM
                        pcm = (np.clip(arr, -1.0, 1.0) * 32767.0).astype("<i2").tobytes()
                    else:
                        pcm = floats_to_pcm16_bytes(arr)
                    if pcm:
                        yield pcm
            finally:
                if hasattr(gen, "close"):
                    gen.close()


class VoxCpmServerState:
    def __init__(
        self,
        *,
        model_id: str,
        sample_rate: int,
        stream_fn: Callable[[dict[str, Any]], Iterable[bytes]],
        api_token: str = "",
    ):
        self.model_id = model_id
        self.sample_rate = sample_rate
        self.stream_fn = stream_fn
        self.api_token = api_token.strip()
        self.started_at = time.time()


def make_handler(state: VoxCpmServerState):
    class VoxCpmHandler(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def log_message(self, fmt: str, *args) -> None:
            sys.stderr.write("[voxcpm] " + (fmt % args) + "\n")

        def _authorized(self) -> bool:
            if not state.api_token:
                return True
            auth = self.headers.get("Authorization", "")
            if not auth.startswith("Bearer "):
                return False
            token = auth[7:].strip()
            return hmac.compare_digest(token, state.api_token)

        def _send_json(self, code: int, obj: Any) -> None:
            raw = json.dumps(obj, ensure_ascii=False).encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(raw)))
            self.send_header("Connection", "close")
            self.end_headers()
            self.wfile.write(raw)
            self.close_connection = True

        def _read_json(self) -> dict[str, Any]:
            raw_len = int(self.headers.get("Content-Length") or "0")
            if raw_len <= 0 or raw_len > MAX_BODY_BYTES:
                raise ValueError("Invalid Content-Length")
            raw = self.rfile.read(raw_len)
            data = json.loads(raw.decode("utf-8"))
            if not isinstance(data, dict):
                raise ValueError("JSON body must be an object")
            return data

        def do_GET(self) -> None:  # noqa: N802
            if not self._authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            if self.path.split("?")[0] == "/health":
                self._send_json(
                    200,
                    {
                        "ok": True,
                        "engine": "OpenBMB/VoxCPM",
                        "model": state.model_id,
                        "sample_rate": state.sample_rate,
                        "streaming": True,
                        "ready": True,
                        "uptime_seconds": int(time.time() - state.started_at),
                        "voices": list(DEFAULT_PRESETS.keys()),
                    },
                )
                return
            self._send_json(404, {"error": f"Unknown endpoint {self.path}"})

        def do_POST(self) -> None:  # noqa: N802
            if not self._authorized():
                self._send_json(401, {"error": "Unauthorized"})
                return
            path = self.path.split("?")[0]
            try:
                body = self._read_json()
                text = body.get("text") or body.get("input") or ""
                if not isinstance(text, str) or not text.strip():
                    raise ValueError("Missing text")
            except Exception as exc:
                self._send_json(400, {"error": str(exc)})
                return

            voice_id, control = resolve_voice_config(body)
            agent = DEFAULT_PRESETS[voice_id]["agent"]
            req = {
                "text": text,
                "agent": agent,
                "voice": voice_id,
                "control_instruction": control,
                "cfg_value": float(body.get("cfg_value", 2.0)),
                "inference_timesteps": int(body.get("inference_timesteps", 10)),
                "normalize": bool(body.get("normalize", False)),
                "denoise": bool(body.get("denoise", False)),
                "seed": body.get("seed"),
            }

            if path == "/v1/tts/stream":
                self._handle_stream(req, voice_id)
            elif path in ("/v1/tts", "/v1/audio/speech"):
                self._handle_wav(req, voice_id)
            else:
                self._send_json(404, {"error": f"Unknown endpoint {self.path}"})

        def _handle_stream(self, req: dict[str, Any], voice_id: str) -> None:
            self.send_response(200)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Transfer-Encoding", "chunked")
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-VoxCPM-Sample-Rate", str(state.sample_rate))
            self.send_header("X-VoxCPM-Voice", voice_id)
            self.send_header("Connection", "close")
            self.end_headers()
            self.close_connection = True

            def write_chunk(data: bytes) -> None:
                if not data:
                    return
                self.wfile.write(f"{len(data):x}\r\n".encode("ascii"))
                self.wfile.write(data)
                self.wfile.write(b"\r\n")
                self.wfile.flush()

            try:
                header = STREAM_MAGIC + struct.pack("<I", state.sample_rate)
                write_chunk(header)
                for pcm in state.stream_fn(req):
                    write_chunk(pcm)
                self.wfile.write(b"0\r\n\r\n")
                self.wfile.flush()
            except (BrokenPipeError, ConnectionResetError):
                pass
            except Exception as exc:
                sys.stderr.write(f"[voxcpm] stream error: {exc}\n")

        def _handle_wav(self, req: dict[str, Any], voice_id: str) -> None:
            try:
                chunks = list(state.stream_fn(req))
                wav = encode_wav_pcm16(b"".join(chunks), state.sample_rate)
                self.send_response(200)
                self.send_header("Content-Type", "audio/wav")
                self.send_header("Content-Length", str(len(wav)))
                self.send_header("X-VoxCPM-Sample-Rate", str(state.sample_rate))
                self.send_header("X-VoxCPM-Voice", voice_id)
                self.send_header("Connection", "close")
                self.end_headers()
                self.wfile.write(wav)
                self.close_connection = True
            except Exception as exc:
                self._send_json(500, {"error": str(exc)})

    return VoxCpmHandler


def main() -> None:
    parser = argparse.ArgumentParser(description="OpenBMB/VoxCPM streaming TTS server for REET AI")
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=int(os.environ.get("PORT", "8040")))
    parser.add_argument("--model", default=os.environ.get("VOXCPM_MODEL_ID", "openbmb/VoxCPM2"))
    parser.add_argument("--token", default=os.environ.get("VOXCPM_API_TOKEN", ""))
    parser.add_argument("--device", default=os.environ.get("VOXCPM_DEVICE") or None)
    parser.add_argument("--enable-denoiser", action="store_true")
    parser.add_argument("--no-optimize", action="store_true")
    parser.add_argument("--reet-ref-wav", default=os.environ.get("REET_REF_WAV"))
    parser.add_argument("--reet-ref-text", default=os.environ.get("REET_REF_TEXT"))
    parser.add_argument("--jarvis-ref-wav", default=os.environ.get("JARVIS_REF_WAV"))
    parser.add_argument("--jarvis-ref-text", default=os.environ.get("JARVIS_REF_TEXT"))
    args = parser.parse_args()

    sys.stderr.write(f"[voxcpm] Loading model {args.model}...\n")
    engine = VoxCpmEngineWrapper(
        model_id=args.model,
        enable_denoiser=args.enable_denoiser,
        optimize=not args.no_optimize,
        device=args.device,
        reet_ref_wav=args.reet_ref_wav,
        reet_ref_text=args.reet_ref_text,
        jarvis_ref_wav=args.jarvis_ref_wav,
        jarvis_ref_text=args.jarvis_ref_text,
    )
    state = VoxCpmServerState(
        model_id=args.model,
        sample_rate=engine.sample_rate,
        stream_fn=lambda req: engine.stream_chunks(**req),
        api_token=args.token,
    )
    server = ThreadingHTTPServer((args.host, args.port), make_handler(state))
    sys.stderr.write(
        f"[voxcpm] Listening on http://{args.host}:{args.port} (sample_rate={engine.sample_rate} Hz)\n",
    )
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
