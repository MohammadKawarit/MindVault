package com.mindvault.worker.indexing

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.location.Geocoder
import android.media.FaceDetector
import android.provider.MediaStore
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.mindvault.domain.subscription.SubscriptionStatus
import com.mindvault.domain.model.Document
import com.mindvault.domain.model.DocumentStatus
import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.EmbeddingRepository
import com.mindvault.domain.repository.PreferenceRepository
import com.mindvault.domain.repository.VectorSearchRepository
import com.mindvault.domain.service.EmbeddingService
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.UUID
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

class ImageIndexingWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val documentRepository: DocumentRepository by inject()
    private val embeddingRepository: EmbeddingRepository by inject()
    private val vectorSearchRepository: VectorSearchRepository by inject()
    private val embeddingService: EmbeddingService by inject()
    private val preferenceRepository: PreferenceRepository by inject()
    private val subscriptionStatus: SubscriptionStatus by inject()
    private val imageLabeler by lazy {
        ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.65f)
                .build()
        )
    }

    override suspend fun doWork(): Result {
        if (!preferenceRepository.isIndexingEnabled("images")) {
            Log.d(TAG, "Image indexing is disabled by user preference.")
            return Result.success()
        }

        // Check subscription limits
        if (!subscriptionStatus.isProUser()) {
            val currentImageCount = documentRepository.getImageCount("image/jpeg") // Assuming images are jpeg
            if (currentImageCount >= subscriptionStatus.getImageLimit()) {
                Log.d(TAG, "Image indexing skipped: Free tier image limit (${subscriptionStatus.getImageLimit()}) reached.")
                return Result.failure(workDataOf("error" to "Free tier image limit reached."))
            }
        }

        val contentResolver = applicationContext.contentResolver
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT
        )

        val lastIndexedTimestamp = preferenceRepository.getLastIndexedTimestamp("images")
        val selection = "${MediaStore.Images.Media.DATE_MODIFIED} > ?"
        val selectionArgs = arrayOf((lastIndexedTimestamp / 1000).toString())

        val cursor = contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )

        val currentRunTimestamp = System.currentTimeMillis()

        return try {
            cursor?.use {
                val idColumn = it.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameColumn = it.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val mimeTypeColumn = it.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val sizeColumn = it.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val dateModifiedColumn = it.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
                val dateTakenColumn = it.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val widthColumn = it.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val heightColumn = it.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                var processed = 0

                while (it.moveToNext()) {
                    if (processed >= MAX_ITEMS_PER_RUN) {
                        Log.w(TAG, "Image indexing cap reached ($MAX_ITEMS_PER_RUN). Remaining items deferred to next run.")
                        break
                    }
                    val id = it.getLong(idColumn)
                    val name = it.getString(nameColumn)
                    val mimeType = it.getString(mimeTypeColumn).orEmpty().ifBlank { "image/jpeg" }
                    val size = it.getLong(sizeColumn)
                    val dateModified = it.getLong(dateModifiedColumn)
                    val dateTakenMillis = it.getLong(dateTakenColumn).takeIf { value -> value > 0L }
                    val width = it.getInt(widthColumn)
                    val height = it.getInt(heightColumn)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id
                    )

                    val document = Document(
                        id = UUID.randomUUID().toString(),
                        uri = contentUri,
                        name = name,
                        mimeType = mimeType,
                        size = size,
                        lastModified = dateModified,
                        indexedAt = null,
                        status = DocumentStatus.PENDING
                    )
                    documentRepository.addDocument(document)

                    val options = BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                    }
                    contentResolver.openInputStream(contentUri)?.use { `is` ->
                        BitmapFactory.decodeStream(`is`, null, options)
                    }

                    options.inSampleSize = calculateInSampleSize(options, 224, 224)
                    options.inJustDecodeBounds = false

                    val bitmap = contentResolver.openInputStream(contentUri)?.use { `is` ->
                        BitmapFactory.decodeStream(`is`, null, options)
                    }

                    val richImageSearchText = buildImageSearchText(
                        contentUri = contentUri,
                        displayName = name,
                        mimeType = mimeType,
                        dateModifiedSeconds = dateModified,
                        dateTakenMillis = dateTakenMillis,
                        width = if (width > 0) width else bitmap?.width ?: 0,
                        height = if (height > 0) height else bitmap?.height ?: 0,
                        bitmap = bitmap
                    )
                    val embeddings = mutableListOf<com.mindvault.domain.model.EmbeddingVector>()
                    embeddings.add(
                        embeddingService.generateEmbedding(richImageSearchText).copy(documentId = document.id)
                    )
                    if (bitmap != null) {
                        embeddings.add(
                            embeddingService.generateImageEmbedding(bitmap)
                                .copy(documentId = document.id, textSegment = "[IMAGE] $richImageSearchText")
                        )
                    }
                    embeddingRepository.addEmbeddings(embeddings)
                    vectorSearchRepository.addEmbeddingVectors(embeddings)

                    if (bitmap == null) {
                        Log.w(TAG, "Could not decode bitmap for image: $name. Indexed with metadata only.")
                    }
                    documentRepository.updateDocument(document.copy(status = DocumentStatus.INDEXED, indexedAt = System.currentTimeMillis()))
                    processed++
                }
            }
            preferenceRepository.setLastIndexedTimestamp("images", currentRunTimestamp)
            Result.success()
        } catch (ce: CancellationException) {
            // WorkManager cancelled this run (e.g. replaced by a new one or app shutdown).
            // Don't treat this as an error in logs or index health.
            Log.i(TAG, "Image indexing cancelled", ce)
            throw ce
        } catch (e: Exception) {
            val msg = e.message ?: ""
            Log.e(TAG, "Error indexing images", e)
            Result.failure(workDataOf("error" to (msg.ifEmpty { "Unknown image indexing error" })))
        }
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val (height: Int, width: Int) = options.outHeight to options.outWidth
        var inSampleSize = 1

        if (height > reqHeight || width > reqWidth) {
            val halfHeight: Int = height / 2
            val halfWidth: Int = width / 2

            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private suspend fun buildImageSearchText(
        contentUri: android.net.Uri,
        displayName: String,
        mimeType: String,
        dateModifiedSeconds: Long,
        dateTakenMillis: Long?,
        width: Int,
        height: Int,
        bitmap: Bitmap?
    ): String {
        val tokens = mutableListOf<String>()
        tokens.add("image")
        tokens.add("photo")
        tokens.add("media type $mimeType")
        tokens.add("filename $displayName")
        tokens.add("name ${displayName.substringBeforeLast('.')}")

        val normalizedName = displayName
            .lowercase(Locale.getDefault())
            .replace('_', ' ')
            .replace('-', ' ')
        tokens.add("keywords $normalizedName")

        val dateMillis = dateModifiedSeconds * 1000
        tokens.add("modifiedAt $dateMillis")
        tokens.addAll(buildDateTokens(dateTakenMillis ?: dateMillis))

        if (width > 0 && height > 0) {
            tokens.add("resolution ${width}x$height")
            when {
                width > height -> tokens.add("landscape photo")
                height > width -> tokens.add("portrait photo")
                else -> tokens.add("square photo")
            }
        }

        val exifSummary = readExifLocationSummary(contentUri)
        if (exifSummary.isNotBlank()) {
            tokens.add(exifSummary)
        }

        val faceCount = bitmap?.let { detectFaceCount(it) } ?: 0
        if (faceCount > 0) {
            tokens.add("contains people")
            tokens.add("contains person")
            tokens.add("portrait")
            if (faceCount > 1) {
                tokens.add("group photo")
            } else {
                tokens.add("single person photo")
            }
        }

        val labels = bitmap?.let { detectImageLabels(it) }.orEmpty()
        if (labels.isNotEmpty()) {
            tokens.add("labels ${labels.joinToString(", ")}")
            labels.forEach { label -> tokens.add("object $label") }
        }

        val dominantColors = bitmap?.let { detectDominantColors(it) }.orEmpty()
        if (dominantColors.isNotEmpty()) {
            tokens.add("colors ${dominantColors.joinToString(", ")}")
            dominantColors.forEach { color -> tokens.add("dominant color $color") }
        }

        return tokens.joinToString(". ")
    }

    private fun buildDateTokens(dateMillis: Long): List<String> {
        return try {
            val date = Instant.ofEpochMilli(dateMillis).atZone(ZoneId.systemDefault())
            val monthName = date.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
            val season = when (date.monthValue) {
                12, 1, 2 -> "winter"
                3, 4, 5 -> "spring"
                6, 7, 8 -> "summer"
                else -> "autumn"
            }
            buildList {
                add("year ${date.year}")
                add("month $monthName")
                add("day ${date.dayOfMonth}")
                add("${date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())} photo")
                add("$season photo")
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun readExifLocationSummary(contentUri: android.net.Uri): String {
        return try {
            applicationContext.contentResolver.openInputStream(contentUri)?.use { inputStream ->
                val exif = ExifInterface(inputStream)
                val latLong = FloatArray(2)
                if (!exif.getLatLong(latLong)) {
                    return@use ""
                }
                val latitude = latLong[0].toDouble()
                val longitude = latLong[1].toDouble()
                val locationParts = mutableListOf<String>()
                locationParts.add("location latitude $latitude longitude $longitude")

                if (Geocoder.isPresent()) {
                    @Suppress("DEPRECATION")
                    val addresses = Geocoder(applicationContext, Locale.getDefault())
                        .getFromLocation(latitude, longitude, 1)
                    val address = addresses?.firstOrNull()
                    val city = address?.locality ?: address?.subAdminArea
                    val country = address?.countryName
                    if (!city.isNullOrBlank()) locationParts.add("city $city")
                    if (!country.isNullOrBlank()) locationParts.add("country $country")
                }
                locationParts.joinToString(". ")
            } ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun detectFaceCount(bitmap: android.graphics.Bitmap): Int {
        return try {
            val working = bitmap.copy(android.graphics.Bitmap.Config.RGB_565, false) ?: return 0
            val maxFaces = 8
            val faces = arrayOfNulls<FaceDetector.Face>(maxFaces)
            FaceDetector(working.width, working.height, maxFaces).findFaces(working, faces)
        } catch (_: Exception) {
            0
        }
    }

    private suspend fun detectImageLabels(bitmap: android.graphics.Bitmap): List<String> {
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val labels = imageLabeler.process(image).await()
            labels
                .filter { it.confidence >= 0.65f }
                .map { it.text.lowercase(Locale.getDefault()) }
                .distinct()
                .take(12)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun detectDominantColors(bitmap: Bitmap): List<String> {
        return try {
            val stepX = (bitmap.width / 24).coerceAtLeast(1)
            val stepY = (bitmap.height / 24).coerceAtLeast(1)
            val buckets = linkedMapOf(
                "red" to 0,
                "orange" to 0,
                "yellow" to 0,
                "green" to 0,
                "blue" to 0,
                "purple" to 0,
                "pink" to 0,
                "brown" to 0,
                "black" to 0,
                "white" to 0,
                "gray" to 0
            )

            for (x in 0 until bitmap.width step stepX) {
                for (y in 0 until bitmap.height step stepY) {
                    val pixel = bitmap.getPixel(x, y)
                    val name = colorBucketName(pixel)
                    buckets[name] = (buckets[name] ?: 0) + 1
                }
            }

            buckets.entries
                .sortedByDescending { it.value }
                .filter { it.value > 0 }
                .take(3)
                .map { it.key }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun colorBucketName(pixel: Int): String {
        val hsv = FloatArray(3)
        Color.colorToHSV(pixel, hsv)
        val brightness = hsv[2]
        val saturation = hsv[1]
        val hue = hsv[0]

        if (brightness <= 0.18f) return "black"
        if (brightness >= 0.90f && saturation <= 0.12f) return "white"
        if (saturation <= 0.18f) return "gray"
        if (hue < 15f || hue >= 345f) return "red"
        if (hue < 35f) return "orange"
        if (hue < 70f) return "yellow"
        if (hue < 170f) return "green"
        if (hue < 250f) return "blue"
        if (hue < 290f) return "purple"
        if (hue < 345f) return if (brightness < 0.55f) "brown" else "pink"
        return "gray"
    }

    companion object {
        const val WORK_NAME = "ImageIndexingWork"
        private const val TAG = "ImageIndexingWorker"
        private const val MAX_ITEMS_PER_RUN = 300
    }
}
