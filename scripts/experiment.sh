#!/usr/bin/env bash
set -euo pipefail
export PYTHONPATH=ml-engine
export MPLCONFIGDIR="$PWD/.cache/matplotlib"
export NUMBA_CACHE_DIR="$PWD/.cache/numba"
python training/prepare.py "$1"
python training/explore.py "$1"
python training/train.py "$@"
