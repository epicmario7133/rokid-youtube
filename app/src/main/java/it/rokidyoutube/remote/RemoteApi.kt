package it.rokidyoutube.remote

import it.rokidyoutube.library.VideoItem
import it.rokidyoutube.tr
import it.rokidyoutube.youtube.Links
import it.rokidyoutube.youtube.SearchResults
import it.rokidyoutube.youtube.VideoLink
import it.rokidyoutube.youtube.YouTubeError
import org.json.JSONArray
import org.json.JSONObject

/** What the phone can do. All the methods run on the app's main thread. */
interface RemoteControl {
    fun state(): JSONObject
    /** [item]: title and duration already known (from search results), or null for a pasted link. */
    fun open(link: VideoLink, item: VideoItem?, enqueue: Boolean)
    /** null if it went fine, otherwise the reason. */
    fun command(action: String, value: Double?): String?
    fun queue(action: String, index: Int): String?
    fun history(): JSONArray
    fun clearHistory()
}

/**
 * The server routes for the phone:
 * - GET  /                    the page
 * - GET  /api/state           what is going on
 * - POST /api/open            {url, queue} (also GET /api/open?url=...&queue=1&c=code)
 * - POST /api/command         {action, value}
 * - GET  /api/search?q=...    (&more=1 for the next page)
 * - GET  /api/history         (POST {action: "clear"})
 * - POST /api/queue           {action: play|remove|up|down|clear, index}
 * The /api routes want the code shown on the glasses (X-Code header or c parameter).
 * Earlier versions used Italian route names: they still work (see [OLD_ROUTES]).
 */
class RemoteApi(
    private val control: RemoteControl,
    /** Runs on the main thread and waits for the result; null if it does not answer in time. */
    private val onMain: (() -> Any?) -> Any?,
    /** The required code, or null if none is needed. */
    private val code: () -> String?,
    private val page: () -> ByteArray,
    private val search: (query: String, more: Boolean) -> SearchResults,
) {
    fun handle(r: HttpRequest): HttpResponse {
        if (r.path == "/" || r.path == "/index.html") return HttpResponse.html(page())
        if (!r.path.startsWith("/api/")) return HttpResponse.text(404, tr("Not found", "Non trovato"))
        val p = params(r)
        val expected = code()
        val given = r.headers["x-code"] ?: r.headers["x-codice"] ?: p["c"]
        if (expected != null && given != expected) {
            return error(401, tr("Wrong code: check the one shown on the glasses.", "Codice sbagliato: guarda quello mostrato sugli occhiali."), "code")
        }
        return try {
            route(r, OLD_ROUTES[r.path] ?: r.path, p)
        } catch (e: YouTubeError) {
            error(502, e.message ?: tr("YouTube error", "Errore di YouTube"))
        }
    }

    private fun route(r: HttpRequest, path: String, p: Map<String, String>): HttpResponse = when (path) {
        "/api/state" -> state()
        "/api/open" -> {
            val link = Links.parse(p["url"].orEmpty())
            if (link == null) {
                error(400, tr("That does not look like a YouTube link.", "Non sembra un link di YouTube."))
            } else {
                val enqueue = p["queue"].isTrue() || p["coda"].isTrue() || p["inCoda"].isTrue()
                val item = p["title"]?.takeIf { it.isNotBlank() }?.let {
                    VideoItem(link.id, it, p["channel"].orEmpty(), p["duration"]?.toDoubleOrNull()?.toLong() ?: 0)
                }
                if (onMain { control.open(link, item, enqueue) } == null) busy() else state(JSONObject().put("id", link.id))
            }
        }
        "/api/command" -> {
            val action = p["action"].orEmpty()
            val value = p["value"]?.toDoubleOrNull()
            when (val res = onMain { control.command(action, value) ?: OK }) {
                null -> busy()
                OK -> state()
                else -> error(400, res.toString())
            }
        }
        "/api/queue" -> {
            val action = p["action"].orEmpty()
            val index = p["index"]?.toDoubleOrNull()?.toInt() ?: -1
            when (val res = onMain { control.queue(action, index) ?: OK }) {
                null -> busy()
                OK -> state()
                else -> error(400, res.toString())
            }
        }
        "/api/history" -> {
            if (r.method == "POST" && p["action"] == "clear") onMain { control.clearHistory() }
            val list = onMain { control.history() } as? JSONArray
            if (list == null) busy() else ok(JSONObject().put("history", list))
        }
        "/api/search" -> {
            val q = p["q"].orEmpty().trim()
            if (q.isEmpty()) {
                error(400, tr("Type what to search for.", "Scrivi cosa cercare."))
            } else {
                val res = search(q, p["more"].isTrue())
                val arr = JSONArray()
                res.items.forEach { arr.put(itemJson(it)) }
                ok(JSONObject().put("results", arr).put("more", res.more))
            }
        }
        else -> HttpResponse.text(404, tr("Not found", "Non trovato"))
    }

    private fun state(extra: JSONObject? = null): HttpResponse {
        val s = onMain { control.state() } as? JSONObject ?: return busy()
        extra?.keys()?.forEach { s.put(it, extra.get(it)) }
        return ok(s.put("ok", true))
    }

    private fun ok(o: JSONObject) = HttpResponse.json(200, o.toString())

    private fun busy() = error(503, tr("The glasses are not responding: try again.", "Gli occhiali non rispondono: riprova."))

    private fun error(status: Int, message: String, kind: String? = null): HttpResponse {
        val o = JSONObject().put("ok", false).put("error", message)
        if (kind != null) o.put("kind", kind)
        return HttpResponse.json(status, o.toString())
    }

    /** Parameters from the address, plus those of the body (JSON or form). */
    private fun params(r: HttpRequest): Map<String, String> {
        val out = HashMap(r.query)
        val body = r.text.trim()
        if (body.startsWith("{")) {
            runCatching {
                val o = JSONObject(body)
                o.keys().forEach { k -> out[k] = o.get(k).toString() }
            }
        } else if (body.isNotEmpty() && '=' in body) {
            out.putAll(Links.parseQuery(body))
        }
        return out
    }

    private fun String?.isTrue() = this == "1" || this == "true" || this == "yes" || this == "sì" || this == "si"

    companion object {
        private val OK = Any()

        /** Route names of earlier versions (for shortcuts made with them). */
        val OLD_ROUTES = mapOf(
            "/api/stato" to "/api/state",
            "/api/apri" to "/api/open",
            "/api/comando" to "/api/command",
            "/api/cerca" to "/api/search",
            "/api/coda" to "/api/queue",
            "/api/cronologia" to "/api/history",
        )

        fun itemJson(it: VideoItem): JSONObject = it.toJson()
            .put("thumbnail", Links.thumbnail(it.id))
            .put("url", VideoLink(it.id).url)
    }
}
