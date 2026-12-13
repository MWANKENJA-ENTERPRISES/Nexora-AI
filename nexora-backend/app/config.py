import os
from dataclasses import dataclass, field
from pathlib import Path


def _env_bool(key: str, default: bool) -> bool:
    return os.getenv(key, str(default)).lower() == "true"


@dataclass
class Settings:
    app_name: str = "NEXORA AI GPU Inference Engine"
    owner_org: str = "NEXORA AI PRESS"
    owner_email: str = field(default_factory=lambda: os.getenv("NEXORA_OWNER_EMAIL", "mrmwankenja@gmail.com"))
    api_bearer_token: str = field(default_factory=lambda: os.getenv("NEXORA_WORKER_API_KEY", ""))
    host: str = field(default_factory=lambda: os.getenv("NEXORA_HOST", "0.0.0.0"))
    port: int = field(default_factory=lambda: int(os.getenv("NEXORA_PORT", "8000")))

    database_url: str = field(
        default_factory=lambda: os.getenv(
            "DATABASE_URL",
            "postgresql+psycopg2://nexora:nexora@postgres:5432/nexora_ai",
        )
    )
    redis_url: str = field(default_factory=lambda: os.getenv("REDIS_URL", "redis://redis:6379/0"))

    storage_dir: Path = field(default_factory=lambda: Path(os.getenv("NEXORA_STORAGE_DIR", "./storage")))
    model_cache_dir: Path = field(default_factory=lambda: Path(os.getenv("NEXORA_MODEL_CACHE_DIR", "./models_cache")))
    max_upload_mb: int = field(default_factory=lambda: int(os.getenv("NEXORA_MAX_UPLOAD_MB", "25")))
    enable_cpu_offload: bool = field(default_factory=lambda: _env_bool("NEXORA_CPU_OFFLOAD", True))
    enable_quantization: bool = field(default_factory=lambda: _env_bool("NEXORA_QUANTIZATION", True))
    huggingface_token: str = field(default_factory=lambda: os.getenv("HF_TOKEN", ""))

    # Commercial TZS mobile money gateways (disabled unless explicitly configured)
    live_payments_enabled: bool = field(default_factory=lambda: _env_bool("LIVE_PAYMENTS_ENABLED", False))
    mpesa_api_key: str = field(default_factory=lambda: os.getenv("MPESA_API_KEY", ""))
    mpesa_public_key: str = field(default_factory=lambda: os.getenv("MPESA_PUBLIC_KEY", ""))
    mixx_client_id: str = field(default_factory=lambda: os.getenv("MIXX_CLIENT_ID", ""))
    mixx_client_secret: str = field(default_factory=lambda: os.getenv("MIXX_CLIENT_SECRET", ""))
    airtel_client_id: str = field(default_factory=lambda: os.getenv("AIRTEL_CLIENT_ID", ""))
    airtel_client_secret: str = field(default_factory=lambda: os.getenv("AIRTEL_CLIENT_SECRET", ""))
    halopesa_merchant_id: str = field(default_factory=lambda: os.getenv("HALOPESA_MERCHANT_ID", ""))
    halopesa_secret: str = field(default_factory=lambda: os.getenv("HALOPESA_SECRET", ""))


settings = Settings()
settings.storage_dir.mkdir(parents=True, exist_ok=True)
(settings.storage_dir / "outputs").mkdir(parents=True, exist_ok=True)
(settings.storage_dir / "uploads").mkdir(parents=True, exist_ok=True)
settings.model_cache_dir.mkdir(parents=True, exist_ok=True)
