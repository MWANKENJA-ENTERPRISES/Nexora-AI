#!/usr/bin/env bash
set -euo pipefail

if [ ! -d ".venv" ]; then
  python3 -m venv .venv
fi
source .venv/bin/activate
pip install --upgrade pip
pip install -r requirements.txt

python3 -c "from app.hardware_detector import detect_hardware; import json; print(json.dumps(detect_hardware(), indent=2))"
exec uvicorn app.main:app --host "${NEXORA_HOST:-0.0.0.0}" --port "${NEXORA_PORT:-8000}"
