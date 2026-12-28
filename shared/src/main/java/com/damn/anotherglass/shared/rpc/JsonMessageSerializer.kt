package com.damn.anotherglass.shared.rpc

import android.util.Log
import com.google.gson.ExclusionStrategy
import com.google.gson.FieldAttributes
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSerializationContext
import com.google.gson.JsonSerializer
import com.google.gson.Strictness
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.lang.reflect.Type
import java.nio.charset.StandardCharsets
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

// Basic JSON Lines message serializer. If a message has the number of bytes as "attachment", they
// follow after the line.
internal class JsonMessageSerializer(inputStream: InputStream, private val outputStream: OutputStream) :
    IMessageSerializer {
    private val gson: Gson
    private val writer: OutputStreamWriter
    private val reader = LineReader(inputStream)

    init {
        gson = GsonBuilder()
            .registerTypeAdapter(RPCMessage::class.java, RPCMessageDeserializer())
            .registerTypeAdapter(ByteArray::class.java, ByteArrayBase64Adapter())
            .setExclusionStrategies(AttachmentExclusion())
            .setStrictness(Strictness.LENIENT)
            .create()
        writer = OutputStreamWriter(outputStream, StandardCharsets.UTF_8)
    }

    @Throws(Exception::class)
    override fun writeMessage(message: RPCMessage?) {
        val attachment = (message?.payload as? Attachment)?.attachment
        if (attachment == null) gson.toJson(message, writer)
        else gson.toJson(
            gson.toJsonTree(message).asJsonObject.apply { addProperty(ATTACHMENT, attachment.size) }, writer
        )
        writer.write("\n") // maybe use Record Separator code?
        writer.flush()
        if (attachment != null) {
            outputStream.write(attachment)
            outputStream.flush()
        }
    }

    @Throws(Exception::class)
    override fun readMessage(): RPCMessage? {
        // do not read from the stream directly,
        // since it will look like multiple concatenated JSONs
        val line = reader.readLine() ?: return null
        var attachment: ByteArray? = null
        try {
            val json = JsonParser.parseString(line)
            // also if the rest is not understood, or it would be taken for the next message
            val size = (json as? JsonObject)?.get(ATTACHMENT)?.asInt
            if (size != null) attachment = readAttachment(size)
            val message = gson.fromJson(json, RPCMessage::class.java)
            if (attachment != null) (message?.payload as? Attachment)?.attachment = attachment
            return message
        } catch (e: RuntimeException) {
            // Messages are separated by lines, so the next one is not affected. Closing the
            // connection would lose more than one message. Do not log the content, it is private.
            Log.w(TAG, "Skipping a message that can't be parsed (${line.length} characters)")
            return RPCMessage(MALFORMED, null, null)
        }
    }

    private fun readAttachment(size: Int): ByteArray {
        // nothing after it could be read
        if (size !in 0..MAX_ATTACHMENT) throw IOException("Attachment of $size bytes")
        return reader.read(size)
    }

    @Throws(Exception::class)
    override fun isReady(): Boolean {
        return reader.isReady
    }

    private companion object {
        const val TAG = "JsonMessageSerializer"
        const val MALFORMED = "malformed" // not a known service, so it is ignored
        const val ATTACHMENT = "attachment"
        const val MAX_ATTACHMENT = 16 * 1024 * 1024
    }

    /** Reads lines and bytes from the same stream, a BufferedReader would swallow the bytes. */
    private class LineReader(private val input: InputStream) {
        private val buffer = ByteArray(16 * 1024)
        private var position = 0
        private var end = 0

        val isReady get() = position < end || input.available() > 0

        private fun fill(): Boolean {
            position = 0
            end = 0
            val count = input.read(buffer)
            if (count > 0) end = count
            return count >= 0
        }

        /** null at the end of the stream. */
        fun readLine(): String? {
            val line = ByteArrayOutputStream(256)
            while (true) {
                if (position == end && !fill()) return if (line.size() > 0) line.text() else null
                var i = position
                while (i < end && buffer[i] != NEW_LINE) i++
                line.write(buffer, position, i - position)
                position = minOf(i + 1, end)
                if (i < end) return line.text()
            }
        }

        private fun ByteArrayOutputStream.text() = String(toByteArray(), StandardCharsets.UTF_8)

        fun read(size: Int): ByteArray {
            val result = ByteArray(size)
            var count = minOf(size, end - position)
            System.arraycopy(buffer, position, result, 0, count)
            position += count
            while (count < size) {
                val more = input.read(result, count, size - count)
                if (more < 0) throw EOFException()
                count += more
            }
            return result
        }

        private companion object {
            const val NEW_LINE = '\n'.code.toByte()
        }
    }

    private class AttachmentExclusion : ExclusionStrategy {
        override fun shouldSkipClass(type: Class<*>) = false
        override fun shouldSkipField(field: FieldAttributes) =
            field.declaredClass == ByteArray::class.java &&
                    Attachment::class.java.isAssignableFrom(field.declaringClass)
    }

    private class RPCMessageDeserializer : JsonDeserializer<RPCMessage?> {
        @Throws(JsonParseException::class)
        override fun deserialize(
            json: JsonElement,
            typeOfT: Type?,
            context: JsonDeserializationContext
        ): RPCMessage {
            val jsonObject = json.getAsJsonObject()

            if (!jsonObject.has("service") || jsonObject.get("service")
                    .isJsonNull
            ) return RPCMessage(null, null) // disconnect message received


            val service = jsonObject.get("service").asString
            var type: String? = null
            if (jsonObject.has("type") && !jsonObject.get("type").isJsonNull) {
                type = jsonObject.get("type").asString
            }

            var payload: Any? = null
            if (type != null && jsonObject.has("payload") && !jsonObject.get("payload")
                    .isJsonNull
            ) {
                try {
                    val payloadClass = Class.forName(type) // todo: cache class lookup
                    payload = context.deserialize<Any?>(jsonObject.get("payload"), payloadClass)
                } catch (e: ClassNotFoundException) {
                    throw JsonParseException("Unable to find class: $type for RPCMessage payload", e)
                }
            }
            return RPCMessage(service, type, payload)
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private class ByteArrayBase64Adapter : JsonSerializer<ByteArray?>,
        JsonDeserializer<ByteArray?> {
        override fun serialize(
            src: ByteArray?,
            typeOfSrc: Type?,
            context: JsonSerializationContext?
        ): JsonElement {
            if (src == null) {
                return JsonNull.INSTANCE
            }
            return JsonPrimitive(Base64.encode(src))
        }

        @Throws(JsonParseException::class)
        override fun deserialize(
            json: JsonElement?,
            typeOfT: Type?,
            context: JsonDeserializationContext?
        ): ByteArray? {
            if (json == null || json.isJsonNull) {
                return null
            }

            if (json.isJsonPrimitive && json.getAsJsonPrimitive().isString) {
                try {
                    return Base64.decode(json.asString)
                } catch (e: IllegalArgumentException) {
                    throw JsonParseException("Invalid Base64 byte[] value", e)
                }
            }

            if (json.isJsonArray) {
                val result = ByteArray(json.getAsJsonArray().size())
                for (i in 0..<json.getAsJsonArray().size()) {
                    val value = json.getAsJsonArray().get(i).asInt
                    if (value < -128 || value > 255) {
                        throw JsonParseException("byte[] element out of range: $value")
                    }
                    result[i] = value.toByte()
                }
                return result
            }

            throw JsonParseException("Expected Base64 string or numeric array for byte[]")
        }
    }

}
