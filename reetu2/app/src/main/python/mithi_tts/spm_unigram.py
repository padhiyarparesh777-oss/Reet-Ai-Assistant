"""SentencePiece unigram tokenizer in pure Python (no protobuf, no numpy), for indic-bert in the browser.

Reads spiece.model directly: pieces + scores, and the normaliser's precompiled character map (a darts-clone double
array over UTF-8 bytes, as SentencePiece's nmt_nfkc). encode(text) returns the same ids as
sentencepiece.SentencePieceProcessor.encode(text).
"""
import struct

UNK_PENALTY = 10.0
_F = struct.Struct("<f")


def f32(x):
    """round to float32: SentencePiece adds path scores in 32-bit floats (decides ties)."""
    return _F.unpack(_F.pack(x))[0]


def _varint(b, i):
    x = s = 0
    while True:
        c = b[i]
        i += 1
        x |= (c & 0x7F) << s
        if c < 0x80:
            return x, i
        s += 7


def _fields(b):
    """protobuf message bytes -> list of (field number, wire type, value)."""
    i, n, out = 0, len(b), []
    while i < n:
        key, i = _varint(b, i)
        f, wt = key >> 3, key & 7
        if wt == 0:
            v, i = _varint(b, i)
        elif wt == 1:
            v, i = b[i:i + 8], i + 8
        elif wt == 2:
            ln, i = _varint(b, i)
            v, i = b[i:i + ln], i + ln
        elif wt == 5:
            v, i = b[i:i + 4], i + 4
        else:
            raise ValueError(f"wire type {wt}")
        out.append((f, wt, v))
    return out


class SentencePieceUnigram:
    def __init__(self, model_bytes):
        self.pieces, self.scores, self.types = [], [], []
        norm = {}
        trainer = {}
        for f, wt, v in _fields(model_bytes):
            if f == 1:                                    # SentencePiece {1 piece, 2 score, 3 type}
                p, s, t = "", 0.0, 1
                for f2, _, v2 in _fields(v):
                    if f2 == 1:
                        p = bytes(v2).decode("utf-8")
                    elif f2 == 2:
                        s = _F.unpack(v2)[0]
                    elif f2 == 3:
                        t = v2
                self.pieces.append(p)
                self.scores.append(s)
                self.types.append(t)
            elif f == 2:
                trainer = {f2: v2 for f2, _, v2 in _fields(v)}
            elif f == 3:
                norm = {f2: v2 for f2, _, v2 in _fields(v)}
        self.unk_id = trainer.get(40, 0)                  # trainer_spec.unk_id (default 0)
        self.add_dummy_prefix = bool(norm.get(3, 1))
        self.remove_extra_ws = bool(norm.get(4, 1))
        self.escape_ws = bool(norm.get(5, 1))
        cm = bytes(norm.get(2, b""))
        if cm:
            tsize = struct.unpack("<I", cm[:4])[0]
            self.trie = struct.unpack(f"<{tsize // 4}I", cm[4:4 + tsize])
            self.blob = cm[4 + tsize:]
        else:
            self.trie, self.blob = None, b""
        # vocabulary for the Viterbi: normal (1) and user-defined (4) pieces
        self.vocab = {}
        self.max_len = 1
        for i, (p, t) in enumerate(zip(self.pieces, self.types)):
            if t in (1, 4) and p not in self.vocab:
                self.vocab[p] = i
                self.max_len = max(self.max_len, len(p))
        self.min_score = min(s for s, t in zip(self.scores, self.types) if t == 1)
        self.unk_score = f32(self.min_score - UNK_PENALTY)

    # ------------------------------------------------------------------ normaliser
    def _prefix(self, b, i):
        """Longest match of the char map at byte i of b -> (replacement bytes, bytes consumed), or None."""
        a = self.trie
        pos = 0
        u = a[0]
        pos ^= (u >> 10) << ((u & (1 << 9)) >> 6)
        best = None
        for k in range(i, len(b)):
            c = b[k]
            pos ^= c
            if pos >= len(a):
                break
            u = a[pos]
            if (u & ((1 << 31) | 0xFF)) != c:
                break
            pos ^= (u >> 10) << ((u & (1 << 9)) >> 6)
            if (u >> 8) & 1:
                best = (a[pos] & ((1 << 31) - 1), k + 1 - i)
        if best is None:
            return None
        off, n = best
        end = self.blob.index(b"\0", off)
        return self.blob[off:end], n

    @staticmethod
    def _char_len(c):
        return 1 if c < 0x80 else 2 if c >> 5 == 6 else 3 if c >> 4 == 14 else 4 if c >> 3 == 30 else 1

    def normalize(self, text):
        b = text.encode("utf-8")
        i, n = 0, len(b)
        if self.remove_extra_ws:
            while i < n and b[i] == 0x20:
                i += 1
        out = []
        if self.add_dummy_prefix and i < n:
            out.append("▁" if self.escape_ws else " ")
        prev_space = self.add_dummy_prefix
        while i < n:
            r = self._prefix(b, i) if self.trie else None
            if r is None:
                ln = self._char_len(b[i])
                piece = b[i:i + ln].decode("utf-8", errors="replace")
                i += ln
            else:
                piece = r[0].decode("utf-8")
                i += r[1]
            for ch in piece:
                if ch == " ":
                    if self.remove_extra_ws and prev_space:
                        continue
                    prev_space = True
                    out.append("▁" if self.escape_ws else " ")
                else:
                    prev_space = False
                    out.append(ch)
        if self.remove_extra_ws:
            sp = "▁" if self.escape_ws else " "
            while out and out[-1] == sp:
                out.pop()
        return "".join(out)

    # ------------------------------------------------------------------ Viterbi
    def encode(self, text):
        s = self.normalize(text)
        n = len(s)
        if not n:
            return []
        best = [float("-inf")] * (n + 1)
        back = [None] * (n + 1)                    # (start, id)
        best[0] = 0.0
        vocab, scores, L = self.vocab, self.scores, self.max_len
        for i in range(n):
            if best[i] == float("-inf"):
                continue
            base = best[i]
            single = False
            for l in range(1, min(L, n - i) + 1):
                pid = vocab.get(s[i:i + l])
                if pid is None:
                    continue
                if l == 1:
                    single = True
                sc = f32(base + scores[pid])
                if sc > best[i + l]:
                    best[i + l], back[i + l] = sc, (i, pid)
            if not single:
                sc = f32(base + self.unk_score)
                if sc > best[i + 1]:
                    best[i + 1], back[i + 1] = sc, (i, self.unk_id)
        ids = []
        j = n
        while j > 0:
            i, pid = back[j]
            ids.append(pid)
            j = i
        ids.reverse()
        out = []                                    # consecutive unknowns are one <unk>
        for pid in ids:
            if pid == self.unk_id and out and out[-1] == self.unk_id:
                continue
            out.append(pid)
        return out


def load_npy_int(data):
    """.npy bytes of a 1-d little-endian int array -> list of ints."""
    assert data[:6] == b"\x93NUMPY"
    hl = struct.unpack("<H", data[8:10])[0] if data[6] == 1 else struct.unpack("<I", data[8:12])[0]
    start = (10 if data[6] == 1 else 12) + hl
    header = data[start - hl:start].decode("latin1")
    code = header.split("'descr':")[1].split("'")[1]
    fmt = {"<i8": "q", "<i4": "i", "<u2": "H", "<i2": "h"}[code]
    n = (len(data) - start) // struct.calcsize(fmt)
    return list(struct.unpack(f"<{n}{fmt}", data[start:start + n * struct.calcsize(fmt)]))
