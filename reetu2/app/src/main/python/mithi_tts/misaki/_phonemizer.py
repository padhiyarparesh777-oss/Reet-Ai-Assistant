"""Bridges misaki's EspeakBackend to Android's native libmithi_espeak.so JNI phonemizer."""
import os

_override_fn = None

def set_phonemize_handler(fn):
    global _override_fn
    _override_fn = fn

def _call_native(text, language):
    if _override_fn is not None:
        return _override_fn(text, language)
    from com.reet.reetu2.voice import NativeEspeakG2p
    return NativeEspeakG2p.phonemizeForMisaki(text, language)

class EspeakBackend:
    def __init__(self, language, **kw):
        self.language = language

    def phonemize(self, texts):
        return [str(_call_native(t, self.language)) for t in texts]

class backend:  # noqa: N801
    EspeakBackend = EspeakBackend
