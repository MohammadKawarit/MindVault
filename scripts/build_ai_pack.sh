#!/usr/bin/env bash

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DIST_DIR="$ROOT_DIR/dist"
STAGING_DIR="$DIST_DIR/ai-pack"
ZIP_PATH="$DIST_DIR/mindvault-ai-pack.zip"

TEXT_ENCODER_SOURCE="$ROOT_DIR/ai/src/main/assets/text_encoder.onnx"
TEXT_VOCAB_SOURCE="$ROOT_DIR/ai/src/main/assets/vocab.txt"
IMAGE_ENCODER_SOURCE="${IMAGE_ENCODER_SOURCE:-$ROOT_DIR/ai/src/main/assets/image_encoder.onnx}"

CHAT_MODEL_PRESET="${CHAT_MODEL_PRESET:-gemma4-e2b}"
READY_CHAT_MODEL_URL="${READY_CHAT_MODEL_URL:-}"
READY_CHAT_MODEL_PATH="${READY_CHAT_MODEL_PATH:-}"

usage() {
  cat <<'EOF'
Usage:
  ./scripts/build_ai_pack.sh

What this script does:
  - Creates dist/mindvault-ai-pack.zip
  - Includes the existing public text-search assets
  - Downloads or copies a ready-made LiteRT-LM chat model as chat_model.litertlm
  - Optionally includes image_encoder.onnx if it exists and is non-empty

Supported environment variables:
  CHAT_MODEL_PRESET   Ready chat model preset. Default: gemma4-e2b
  READY_CHAT_MODEL_URL  Direct URL to a .litertlm model file
  READY_CHAT_MODEL_PATH Local path to a .litertlm model file
  IMAGE_ENCODER_SOURCE  Override image encoder source path

Built-in presets:
  gemma4-e2b -> litert-community/gemma-4-E2B-it-litert-lm / gemma-4-E2B-it.litertlm

Examples:
  ./scripts/build_ai_pack.sh
  READY_CHAT_MODEL_PATH=/tmp/chat_model.litertlm ./scripts/build_ai_pack.sh
EOF
}

require_tool() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Missing required tool: $1" >&2
    exit 1
  fi
}

default_preset_url() {
  case "$CHAT_MODEL_PRESET" in
    gemma4-e2b)
      echo "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm"
      ;;
    *)
      echo ""
      ;;
  esac
}

copy_or_download() {
  local source_path="$1"
  local source_url="$2"
  local target="$3"

  if [[ -n "$source_path" ]]; then
    echo "Copying $(basename "$source_path") into $(basename "$target")..."
    cp "$source_path" "$target"
    return 0
  fi

  if [[ -n "$source_url" ]]; then
    echo "Downloading $(basename "$target")..."
    curl -L --fail --progress-bar "$source_url" -o "$target"
    return 0
  fi

  echo "No chat model source was provided." >&2
  return 1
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
require_tool zip
require_tool wc

if [[ ! -s "$TEXT_ENCODER_SOURCE" || ! -s "$TEXT_VOCAB_SOURCE" ]]; then
  echo "text_encoder.onnx and vocab.txt must exist first. Run ./scripts/setup_ai_assets.sh" >&2
  exit 1
fi

mkdir -p "$STAGING_DIR"
rm -f "$ZIP_PATH"
rm -f "$STAGING_DIR"/*

cp "$TEXT_ENCODER_SOURCE" "$STAGING_DIR/text_encoder.onnx"
cp "$TEXT_VOCAB_SOURCE" "$STAGING_DIR/vocab.txt"

if [[ -s "$IMAGE_ENCODER_SOURCE" ]]; then
  cp "$IMAGE_ENCODER_SOURCE" "$STAGING_DIR/image_encoder.onnx"
fi

if [[ -z "$READY_CHAT_MODEL_URL" && -z "$READY_CHAT_MODEL_PATH" ]]; then
  READY_CHAT_MODEL_URL="$(default_preset_url)"
fi

copy_or_download "$READY_CHAT_MODEL_PATH" "$READY_CHAT_MODEL_URL" "$STAGING_DIR/chat_model.litertlm"

(
  cd "$STAGING_DIR"
  zip -r "$ZIP_PATH" . >/dev/null
)

echo "AI pack created at $ZIP_PATH"
echo "Contents:"
report_file "$STAGING_DIR/chat_model.litertlm"
report_file "$STAGING_DIR/text_encoder.onnx"
report_file "$STAGING_DIR/vocab.txt"
if [[ -f "$STAGING_DIR/image_encoder.onnx" ]]; then
  report_file "$STAGING_DIR/image_encoder.onnx"
fi
