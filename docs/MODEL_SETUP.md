# Model setup

MindVault can now auto-download an AI pack in the app. For local source builds, the strongest ready-made modern chat models are increasingly distributed as LiteRT-LM (`.litertlm`), while the text-search path still uses ONNX assets.

## What is already public and easy

These files can be fetched automatically:

- `text_encoder.onnx`
  Source: `sentence-transformers/all-MiniLM-L6-v2`
- `vocab.txt`
  Source: `sentence-transformers/all-MiniLM-L6-v2`

The repo includes a helper script for those public assets:

```bash
./scripts/setup_ai_assets.sh
```

## Modern offline chat path

For chat, the repo is being moved toward packaged Android model formats:

- `chat_model.litertlm`
  This is the most promising path for ready-made modern mobile Gemma models.
- `chat_model.task`
  This still works with the current MediaPipe-style runtime path in the app.
- `tokenizer.model`
  Only needed for the legacy ONNX chat fallback.
- `image_encoder.onnx`
  This is optional in the current app. If missing, image search falls back to descriptor-based retrieval. Do not drop in an arbitrary image encoder unless it is intentionally compatible with your search strategy.

## Recommended local setup

1. Install the public text-search assets:

   ```bash
   ./scripts/setup_ai_assets.sh
   ```

2. If you have Gemma access, add `HF_TOKEN` so the script can fetch `tokenizer.model`:

   ```bash
   HF_TOKEN=hf_your_token ./scripts/setup_ai_assets.sh
   ```

3. For a ready-made modern chat model, build an AI pack with `chat_model.litertlm`:

   ```bash
   ./scripts/build_ai_pack.sh
   ```

   The default preset downloads the official ready-made LiteRT-LM Gemma 4 E2B model from LiteRT Community on Hugging Face.

4. If you are using the current MediaPipe-style packaged chat path, install or auto-download an AI pack that contains `chat_model.task`.

5. If you are intentionally using the legacy ONNX chat path, provide a compatible chat model ONNX from a trusted source or your own export:

   ```bash
   HF_TOKEN=hf_your_token \
   CHAT_MODEL_PATH=/absolute/path/to/chat_model.onnx \
   ./scripts/setup_ai_assets.sh
   ```

6. Optionally provide an image encoder:

   ```bash
   IMAGE_ENCODER_PATH=/absolute/path/to/image_encoder.onnx \
   ./scripts/setup_ai_assets.sh
   ```

## Important note

If you only install `text_encoder.onnx` and `vocab.txt`, search will work much better, but chat will still fall back until a packaged chat model is installed.
