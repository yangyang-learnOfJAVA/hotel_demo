#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
model=.local-work/sensevoice
envdir=.local-work/asr-env
mkdir -p "$model"
if [ ! -x "$envdir/bin/python" ]; then
  python3 -m venv "$envdir"
fi
if ! "$envdir/bin/python" -c 'import numpy, sherpa_onnx' 2>/dev/null; then
  "$envdir/bin/python" -m pip install 'numpy==2.0.2' 'sherpa-onnx==2.0.4'
fi
base=https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/main
fetch_model_file() {
  dest="$model/$1"
  if [ ! -f "$dest" ]; then
    curl -fL --retry 3 -C - -o "$dest.partial" "$base/$2"
    echo "$3  $dest.partial" | shasum -a 256 -c -
    mv "$dest.partial" "$dest"
  else
    echo "$3  $dest" | shasum -a 256 -c -
  fi
}
fetch_model_file tokens.txt tokens.txt f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc
fetch_model_file sensevoice.onnx model.int8.onnx c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51
exec "$envdir/bin/python" -u scripts/speech/server.py
