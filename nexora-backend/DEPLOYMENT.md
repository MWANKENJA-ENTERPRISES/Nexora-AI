# NEXORA AI Self-Hosted GPU Inference Backend Deployment Guide
Owner: **NEXORA AI PRESS**

## 1. Hardware Requirements
- **Minimum for Image Generation (SDXL / FLUX.1-schnell quantized):** NVIDIA GPU with >= 8 GB VRAM
- **Minimum for Video Generation (Wan 2.1 1.3B / LTX-Video):** NVIDIA GPU with >= 8–12 GB VRAM (with CPU offload enabled)
- **Recommended for Flagship Video (Wan 2.2 / HunyuanVideo):** NVIDIA GPU with >= 24 GB VRAM (RTX 4090, A10G, L4, A100)
- **Swahili & English TTS (`facebook/mms-tts-swh`, `facebook/mms-tts-eng`):** Runs on GPU or CPU.
- **FFmpeg:** Required for 5s–60s scene stitching, 720p/1080p upscaling, and audio/video synchronization.

> Note: CPU-only servers cannot run practical video diffusion. The `/api/v1/system/hardware` endpoint detects hardware automatically and refuses to simulate fake video outputs on CPU-only hosts.

## 2. Quick Start with Docker Compose (GPU Server)
```bash
cd nexora-backend
cp .env.backend.example .env
# Edit .env and set NEXORA_WORKER_API_KEY
docker compose up --build -d
```

## 3. Manual Python Setup
```bash
cd nexora-backend
cp .env.backend.example .env
./scripts/install_models.sh
./scripts/start.sh
```

## 4. Connect to the NEXORA AI Android App
1. Sign in to the **NEXORA AI** Android app with the Owner Google account (`mrmwankenja@gmail.com`).
2. Open the **Owner Console** tab.
3. Enter your GPU server HTTPS URL (e.g., `https://gpu.nexoraaipress.com`) and optional Worker Bearer Token.
4. Tap **Test GPU Worker** to verify `/health` and `/api/v1/system/hardware` telemetry directly from the Android app.
