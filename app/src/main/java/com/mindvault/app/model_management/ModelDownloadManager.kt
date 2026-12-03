package com.mindvault.app.model_management

import android.content.Context
import android.net.Uri
import com.mindvault.app.utils.AppLogger
import com.mindvault.domain.model.ModelMetadata
import com.mindvault.domain.model.OnDeviceModelSlot
import com.mindvault.domain.repository.ModelRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.io.InputStream
import kotlin.math.min
import java.util.zip.ZipInputStream

class ModelDownloadManager(private val context: Context, private val modelRepository: ModelRepository) {

    data class AiPackInstallResult(
        val success: Boolean,
        val message: String
    )

    private val TAG = "ModelDownloadManager"
    private val modelsDir = File(context.filesDir, "models") // Private app-specific directory

    init {
        if (!modelsDir.exists()) {
            modelsDir.mkdirs()
        }
    }

    suspend fun importModelFile(slot: OnDeviceModelSlot, sourceUri: Uri): OnDeviceModelStatus = withContext(Dispatchers.IO) {
        val preferredTargetName = resolveImportedFileName(slot, sourceUri.lastPathSegment)
        val localFile = File(modelsDir, preferredTargetName)
        try {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(localFile).use { output -> input.copyTo(output) }
            } ?: return@withContext OnDeviceModelStatus(
                slot = slot,
                ready = false,
                sourceLabel = "Import failed",
                sizeBytes = 0L,
                detail = "Could not read the selected file."
            )

            if (localFile.length() < slot.minimumBytes) {
                val importedSize = localFile.length()
                localFile.delete()
                return@withContext OnDeviceModelStatus(
                    slot = slot,
                    ready = false,
                    sourceLabel = "Rejected",
                    sizeBytes = importedSize,
                    detail = "The selected file is too small to be a real ${slot.displayName.lowercase()}."
                )
            }

            val checksum = calculateChecksum(localFile)
            modelRepository.saveModelMetadata(
                ModelMetadata(
                    id = slot.id,
                    version = "imported-${System.currentTimeMillis()}",
                    checksum = checksum,
                    downloadUrl = "",
                    filePath = localFile.absolutePath,
                    isActive = true
                )
            )
            inspectSlotStatus(slot)
        } catch (e: Exception) {
            localFile.delete()
            OnDeviceModelStatus(
                slot = slot,
                ready = false,
                sourceLabel = "Import failed",
                sizeBytes = 0L,
                detail = e.message ?: "Unknown error while importing file."
            )
        }
    }

    suspend fun importAiPack(sourceUri: Uri): String = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(sourceUri)?.use { inputStream ->
                return@withContext installAiPackFromStream(inputStream)
            } ?: return@withContext "Could not read the selected AI pack."
        } catch (e: Exception) {
            return@withContext e.message ?: "Failed to import AI pack."
        }
    }

    suspend fun downloadAiPackAndInstall(url: String, expectedChecksum: String = ""): AiPackInstallResult = withContext(Dispatchers.IO) {
        val tempFile = File.createTempFile("mindvault-ai-pack", ".zip", context.cacheDir)
        try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 60000
            }
            connection.connect()
            if (connection.responseCode !in 200..299) {
                return@withContext AiPackInstallResult(false, "AI pack download failed (${connection.responseCode}).")
            }

            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output -> input.copyTo(output) }
            }
            connection.disconnect()

            if (expectedChecksum.isNotBlank()) {
                val checksum = calculateChecksum(tempFile)
                if (!checksum.equals(expectedChecksum, ignoreCase = true)) {
                    tempFile.delete()
                    return@withContext AiPackInstallResult(false, "AI pack checksum did not match.")
                }
            }

            val message = tempFile.inputStream().use { installAiPackFromStream(it) }
            val statuses = getAllSlotStatuses()
            val success = statuses.hasUsableOfflineChat() &&
                statuses.any { it.slot == OnDeviceModelSlot.TEXT_EMBEDDER && it.ready } &&
                statuses.any { it.slot == OnDeviceModelSlot.TEXT_VOCAB && it.ready }
            return@withContext AiPackInstallResult(success, message)
        } catch (e: Exception) {
            return@withContext AiPackInstallResult(false, e.message ?: "Failed to download AI pack.")
        } finally {
            tempFile.delete()
        }
    }

    suspend fun downloadAndVerifyModel(metadata: ModelMetadata): Boolean = withContext(Dispatchers.IO) {
        val managedSlot = OnDeviceModelSlot.fromId(metadata.id)
        val fileName = managedSlot?.targetFileName ?: "${metadata.id}_${metadata.version}.bin"
        val localFile = File(modelsDir, fileName)

        if (localFile.exists()) {
            val currentChecksum = calculateChecksum(localFile)
            if (currentChecksum == metadata.checksum) {
                AppLogger.d(TAG, "Model ${metadata.id} version ${metadata.version} already exists and verified.")
                return@withContext true
            } else {
                AppLogger.w(TAG, "Checksum mismatch for existing model ${metadata.id}. Redownloading.")
                localFile.delete()
            }
        }

        try {
            AppLogger.d(TAG, "Downloading model ${metadata.id} from ${metadata.downloadUrl} to $localFile")
            val url = URL(metadata.downloadUrl)
            val connection = url.openConnection() as HttpURLConnection
            connection.connect()

            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                AppLogger.e(TAG, "Server returned HTTP ${connection.responseCode} for ${metadata.downloadUrl}")
                return@withContext false
            }

            val inputStream = connection.inputStream
            val outputStream = FileOutputStream(localFile)
            inputStream.copyTo(outputStream)
            outputStream.close()
            inputStream.close()

            val downloadedChecksum = calculateChecksum(localFile)
            if (downloadedChecksum == metadata.checksum) {
                AppLogger.d(TAG, "Model ${metadata.id} version ${metadata.version} downloaded and verified successfully.")
                // Update metadata with local file path
                modelRepository.saveModelMetadata(metadata.copy(filePath = localFile.absolutePath, isActive = true))
                return@withContext true
            } else {
                AppLogger.e(TAG, "Checksum mismatch after download for ${metadata.id}. Expected ${metadata.checksum}, got $downloadedChecksum")
                localFile.delete() // Delete corrupted file
                return@withContext false
            }

        } catch (e: Exception) {
            AppLogger.e(TAG, "Error downloading or verifying model ${metadata.id}: ${e.message}", e)
            localFile.delete()
            return@withContext false
        }
    }

    suspend fun getAllSlotStatuses(): List<OnDeviceModelStatus> = withContext(Dispatchers.IO) {
        OnDeviceModelSlot.entries.map { inspectSlotStatus(it) }
    }

    suspend fun inspectSlotStatus(slot: OnDeviceModelSlot): OnDeviceModelStatus = withContext(Dispatchers.IO) {
        val importedFile = slot.importedFileNames
            .asSequence()
            .map { File(modelsDir, it) }
            .firstOrNull { it.exists() && it.length() >= slot.minimumBytes }
            ?: slot.importedFileNames
                .asSequence()
                .map { File(modelsDir, it) }
                .firstOrNull { it.exists() }
        if (importedFile != null) {
            val importedSize = importedFile.length()
            val ready = importedSize >= slot.minimumBytes
            return@withContext OnDeviceModelStatus(
                slot = slot,
                ready = ready,
                sourceLabel = "Imported file",
                sizeBytes = importedSize,
                detail = if (ready) {
                    "Using ${importedFile.name} from app storage."
                } else {
                    "Imported file is too small. Replace it with a real ${slot.displayName.lowercase()}."
                },
                resolvedFileName = importedFile.name
            )
        }

        for (assetName in slot.assetFallbackNames) {
            val assetSize = readAssetSizeUpToThreshold(assetName, slot.minimumBytes)
            if (assetSize > 0L) {
                val ready = assetSize >= slot.minimumBytes
                return@withContext OnDeviceModelStatus(
                    slot = slot,
                    ready = ready,
                    sourceLabel = "Bundled asset",
                    sizeBytes = assetSize,
                    detail = if (ready) {
                        "Using bundled asset $assetName."
                    } else {
                        "Bundled asset exists but looks like a placeholder."
                    },
                    resolvedFileName = assetName
                )
            }
        }

        OnDeviceModelStatus(
            slot = slot,
            ready = false,
            sourceLabel = "Missing",
            sizeBytes = 0L,
            detail = slot.setupHint,
            resolvedFileName = null
        )
    }

    fun getModelsDirectoryPath(): String = modelsDir.absolutePath

    private fun calculateChecksum(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buffer = ByteArray(8192)
            var bytesRead: Int
            while (fis.read(buffer).also { bytesRead = it } != -1) {
                digest.update(buffer, 0, bytesRead)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun getLocalModelFile(metadata: ModelMetadata): File? = withContext(Dispatchers.IO) {
        val localFile = File(metadata.filePath)
        if (localFile.exists() && calculateChecksum(localFile) == metadata.checksum) {
            return@withContext localFile
        } else {
            return@withContext null
        }
    }

    private fun readAssetSizeUpToThreshold(assetName: String, threshold: Long): Long {
        runCatching {
            context.assets.openFd(assetName).use { descriptor ->
                return descriptor.length
            }
        }
        return try {
            context.assets.open(assetName).use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val read = input.read(buffer, 0, min(buffer.size.toLong(), threshold + 1 - total).toInt())
                    if (read <= 0) break
                    total += read
                    if (total >= threshold + 1) break
                }
                total
            }
        } catch (_: Exception) {
            0L
        }
    }

    private suspend fun installAiPackFromStream(inputStream: InputStream): String {
        val imported = mutableListOf<String>()
        val rejected = mutableListOf<String>()
        val slotByAcceptedNames = OnDeviceModelSlot.entries.flatMap { slot ->
            slot.acceptedFileNames.map { name -> name to slot }
        }.toMap()

        ZipInputStream(inputStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val fileName = entry.name.substringAfterLast('/').substringAfterLast('\\')
                    val slot = slotByAcceptedNames[fileName]
                    if (slot != null) {
                        val targetFile = File(modelsDir, resolveImportedFileName(slot, fileName))
                        FileOutputStream(targetFile).use { output -> zip.copyTo(output) }
                        if (targetFile.length() >= slot.minimumBytes) {
                            val checksum = calculateChecksum(targetFile)
                            modelRepository.saveModelMetadata(
                                ModelMetadata(
                                    id = slot.id,
                                    version = "pack-${System.currentTimeMillis()}",
                                    checksum = checksum,
                                    downloadUrl = "",
                                    filePath = targetFile.absolutePath,
                                    isActive = true
                                )
                            )
                            imported.add(slot.displayName)
                        } else {
                            targetFile.delete()
                            rejected.add(slot.displayName)
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        return when {
            imported.isEmpty() && rejected.isEmpty() ->
                "No supported model files were found in that AI pack."
            rejected.isEmpty() ->
                "AI pack installed: ${imported.joinToString(", ")}. Restart the app, then re-index your data."
            imported.isEmpty() ->
                "The AI pack was found, but the model files looked incomplete or too small."
            else ->
                "AI pack partially installed. Ready: ${imported.joinToString(", ")}. Replace: ${rejected.joinToString(", ")}."
        }
    }

    private fun resolveImportedFileName(slot: OnDeviceModelSlot, incomingName: String?): String {
        val normalized = incomingName?.substringAfterLast('/')?.substringAfterLast('\\')
        return when {
            normalized != null && slot.importedFileNames.contains(normalized) -> normalized
            else -> slot.targetFileName
        }
    }

    private fun List<OnDeviceModelStatus>.hasUsableOfflineChat(): Boolean {
        val packagedChatReady = any {
            it.slot == OnDeviceModelSlot.CHAT_MODEL &&
                it.ready &&
                (
                    it.resolvedFileName?.endsWith(".task", ignoreCase = true) == true ||
                        it.resolvedFileName?.endsWith(".litertlm", ignoreCase = true) == true
                    )
        }
        val legacyChatReady = any {
            it.slot == OnDeviceModelSlot.CHAT_MODEL &&
                it.ready &&
                it.resolvedFileName?.endsWith(".onnx", ignoreCase = true) == true
        } && any { it.slot == OnDeviceModelSlot.CHAT_TOKENIZER && it.ready }
        return packagedChatReady || legacyChatReady
    }
}
