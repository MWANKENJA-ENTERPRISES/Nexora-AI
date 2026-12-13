from __future__ import annotations

import logging
import subprocess
from pathlib import Path
from typing import Optional

from app.config import settings

logger = logging.getLogger("nexora.audio")

_tts_pipelines: dict[str, object] = {}


def _get_tts_pipeline(language: str):
    lang_code = "swh" if language.lower().startswith("sw") else "eng"
    if lang_code in _tts_pipelines:
        return _tts_pipelines[lang_code]

    import torch
    from transformers import pipeline

    model_id = f"facebook/mms-tts-{lang_code}"
    device = 0 if torch.cuda.is_available() else -1
    logger.info("Loading open-source TTS model %s on device=%s", model_id, device)
    tts = pipeline(
        "text-to-speech",
        model=model_id,
        device=device,
        model_kwargs={"cache_dir": str(settings.model_cache_dir)},
    )
    _tts_pipelines[lang_code] = tts
    return tts


def synthesize_voiceover(text: str, language: str, out_wav: Path) -> Path:
    import numpy as np
    from scipy.io.wavfile import write as wav_write

    tts = _get_tts_pipeline(language)
    output = tts(text)
    audio = np.asarray(output["audio"], dtype=np.float32)
    if audio.ndim > 1:
        audio = audio.squeeze()
    audio_int16 = np.int16(np.clip(audio, -1.0, 1.0) * 32767)
    wav_write(str(out_wav), int(output["sampling_rate"]), audio_int16)
    return out_wav


def mux_audio_with_video(
    video_path: Path,
    voice_path: Optional[Path],
    bg_audio_path: Optional[Path],
    output_path: Path,
) -> Path:
    if not voice_path and not bg_audio_path:
        return video_path

    cmd = ["ffmpeg", "-y", "-i", str(video_path)]
    if voice_path and bg_audio_path:
        cmd.extend(
            [
                "-i",
                str(voice_path),
                "-i",
                str(bg_audio_path),
                "-filter_complex",
                "[1:a]volume=1.0[v];[2:a]volume=0.25[b];[v][b]amix=inputs=2:duration=shortest[aout]",
                "-map",
                "0:v",
                "-map",
                "[aout]",
            ]
        )
    elif voice_path:
        cmd.extend(["-i", str(voice_path), "-map", "0:v", "-map", "1:a"])
    else:
        cmd.extend(["-i", str(bg_audio_path), "-map", "0:v", "-map", "1:a"])

    cmd.extend(["-c:v", "copy", "-c:a", "aac", "-shortest", str(output_path)])
    subprocess.run(cmd, check=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    return output_path
