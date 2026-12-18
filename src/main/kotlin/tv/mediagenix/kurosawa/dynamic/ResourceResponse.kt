package tv.mediagenix.kurosawa.dynamic

import kotlinx.serialization.json.JsonElement

/** Full response for endpoints whose JSON shape is not an object or an array of objects. */
public class ResourceResponse(
    public val statusCode: Int,
    public val headers: Map<String, List<String>>,
    public val body: JsonElement?,
)

public class MutationResult(
    public val response: ResourceResponse,
    public val document: ResourceDocument?,
)

public class UnexpectedResponseException(message: String) : IllegalStateException(message)
