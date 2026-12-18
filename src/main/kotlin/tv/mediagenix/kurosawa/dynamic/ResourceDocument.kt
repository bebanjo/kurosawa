package tv.mediagenix.kurosawa.dynamic

import tv.mediagenix.kurosawa.internal.convertField
import tv.mediagenix.kurosawa.internal.parseJsonResponse
import tv.mediagenix.kurosawa.json.Jackson3ValueConverter
import tv.mediagenix.kurosawa.json.ValueConverter
import kotlin.reflect.KProperty
import kotlin.reflect.KType
import kotlin.reflect.typeOf
import kotlinx.serialization.json.JsonObject

public class ResourceDocument internal constructor(
    public val json: JsonObject,
    private val converter: ValueConverter,
) {
    public inline operator fun <reified T> getValue(thisRef: Any?, property: KProperty<*>): T =
        read(property.name, typeOf<T>()) as T

    public fun field(name: String): NamedField = NamedField(this, name)

    public inline fun <reified T> decode(): T = readDocument(typeOf<T>()) as T

    @PublishedApi
    internal fun read(name: String, type: KType): Any? = convertField(name, json[name], type, converter)

    @PublishedApi
    internal fun readDocument(type: KType): Any? = convertField("$", json, type, converter)

    public companion object {
        public fun parse(json: String, converter: ValueConverter = Jackson3ValueConverter()): ResourceDocument {
            val body = parseJsonResponse(json)
            return ResourceDocument(body as? JsonObject
                ?: throw UnexpectedResponseException("Expected a JSON object"), converter)
        }
    }
}

public class NamedField internal constructor(
    @PublishedApi internal val document: ResourceDocument,
    @PublishedApi internal val name: String,
) {
    public inline operator fun <reified T> getValue(thisRef: Any?, property: KProperty<*>): T =
        document.read(name, typeOf<T>()) as T
}
