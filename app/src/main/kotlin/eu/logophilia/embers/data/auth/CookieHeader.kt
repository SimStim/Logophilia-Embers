package eu.logophilia.embers.data.auth

/** Parses a `Cookie` header into cookie name -> value pairs. */
internal fun parseCookieHeader(header: String?): Map<String, String> {
    if (header.isNullOrBlank()) return emptyMap()
    val jar = LinkedHashMap<String, String>()
    for (part in header.split(';')) {
        val cookie = part.trim()
        val equals = cookie.indexOf('=')
        if (equals <= 0) continue
        jar[cookie.substring(0, equals).trim()] = cookie.substring(equals + 1).trim()
    }
    return jar
}

/** Sorted names whose values differ between two Cookie headers (debug only). */
internal fun changedCookieNames(before: String?, after: String?): String {
    val old = parseCookieHeader(before)
    val new = parseCookieHeader(after)
    return (old.keys + new.keys)
        .filter { old[it] != new[it] }
        .distinct()
        .sorted()
        .joinToString(",")
        .ifEmpty { "none" }
}

/**
 * Merges `Set-Cookie` lines into a single `Cookie` header. Amazon rotates
 * `session-token` during a run, so the old value must be replaced rather than
 * appended; an expired cookie is removed.
 *
 * The caller keeps one header per host, so a cookie from `author.amazon.com`
 * can no longer overwrite the same name on `kdpreports.amazon.com`.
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
        if (isExpired(raw, value)) jar.remove(name) else jar[name] = value
    }

    return jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
}

private fun isExpired(raw: String, value: String): Boolean {
    if (value.isEmpty()) return true
    if (raw.contains("Max-Age=0", ignoreCase = true)) return true
    if (raw.contains("Max-Age=-", ignoreCase = true)) return true
    // Amazon uses a few spellings of the epoch for deletions.
    return raw.contains("Expires=Thu, 01 Jan 1970", ignoreCase = true) ||
        raw.contains("Expires=Thu, 01-Jan-1970", ignoreCase = true) ||
        raw.contains("Expires=Wed, 31 Dec 1969", ignoreCase = true)
}
