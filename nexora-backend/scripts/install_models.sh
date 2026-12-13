#!/usr/bin/env bash
set -euo pipefail

CACHE_DIR="${NEXORA_MODEL_CACHE_DIR:-./models_cache}"
mkdir -p "$CACHE_DIR"

python3 - <<'PY'
import os
from app.hardware_detector import detect_hardware
from huggingface_hub import snapshot_download

hw = detect_hardware()
print("Detected Hardware:", hw["gpu_name"], "VRAM:", hw["vram_total_gb"], "GB")

cache_dir = os.getenv("NEXORA_MODEL_CACHE_DIR", "./models_cache")
token = os.getenv("HF_TOKEN") or None

# Always pre-download lightweight Swahili & English TTS
for tts_repo in ["facebook/mms-tts-swh", "facebook/mms-tts-eng"]:
    print(f"Downloading {tts_repo}...")
    snapshot_download(repo_id=tts_repo, cache_dir=cache_dir, token=token)

# Download compatible image & video models based on detected VRAM
for model in hw["models"]:
    if model["category"] in ("image", "video") and model["compatible"]:
        print(f"Downloading compatible model {model['model_key']} ({model['repo_id']})...")
        snapshot_download(repo_id=model["repo_id"], cache_dir=cache_dir, token=token)
PY
