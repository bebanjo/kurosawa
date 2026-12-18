package com.mgx.kurosawa

/** An unsuccessful HTTP response. The response body is not included in the exception message. */
public class ApiException(
    public val statusCode: Int,
    public val responseBody: String,
) : RuntimeException("External API returned HTTP $statusCode")
