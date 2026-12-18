package tv.mediagenix.kurosawa.dynamic

import tv.mediagenix.kurosawa.KurosawaDsl
import tv.mediagenix.kurosawa.internal.encodeValue
import tv.mediagenix.kurosawa.json.ValueConverter
import kotlinx.serialization.json.JsonObject

@KurosawaDsl
public class PayloadBuilder internal constructor() {
    private val fields = linkedMapOf<String, Any?>()

    /** Records a field; returns Unit intentionally, to avoid leaking nested Pair expressions. */
    public infix fun String.to(value: Any?) {
        require(!fields.containsKey(this)) { "Duplicate payload field '$this'" }
        fields[this] = value
    }

    public fun obj(configure: PayloadBuilder.() -> Unit): Map<String, Any?> =
        PayloadBuilder().apply(configure).fields.toMap()

    internal fun build(converter: ValueConverter): JsonObject = encodeValue(fields, converter) as JsonObject
}
