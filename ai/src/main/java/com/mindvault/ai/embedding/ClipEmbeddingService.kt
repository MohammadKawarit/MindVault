package com.mindvault.ai.embedding

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.FaceDetector
import android.util.Log
import com.mindvault.ai.runtime.ManagedModelResolver
import com.mindvault.domain.model.EmbeddingVector
import com.mindvault.domain.model.OnDeviceModelSlot
import com.mindvault.domain.service.EmbeddingService
import com.mindvault.ai.tokenization.wordpiece.WordpieceTokenizer
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.tasks.await
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.Collections
import java.util.Locale
import java.util.UUID
import kotlin.math.sqrt

class ClipEmbeddingService(private val context: Context) : EmbeddingService {

    private var textSession: OrtSession? = null
    private var imageSession: OrtSession? = null
    private val ortEnvironment = OrtEnvironment.getEnvironment()
    private val modelResolver = ManagedModelResolver(context)
    private val tokenizer: WordpieceTokenizer?
    private val imageLabeler by lazy {
        ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.65f)
                .build()
        )
    }

    init {
        textSession = loadSession(OnDeviceModelSlot.TEXT_EMBEDDER)
        imageSession = loadSession(OnDeviceModelSlot.IMAGE_EMBEDDER)
        tokenizer = try {
            modelResolver.openStream(OnDeviceModelSlot.TEXT_VOCAB)?.use { WordpieceTokenizer(it) }
        } catch (e: Exception) {
            Log.w(TAG, "Could not load vocab.txt", e)
            null
        }
    }

    private fun loadSession(slot: OnDeviceModelSlot): OrtSession? {
        return try {
            val bytes = modelResolver.loadBytes(slot)
            if (bytes == null || bytes.isEmpty()) {
                Log.w(TAG, "Model ${slot.displayName} is unavailable; embedding model not loaded.")
                null
            } else {
                ortEnvironment.createSession(bytes)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not load ONNX model ${slot.displayName}", e)
            null
        }
    }

    override suspend fun generateEmbedding(text: String): EmbeddingVector {
        val tok = tokenizer ?: throw IllegalStateException("Text tokenizer not loaded. Add vocab.txt to app assets.")
        val session = textSession ?: throw IllegalStateException("Text encoder model not loaded. Add a valid text_encoder.onnx to app assets.")
        val startTime = System.currentTimeMillis()
        Log.d(TAG, "Starting text embedding generation for text: ${text.take(50)}...")

        val sequenceLength = 256
        val padTokenId = tok.getPadTokenId().toLong()
        val tokens = tok.tokenize(text).take(sequenceLength)
        val tokenIds = tok.convertTokensToIds(tokens)
        val paddedTokenIds = MutableList(sequenceLength) { padTokenId }
        for (i in tokenIds.indices.take(sequenceLength)) {
            paddedTokenIds[i] = tokenIds[i]
        }
        val attentionMask = LongArray(sequenceLength) { idx ->
            if (idx < tokenIds.size) 1L else 0L
        }
        val tokenTypeIds = LongArray(sequenceLength) { 0L }

        val inputIdsTensor = OnnxTensor.createTensor(
            ortEnvironment,
            LongBuffer.wrap(paddedTokenIds.toLongArray()),
            longArrayOf(1, sequenceLength.toLong())
        )
        val attentionMaskTensor = OnnxTensor.createTensor(
            ortEnvironment,
            LongBuffer.wrap(attentionMask),
            longArrayOf(1, sequenceLength.toLong())
        )
        val tokenTypeIdsTensor = OnnxTensor.createTensor(
            ortEnvironment,
            LongBuffer.wrap(tokenTypeIds),
            longArrayOf(1, sequenceLength.toLong())
        )

        val inputs = mutableMapOf<String, OnnxTensor>()
        val inputNames = session.inputNames
        if (inputNames.contains("input_ids")) inputs["input_ids"] = inputIdsTensor
        if (inputNames.contains("attention_mask")) inputs["attention_mask"] = attentionMaskTensor
        if (inputNames.contains("token_type_ids")) inputs["token_type_ids"] = tokenTypeIdsTensor
        if (inputNames.contains("input")) inputs["input"] = inputIdsTensor
        if (inputs.isEmpty()) {
            throw IllegalStateException("Unsupported text model inputs: $inputNames")
        }

        val embedding = try {
            session.run(inputs).use { result ->
                // OrtSession.Result is Iterable<Map.Entry<String, OnnxValue>>
                val firstOutput = result.iterator().asSequence().firstOrNull()?.value
                    ?: throw IllegalStateException("Text model returned no outputs")
                val tensor = firstOutput as? OnnxTensor
                    ?: throw IllegalStateException("Expected OnnxTensor output but got ${firstOutput.javaClass}")
                extractSentenceEmbedding(tensor.value, attentionMask)
            }
        } catch (e: Exception) {
            Log.e(TAG, "ONNX text embedding failed, falling back to pseudo-vector: ${e.message}", e)
            // Fallback to lightweight hash-based vector so indexing never crashes.
            pseudoVectorFromText(text, 384)
        }

        val endTime = System.currentTimeMillis()
        Log.d(TAG, "Finished text embedding generation in ${endTime - startTime} ms.")

        return EmbeddingVector(
            id = UUID.randomUUID().toString(),
            documentId = "",
            textSegment = text,
            vector = embedding,
            generatedAt = System.currentTimeMillis()
        )
    }

    override suspend fun generateImageEmbedding(bitmap: Bitmap): EmbeddingVector {
        val session = imageSession
        if (session == null) {
            return generateImageEmbeddingFallback(bitmap)
        }
        val startTime = System.currentTimeMillis()
        Log.d(TAG, "Starting image embedding generation for bitmap size: ${bitmap.width}x${bitmap.height}...")

        val preprocessedBitmap = preprocessImage(bitmap)
        val inputTensor = bitmapToTensor(preprocessedBitmap)

        val inputs = Collections.singletonMap("input", inputTensor)
        val imgResult = session.run(inputs)
        val imgOutput0 = (imgResult as java.util.List<*>).get(0)
        val imgTensor = (imgOutput0 as java.util.Optional<*>).get() as OnnxTensor
        val embedding = imgTensor.value as Array<FloatArray>

        val endTime = System.currentTimeMillis()
        Log.d(TAG, "Finished image embedding generation in ${endTime - startTime} ms.")

        return EmbeddingVector(
            id = UUID.randomUUID().toString(),
            documentId = "",
            textSegment = "[IMAGE]",
            vector = embedding[0],
            generatedAt = System.currentTimeMillis()
        )
    }

    private suspend fun generateImageEmbeddingFallback(bitmap: Bitmap): EmbeddingVector {
        val labels = detectImageLabels(bitmap)
        val faceCount = detectFaceCount(bitmap)
        val descriptor = buildImageDescriptor(labels, faceCount)

        return try {
            val textEmbedding = generateEmbedding(descriptor)
            textEmbedding.copy(textSegment = "[IMAGE] $descriptor")
        } catch (e: Exception) {
            val pseudo = pseudoVectorFromText(descriptor, 384)
            EmbeddingVector(
                id = UUID.randomUUID().toString(),
                documentId = "",
                textSegment = "[IMAGE] $descriptor",
                vector = pseudo,
                generatedAt = System.currentTimeMillis()
            )
        }
    }

    private fun preprocessImage(bitmap: Bitmap): Bitmap {
        val targetWidth = 224
        val targetHeight = 224
        val matrix = Matrix()
        matrix.postScale(
            targetWidth.toFloat() / bitmap.width,
            targetHeight.toFloat() / bitmap.height
        )
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun bitmapToTensor(bitmap: Bitmap): OnnxTensor {
        val width = bitmap.width
        val height = bitmap.height
        val size = 3 * width * height
        val floatBuffer = FloatBuffer.allocate(size)
        floatBuffer.rewind()

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val mean = floatArrayOf(0.48145466f, 0.4578275f, 0.40821073f)
        val std = floatArrayOf(0.26862954f, 0.26130258f, 0.27577711f)

        for (c in 0..2) {
            for (h in 0 until height) {
                for (w in 0 until width) {
                    val idx = h * width + w
                    val pixel = pixels[idx]
                    val channelValue = when (c) {
                        0 -> ((pixel shr 16) and 0xFF) / 255.0f
                        1 -> ((pixel shr 8) and 0xFF) / 255.0f
                        else -> (pixel and 0xFF) / 255.0f
                    }
                    floatBuffer.put((channelValue - mean[c]) / std[c])
                }
            }
        }
        floatBuffer.rewind()

        return OnnxTensor.createTensor(
            ortEnvironment,
            floatBuffer,
            longArrayOf(1, 3, height.toLong(), width.toLong())
        )
    }

    override suspend fun calculateSimilarity(vector1: FloatArray, vector2: FloatArray): Float {
        var dotProduct = 0.0f
        var norm1 = 0.0f
        var norm2 = 0.0f
        for (i in vector1.indices) {
            dotProduct += vector1[i] * vector2[i]
            norm1 += vector1[i] * vector1[i]
            norm2 += vector2[i] * vector2[i]
        }
        val magnitude = sqrt(norm1) * sqrt(norm2)
        return if (magnitude != 0.0f) dotProduct / magnitude else 0.0f
    }

    private fun extractSentenceEmbedding(outputValue: Any, attentionMask: LongArray): FloatArray {
        return when (outputValue) {
            is Array<*> -> {
                val first = outputValue.firstOrNull()
                when (first) {
                    is FloatArray -> normalize(first)
                    is Array<*> -> {
                        @Suppress("UNCHECKED_CAST")
                        val tokenEmbeddings = outputValue as Array<Array<FloatArray>>
                        val tokens = tokenEmbeddings.firstOrNull().orEmpty()
                        meanPoolAndNormalize(tokens, attentionMask)
                    }
                    else -> throw IllegalStateException("Unsupported embedding output format: ${first?.javaClass}")
                }
            }
            else -> throw IllegalStateException("Unsupported embedding output type: ${outputValue.javaClass}")
        }
    }

    private fun meanPoolAndNormalize(tokenEmbeddings: Array<out FloatArray>, attentionMask: LongArray): FloatArray {
        if (tokenEmbeddings.isEmpty()) {
            throw IllegalStateException("Model returned empty token embeddings")
        }
        val hiddenSize = tokenEmbeddings[0].size
        val pooled = FloatArray(hiddenSize)
        var count = 0

        val limit = minOf(tokenEmbeddings.size, attentionMask.size)
        for (i in 0 until limit) {
            if (attentionMask[i] == 0L) continue
            val token = tokenEmbeddings[i]
            for (j in 0 until hiddenSize) {
                pooled[j] += token[j]
            }
            count++
        }
        if (count == 0) return normalize(tokenEmbeddings[0])
        for (j in 0 until hiddenSize) {
            pooled[j] /= count.toFloat()
        }
        return normalize(pooled)
    }

    private fun normalize(vector: FloatArray): FloatArray {
        var norm = 0f
        for (v in vector) norm += v * v
        if (norm <= 0f) return vector
        val scale = 1f / sqrt(norm)
        return FloatArray(vector.size) { i -> vector[i] * scale }
    }

    private suspend fun detectImageLabels(bitmap: Bitmap): List<String> {
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            imageLabeler.process(image).await()
                .map { it.text.lowercase(Locale.getDefault()) }
                .distinct()
                .take(12)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun detectFaceCount(bitmap: Bitmap): Int {
        return try {
            val working = bitmap.copy(Bitmap.Config.RGB_565, false) ?: return 0
            val maxFaces = 8
            val faces = arrayOfNulls<FaceDetector.Face>(maxFaces)
            FaceDetector(working.width, working.height, maxFaces).findFaces(working, faces)
        } catch (_: Exception) {
            0
        }
    }

    private fun buildImageDescriptor(labels: List<String>, faceCount: Int): String {
        val tokens = mutableListOf("image", "photo")
        if (labels.isNotEmpty()) {
            tokens.add("labels ${labels.joinToString(", ")}")
            labels.forEach { label -> tokens.add("object $label") }
        }
        if (faceCount > 0) {
            tokens.add("contains person")
            tokens.add("contains people")
            if (faceCount > 1) tokens.add("group photo") else tokens.add("single person photo")
        }
        return tokens.joinToString(". ")
    }

    private fun pseudoVectorFromText(text: String, dimensions: Int): FloatArray {
        val vector = FloatArray(dimensions)
        val tokens = text.lowercase(Locale.getDefault()).split(Regex("\\W+")).filter { it.isNotBlank() }
        for (token in tokens) {
            val idx = (token.hashCode() and Int.MAX_VALUE) % dimensions
            vector[idx] += 1.0f
        }
        return normalize(vector)
    }

    companion object {
        private const val TAG = "ClipEmbeddingService"
    }
}
