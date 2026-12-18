package tv.mediagenix.kurosawa

import tv.mediagenix.kurosawa.dynamic.FieldConversionException
import tv.mediagenix.kurosawa.dynamic.ResourceDocument
import tv.mediagenix.kurosawa.json.Jackson2ValueConverter
import tv.mediagenix.kurosawa.json.Jackson3ValueConverter
import tv.mediagenix.kurosawa.json.ValueConverter
import java.time.Instant
import kotlin.test.*
import kotlin.reflect.KType
import kotlinx.serialization.json.*

class DynamicDocumentTest {
    @Test
    fun `delegates preserve full nullable and nested types and exact field names`() {
        val league = ResourceDocument.parse("""{
            "leagueId":"00042","title":"League","active":true,"priority":10,
            "tags":["a","b"],"attributes":{"enabled":true,"missing":null,"items":[1,2]},
            "lastModified":"2026-01-02T03:04:05Z","subType":null,
            "scheduling-type":"live","nested":[{"items":[1,null]}]
        }""")
        val leagueId: String? by league
        val title: String? by league
        val active: Boolean? by league
        val priority: Int? by league
        val tags: List<String>? by league
        val attributes: Map<String, Any?>? by league
        val lastModified: Instant? by league
        val subType: String? by league
        val absent: String? by league
        val schedulingType: String? by league.field("scheduling-type")
        val nested: List<Map<String, List<Int?>>>? by league
        assertEquals("00042", leagueId)
        assertEquals("League", title)
        assertEquals(true, active)
        assertEquals(10, priority)
        assertEquals(listOf("a", "b"), tags)
        assertEquals(true, attributes?.get("enabled"))
        assertNull(attributes?.get("missing"))
        assertEquals(Instant.parse("2026-01-02T03:04:05Z"), lastModified)
        assertNull(subType)
        assertNull(absent)
        assertEquals("live", schedulingType)
        assertEquals(listOf(mapOf("items" to listOf(1, null))), nested)
    }

    @Test
    fun `conversion failures never become null or silently coerce scalars`() {
        for (converter in listOf<ValueConverter>(Jackson3ValueConverter(),
            Jackson2ValueConverter(com.fasterxml.jackson.databind.ObjectMapper()))) {
            for (json in listOf("\"10\"", "true", "1.25", "2147483648", "{}", "[]")) {
                val document = ResourceDocument.parse("""{"priority":$json}""", converter)
                val priority: Int? by document
                assertFailsWith<FieldConversionException> { priority }
            }
            val document = ResourceDocument.parse("""{"active":"true","title":17,"tags":["a",null],"mixed":[1,"2"]}""", converter)
            val active: Boolean? by document
            val title: String? by document
            val tags: List<String>? by document
            val mixed: List<Int>? by document
            val absent: String by document
            assertFailsWith<FieldConversionException> { active }
            assertFailsWith<FieldConversionException> { title }
            assertFailsWith<FieldConversionException> { tags }
            assertFailsWith<FieldConversionException> { mixed }
            assertFailsWith<FieldConversionException> { absent }
        }
    }

    @Test
    fun `malformed date reports field and type without leaking its value`() {
        val document = ResourceDocument.parse("""{"date":"private-sensitive-value"}""")
        val date: Instant? by document
        val error = assertFailsWith<FieldConversionException> { date }
        assertEquals("date", error.fieldName)
        assertFalse(error.toString().contains("private-sensitive-value"))
        assertNull(error.cause)
    }

    @Test
    fun `non-null empty date strings cannot silently become null even in nullable collections`() {
        val document = ResourceDocument.parse("""{"date":"","dates":[""]}""")
        val date: Instant? by document
        val dates: List<Instant?>? by document
        assertFailsWith<FieldConversionException> { date }
        assertFailsWith<FieldConversionException> { dates }
    }

    @Test
    fun `primitive array elements cannot truncate fractions or replace null with zero`() {
        for (json in listOf("[1.5]", "[null]", "[2147483648]")) {
            val document = ResourceDocument.parse("""{"numbers":$json}""")
            val numbers: IntArray? by document
            assertFailsWith<FieldConversionException> { numbers }
        }
        val document = ResourceDocument.parse("""{"numbers":[1,2]}""")
        val numbers: IntArray? by document
        assertContentEquals(intArrayOf(1, 2), numbers)
    }

    @Test
    fun `custom converter results must respect requested map key types`() {
        val converter = object : ValueConverter {
            override fun decode(value: JsonElement, type: KType): Any = mapOf(1 to 1)
            override fun encode(value: Any?): JsonElement = JsonNull
        }
        val document = ResourceDocument.parse("""{"attributes":{"a":1}}""", converter)
        val attributes: Map<String, Int>? by document
        assertFailsWith<FieldConversionException> { attributes }
    }

    @Test
    fun `optional consumer DTOs use the default Kotlin mapper`() {
        assertEquals(ExampleDto("League", listOf("a")),
            ResourceDocument.parse("""{"title":"League","tags":["a"]}""").decode<ExampleDto>())
    }

    data class ExampleDto(val title: String, val tags: List<String>)
}
