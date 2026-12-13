from __future__ import annotations

import os
import shutil
from dataclasses import dataclass, asdict
from typing import Any


@dataclass
class ModelCompatibility:
    model_key: str
    repo_id: str
    category: str
    license_name: str
    min_vram_gb: int
    recommended_vram_gb: int
    supports_quantization: bool
    supports_cpu_offload: bool
    compatible: bool
    recommended_mode: str
    notes: str


MODEL_CATALOG: list[dict[str, Any]] = [
    {
        "model_key": "wan-2.2",
        "repo_id": "Wan-AI/Wan2.2-T2V-A14B-Diffusers",
        "category": "video",
        "license_name": "Apache-2.0",
        "min_vram_gb": 16,
        "recommended_vram_gb": 24,
        "supports_quantization": True,
        "supports_cpu_offload": True,
        "notes": "Flagship cinematic MoE video generation (text & image-to-video).",
    },
    {
        "model_key": "wan-2.1",
        "repo_id": "Wan-AI/Wan2.1-T2V-1.3B-Diffusers",
        "category": "video",
        "license_name": "Apache-2.0",
        "min_vram_gb": 8,
        "recommended_vram_gb": 12,
        "supports_quantization": True,
        "supports_cpu_offload": True,
        "notes": "Lightweight fast open-source video synthesis for 8-12GB GPUs.",
    },
    {
        "model_key": "ltx-video",
        "repo_id": "Lightricks/LTX-Video",
        "category": "video",
        "license_name": "LTX-Video Open License",
        "min_vram_gb": 8,
        "recommended_vram_gb": 16,
        "supports_quantization": True,
        "supports_cpu_offload": True,
        "notes": "Fast real-time DiT video model supporting first/last frame control.",
    },
    {
        "model_key": "hunyuan-video",
        "repo_id": "hunyuanvideo-community/HunyuanVideo",
        "category": "video",
        "license_name": "Tencent Hunyuan Community License",
        "min_vram_gb": 20,
        "recommended_vram_gb": 24,
        "supports_quantization": True,
        "supports_cpu_offload": True,
        "notes": "High-realism human motion and cinematic lighting.",
    },
    {
        "model_key": "cogvideox-2b",
        "repo_id": "THUDM/CogVideoX-2b",
        "category": "video",
        "license_name": "Apache-2.0",
        "min_vram_gb": 10,
        "recommended_vram_gb": 16,
        "supports_quantization": True,
        "supports_cpu_offload": True,
        "notes": "Balanced open-source video diffusion.",
    },
    {
        "model_key": "flux-1-schnell",
        "repo_id": "black-forest-labs/FLUX.1-schnell",
        "category": "image",
        "license_name": "Apache-2.0",
        "min_vram_gb": 8,
        "recommended_vram_gb": 16,
        "supports_quantization": True,
        "supports_cpu_offload": True,
        "notes": "4-step ultra-fast photorealistic & poster image generation.",
    },
    {
        "model_key": "sdxl-base-1.0",
        "repo_id": "stabilityai/stable-diffusion-xl-base-1.0",
        "category": "image",
        "license_name": "CreativeML Open RAIL++-M",
        "min_vram_gb": 6,
        "recommended_vram_gb": 10,
        "supports_quantization": True,
        "supports_cpu_offload": True,
        "notes": "Reliable 1024px image-to-image, portraits, and product photography.",
    },
    {
        "model_key": "mms-tts-swh",
        "repo_id": "facebook/mms-tts-swh",
        "category": "audio",
        "license_name": "CC-BY-NC-4.0",
        "min_vram_gb": 0,
        "recommended_vram_gb": 2,
        "supports_quantization": False,
        "supports_cpu_offload": True,
        "notes": "Open-source Swahili neural TTS (natural East African pronunciation).",
    },
    {
        "model_key": "mms-tts-eng",
        "repo_id": "facebook/mms-tts-eng",
        "category": "audio",
        "license_name": "CC-BY-NC-4.0",
        "min_vram_gb": 0,
        "recommended_vram_gb": 2,
        "supports_quantization": False,
        "supports_cpu_offload": True,
        "notes": "Open-source English neural TTS.",
    },
]


