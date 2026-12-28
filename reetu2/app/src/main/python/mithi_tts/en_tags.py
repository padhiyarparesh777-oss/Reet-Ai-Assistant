"""Part-of-speech tags for misaki's English G2P in the browser, where spaCy does not run: the tag spaCy
(en_core_web_sm) gives most often to each word whose pronunciation depends on its tag (en_tags.json, from the English
text Mithi was trained on), a few function words, else NN. Same phonemes as with spaCy for about 98% of inputs."""
import json
import os

FUNC = {"a": "DT", "an": "DT", "the": "DT", "I": "PRP", "in": "IN", "to": "TO", "by": "IN"}
LEX = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "en_tags.json"), encoding="utf-8"))


def tag(words):
    return ["_SP" if w.isspace() else FUNC.get(w) or LEX.get(w) or "NN" for w in words]
