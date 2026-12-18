package tv.mediagenix.kurosawa.internal

import tv.mediagenix.kurosawa.dynamic.FieldConversionException
import tv.mediagenix.kurosawa.json.ValueConverter
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.reflect.KClass
import kotlin.reflect.KType
import kotlin.reflect.typeOf
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.*

internal fun convertField(name: String, value: JsonElement?, type: KType, converter: ValueConverter): Any? {
    validateJson(name, value, type)
    if (value == null || value == JsonNull) return null
    val result = try {
        converter.decode(value, type)
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        // Mapper exceptions may embed the original input. Do not retain them as causes.
        throw FieldConversionException(name, type)
    }
    validateResult(name, result, type, value)
    return result
}

private fun validateJson(name: String, value: JsonElement?, type: KType) {
    fun invalid(): Nothing = throw FieldConversionException(name, type)
    if (value == null || value == JsonNull) {
        if (!type.isMarkedNullable) invalid()
        return
    }
    val kind = type.classifier as? KClass<*> ?: invalid()
    when (kind) {
        Any::class -> Unit
        String::class, Char::class -> {
            if (value !is JsonPrimitive || !value.isString) invalid()
            if (kind == Char::class && value.content.length != 1) invalid()
        }
        Boolean::class -> if (value !is JsonPrimitive || value.isString || value.booleanOrNull == null) invalid()
        Int::class, Long::class, Short::class, Byte::class, BigInteger::class -> {
            if (value !is JsonPrimitive || value.isString) invalid()
            val integer = value.content.toBigIntegerOrNull() ?: invalid()
            val range = when (kind) {
                Int::class -> BigInteger.valueOf(Int.MIN_VALUE.toLong()) to BigInteger.valueOf(Int.MAX_VALUE.toLong())
                Long::class -> BigInteger.valueOf(Long.MIN_VALUE) to BigInteger.valueOf(Long.MAX_VALUE)
                Short::class -> BigInteger.valueOf(Short.MIN_VALUE.toLong()) to BigInteger.valueOf(Short.MAX_VALUE.toLong())
                Byte::class -> BigInteger.valueOf(Byte.MIN_VALUE.toLong()) to BigInteger.valueOf(Byte.MAX_VALUE.toLong())
                else -> null
            }
            if (range != null && (integer < range.first || integer > range.second)) invalid()
        }
        Double::class, Float::class, BigDecimal::class, Number::class -> {
            if (value !is JsonPrimitive || value.isString || value.content.toBigDecimalOrNull() == null) invalid()
            if (kind == Double::class && value.doubleOrNull?.isFinite() != true) invalid()
            if (kind == Float::class && value.floatOrNull?.isFinite() != true) invalid()
        }
        else -> when {
            Map::class.java.isAssignableFrom(kind.java) -> {
                if (value !is JsonObject) invalid()
                val keyType = type.arguments.getOrNull(0)?.type
                if (keyType != null && keyType.classifier !in setOf(String::class, Any::class)) invalid()
                type.arguments.getOrNull(1)?.type?.let { element ->
                    value.forEach { (key, item) -> validateJson("$name.$key", item, element) }
                }
            }
            Iterable::class.java.isAssignableFrom(kind.java) || kind.java.isArray -> {
                if (value !is JsonArray) invalid()
                elementType(type)?.let { element ->
                    value.forEachIndexed { index, item -> validateJson("$name[$index]", item, element) }
                }
            }
            // Dates, application DTOs and custom values are handled by the selected mapper.
            else -> Unit
        }
    }
}

private fun validateResult(name: String, value: Any?, type: KType, source: JsonElement? = null) {
    if (value == null) {
        if (!type.isMarkedNullable || (source != null && source != JsonNull)) {
            throw FieldConversionException(name, type)
        }
        return
    }
    val kind = type.classifier as? KClass<*> ?: throw FieldConversionException(name, type)
    if (!kind.isInstance(value)) throw FieldConversionException(name, type)
    if (value is Map<*, *>) {
        type.arguments.getOrNull(0)?.type?.let { keyType ->
            value.keys.forEach { validateResult("$name.<key>", it, keyType) }
        }
        type.arguments.getOrNull(1)?.type?.let { element ->
            value.forEach { (key, item) ->
                validateResult("$name.$key", item, element, if (key is String) (source as? JsonObject)?.get(key) else null)
            }
        }
    } else if (value is Iterable<*>) {
        type.arguments.firstOrNull()?.type?.let { element ->
            value.forEachIndexed { index, item ->
                validateResult("$name[$index]", item, element,
                    if (value is List<*>) (source as? JsonArray)?.getOrNull(index) else null)
            }
        }
    } else if (value.javaClass.isArray) {
        elementType(type)?.let { element ->
            for (index in 0 until java.lang.reflect.Array.getLength(value)) {
                validateResult("$name[$index]", java.lang.reflect.Array.get(value, index), element,
                    (source as? JsonArray)?.getOrNull(index))
            }
        }
    }
}

private fun elementType(type: KType): KType? = type.arguments.firstOrNull()?.type ?: when (type.classifier) {
    IntArray::class -> typeOf<Int>()
    LongArray::class -> typeOf<Long>()
    ShortArray::class -> typeOf<Short>()
    ByteArray::class -> typeOf<Byte>()
    FloatArray::class -> typeOf<Float>()
    DoubleArray::class -> typeOf<Double>()
    BooleanArray::class -> typeOf<Boolean>()
    CharArray::class -> typeOf<Char>()
    else -> null
}
