from __future__ import annotations

import logging
import threading
import uuid
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path
from typing import Optional

from fastapi import Depends, FastAPI, File, Form, Header, HTTPException, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse
from pydantic import BaseModel

from app.audio_engine import mux_audio_with_video, synthesize_voiceover
from app.config import settings
from app.hardware_detector import detect_hardware
from app.inference_engine import (
    HardwareUnsupportedError,
    InferenceCancelledError,
    engine,
)
from app.payments import initiate_mobile_money_payment

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("nexora.api")

app = FastAPI(
    title=settings.app_name,
    version="1.0.0",
    description="Self-hosted AI image, video, and Swahili/English audio engine for NEXORA AI PRESS.",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)

executor = ThreadPoolExecutor(max_workers=1)
jobs_store: dict[str, dict] = {}
cancel_events: dict[str, threading.Event] = {}

ALLOWED_IMAGE_EXTENSIONS = {".png", ".jpg", ".jpeg", ".webp"}
ALLOWED_AUDIO_EXTENSIONS = {".wav", ".mp3", ".m4a", ".ogg"}


def verify_auth(authorization: Optional[str] = Header(default=None)) -> None:
    if not settings.api_bearer_token:
        return
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="Missing worker Bearer token.")
    token = authorization.removeprefix("Bearer ").strip()
    if token != settings.api_bearer_token:
        raise HTTPException(status_code=403, detail="Invalid worker Bearer token.")


def _save_upload(upload: Optional[UploadFile], allowed_exts: set[str], job_id: str, prefix: str) -> Optional[Path]:
    if upload is None or not upload.filename:
        return None
    ext = Path(upload.filename).suffix.lower()
    if ext not in allowed_exts:
        raise HTTPException(status_code=400, detail=f"Unsupported file extension: {ext}")
    content = upload.file.read()
    max_bytes = settings.max_upload_mb * 1024 * 1024
    if len(content) > max_bytes:
        raise HTTPException(status_code=413, detail=f"File exceeds {settings.max_upload_mb}MB limit.")
    dest = settings.storage_dir / "uploads" / f"{job_id}_{prefix}{ext}"
    dest.write_bytes(content)
    return dest


class PaymentRequest(BaseModel):
    provider: str
    phone_number: str
    amount_tzs: int
    reference: str


@app.get("/health")
def health_check():
    hw = detect_hardware()
    return {
        "status": "ok",
        "service": settings.app_name,
        "owner": settings.owner_org,
        "cuda_available": hw["cuda_available"],
        "gpu_name": hw["gpu_name"],
        "vram_total_gb": hw["vram_total_gb"],
        "can_run_practical_video": hw["can_run_practical_video"],
        "timestamp": datetime.now(timezone.utc).isoformat(),
    }


@app.get("/api/v1/system/hardware", dependencies=[Depends(verify_auth)])
def get_hardware_status():
    return detect_hardware()


@app.post("/api/v1/jobs/image", dependencies=[Depends(verify_auth)])
def submit_image_job(
    prompt: str = Form(...),
    negative_prompt: str = Form(""),
    model_key: str = Form("flux-1-schnell"),
    aspect_ratio: str = Form("1:1"),
    reference_image: Optional[UploadFile] = File(default=None),
):
    job_id = f"img_{uuid.uuid4().hex[:12]}"
    ref_path = _save_upload(reference_image, ALLOWED_IMAGE_EXTENSIONS, job_id, "ref")
    out_path = settings.storage_dir / "outputs" / f"{job_id}.png"
    cancel_event = threading.Event()
    cancel_events[job_id] = cancel_event

    jobs_store[job_id] = {
        "job_id": job_id,
        "media_type": "image",
        "model_key": model_key,
        "status": "queued",
        "progress_percent": 0,
        "native_resolution": True,
        "output_url": None,
        "error_message": None,
    }

    def run_task():
        jobs_store[job_id]["status"] = "processing"
        try:
            engine.generate_image(
                prompt=prompt,
                negative_prompt=negative_prompt,
                model_key=model_key,
                aspect_ratio=aspect_ratio,
                reference_image_path=ref_path,
                out_path=out_path,
                cancel_event=cancel_event,
                on_progress=lambda pct: jobs_store[job_id].update({"progress_percent": pct}),
            )
            jobs_store[job_id].update(
                {
                    "status": "completed",
                    "progress_percent": 100,
                    "output_url": f"/api/v1/media/{out_path.name}",
                }
            )
        except InferenceCancelledError:
            jobs_store[job_id].update({"status": "cancelled", "error_message": "Cancelled by user."})
        except HardwareUnsupportedError as exc:
            jobs_store[job_id].update({"status": "failed", "error_message": str(exc)})
        except Exception as exc:
            logger.exception("Image inference failed for %s", job_id)
            jobs_store[job_id].update({"status": "failed", "error_message": str(exc)})

    executor.submit(run_task)
    return jobs_store[job_id]


