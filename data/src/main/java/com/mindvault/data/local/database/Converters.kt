package com.mindvault.data.local.database

import android.net.Uri
import androidx.room.TypeConverter
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSerializationContext
import com.google.gson.JsonSerializer
import com.google.gson.reflect.TypeToken
import com.mindvault.domain.model.RelatedContent
import com.mindvault.domain.model.Role
import com.mindvault.domain.model.SourceInfo
import java.nio.ByteBuffer

class Converters {
    /**
     * Single Gson instance configured to handle Android Uri, which is abstract and
     * cannot be instantiated by default Gson (especially after R8 shrinking).
     */
    private val gson: Gson by lazy {
        GsonBuilder()
            .registerTypeAdapter(
                Uri::class.java,
                object : JsonSerializer<Uri>, JsonDeserializer<Uri> {
                    override fun serialize(
                        src: Uri?,
                        typeOfSrc: java.lang.reflect.Type?,
                        context: JsonSerializationContext?
                    ): JsonElement {
                        return JsonPrimitive(src?.toString())
                    }

                    override fun deserialize(
                        json: JsonElement?,
                        typeOfT: java.lang.reflect.Type?,
                        context: JsonDeserializationContext?
                    ): Uri {
                        if (json == null || json.isJsonNull) {
                            throw JsonParseException("Uri json was null")
                        }

                        return when {
                            json.isJsonPrimitive -> {
                                val primitive = json.asJsonPrimitive
                                if (primitive.isString) {
                                    Uri.parse(primitive.asString)
                                } else {
                                    throw JsonParseException("Expected Uri as string, got primitive: $primitive")
                                }
                            }
                            json.isJsonObject -> {
                                // Backward compatibility: older data may have stored Uri as an object.
                                val obj = json.asJsonObject
                                val direct = obj.get("uri")?.takeIf { it.isJsonPrimitive }?.asString
                                val encoded = obj.get("encoded")?.takeIf { it.isJsonPrimitive }?.asString
                                val value = direct ?: encoded
                                if (value != null) {
                                    Uri.parse(value)
                                } else {
                                    // Last resort: fall back to empty Uri to avoid crashing.
                                    Uri.EMPTY
                                }
                            }
                            else -> {
                                throw JsonParseException("Unsupported Uri json element: $json")
                            }
                        }
                    }
                }
            )
            .create()
    }

    @TypeConverter
    fun fromUri(uri: Uri): String {
        return uri.toString()
    }

    @TypeConverter
    fun toUri(uriString: String): Uri {
        return Uri.parse(uriString)
    }

    @TypeConverter
    fun fromFloatArray(floatArray: FloatArray): ByteArray {
        val byteBuffer = ByteBuffer.allocate(floatArray.size * 4)
        for (value in floatArray) {
            byteBuffer.putFloat(value)
        }
        return byteBuffer.array()
    }

    @TypeConverter
    fun toFloatArray(byteArray: ByteArray): FloatArray {
        val byteBuffer = ByteBuffer.wrap(byteArray)
        val floatArray = FloatArray(byteArray.size / 4)
        for (i in floatArray.indices) {
            floatArray[i] = byteBuffer.getFloat(i * 4)
        }
        return floatArray
    }

    @TypeConverter
    fun fromRole(role: Role): String {
        return role.name
    }

    @TypeConverter
    fun toRole(roleName: String): Role {
        return Role.valueOf(roleName)
    }

    @TypeConverter
    fun fromRelatedContentList(value: List<RelatedContent>): String {
        val type = object : TypeToken<List<RelatedContent>>() {}.type
        return gson.toJson(value, type)
    }

    @TypeConverter
    fun toRelatedContentList(value: String): List<RelatedContent> {
        val type = object : TypeToken<List<RelatedContent>>() {}.type
        return gson.fromJson(value, type)
    }

    @TypeConverter
    fun fromSourceInfoList(value: List<SourceInfo>?): String? {
        if (value == null) return null
        val type = object : TypeToken<List<SourceInfo>>() {}.type
        return gson.toJson(value, type)
    }

    @TypeConverter
    fun toSourceInfoList(value: String?): List<SourceInfo>? {
        if (value == null) return null
        val type = object : TypeToken<List<SourceInfo>>() {}.type
        return gson.fromJson(value, type)
    }
}
