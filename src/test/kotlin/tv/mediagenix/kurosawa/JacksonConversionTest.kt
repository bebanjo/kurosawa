package tv.mediagenix.kurosawa

import tv.mediagenix.kurosawa.dynamic.ResourceDocument
import tv.mediagenix.kurosawa.internal.encodeValue
import tv.mediagenix.kurosawa.json.*
import java.time.Instant
import kotlin.test.*
import kotlinx.serialization.json.*

class JacksonConversionTest {
    @Test
    fun `Jackson 2 adapter preserves application date serializers without mutating mapper`() {
        val module = com.fasterxml.jackson.databind.module.SimpleModule()
        module.addDeserializer(Instant::class.java, object : com.fasterxml.jackson.databind.JsonDeserializer<Instant>() {
            override fun deserialize(p: com.fasterxml.jackson.core.JsonParser, ctxt: com.fasterxml.jackson.databind.DeserializationContext): Instant =
                Instant.ofEpochSecond(p.valueAsString.removePrefix("custom:").toLong())
        })
        module.addSerializer(Instant::class.java, object : com.fasterxml.jackson.databind.JsonSerializer<Instant>() {
            override fun serialize(value: Instant, gen: com.fasterxml.jackson.core.JsonGenerator, provider: com.fasterxml.jackson.databind.SerializerProvider) {
                gen.writeString("custom:${value.epochSecond}")
            }
        })
        val mapper = com.fasterxml.jackson.databind.json.JsonMapper.builder().addModule(module).build()
        val before = mapper.writeValueAsString(Instant.ofEpochSecond(17))
        verifyDates(Jackson2ValueConverter(mapper))
        assertEquals(before, mapper.writeValueAsString(Instant.ofEpochSecond(17)))
    }

    @Test
    fun `Jackson 3 adapter preserves application date serializers without mutating mapper`() {
        val module = tools.jackson.databind.module.SimpleModule()
        module.addDeserializer(Instant::class.java, object : tools.jackson.databind.ValueDeserializer<Instant>() {
            override fun deserialize(p: tools.jackson.core.JsonParser, ctxt: tools.jackson.databind.DeserializationContext): Instant =
                Instant.ofEpochSecond(p.valueAsString.removePrefix("custom:").toLong())
        })
        module.addSerializer(Instant::class.java, object : tools.jackson.databind.ValueSerializer<Instant>() {
            override fun serialize(value: Instant, gen: tools.jackson.core.JsonGenerator, provider: tools.jackson.databind.SerializationContext) {
                gen.writeString("custom:${value.epochSecond}")
            }
        })
        val mapper = tools.jackson.databind.json.JsonMapper.builder().addModule(module).build()
        val before = mapper.writeValueAsString(Instant.ofEpochSecond(17))
        verifyDates(Jackson3ValueConverter(mapper))
        assertEquals(before, mapper.writeValueAsString(Instant.ofEpochSecond(17)))
    }

    private fun verifyDates(converter: ValueConverter) {
        val document = ResourceDocument.parse("""{"date":"custom:17","dates":["custom:17"]}""", converter)
        val date: Instant? by document
        val dates: List<Instant>? by document
        assertEquals(Instant.ofEpochSecond(17), date)
        assertEquals(listOf(Instant.ofEpochSecond(17)), dates)
        val body = encodeValue(mapOf("date" to date, "nested" to mapOf("clear" to null)), converter).jsonObject
        assertEquals("custom:17", body.getValue("date").jsonPrimitive.content)
        assertEquals(JsonNull, body.getValue("nested").jsonObject["clear"])
    }
}
