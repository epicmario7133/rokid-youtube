package it.rokidyoutube.youtube

/** A video to open: the YouTube id (11 characters) and, if the link says so, the starting point. */
data class VideoLink(val id: String, val startMs: Long? = null) {
    val url get() = "https://www.youtube.com/watch?v=$id"
}

/**
 * Recognizes a YouTube link pasted from the phone, even inside a text ("Watch this
 * video: https://youtu.be/...?si=..."). Pure logic, no Android.
 */
object Links {
    private val ID = Regex("^[A-Za-z0-9_-]{11}$")
    private val URL = Regex("""(?i)(?:https?://)?(?:[a-z0-9-]+\.)*(?:youtube\.com|youtu\.be|youtube-nocookie\.com)(?:/[^\s"'<>]*)?""")
    private val PATH_ID = Regex("""^/(?:shorts|live|embed|v|e)/([A-Za-z0-9_-]{11})""")

    fun parse(text: String): VideoLink? {
        val t = text.trim()
        if (ID.matches(t)) return VideoLink(t)
        val m = URL.find(t) ?: return null
        var url = m.value
        val scheme = url.indexOf("://")
        if (scheme >= 0) url = url.substring(scheme + 3)
        val fragment = url.substringAfter('#', "")
        url = url.substringBefore('#')
        val query = parseQuery(url.substringAfter('?', ""))
        val hostAndPath = url.substringBefore('?')
        val host = hostAndPath.substringBefore('/').lowercase()
        val path = "/" + hostAndPath.substringAfter('/', "")

        val id = when {
            host.endsWith("youtu.be") -> path.removePrefix("/").substringBefore('/').takeIf { ID.matches(it) }
            path == "/watch" || path == "/watch/" -> query["v"]?.takeIf { ID.matches(it) }
            else -> PATH_ID.find(path)?.groupValues?.get(1) ?: query["v"]?.takeIf { ID.matches(it) }
        } ?: return null

        val time = query["t"] ?: query["start"] ?: query["time_continue"]
            ?: parseQuery(fragment)["t"]
        return VideoLink(id, time?.let { parseTime(it) })
    }

    /** "90", "90s", "1m30s", "1h2m3s" → milliseconds; null if it cannot be understood. */
    fun parseTime(s: String): Long? {
        val t = s.trim().lowercase()
        if (t.isEmpty()) return null
        t.toLongOrNull()?.let { return it * 1000 }
        val m = Regex("""^(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s)?$""").matchEntire(t) ?: return null
        if (m.value.isEmpty()) return null
        val (h, min, sec) = m.destructured
        return ((h.toLongOrNull() ?: 0) * 3600 + (min.toLongOrNull() ?: 0) * 60 + (sec.toLongOrNull() ?: 0)) * 1000
    }

    fun parseQuery(q: String): Map<String, String> {
        if (q.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (part in q.split('&')) {
            if (part.isEmpty()) continue
            val k = decode(part.substringBefore('='))
            val v = decode(part.substringAfter('=', ""))
            if (k !in out) out[k] = v
        }
        return out
    }

    /** Decodes %XX and +, with no exceptions on malformed text. */
    fun decode(s: String): String {
        if ('%' !in s && '+' !in s) return s
        val bytes = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '+' -> bytes.write(' '.code)
                c == '%' && i + 2 < s.length -> {
                    val hex = s.substring(i + 1, i + 3).toIntOrNull(16)
                    if (hex != null) {
                        bytes.write(hex)
                        i += 2
                    } else {
                        bytes.write('%'.code)
                    }
                }
                else -> bytes.write(c.toString().toByteArray(Charsets.UTF_8))
            }
            i++
        }
        return bytes.toString("UTF-8")
    }

    /** Small thumbnail (320×180), loaded directly by the phone. */
    fun thumbnail(id: String) = "https://i.ytimg.com/vi/$id/mqdefault.jpg"
}
