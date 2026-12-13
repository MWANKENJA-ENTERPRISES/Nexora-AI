from __future__ import annotations

import logging
import subprocess
import threading
from pathlib import Path
from typing import Callable, Optional

from PIL import Image

from app.config import settings
from app.hardware_detector import detect_hardware

logger = logging.getLogger("nexora.inference")

ASPECT_DIMENSIONS: dict[str, tuple[int, int]] = {
    "16:9": (832, 480),
    "9:16": (480, 832),
    "1:1": (768, 768),
    "4:5": (640, 800),
    "3:2": (768, 512),
}

RESOLUTION_SCALE_HEIGHT: dict[str, int] = {
    "480p": 480,
    "720p": 720,
    "1080p": 1080,
}

CAMERA_MOTION_TOKENS: dict[str, str] = {
    "Static": "",
    "Aerial Pan": "smooth aerial drone panoramic sweep, cinematic camera motion",
    "Slow Dolly In": "slow cinematic dolly zoom in toward subject",
    "Orbit": "360 degree smooth orbital camera movement around subject",
    "Tracking Shot": "dynamic tracking shot following subject movement",
    "Handheld": "subtle realistic handheld cinema camera motion",
}


class InferenceCancelledError(Exception):
    pass


class HardwareUnsupportedError(RuntimeError):
    pass


