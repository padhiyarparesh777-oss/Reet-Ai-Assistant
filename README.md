# Reet AI Assistant (`Reet-Ai-Assistant`)

Build, customize and export your own **personal AI assistant** — a native Android app (Gemini / Groq / OpenRouter plus free open-source backends, local SQLite memory, voice, file Q&A, workspace terminal and MCP tools) paired with a free **Google Colab / Kaggle GPU** QLoRA training and GGUF export pipeline. The exported `.gguf` is ready for a separate llama.cpp runner; the in-app GGUF loader is not wired yet.

[![Open In Colab](https://colab.research.google.com/assets/colab-badge.svg)](https://colab.research.google.com/github/padhiyarparesh777-oss/Reet-Ai-Assistant/blob/main/notebooks/train_and_export_gguf.ipynb)

---

## Recommended Architecture (Kyun Yeh Best Hai?)

Training a chat AI completely from scratch requires billions of tokens and expensive GPU clusters. Instead, the practical way to build your own mobile AI is **QLoRA Fine-Tuning + GGUF Quantization**:

1. **Compact Open-Weights Base Model (`Qwen/Qwen2.5-0.5B-Instruct`)**:
   Already understands English, Hindi/Hinglish, coding, and reasoning (Apache-2.0 license, no gated token needed).
2. **QLoRA Fine-Tuning (`data/train.jsonl`)**:
   Teaches the model your custom assistant name, Hinglish/English style, personal FAQs, and behavior in **5–15 minutes** on a free **Google Colab T4 GPU**.
3. **4-Bit Mobile Quantization (`Q4_K_M` `.gguf`)**:
   Compresses the merged model ~4x for phone-class RAM. The exported file can be run by a separate `llama.cpp` runner; Reet's own in-app GGUF inference is **planned, not enabled yet**, so the shipped app uses the configured online/free backends.

### Base Model Size Guide for Phones

| Base Model (`configs/training_config.json`) | `Q4_K_M` GGUF Size | Phone RAM Needed | Best For |
| --- | --- | --- | --- |
| `Qwen/Qwen2.5-0.5B-Instruct` *(default)* | ~400 MB | 4 GB+ RAM | Fastest speed, budget & mid-range phones |
| `Qwen/Qwen2.5-1.5B-Instruct` | ~1.0 GB | 6 GB+ RAM | Smarter answers, better Hinglish & reasoning |
| `Qwen/Qwen2.5-3B-Instruct` | ~2.0 GB | 8 GB+ RAM | Best quality on flagship phones |

> **GitHub vs GPU note:** GitHub hosts your code, dataset, automated validation checks (`.github/workflows/validate-dataset.yml`), and release files — while free GPU training runs on **Google Colab** or **Kaggle** linked to your GitHub repo.

---

## Project Structure

```text
Reet-Ai-Assistant/
├── .github/workflows/validate-dataset.yml  # Auto-checks dataset & tests on GitHub push
├── configs/training_config.json            # Base model, LoRA, training & export config
├── data/train.jsonl                        # Starter Hinglish + English chat dataset
├── notebooks/train_and_export_gguf.ipynb   # One-click Colab/Kaggle train + GGUF export
├── scripts/
│   ├── validate_dataset.py                 # Validates JSONL format, duplicates & split
│   ├── dataset_builder.py                  # Add Q&A pairs via CLI, interactive, or CSV
│   ├── train_lora.py                       # QLoRA trainer + 16-bit safe LoRA merge
│   └── chat_eval.py                        # Compare base vs fine-tuned model replies
├── tests/test_dataset_tools.py             # Unit tests (Python stdlib only)
└── requirements-train.txt                  # GPU dependencies for Colab/Kaggle
```

Additional folders:

```text
backend/                                   # Hands-free phone-control API server (stdlib only)
android-app/app/src/main/java/com/reet/assistant/backend/
                                           # Phone-side backend client + agent loop
```

---

## Step-by-Step Workflow

### 1. Customize Your Dataset Locally (Works Right on Your Phone)

Add your own Q&A examples (aim for **50–200 clean examples** for strong custom behavior):

```bash
# Add one Q&A pair
python3 scripts/dataset_builder.py --add \
  --user "Mera favourite workout routine kya hai?" \
  --assistant "Aap Monday-Wednesday-Friday push/pull/legs aur daily 20-minute walk prefer karte ho."

# Or enter multiple Q&A pairs interactively
python3 scripts/dataset_builder.py --interactive

# Or import from a CSV with columns: user,assistant (and optional system)
python3 scripts/dataset_builder.py --from-csv my_qa.csv
```

Validate your dataset and config anytime (uses Python standard library only):

```bash
python3 scripts/validate_dataset.py
python3 -m unittest discover -s tests -v
```

### 2. Push to GitHub

Create or clone this repository on GitHub (`padhiyarparesh777-oss/Reet-Ai-Assistant`), push your dataset updates, and GitHub Actions will automatically validate `data/train.jsonl` on every commit.

### 3. Train & Export `.gguf` on Google Colab (Free T4 GPU)

1. Open [train_and_export_gguf.ipynb](https://colab.research.google.com/github/padhiyarparesh777-oss/Reet-Ai-Assistant/blob/main/notebooks/train_and_export_gguf.ipynb) directly in Google Colab.
2. Select `Runtime -> Change runtime type -> T4 GPU`.
3. Run the cells top to bottom:
   - Clones `padhiyarparesh777-oss/Reet-Ai-Assistant` & installs `requirements-train.txt`
   - Runs `scripts/train_lora.py` (QLoRA training + clean 16-bit merge)
   - Runs `scripts/chat_eval.py` (Base vs Fine-Tuned comparison)
   - Builds `llama.cpp`, converts to `F16`, and quantizes to `outputs/gguf/reet-ai-assistant-Q4_K_M.gguf`
   - Smoke-tests the final `.gguf` and downloads it.

### 4. Install Reet AI Android App

The `android-app/` folder contains the native **Reet AI** Android app (White Liquid Glass Jetpack Compose UI + Water-Drop Tabs + Gemini AI + SQLite Memory Bank + Voice + File Q&A + JSONL feedback exporter):

1. Download the automatically built APK from [GitHub Releases (`latest-apk`)](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/releases/tag/latest-apk).
2. Install `Reet-AI-debug.apk` on your Android phone (Android 13+).
3. Open **Reet AI** → tap **Get Free Gemini API Key**, paste your key, and tap **Activate Reet AI**.
4. Reet automatically extracts & recalls personal facts into its local SQLite **Memory Bank**, and lets you export `👍` / corrected replies as `.jsonl` for future Colab retraining. In-app `.gguf` inference is not enabled yet; until then replies come from the configured cloud or free open-source backends. **P0 security gates**: API-key paste detection, Shizuku system-action confirmation, workspace tool confirmation prompts, and MCP `tools/call` confirmation badges are active. **Onboarding permissions**: RECORD_AUDIO, CAMERA, POST_NOTIFICATIONS, FOREGROUND_SERVICE, SCHEDULE_EXACT_ALARM, BIND_ACCESSIBILITY_SERVICE — all required for full feature functionality and requested at first use.

### 5. Hands-Free Phone Control (Backend Agent)

Reet can control the phone from voice commands while the app is closed:
wake word → command → the backend plans one action at a time → the phone
executes it through Accessibility (tap, scroll, type, back/home, open app) →
repeat until the task is done, then Reet speaks the result.

1. Start the backend: `python3 backend/run_server.py` (add `REET_LLM_*` env vars for full agent intelligence; without them simple open/scroll/back/type commands still work).
2. In the app: **Settings → Plugins → Built-in Capabilities → Hands-Free Backend Agent**, enter `http://<server-ip>:8787` (or `http://127.0.0.1:8787` if the backend runs on the phone in Termux) plus the token, switch it ON and save.
3. Enable **Reet AI** accessibility + Wake Word, then say *"Reet"* followed by your command.
4. No root or Shizuku needed. Details: [`backend/README.md`](backend/README.md).

### 6. Standalone Reet AI Compose app (`reet-ai/`)

`reet-ai/` is a separate, original Android app (**package `com.reet.ai`**) with a clean blue design system, ChatGPT-inspired navigation, streaming chat, Markdown, attachments, voice, image generation, web-search citations, a local Library, custom assistants, provider proxy support and encrypted API keys. It installs side by side with the older `android-app/` build.

- **Full setup, feature list and troubleshooting:** [`reet-ai/README.md`](reet-ai/README.md)
- **Build:** open the `reet-ai/` folder in Android Studio (JDK 17) or run `gradle assembleDebug` with Android SDK 36.
- **APK from CI:** push to the `reet-ai-build` branch (or run the workflow manually) and download the **`Reet-AI-Compose-APK`** artifact from GitHub Actions.
- **Keys:** no model is bundled. Connect OpenAI, Gemini, Anthropic, an OpenAI-compatible endpoint or the optional stdlib proxy in `reet-ai/backend/`; unconfigured features show a setup message instead of a simulated reply.
