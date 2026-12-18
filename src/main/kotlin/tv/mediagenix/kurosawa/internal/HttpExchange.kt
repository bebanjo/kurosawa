package tv.mediagenix.kurosawa.internal

internal class HttpExchange(val status: Int, val body: String, val headers: Map<String, List<String>>)
