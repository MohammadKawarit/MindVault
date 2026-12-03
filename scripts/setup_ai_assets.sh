#!/usr/bin/env bash

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ASSETS_DIR="$ROOT_DIR/ai/src/main/assets"

TEXT_ENCODER_URL="${TEXT_ENCODER_URL:-https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2/resolve/main/onnx/model.onnx}"
TEXT_VOCAB_URL="${TEXT_VOCAB_URL:-https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2/resolve/main/vocab.txt}"
GEMMA_TOKENIZER_URL="${GEMMA_TOKENIZER_URL:-https://huggingface.co/google/gemma-2b-it/resolve/main/tokenizer.model}"

TEXT_ENCODER_TARGET="$ASSETS_DIR/text_encoder.onnx"
TEXT_VOCAB_TARGET="$ASSETS_DIR/vocab.txt"
CHAT_TOKENIZER_TARGET="$ASSETS_DIR/tokenizer.model"
CHAT_MODEL_TARGET="$ASSETS_DIR/gemma-2b-it-quantized.onnx"
IMAGE_ENCODER_TARGET="$ASSETS_DIR/image_encoder.onnx"

usage() {
  cat <<'EOF'
Usage:
  ./scripts/setup_ai_assets.sh

What this script does:
  - Downloads the public MiniLM text encoder and vocab into ai/src/main/assets
  - Optionally downloads the gated Gemma tokenizer if HF_TOKEN is set and you already have access
  - Optionally installs a legacy chat model ONNX file from CHAT_MODEL_URL or CHAT_MODEL_PATH
  - Optionally installs an image encoder ONNX file from IMAGE_ENCODER_URL or IMAGE_ENCODER_PATH

Note:
  The preferred modern offline chat path now uses a packaged Android model
  such as chat_model.task delivered by the app's AI pack flow. This script
  only helps with text-search assets and the legacy ONNX chat fallback.

Supported environment variables:
  HF_TOKEN            Hugging Face token with access to gated Gemma files
  CHAT_MODEL_URL      Direct URL to a compatible legacy chat ONNX file
  CHAT_MODEL_PATH     Local path to a compatible legacy chat ONNX file
  IMAGE_ENCODER_URL   Direct URL to a compatible image encoder ONNX file
  IMAGE_ENCODER_PATH  Local path to a compatible image encoder ONNX file
  TEXT_ENCODER_URL    Override the default MiniLM ONNX URL
  TEXT_VOCAB_URL      Override the default MiniLM vocab URL

Examples:
  ./scripts/setup_ai_assets.sh
  HF_TOKEN=hf_xxx ./scripts/setup_ai_assets.sh
  CHAT_MODEL_PATH=/tmp/chat_model.onnx HF_TOKEN=hf_xxx ./scripts/setup_ai_assets.sh
EOF
}

require_tool() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Missing required tool: $1" >&2
    exit 1
  fi
}

download_to() {
  local url="$1"
  local target="$2"
  echo "Downloading $(basename "$target")..."
  curl -L --fail --progress-bar "$url" -o "$target"
}

download_with_auth_to() {
  local url="$1"
  local target="$2"
  local token="$3"
  echo "Downloading $(basename "$target") with authentication..."
  curl -L --fail --progress-bar -H "Authorization: Bearer $token" "$url" -o "$target"
}

copy_to() {
  local source="$1"
  local target="$2"
  echo "Copying $(basename "$source") into $(basename "$target")..."
  cp "$source" "$target"
}

report_file() {
  local path="$1"
  if [[ -f "$path" ]]; then
    local size
    size="$(wc -c < "$path" | tr -d ' ')"
    echo "  - $(basename "$path"): ${size} bytes"
  fi
}

if [[ "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

require_tool curl
require_tool wc
mkdir -p "$ASSETS_DIR"

echo "Installing public text-search assets into $ASSETS_DIR"
download_to "$TEXT_ENCODER_URL" "$TEXT_ENCODER_TARGET"
download_to "$TEXT_VOCAB_URL" "$TEXT_VOCAB_TARGET"

if [[ -n "${HF_TOKEN:-}" ]]; then
  if download_with_auth_to "$GEMMA_TOKENIZER_URL" "$CHAT_TOKENIZER_TARGET" "$HF_TOKEN"; then
    echo "Installed Gemma tokenizer.model"
  else
    echo "Could not download Gemma tokenizer.model. Check your Hugging Face access and token." >&2
  fi
else
  echo "Skipping Gemma tokenizer.model download because HF_TOKEN is not set."
fi

if [[ -n "${CHAT_MODEL_PATH:-}" ]]; then
  copy_to "$CHAT_MODEL_PATH" "$CHAT_MODEL_TARGET"
elif [[ -n "${CHAT_MODEL_URL:-}" ]]; then
  download_to "$CHAT_MODEL_URL" "$CHAT_MODEL_TARGET"
else
  echo "Skipping legacy chat model ONNX install because CHAT_MODEL_PATH / CHAT_MODEL_URL is not set."
fi

if [[ -n "${IMAGE_ENCODER_PATH:-}" ]]; then
  copy_to "$IMAGE_ENCODER_PATH" "$IMAGE_ENCODER_TARGET"
elif [[ -n "${IMAGE_ENCODER_URL:-}" ]]; then
  download_to "$IMAGE_ENCODER_URL" "$IMAGE_ENCODER_TARGET"
else
  echo "Skipping image encoder ONNX install because IMAGE_ENCODER_PATH / IMAGE_ENCODER_URL is not set."
fi

echo
echo "Current asset sizes:"
report_file "$TEXT_ENCODER_TARGET"
report_file "$TEXT_VOCAB_TARGET"
report_file "$CHAT_TOKENIZER_TARGET"
report_file "$CHAT_MODEL_TARGET"
report_file "$IMAGE_ENCODER_TARGET"
