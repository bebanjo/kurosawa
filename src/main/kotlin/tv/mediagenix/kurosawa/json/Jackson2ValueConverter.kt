package tv.mediagenix.kurosawa.json

import com.fasterxml.jackson.databind.ObjectMapper
import kotlin.reflect.KType
import kotlin.reflect.jvm.javaType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** Jackson 2 is optional: applications selecting this adapter provide Jackson 2 themselves. */
public class Jackson2ValueConverter(mapper: ObjectMapper) : ValueConverter {
    private val mapper = mapper.copy()

    override fun decode(value: JsonElement, type: KType): Any? =
        mapper.readValue(value.toString(), mapper.typeFactory.constructType(type.javaType))

    override fun encode(value: Any?): JsonElement = Json.parseToJsonElement(mapper.writeValueAsString(value))
}
