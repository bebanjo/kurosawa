package tv.mediagenix.kurosawa.json

import kotlin.reflect.KType
import kotlin.reflect.jvm.javaType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule

/** Jackson 3 mappers are immutable; the configured application mapper is safe to reuse. */
public class Jackson3ValueConverter(
    private val mapper: ObjectMapper = JsonMapper.builder().addModule(KotlinModule.Builder().build()).build(),
) : ValueConverter {
    override fun decode(value: JsonElement, type: KType): Any? =
        mapper.readValue(value.toString(), mapper.typeFactory.constructType(type.javaType))

    override fun encode(value: Any?): JsonElement = Json.parseToJsonElement(mapper.writeValueAsString(value))
}
