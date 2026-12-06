#!/bin/zsh
set -e
cd "$(dirname "$0")"
if ! command -v python3 >/dev/null 2>&1; then
  echo "MacDroid could not start: Python 3 was not found in PATH." >&2
  exit 1
fi
if [ ! -d ".venv" ]; then
  if ! python3 -m venv .venv; then
    echo "MacDroid could not create .venv. Install Python 3 and rerun." >&2
    exit 1
  fi
fi
if ! .venv/bin/python -m pip install -r requirements.txt; then
  echo "MacDroid could not install dependencies from requirements.txt." >&2
  exit 1
fi
echo "Starting MacDroid on 0.0.0.0:${MACDROID_PORT:-8000}"
if ! .venv/bin/python -m uvicorn server:app --host 0.0.0.0 --port "${MACDROID_PORT:-8000}"; then
  echo "MacDroid backend stopped because Uvicorn could not continue." >&2
  exit 1
fi
