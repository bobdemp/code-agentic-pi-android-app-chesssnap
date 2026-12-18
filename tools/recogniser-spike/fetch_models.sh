#!/usr/bin/env bash
# Fetch the spike's two candidate classifiers once.  The spike itself performs no network access.
#
# Most of what it fetches is deliberately not committed: the PyTorch checkpoints and the full-precision
# export are 166 MB of build-time material the app never ships. Run this before `run_spike.py`.
#
# The classifiers are the spike's (#6), not what the app reads today: the Recogniser reads pieces with
# our own whole-board detector since #62/#68, and the two files the app ships are `corner-model.onnx`
# and `detector-small_int8.onnx`, which this script does not fetch and `run_spike.py` does not use.
# The spike's classifier files no longer sit in `models/`.
set -euo pipefail

cd "$(dirname "$0")"
mkdir -p models/chesscog/piece models/chesscog/occupancy

fetch() {
  local url="$1" destination="$2"
  if [[ -f "$destination" ]]; then
    echo "already present: $destination"
  else
    # A symlink an earlier run left behind, pointing at weights kept outside the checkout in a
    # directory a reboot empties, is not a file: curl would try to write through the link and fail.
    # The link goes and the file is fetched here instead, which is the one repair that needs no
    # instruction. A directory at the name is somebody's mistake rather than a stale link, so it is
    # reported and left alone.
    if [[ -d "$destination" ]]; then
      echo "$destination is a directory, not a weight file: move it aside and run this again" >&2
      exit 1
    fi
    if [[ -L "$destination" ]]; then
      echo "replacing $destination: it is a symlink to $(readlink "$destination")"
      rm -f "$destination"
    fi
    echo "downloading $destination"
    curl -fSL --retry 3 --retry-delay 2 -o "$destination" "$url"
  fi
}

fetch \
  "https://huggingface.co/3v3r51nc3/zochess-piece-models/resolve/main/classifier/piece_classifier.onnx" \
  "models/zochess-piece-classifier.onnx"

fetch \
  "https://github.com/georg-wolflein/chesscog/releases/download/0.1.0/piece_classifier.zip" \
  "models/chesscog-piece-classifier.zip"
fetch \
  "https://github.com/georg-wolflein/chesscog/releases/download/0.1.0/occupancy_classifier.zip" \
  "models/chesscog-occupancy-classifier.zip"

if [[ ! -f models/chesscog/piece/InceptionV3.pt ]]; then
  unzip -q -o models/chesscog-piece-classifier.zip -d models/chesscog/piece
fi
if [[ ! -f models/chesscog/occupancy/ResNet.pt ]]; then
  unzip -q -o models/chesscog-occupancy-classifier.zip -d models/chesscog/occupancy
fi

echo "checking checksums ..."
(
  cd models
  sha256sum -c <<'EOF'
1db5971897dfc826bfbc6c0359068469605314d6a3d974fe5e324da909e74b2e  zochess-piece-classifier.onnx
7f6ee7ae8d18423a325ed2862ab2db36a97d72e7b29dfe7f325fef9318b1b4ba  chesscog/piece/InceptionV3.pt
3bacbf8ac88b0bfd15e7b4806e8c0b2bc5de7f903fe133fdb34cd1d7094ad64b  chesscog/occupancy/ResNet.pt
EOF
)

echo "models ready"
echo
echo "One weight file is not downloaded: the occupancy classifier is a PyTorch checkpoint, which no phone"
echo "can load, so it is exported to ONNX once by export_occupancy_onnx.py. That export is what the app"
echo "ships; see README.md."
