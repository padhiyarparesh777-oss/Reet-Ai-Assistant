"""Entry points called by Kotlin MithiFrontendBridge via Chaquopy."""
import os
import threading

_lock = threading.Lock()
_initialized_dir = None

def init(mithi_dir: str) -> bool:
    global _initialized_dir
    with _lock:
        if _initialized_dir == mithi_dir:
            return True
        os.environ["MITHI_EN_DATA_DIR"] = mithi_dir
        from . import web as W
        W.init(mithi_dir)
        _initialized_dir = mithi_dir
        return True

def warmup_english(mithi_dir: str) -> bool:
    init(mithi_dir)
    from . import frontend as fe
    if "en" not in fe._g2p:
        fe._init_g2p("en")
    fe._g2p["en"]("hello")
    return True

def process(mithi_dir: str, text: str, lang: str, limit: int = 400) -> str:
    init(mithi_dir)
    from . import web as W
    return W.process(text, lang, limit)
