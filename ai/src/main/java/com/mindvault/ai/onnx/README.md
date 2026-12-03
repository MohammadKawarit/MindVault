# ONNX Runtime integration

This directory contains the ONNX Runtime integration for the MindVault app.

## Model

- `text_encoder.onnx` and `vocab.txt` can be populated from a public MiniLM release.
- `tokenizer.model` for Gemma is gated and only needed for the legacy ONNX chat fallback.
- `gemma-2b-it-quantized.onnx` is now a legacy fallback path, not the preferred on-device chat runtime.
- `image_encoder.onnx` is optional in the current app and remains a placeholder unless you provide one intentionally.

For a practical local setup flow, see `docs/MODEL_SETUP.md` at the repository root.

## Production checklist

1. **Replace the placeholder**
   Use a quantized ONNX model (e.g. INT8) from a trusted source or export from your training pipeline.

2. **Validate on device**
   Run on target devices (especially low-end) to confirm memory use and inference time; the benchmarking module can help.

3. **Versioning and updates**
   Consider a simple version/checksum in assets or a small metadata file so the app can detect and optionally download model updates.

4. **QA model (Gemma)**
   Gemma runs on-device and is resource-heavy. Document minimum RAM/CPU expectations and consider a fallback (e.g. summary-only or optional cloud QA) for low-end devices.

## Errors at runtime

- If embedding or QA fails (e.g. model load, OOM), the use cases catch exceptions and return safe defaults (empty search results, friendly error message in chat).
- Log failures in your analytics or crash reporting to track device/model issues.
