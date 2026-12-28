#!/usr/bin/env python3
"""Unit tests for the OpenBMB/VoxCPM REET AI server (runs offline with fake chunks)."""

from __future__ import annotations

import json
import struct
import sys
import threading
import unittest
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import voxcpm_server as srv  # noqa: E402


class VoxCpmServerTests(unittest.TestCase):
    def test_voice_prompt_and_personality_isolation(self) -> None:
        voice_reet, ctrl_reet = srv.resolve_voice_config({"agent": "REET", "voice": "jarvis_tactical"})
        self.assertEqual("reet_warm", voice_reet)
        self.assertIn("woman", ctrl_reet.lower())

        voice_jarvis, ctrl_jarvis = srv.resolve_voice_config({"agent": "JARVIS", "voice": "reet_warm"})
        self.assertEqual("jarvis_tactical", voice_jarvis)
        self.assertIn("male", ctrl_jarvis.lower())

        prompt = srv.build_voice_prompt("Hello (world)!", "Warm (gentle) voice")
        self.assertEqual("(Warm gentle voice)Hello world!", prompt)

        with self.assertRaises(ValueError):
            srv.build_voice_prompt("()", "Warm")

    def test_health_stream_wav_and_auth_endpoints(self) -> None:
        recorded: list[dict] = []

        def fake_stream(req: dict):
            recorded.append(req)
            yield srv.floats_to_pcm16_bytes([0.0, 0.5, -0.5, 0.25])
            yield srv.floats_to_pcm16_bytes([-0.25, 0.75])

        state = srv.VoxCpmServerState(
            model_id="openbmb/VoxCPM2",
            sample_rate=48_000,
            stream_fn=fake_stream,
            api_token="secret-vox",
        )
        server = ThreadingHTTPServer(("127.0.0.1", 0), srv.make_handler(state))
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        base = f"http://127.0.0.1:{server.server_address[1]}"
        try:
            # Unauthorized rejected cleanly
            with self.assertRaises(urllib.error.HTTPError) as unauth:
                urllib.request.urlopen(f"{base}/health", timeout=5)
            self.assertEqual(401, unauth.exception.code)

            # /health with bearer token
            req = urllib.request.Request(f"{base}/health", headers={"Authorization": "Bearer secret-vox"})
            with urllib.request.urlopen(req, timeout=5) as resp:
                self.assertEqual(200, resp.status)
                health = json.loads(resp.read().decode("utf-8"))
                self.assertTrue(health["ok"])
                self.assertEqual(48_000, health["sample_rate"])
                self.assertEqual("openbmb/VoxCPM2", health["model"])

            # /v1/tts/stream returns VCPM + LE sample_rate + PCM16 frames
            sreq = urllib.request.Request(
                f"{base}/v1/tts/stream",
                data=json.dumps({"text": "Namaste duniya", "agent": "REET", "voice": "reet_sweet"}).encode("utf-8"),
                headers={
                    "Authorization": "Bearer secret-vox",
                    "Content-Type": "application/json",
                },
                method="POST",
            )
            with urllib.request.urlopen(sreq, timeout=5) as sresp:
                self.assertEqual(200, sresp.status)
                payload = sresp.read()
                self.assertEqual(b"VCPM", payload[:4])
                sr = struct.unpack("<I", payload[4:8])[0]
                self.assertEqual(48_000, sr)
                pcm = payload[8:]
                self.assertEqual(12, len(pcm)) # 6 samples * 2 bytes

            # /v1/tts returns valid RIFF/WAV
            wreq = urllib.request.Request(
                f"{base}/v1/tts",
                data=json.dumps({"text": "Jarvis online", "agent": "JARVIS", "voice": "jarvis_deep"}).encode("utf-8"),
                headers={
                    "Authorization": "Bearer secret-vox",
                    "Content-Type": "application/json",
                },
                method="POST",
            )
            with urllib.request.urlopen(wreq, timeout=5) as wresp:
                self.assertEqual(200, wresp.status)
                wav = wresp.read()
                self.assertEqual(b"RIFF", wav[:4])
                self.assertEqual(b"WAVE", wav[8:12])
                wav_sr = struct.unpack("<I", wav[24:28])[0]
                self.assertEqual(48_000, wav_sr)
                self.assertEqual(12, len(wav) - 44)

            self.assertEqual("REET", recorded[0]["agent"])
            self.assertEqual("reet_sweet", recorded[0]["voice"])
            self.assertEqual("JARVIS", recorded[1]["agent"])
            self.assertEqual("jarvis_deep", recorded[1]["voice"])
        finally:
            server.shutdown()
            server.server_close()


if __name__ == "__main__":
    unittest.main()
