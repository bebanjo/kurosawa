package tv.mediagenix.kurosawa.json

import kotlin.reflect.KType
import kotlinx.serialization.json.JsonElement

/** Converters must support concurrent calls. Configure the mapper before creating clients. */
public interface ValueConverter {
    public fun decode(value: JsonElement, type: KType): Any?
    public fun encode(value: Any?): JsonElement
}
