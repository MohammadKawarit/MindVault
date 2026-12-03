package com.mindvault.domain.model

enum class OnDeviceModelSlot(
    val id: String,
    val displayName: String,
    val targetFileName: String,
    val importedFileNames: List<String>,
    val assetFallbackNames: List<String>,
    val minimumBytes: Long,
    val setupHint: String
) {
    CHAT_MODEL(
        id = "chat_model",
        displayName = "Offline chat model package",
        targetFileName = "chat_model.task",
        importedFileNames = listOf("chat_model.litertlm", "chat_model.task", "chat_model.onnx"),
        assetFallbackNames = listOf("gemma-2b-it-quantized.onnx"),
        minimumBytes = 5_000_000L,
        setupHint = "Install a packaged on-device chat model (.litertlm or .task). Legacy ONNX chat models are still supported as fallback."
    ),
    CHAT_TOKENIZER(
        id = "chat_tokenizer",
        displayName = "Legacy chat tokenizer",
        targetFileName = "chat_tokenizer.model",
        importedFileNames = listOf("chat_tokenizer.model", "tokenizer.model"),
        assetFallbackNames = listOf("tokenizer.model"),
        minimumBytes = 10_000L,
        setupHint = "Needed only for the legacy ONNX chat path."
    ),
    TEXT_EMBEDDER(
        id = "text_embedder",
        displayName = "Text embedding model",
        targetFileName = "text_encoder.onnx",
        importedFileNames = listOf("text_encoder.onnx"),
        assetFallbackNames = listOf("text_encoder.onnx"),
        minimumBytes = 1_000_000L,
        setupHint = "Required for semantic search over messages, docs, and metadata."
    ),
    TEXT_VOCAB(
        id = "text_vocab",
        displayName = "Embedding vocabulary",
        targetFileName = "vocab.txt",
        importedFileNames = listOf("vocab.txt"),
        assetFallbackNames = listOf("vocab.txt"),
        minimumBytes = 10_000L,
        setupHint = "Needed by the text embedding model tokenizer."
    ),
    IMAGE_EMBEDDER(
        id = "image_embedder",
        displayName = "Image embedding model",
        targetFileName = "image_encoder.onnx",
        importedFileNames = listOf("image_encoder.onnx"),
        assetFallbackNames = listOf("image_encoder.onnx"),
        minimumBytes = 1_000_000L,
        setupHint = "Needed for true visual photo search instead of metadata fallback."
    );

    val acceptedFileNames: List<String>
        get() = (importedFileNames + assetFallbackNames).distinct()

    companion object {
        fun fromId(id: String): OnDeviceModelSlot? = entries.firstOrNull { it.id == id }
    }
}