def detect_hardware() -> dict[str, Any]:
    cuda_available = False
    gpu_name = "None (CPU Only)"
    vram_total_gb = 0.0
    vram_free_gb = 0.0
    gpu_count = 0
    mps_available = False
    torch_version = "not_installed"

    try:
        import torch

        torch_version = torch.__version__
        cuda_available = torch.cuda.is_available()
        mps_available = hasattr(torch.backends, "mps") and torch.backends.mps.is_available()
        if cuda_available:
            gpu_count = torch.cuda.device_count()
            gpu_name = torch.cuda.get_device_name(0)
            free_bytes, total_bytes = torch.cuda.mem_get_info(0)
            vram_total_gb = round(total_bytes / (1024**3), 2)
            vram_free_gb = round(free_bytes / (1024**3), 2)
    except Exception:
        pass

    cpu_cores = os.cpu_count() or 1
    ffmpeg_available = shutil.which("ffmpeg") is not None

    compatibility: list[dict[str, Any]] = []
    for entry in MODEL_CATALOG:
        min_vram = entry["min_vram_gb"]
        rec_vram = entry["recommended_vram_gb"]
        if entry["category"] == "audio":
            compatible = True
            mode = "cuda_fp16" if cuda_available else "cpu_fp32"
            reason = "Lightweight neural TTS runs on GPU or CPU."
        elif not cuda_available and not mps_available:
            compatible = False
            mode = "unsupported_cpu_only"
            reason = (
                f"Requires >= {min_vram}GB NVIDIA VRAM for practical inference. "
                "CPU-only video/FLUX inference is impractical and blocked from pretending fast generation."
            )
        elif vram_total_gb >= rec_vram:
            compatible = True
            mode = "cuda_bf16_full"
            reason = "Full VRAM available for native precision."
        elif vram_total_gb >= min_vram and (entry["supports_quantization"] or entry["supports_cpu_offload"]):
            compatible = True
            mode = "cuda_nf4_quantized_cpu_offload"
            reason = f"Compatible using 4-bit/8-bit quantization + sequential CPU offload ({vram_total_gb}GB VRAM)."
        else:
            compatible = False
            mode = "insufficient_vram"
            reason = f"Detected {vram_total_gb}GB VRAM; minimum {min_vram}GB required."

        compatibility.append(
            asdict(
                ModelCompatibility(
                    model_key=entry["model_key"],
                    repo_id=entry["repo_id"],
                    category=entry["category"],
                    license_name=entry["license_name"],
                    min_vram_gb=min_vram,
                    recommended_vram_gb=rec_vram,
                    supports_quantization=entry["supports_quantization"],
                    supports_cpu_offload=entry["supports_cpu_offload"],
                    compatible=compatible,
                    recommended_mode=mode,
                    notes=reason,
                )
            )
        )

    recommended_video_model = next(
        (m["model_key"] for m in compatibility if m["category"] == "video" and m["compatible"]),
        None,
    )
    recommended_image_model = next(
        (m["model_key"] for m in compatibility if m["category"] == "image" and m["compatible"]),
        None,
    )

    return {
        "torch_version": torch_version,
        "cuda_available": cuda_available,
        "mps_available": mps_available,
        "gpu_count": gpu_count,
        "gpu_name": gpu_name,
        "vram_total_gb": vram_total_gb,
        "vram_free_gb": vram_free_gb,
        "cpu_cores": cpu_cores,
        "ffmpeg_available": ffmpeg_available,
        "can_run_practical_video": recommended_video_model is not None,
        "can_run_practical_image": recommended_image_model is not None,
        "recommended_video_model": recommended_video_model,
        "recommended_image_model": recommended_image_model,
        "models": compatibility,
    }
