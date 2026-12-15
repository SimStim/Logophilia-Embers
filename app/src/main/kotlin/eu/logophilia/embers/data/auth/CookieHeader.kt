package eu.logophilia.embers.data.auth

/**
 * Merges `Set-Cookie` lines into a single `Cookie` header. Amazon rotates
 * `session-token` during a run, so the old value must be replaced rather than
 * appended; an expired cookie is removed.
 */
internal fun mergeCookieHeader(current: String, setCookies: List<String>): String {
    val jar = LinkedHashMap<String, String>()
    for (part in current.split(';')) {
        val cookie = part.trim()
        val equals = cookie.indexOf('=')
        if (equals <= 0) continue
        jar[cookie.substring(0, equals)] = cookie.substring(equals + 1)
    }

    for (raw in setCookies) {
        val first = raw.substringBefore(';').trim()
        val equals = first.indexOf('=')
        if (equals <= 0) continue
        val name = first.substring(0, equals).trim()
        val value = first.substring(equals + 1).trim()
        val expired = value.isEmpty() ||
            raw.contains("Max-Age=0", ignoreCase = true) ||
            raw.contains("Expires=Thu, 01 Jan 1970", ignoreCase = true)
        if (expired) jar.remove(name) else jar[name] = value
    }

    return jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
}
