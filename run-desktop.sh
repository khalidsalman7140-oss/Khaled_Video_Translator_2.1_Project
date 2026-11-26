#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/backend"
for bin in python3 ffmpeg ffprobe espeak-ng node; do command -v "$bin" >/dev/null || { echo "Missing: $bin"; exit 1; }; done
python3 -c 'import sys; assert sys.version_info[:2] == (3,12), "Use Python 3.12"'
[ -x .venv/bin/python ] || python3 -m venv .venv
.venv/bin/python -m pip install -r requirements.txt
.venv/bin/python fetch_models.py
printf '\nOpen http://127.0.0.1:8000 in your browser.\n'
exec .venv/bin/python -m uvicorn main:app --host 127.0.0.1 --port 8000 --workers 1
