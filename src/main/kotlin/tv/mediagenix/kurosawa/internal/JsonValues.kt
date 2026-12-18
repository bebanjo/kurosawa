package tv.mediagenix.kurosawa.internal

import tv.mediagenix.kurosawa.json.ValueConverter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** Preserve explicit nulls even if the application mapper excludes null map entries. */
internal fun encodeValue(value: Any?, converter: ValueConverter): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> Json.parseToJsonElement(value.toString())
    is Map<*, *> -> JsonObject(value.entries.associate { (key, entry) ->
        require(key is String) { "JSON object keys must be strings" }
        key to encodeValue(entry, converter)
    })
    is Iterable<*> -> JsonArray(value.map { encodeValue(it, converter) })
    else -> if (value.javaClass.isArray) {
        JsonArray((0 until java.lang.reflect.Array.getLength(value)).map {
            encodeValue(java.lang.reflect.Array.get(value, it), converter)
        })
    } else converter.encode(value)
}
