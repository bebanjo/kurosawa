package tv.mediagenix.kurosawa.dynamic

import tv.mediagenix.kurosawa.KurosawaDsl
import tv.mediagenix.kurosawa.internal.encodeValue
import tv.mediagenix.kurosawa.json.ValueConverter
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

@KurosawaDsl
public class QueryOptions internal constructor() {
    public var limit: Int? = null
    public var offset: Int? = null
    public var sort: String? = null
    public var rawFilter: String? = null
    private val extra = linkedMapOf<String, String>()

    public fun parameter(name: String, value: String) {
        require(name !in setOf("filter", "limit", "offset", "sort")) { "Use the dedicated query option for '$name'" }
        require(!extra.containsKey(name)) { "Duplicate query parameter '$name'" }
        extra[name] = value
    }

    internal fun build(filters: Array<out Pair<String, Any?>>, converter: ValueConverter): Map<String, String> {
        require(limit == null || requireNotNull(limit) > 0) { "limit must be positive" }
        require(offset == null || requireNotNull(offset) >= 0) { "offset must not be negative" }
        require(rawFilter == null || filters.isEmpty()) { "Do not combine rawFilter with equality filters" }
        return buildMap {
            putAll(extra)
            if (filters.isNotEmpty()) put("filter", filters.joinToString(";") { (name, value) ->
                requireValidFilterPart(name)
                val json = encodeValue(value, converter)
                if (json == JsonNull) "null($name)" else {
                    require(json is JsonPrimitive) { "Equality filters require scalar values" }
                    requireValidFilterPart(json.content)
                    "eq($name,${json.content})"
                }
            })
            rawFilter?.let { put("filter", it) }
            limit?.let { put("limit", it.toString()) }
            offset?.let { put("offset", it.toString()) }
            sort?.let { put("sort", it) }
        }
    }

    private fun requireValidFilterPart(value: String) {
        require(value.isNotEmpty() && value.none { it in ",;()" || it.isISOControl() }) {
            "Reserved filter grammar characters require an explicitly formed rawFilter"
        }
    }
}