class NexoraInferenceEngine:
    def __init__(self) -> None:
        self._loaded_pipelines: dict[str, object] = {}
        self._lock = threading.Lock()

    def _ensure_gpu_or_fail(self, requested_model: str) -> dict:
        hw = detect_hardware()
        if not hw["cuda_available"] and not hw["mps_available"]:
            raise HardwareUnsupportedError(
                f"No NVIDIA CUDA or Apple MPS GPU detected on this worker. "
                f"Cannot run real diffusion inference for '{requested_model}' on CPU-only hardware."
            )
        return hw

    def _resolve_video_model(self, requested_model: str, hw: dict) -> str:
        compat_map = {m["model_key"]: m for m in hw["models"]}
        entry = compat_map.get(requested_model)
        if entry and entry["compatible"]:
            return requested_model
        fallback = hw.get("recommended_video_model")
        if fallback:
            logger.warning(
                "Requested model %s incompatible with %.2fGB VRAM; auto-selecting lighter model %s",
                requested_model,
                hw["vram_total_gb"],
                fallback,
            )
            return fallback
        raise HardwareUnsupportedError(
            f"GPU VRAM ({hw['vram_total_gb']}GB) is insufficient for any configured video diffusion model."
        )

    def _load_image_pipeline(self, model_key: str, is_img2img: bool):
        import torch
        from diffusers import (
            FluxImg2ImgPipeline,
            FluxPipeline,
            StableDiffusionXLImg2ImgPipeline,
            StableDiffusionXLPipeline,
        )

        cache_key = f"{model_key}:{'i2i' if is_img2img else 't2i'}"
        if cache_key in self._loaded_pipelines:
            return self._loaded_pipelines[cache_key]

        dtype = torch.bfloat16 if torch.cuda.is_available() and torch.cuda.is_bf16_supported() else torch.float16
        token = settings.huggingface_token or None

        if model_key == "flux-1-schnell":
            cls = FluxImg2ImgPipeline if is_img2img else FluxPipeline
            repo = "black-forest-labs/FLUX.1-schnell"
        else:
            cls = StableDiffusionXLImg2ImgPipeline if is_img2img else StableDiffusionXLPipeline
            repo = "stabilityai/stable-diffusion-xl-base-1.0"

        pipe = cls.from_pretrained(
            repo,
            torch_dtype=dtype,
            cache_dir=str(settings.model_cache_dir),
            token=token,
        )
        if settings.enable_cpu_offload and torch.cuda.is_available():
            pipe.enable_model_cpu_offload()
        elif torch.cuda.is_available():
            pipe.to("cuda")
        if hasattr(pipe, "vae") and hasattr(pipe.vae, "enable_tiling"):
            pipe.vae.enable_tiling()

        self._loaded_pipelines[cache_key] = pipe
        return pipe

    def _load_video_pipeline(self, model_key: str, has_init_image: bool):
        import torch
        from diffusers import (
            CogVideoXImageToVideoPipeline,
            CogVideoXPipeline,
            HunyuanVideoPipeline,
            LTXImageToVideoPipeline,
            LTXPipeline,
            WanImageToVideoPipeline,
            WanPipeline,
        )

        cache_key = f"{model_key}:{'i2v' if has_init_image else 't2v'}"
        if cache_key in self._loaded_pipelines:
            return self._loaded_pipelines[cache_key]

        dtype = torch.bfloat16 if torch.cuda.is_available() and torch.cuda.is_bf16_supported() else torch.float16
        token = settings.huggingface_token or None

        if model_key == "wan-2.2":
            cls = WanImageToVideoPipeline if has_init_image else WanPipeline
            repo = "Wan-AI/Wan2.2-I2V-A14B-Diffusers" if has_init_image else "Wan-AI/Wan2.2-T2V-A14B-Diffusers"
        elif model_key == "wan-2.1":
            cls = WanImageToVideoPipeline if has_init_image else WanPipeline
            repo = "Wan-AI/Wan2.1-I2V-14B-480P-Diffusers" if has_init_image else "Wan-AI/Wan2.1-T2V-1.3B-Diffusers"
        elif model_key == "ltx-video":
            cls = LTXImageToVideoPipeline if has_init_image else LTXPipeline
            repo = "Lightricks/LTX-Video"
        elif model_key == "hunyuan-video":
            cls = HunyuanVideoPipeline
            repo = "hunyuanvideo-community/HunyuanVideo"
        else:
            cls = CogVideoXImageToVideoPipeline if has_init_image else CogVideoXPipeline
            repo = "THUDM/CogVideoX-2b"

        pipe = cls.from_pretrained(
            repo,
            torch_dtype=dtype,
            cache_dir=str(settings.model_cache_dir),
            token=token,
        )
        if settings.enable_cpu_offload and torch.cuda.is_available():
            pipe.enable_model_cpu_offload()
        elif torch.cuda.is_available():
            pipe.to("cuda")
        if hasattr(pipe, "vae") and hasattr(pipe.vae, "enable_tiling"):
            pipe.vae.enable_tiling()

        self._loaded_pipelines[cache_key] = pipe
        return pipe

    def generate_image(
        self,
        prompt: str,
        negative_prompt: str,
        model_key: str,
        aspect_ratio: str,
        reference_image_path: Optional[Path],
        out_path: Path,
        cancel_event: threading.Event,
        on_progress: Callable[[int], None],
    ) -> Path:
        self._ensure_gpu_or_fail(model_key)
        base_w, base_h = ASPECT_DIMENSIONS.get(aspect_ratio, (1024, 1024))
        width = (base_w // 16) * 16
        height = (base_h // 16) * 16

        with self._lock:
            pipe = self._load_image_pipeline(model_key, is_img2img=reference_image_path is not None)
            num_steps = 4 if model_key == "flux-1-schnell" else 28

            def step_callback(_pipe, step_index, _timestep, callback_kwargs):
                if cancel_event.is_set():
                    raise InferenceCancelledError("Job cancelled by user.")
                on_progress(min(95, int(((step_index + 1) / num_steps) * 90)))
                return callback_kwargs

            kwargs = {
                "prompt": prompt,
                "num_inference_steps": num_steps,
                "callback_on_step_end": step_callback,
            }
            if model_key != "flux-1-schnell" and negative_prompt:
                kwargs["negative_prompt"] = negative_prompt

            if reference_image_path is not None:
                init_img = Image.open(reference_image_path).convert("RGB").resize((width, height))
                kwargs["image"] = init_img
                kwargs["strength"] = 0.72
            else:
                kwargs["width"] = width
                kwargs["height"] = height

            result = pipe(**kwargs)
            image = result.images[0]
            image.save(out_path, format="PNG")
            on_progress(100)
            return out_path

    def generate_video(
        self,
        prompt: str,
        negative_prompt: str,
        model_key: str,
        aspect_ratio: str,
        resolution: str,
        duration_seconds: int,
        camera_movement: str,
        reference_image_path: Optional[Path],
        last_frame_path: Optional[Path],
        out_path: Path,
        cancel_event: threading.Event,
        on_progress: Callable[[int], None],
    ) -> tuple[Path, bool, str]:
        from diffusers.utils import export_to_video

        hw = self._ensure_gpu_or_fail(model_key)
        resolved_model = self._resolve_video_model(model_key, hw)

        motion_suffix = CAMERA_MOTION_TOKENS.get(camera_movement, "")
        full_prompt = f"{prompt}. {motion_suffix}".strip()

        base_w, base_h = ASPECT_DIMENSIONS.get(aspect_ratio, (832, 480))
        chunk_seconds = 5
        num_scenes = max(1, (duration_seconds + chunk_seconds - 1) // chunk_seconds)
        fps = 16
        frames_per_scene = chunk_seconds * fps + 1

        scene_files: list[Path] = []
        with self._lock:
            pipe = self._load_video_pipeline(resolved_model, has_init_image=reference_image_path is not None)
            num_steps = 25

            for scene_idx in range(num_scenes):
                if cancel_event.is_set():
                    raise InferenceCancelledError("Job cancelled by user.")

                scene_prompt = (
                    full_prompt
                    if num_scenes == 1
                    else f"{full_prompt}, continuous scene {scene_idx + 1} of {num_scenes}"
                )

                def step_callback(_pipe, step_index, _timestep, callback_kwargs):
                    if cancel_event.is_set():
                        raise InferenceCancelledError("Job cancelled by user.")
                    base_pct = int((scene_idx / num_scenes) * 85)
                    scene_pct = int(((step_index + 1) / num_steps) * (85 / num_scenes))
                    on_progress(min(85, base_pct + scene_pct))
                    return callback_kwargs

                kwargs = {
                    "prompt": scene_prompt,
                    "num_frames": frames_per_scene,
                    "num_inference_steps": num_steps,
                    "callback_on_step_end": step_callback,
                }
                if negative_prompt:
                    kwargs["negative_prompt"] = negative_prompt
                if reference_image_path is not None and scene_idx == 0:
                    init_img = Image.open(reference_image_path).convert("RGB").resize((base_w, base_h))
                    kwargs["image"] = init_img
                elif scene_idx > 0 and scene_files:
                    # Extract last frame of previous scene for continuity
                    last_frame = out_path.parent / f"{out_path.stem}_last_{scene_idx}.png"
                    subprocess.run(
                        [
                            "ffmpeg",
                            "-y",
                            "-sseof",
                            "-0.1",
                            "-i",
                            str(scene_files[-1]),
                            "-update",
                            "1",
                            "-q:v",
                            "2",
                            str(last_frame),
                        ],
                        check=True,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.PIPE,
                    )
                    if hasattr(pipe, "image_encoder") or "i2v" in resolved_model:
                        kwargs["image"] = Image.open(last_frame).convert("RGB").resize((base_w, base_h))

                if last_frame_path is not None and scene_idx == num_scenes - 1 and resolved_model == "ltx-video":
                    kwargs["last_image"] = Image.open(last_frame_path).convert("RGB").resize((base_w, base_h))

                output = pipe(**kwargs)
                scene_path = out_path.parent / f"{out_path.stem}_scene_{scene_idx}.mp4"
                export_to_video(output.frames[0], str(scene_path), fps=fps)
                scene_files.append(scene_path)

        # Stitch scenes if duration > 5s
        stitched_path = out_path.parent / f"{out_path.stem}_stitched.mp4"
        if len(scene_files) == 1:
            stitched_path = scene_files[0]
        else:
            concat_txt = out_path.parent / f"{out_path.stem}_concat.txt"
            concat_txt.write_text("\n".join(f"file '{p.resolve()}'" for p in scene_files))
            subprocess.run(
                [
                    "ffmpeg",
                    "-y",
                    "-f",
                    "concat",
                    "-safe",
                    "0",
                    "-i",
                    str(concat_txt),
                    "-t",
                    str(duration_seconds),
                    "-c:v",
                    "libx264",
                    "-pix_fmt",
                    "yuv420p",
                    str(stitched_path),
                ],
                check=True,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
            )

        # Upscale if 720p / 1080p requested above native 480p generation
        is_native = resolution == "480p"
        if not is_native:
            target_h = RESOLUTION_SCALE_HEIGHT.get(resolution, 720)
            scale_expr = f"scale=-2:{target_h}:flags=lanczos" if base_w >= base_h else f"scale={target_h}:-2:flags=lanczos"
            subprocess.run(
                [
                    "ffmpeg",
                    "-y",
                    "-i",
                    str(stitched_path),
                    "-vf",
                    scale_expr,
                    "-c:v",
                    "libx264",
                    "-crf",
                    "18",
                    "-pix_fmt",
                    "yuv420p",
                    str(out_path),
                ],
                check=True,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
            )
        else:
            stitched_path.replace(out_path)

        on_progress(95)
        return out_path, is_native, resolved_model


engine = NexoraInferenceEngine()
