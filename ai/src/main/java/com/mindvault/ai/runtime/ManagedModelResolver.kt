package com.mindvault.ai.runtime

import android.content.Context
import com.mindvault.domain.model.OnDeviceModelSlot
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

internal class ManagedModelResolver(private val context: Context) {

    private val modelsDir = File(context.filesDir, "models")

    fun loadBytes(slot: OnDeviceModelSlot): ByteArray? {
        val imported = importedFileFor(slot)
        if (imported != null && imported.exists() && imported.length() >= slot.minimumBytes) {
            return runCatching { imported.readBytes() }.getOrNull()
        }

        for (assetName in slot.assetFallbackNames) {
            val bytes = runCatching {
                context.assets.open(assetName).use { stream ->
                    val candidate = stream.readBytes()
                    if (candidate.size.toLong() >= slot.minimumBytes) candidate else null
                }
            }.getOrNull()
            if (bytes != null) {
                return bytes
            }
        }
        return null
    }

    fun openStream(slot: OnDeviceModelSlot): InputStream? {
        val imported = importedFileFor(slot)
        if (imported != null && imported.exists() && imported.length() >= slot.minimumBytes) {
            return runCatching { FileInputStream(imported) }.getOrNull()
        }

        for (assetName in slot.assetFallbackNames) {
            val stream = runCatching {
                context.assets.open(assetName).buffered().use { probe ->
                    val bytes = probe.readBytes()
                    if (bytes.size.toLong() < slot.minimumBytes) {
                        null
                    } else {
                        context.assets.open(assetName)
                    }
                }
            }.getOrNull()
            if (stream != null) {
                return stream
            }
        }
        return null
    }

    fun importedFileFor(slot: OnDeviceModelSlot): File? {
        return slot.importedFileNames
            .asSequence()
            .map { File(modelsDir, it) }
            .firstOrNull { it.exists() && it.length() >= slot.minimumBytes }
    }

    fun importedFilePathFor(slot: OnDeviceModelSlot): String? = importedFileFor(slot)?.absolutePath
}