@app.post("/api/v1/jobs/video", dependencies=[Depends(verify_auth)])
def submit_video_job(
    prompt: str = Form(...),
    negative_prompt: str = Form(""),
    model_key: str = Form("wan-2.1"),
    aspect_ratio: str = Form("16:9"),
    resolution: str = Form("720p"),
    duration_seconds: int = Form(5),
    camera_movement: str = Form("Static"),
    voiceover_text: str = Form(""),
    voiceover_language: str = Form("none"),
    reference_image: Optional[UploadFile] = File(default=None),
    last_frame_image: Optional[UploadFile] = File(default=None),
    background_audio: Optional[UploadFile] = File(default=None),
):
    if duration_seconds not in {5, 7, 10, 15, 30, 60}:
        raise HTTPException(status_code=400, detail="Duration must be one of 5, 7, 10, 15, 30, 60 seconds.")

    job_id = f"vid_{uuid.uuid4().hex[:12]}"
    ref_path = _save_upload(reference_image, ALLOWED_IMAGE_EXTENSIONS, job_id, "first")
    last_path = _save_upload(last_frame_image, ALLOWED_IMAGE_EXTENSIONS, job_id, "last")
    bg_audio_path = _save_upload(background_audio, ALLOWED_AUDIO_EXTENSIONS, job_id, "bgaudio")
    raw_video_path = settings.storage_dir / "outputs" / f"{job_id}_raw.mp4"
    final_video_path = settings.storage_dir / "outputs" / f"{job_id}.mp4"

    cancel_event = threading.Event()
    cancel_events[job_id] = cancel_event

    jobs_store[job_id] = {
        "job_id": job_id,
        "media_type": "video",
        "model_key": model_key,
        "status": "queued",
        "progress_percent": 0,
        "native_resolution": resolution == "480p",
        "output_url": None,
        "error_message": None,
    }

    def run_task():
        jobs_store[job_id]["status"] = "processing"
        try:
            produced_path, is_native, used_model = engine.generate_video(
                prompt=prompt,
                negative_prompt=negative_prompt,
                model_key=model_key,
                aspect_ratio=aspect_ratio,
                resolution=resolution,
                duration_seconds=duration_seconds,
                camera_movement=camera_movement,
                reference_image_path=ref_path,
                last_frame_path=last_path,
                out_path=raw_video_path,
                cancel_event=cancel_event,
                on_progress=lambda pct: jobs_store[job_id].update({"progress_percent": pct}),
            )

            voice_wav: Optional[Path] = None
            if voiceover_text.strip() and voiceover_language in {"sw", "en"}:
                voice_wav = settings.storage_dir / "outputs" / f"{job_id}_voice.wav"
                synthesize_voiceover(voiceover_text.strip(), voiceover_language, voice_wav)

            if voice_wav or bg_audio_path:
                mux_audio_with_video(produced_path, voice_wav, bg_audio_path, final_video_path)
            else:
                produced_path.replace(final_video_path)

            jobs_store[job_id].update(
                {
                    "status": "completed",
                    "model_key": used_model,
                    "native_resolution": is_native,
                    "progress_percent": 100,
                    "output_url": f"/api/v1/media/{final_video_path.name}",
                }
            )
        except InferenceCancelledError:
            jobs_store[job_id].update({"status": "cancelled", "error_message": "Cancelled by user."})
        except HardwareUnsupportedError as exc:
            jobs_store[job_id].update({"status": "failed", "error_message": str(exc)})
        except Exception as exc:
            logger.exception("Video inference failed for %s", job_id)
            jobs_store[job_id].update({"status": "failed", "error_message": str(exc)})

    executor.submit(run_task)
    return jobs_store[job_id]


@app.post("/api/v1/jobs/audio", dependencies=[Depends(verify_auth)])
def submit_audio_job(
    text: str = Form(...),
    language: str = Form("sw"),
):
    job_id = f"aud_{uuid.uuid4().hex[:12]}"
    out_wav = settings.storage_dir / "outputs" / f"{job_id}.wav"
    jobs_store[job_id] = {
        "job_id": job_id,
        "media_type": "audio",
        "model_key": f"mms-tts-{'swh' if language.startswith('sw') else 'eng'}",
        "status": "processing",
        "progress_percent": 10,
        "native_resolution": True,
        "output_url": None,
        "error_message": None,
    }
    try:
        synthesize_voiceover(text, language, out_wav)
        jobs_store[job_id].update(
            {
                "status": "completed",
                "progress_percent": 100,
                "output_url": f"/api/v1/media/{out_wav.name}",
            }
        )
    except Exception as exc:
        jobs_store[job_id].update({"status": "failed", "error_message": str(exc)})
    return jobs_store[job_id]


@app.get("/api/v1/jobs/{job_id}", dependencies=[Depends(verify_auth)])
def get_job_status(job_id: str):
    if job_id not in jobs_store:
        raise HTTPException(status_code=404, detail="Job not found.")
    return jobs_store[job_id]


@app.post("/api/v1/jobs/{job_id}/cancel", dependencies=[Depends(verify_auth)])
def cancel_job(job_id: str):
    if job_id not in jobs_store:
        raise HTTPException(status_code=404, detail="Job not found.")
    ev = cancel_events.get(job_id)
    if ev:
        ev.set()
    jobs_store[job_id]["status"] = "cancelled"
    return jobs_store[job_id]


@app.get("/api/v1/media/{filename}")
def download_media(filename: str):
    safe_name = Path(filename).name
    target = settings.storage_dir / "outputs" / safe_name
    if not target.exists():
        raise HTTPException(status_code=404, detail="Media file not found.")
    return FileResponse(target)


@app.post("/api/v1/payments/initiate", dependencies=[Depends(verify_auth)])
def initiate_payment(req: PaymentRequest):
    try:
        return initiate_mobile_money_payment(
            provider=req.provider,
            phone_number=req.phone_number,
            amount_tzs=req.amount_tzs,
            reference=req.reference,
        )
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
