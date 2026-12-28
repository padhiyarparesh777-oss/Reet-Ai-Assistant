"""Browser entry point: text -> everything the model needs, per piece (JSON for the JavaScript engine).

    import mithi_tts.web as w
    w.init("/model/indic_encoder")                  # spiece.model + old2new.npy
    w.process("आज मौसम कितना अच्छा है!", "hi", 400)
"""
import json
import re

from . import frontend as fe
from .spm_unigram import SentencePieceUnigram, load_npy_int

CLS, SEP = 2, 3
_sp = None
_old2new = None


def init(encoder_dir):
    global _sp, _old2new
    _sp = SentencePieceUnigram(open(f"{encoder_dir}/spiece.model", "rb").read())
    _old2new = load_npy_int(open(f"{encoder_dir}/old2new.npy", "rb").read())


def preprocess(text):
    """indic-bert's preprocessing (mithi_tts.indic_encoder.preprocess)."""
    import unicodedata
    text = unicodedata.normalize("NFKD", " ".join(text.split()))
    return "".join(c for c in text if not unicodedata.combining(c)).lower()


def piece(text, lang):
    norm, ps = fe.phonemes(text, lang)
    ids = [0, *[fe.VOCAB[c] for c in ps if c in fe.VOCAB], 0]
    words = fe.words_of(text, norm)
    tw, ng = fe.token_words(ids)
    bids, owner = [CLS], [-1]
    for w, word in enumerate(words):
        p = _sp.encode(preprocess(word))
        bids += p
        owner += [w] * len(p)
    bids.append(SEP)
    owner.append(-1)
    return {"text": text, "norm": norm, "ps": ps, "ids": ids, "words": words, "tok_word": tw, "n_groups": ng,
            "bert_ids": [_old2new[i] for i in bids], "owner": owner}


def sentences(text, lang, limit=400):
    """Sentences (। ॥ . ! ?), each split further by split_text if it is still too long. The browser reads text sentence
    by sentence so the first one plays while the next is generated."""
    out = []
    for s in re.split(r"(?<=[.!?।॥])\s+", " ".join(text.split())):
        if s.strip():
            out += fe.split_text(s, lang, limit)
    return out


def process(text, lang, limit=400):
    return json.dumps([piece(p, lang) for p in sentences(text, lang, limit)], ensure_ascii=False)
