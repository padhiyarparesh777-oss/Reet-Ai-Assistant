"""spaCy's English tokenizer (en_core_web_sm), in plain Python, for the strings misaki's English G2P receives in Mithi
(runs of Latin letters, apostrophes and spaces). Same algorithm as spacy.Tokenizer.explain; patterns and special cases
exported from spaCy (en_tok.json)."""
import json
import os
import re

_D = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "en_tok.json"), encoding="utf-8"))
_prefix = re.compile(_D["prefix"]).search
_suffix = re.compile(_D["suffix"]).search
_infix = re.compile(_D["infix"]).finditer
_url = re.compile(_D["url"]).match
RULES = _D["rules"]


def _substring_tokens(substring):
    tokens, suffixes = [], []
    while substring:
        if substring in RULES:
            tokens += RULES[substring]
            substring = ""
            continue
        while _prefix(substring) or _suffix(substring):
            if substring in RULES:
                tokens += RULES[substring]
                substring = ""
                break
            m = _prefix(substring)
            if m:
                split = m.end()
                if split == 0:
                    break
                tokens.append(substring[:split])
                substring = substring[split:]
                if substring in RULES:
                    continue
            m = _suffix(substring)
            if m:
                split = m.start()
                if split == len(substring):
                    break
                suffixes.append(substring[split:])
                substring = substring[:split]
        if not substring:
            continue
        if _url(substring):
            tokens.append(substring)
        elif substring in RULES:
            tokens += RULES[substring]
        else:
            ms = list(_infix(substring))
            if ms:
                offset = 0
                for m in ms:
                    if offset == 0 and m.start() == 0:
                        continue
                    if substring[offset:m.start()]:
                        tokens.append(substring[offset:m.start()])
                    if substring[m.start():m.end()]:
                        tokens.append(substring[m.start():m.end()])
                    offset = m.end()
                if substring[offset:]:
                    tokens.append(substring[offset:])
            else:
                tokens.append(substring)
        substring = ""
    return tokens + suffixes[::-1]


def tokenize(text):
    """text -> [(token text, whitespace after it)], as spaCy's Doc (single spaces between words)."""
    out = []
    parts = text.split(" ")
    for i, part in enumerate(parts):
        if not part:                                     # extra space: spaCy keeps it as a whitespace token
            if out and out[-1][1] == " ":
                out.append((" ", ""))
            elif out:
                out[-1] = (out[-1][0], " ")
            continue
        toks = _substring_tokens(part)
        for j, t in enumerate(toks):
            out.append((t, " " if (j == len(toks) - 1 and i < len(parts) - 1) else ""))
    return out
