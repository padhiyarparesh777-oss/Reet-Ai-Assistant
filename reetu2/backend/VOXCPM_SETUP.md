# OpenBMB/VoxCPM Setup for REET AI (Free GPU / Colab / Private Space)

REET AI connects directly to **OpenBMB/VoxCPM (`VoxCPM2`)** via `reetu2/backend/voxcpm_server.py` (streaming 48 kHz PCM) or any private Hugging Face Space cloning `OpenBMB/VoxCPM-Demo`.

## Option 1: Free Google Colab (T4 GPU — Zero Paid Subscription)

Run these commands inside a Google Colab notebook with **Runtime → Change runtime type → T4 GPU**:

```bash
!git clone https://github.com/OpenBMB/VoxCPM.git
!pip install -q -e ./VoxCPM
!wget -q https://raw.githubusercontent.com/padhiyarparesh777-oss/Reet-Ai-Assistant/reetu2-build/reetu2/backend/voxcpm_server.py

# Install Cloudflare Quick Tunnel to expose a free HTTPS URL for your phone
!wget -q https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64 -O /usr/local/bin/cloudflared && chmod +x /usr/local/bin/cloudflared

import subprocess, time, re
server = subprocess.Popen(["python3", "voxcpm_server.py", "--port", "8040", "--model", "openbmb/VoxCPM2"])
tunnel = subprocess.Popen(["cloudflared", "tunnel", "--url", "http://127.0.0.1:8040"], stderr=subprocess.PIPE, text=True)
for line in tunnel.stderr:
    m = re.search(r"https://[a-z0-9-]+\.trycloudflare\.com", line)
    if m:
        print("PASTE THIS URL IN REET AI -> Settings -> Voice & speech:", m.group(0))
        break
```

## Option 2: Local PC / Linux GPU Server

```bash
git clone https://github.com/OpenBMB/VoxCPM.git
cd VoxCPM && pip install -e .
python3 /path/to/reetu2/backend/voxcpm_server.py --host 0.0.0.0 --port 8040 --token your-secret
```

Optional custom voice cloning reference WAV files for each personality:
```bash
python3 voxcpm_server.py \
  --reet-ref-wav /path/to/reet_female_sample.wav --reet-ref-text "Namaste, main Reet hoon." \
  --jarvis-ref-wav /path/to/jarvis_male_sample.wav --jarvis-ref-text "Jarvis online."
```

## Option 3: Private Hugging Face Space

Duplicate `OpenBMB/VoxCPM-Demo` to your own Hugging Face Space and paste `https://<your-username>-<space-name>.hf.space` into **Settings → Voice & speech → VoxCPM Server URL**. REET AI automatically detects `.hf.space` Gradio endpoints and calls `/gradio_api/call/generate`.
