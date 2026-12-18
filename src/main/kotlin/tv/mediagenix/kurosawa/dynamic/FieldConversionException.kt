package tv.mediagenix.kurosawa.dynamic

import kotlin.reflect.KType

/** Reports types and field paths without including the potentially sensitive JSON value. */
public class FieldConversionException(
    public val fieldName: String,
    public val requestedType: KType,
) : IllegalArgumentException("Cannot convert field '$fieldName' to $requestedType")
