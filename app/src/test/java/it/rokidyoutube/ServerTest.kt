package it.rokidyoutube

import it.rokidyoutube.library.VideoItem
import it.rokidyoutube.remote.HttpParser
import it.rokidyoutube.remote.HttpRequest
import it.rokidyoutube.remote.HttpServer
import it.rokidyoutube.remote.RemoteApi
import it.rokidyoutube.remote.RemoteControl
import it.rokidyoutube.youtube.SearchResults
import it.rokidyoutube.youtube.VideoLink
import it.rokidyoutube.youtube.YouTubeError
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL

class ServerTest {
    @Before
    fun english() {
        I18n.choice = 1
    }

    @After
    fun automatic() {
        I18n.choice = 0
    }

    private class Fake : RemoteControl {
        val opened = ArrayList<Triple<VideoLink, VideoItem?, Boolean>>()
        val commands = ArrayList<Pair<String, Double?>>()
        override fun state() = JSONObject().put("state", if (opened.isEmpty()) "idle" else "playing")
        override fun open(link: VideoLink, item: VideoItem?, enqueue: Boolean) { opened.add(Triple(link, item, enqueue)) }
        override fun command(action: String, value: Double?): String? {
            commands.add(action to value)
            return if (action == "huh") "Unknown command" else null
        }
        override fun queue(action: String, index: Int): String? = if (index < 0) "no" else null
        override fun history() = JSONArray().put(JSONObject().put("id", "x"))
        override fun clearHistory() {}
        val downloads = ArrayList<Pair<VideoLink, VideoItem?>>()
        val downloadActions = ArrayList<Pair<String, String>>()
        override fun download(link: VideoLink, item: VideoItem?): String? {
            downloads.add(link to item)
            return if (item?.live == true) "Live streams cannot be downloaded." else null
        }
        override fun downloads() = JSONObject().put("downloads", JSONArray().apply { downloads.forEach { put(JSONObject().put("id", it.first.id)) } })
            .put("used", 0).put("free", 1000)
        override fun downloadAction(action: String, id: String): String? {
            downloadActions.add(action to id)
            return if (action == "remove" || action == "retry") null else "Unknown command"
        }
        var settings = Settings()
        override fun settings() = RemoteApi.settingsJson(SettingsList.items(settings, levelSensor = true))
        override fun setSetting(key: String, value: Int): String? {
            settings = SettingsList.set(settings, key, value) ?: return "Unknown setting"
            return null
        }
    }

    private fun api(fake: Fake, code: String? = "1234") = RemoteApi(
        control = fake,
        onMain = { it() },
        code = { code },
        page = { "<html>page</html>".toByteArray() },
        search = { q, more ->
            if (q == "error") throw YouTubeError("YouTube is not answering")
            SearchResults(listOf(VideoItem("aqz-KE-bpKQ", "Big Buck Bunny", "Blender", 635)), !more)
        },
    )

    private fun req(method: String, target: String, body: String = "", headers: Map<String, String> = mapOf("x-code" to "1234")): HttpRequest {
        val raw = buildString {
            append("$method $target HTTP/1.1\r\nHost: x\r\n")
            headers.forEach { (k, v) -> append("$k: $v\r\n") }
            append("Content-Length: ${body.toByteArray().size}\r\n\r\n")
            append(body)
        }
        return HttpParser.parse(ByteArrayInputStream(raw.toByteArray()))!!
    }

    @Test
    fun parsesRequests() {
        val r = req("post", "/api/search?q=cats+and+dogs&more=1", "{\"a\":1}", mapOf("X-Code" to "9"))
        assertEquals("POST", r.method)
        assertEquals("/api/search", r.path)
        assertEquals("cats and dogs", r.query["q"])
        assertEquals("9", r.headers["x-code"])
        assertEquals("{\"a\":1}", r.text)
    }

    @Test
    fun codeIsRequired() {
        val f = Fake()
        val a = api(f)
        assertEquals(200, a.handle(req("GET", "/", headers = emptyMap())).status)
        assertEquals(401, a.handle(req("GET", "/api/state", headers = emptyMap())).status)
        assertEquals(401, a.handle(req("GET", "/api/state", headers = mapOf("x-code" to "0000"))).status)
        assertEquals(200, a.handle(req("GET", "/api/state")).status)
        assertEquals(200, a.handle(req("GET", "/api/state?c=1234", headers = emptyMap())).status)
        assertEquals(200, api(f, code = null).handle(req("GET", "/api/state", headers = emptyMap())).status)
    }

    @Test
    fun openAndCommands() {
        val f = Fake()
        val a = api(f)
        val ok = a.handle(req("POST", "/api/open", """{"url":"https://youtu.be/aqz-KE-bpKQ?t=90","queue":false}"""))
        assertEquals(200, ok.status)
        assertEquals(VideoLink("aqz-KE-bpKQ", 90_000), f.opened[0].first)
        assertEquals(false, f.opened[0].third)
        // From the "Share" button with an HTTP shortcuts app: everything in the address.
        a.handle(req("GET", "/api/open?url=https%3A%2F%2Fyoutu.be%2Faqz-KE-bpKQ&queue=1&c=1234", headers = emptyMap()))
        assertEquals(true, f.opened[1].third)
        // From the search results: title and duration already known.
        a.handle(req("POST", "/api/open", """{"url":"https://www.youtube.com/watch?v=aqz-KE-bpKQ","queue":true,"title":"BBB","duration":635}"""))
        assertEquals(VideoItem("aqz-KE-bpKQ", "BBB", "", 635), f.opened[2].second)
        assertEquals(400, a.handle(req("POST", "/api/open", """{"url":"https://vimeo.com/1"}""")).status)

        assertEquals(200, a.handle(req("POST", "/api/command", """{"action":"forward","value":30}""")).status)
        assertEquals("forward" to 30.0, f.commands.last())
        assertEquals(400, a.handle(req("POST", "/api/command", """{"action":"huh"}""")).status)
        assertEquals(400, a.handle(req("POST", "/api/queue", """{"action":"remove"}""")).status)
    }

    @Test
    fun oldItalianRoutesStillWork() {
        val f = Fake()
        val a = api(f)
        // A shortcut made for an earlier version: /api/apri, coda=1, X-Codice header.
        val r = a.handle(req("GET", "/api/apri?url=https%3A%2F%2Fyoutu.be%2Faqz-KE-bpKQ&coda=1", headers = mapOf("x-codice" to "1234")))
        assertEquals(200, r.status)
        assertEquals(true, f.opened[0].third)
        assertEquals(200, a.handle(req("GET", "/api/stato")).status)
    }

    @Test
    fun searchAndErrors() {
        val a = api(Fake())
        val r = a.handle(req("GET", "/api/search?q=big+buck+bunny"))
        val o = JSONObject(String(r.body))
        assertEquals("aqz-KE-bpKQ", o.getJSONArray("results").getJSONObject(0).getString("id"))
        assertTrue(o.getJSONArray("results").getJSONObject(0).getString("thumbnail").startsWith("https://i.ytimg.com/"))
        assertEquals(true, o.getBoolean("more"))
        val e = a.handle(req("GET", "/api/search?q=error"))
        assertEquals(502, e.status)
        assertEquals("YouTube is not answering", JSONObject(String(e.body)).getString("error"))
        assertEquals(400, a.handle(req("GET", "/api/search?q=")).status)
        assertEquals(404, a.handle(req("GET", "/nothing")).status)
        val wrong = a.handle(req("GET", "/api/state", headers = emptyMap()))
        assertEquals("code", JSONObject(String(wrong.body)).getString("kind"))
    }

    @Test
    fun downloadsForOfflineViewing() {
        val f = Fake()
        val a = api(f)
        val r = a.handle(req("POST", "/api/download", """{"url":"https://youtu.be/aqz-KE-bpKQ","title":"BBB","duration":635}"""))
        assertEquals(200, r.status)
        assertEquals("aqz-KE-bpKQ", JSONObject(String(r.body)).getJSONArray("downloads").getJSONObject(0).getString("id"))
        assertEquals(VideoItem("aqz-KE-bpKQ", "BBB", "", 635), f.downloads[0].second)
        // From the "Share" button with an HTTP shortcuts app: everything in the address.
        assertEquals(200, a.handle(req("GET", "/api/download?url=https%3A%2F%2Fyoutu.be%2Faqz-KE-bpKQ&c=1234", headers = emptyMap())).status)
        assertEquals(null, f.downloads[1].second)
        val live = a.handle(req("POST", "/api/download", """{"url":"https://youtu.be/aqz-KE-bpKQ","title":"Live","live":true}"""))
        assertEquals(400, live.status)
        assertEquals("Live streams cannot be downloaded.", JSONObject(String(live.body)).getString("error"))
        assertEquals(400, a.handle(req("POST", "/api/download", """{"url":"nope"}""")).status)
        assertEquals(200, a.handle(req("GET", "/api/downloads")).status)
        assertEquals(200, a.handle(req("POST", "/api/downloads", """{"action":"retry","id":"aqz-KE-bpKQ"}""")).status)
        assertEquals("retry" to "aqz-KE-bpKQ", f.downloadActions.last())
        assertEquals(400, a.handle(req("POST", "/api/downloads", """{"action":"huh","id":"x"}""")).status)
        assertEquals(401, a.handle(req("GET", "/api/downloads", headers = emptyMap())).status)
        // Music only and repeat go through the commands, like the others.
        assertEquals(200, a.handle(req("POST", "/api/command", """{"action":"repeat","value":2}""")).status)
        assertEquals("repeat" to 2.0, f.commands.last())
    }

    @Test
    fun settingsFromThePhone() {
        val f = Fake()
        val a = api(f)
        val r = a.handle(req("GET", "/api/settings"))
        assertEquals(200, r.status)
        val list = JSONObject(String(r.body)).getJSONArray("settings")
        val brightness = (0 until list.length()).map { list.getJSONObject(it) }.first { it.getString("key") == "brightness" }
        assertEquals("Display", brightness.getString("group"))
        assertEquals(listOf("25%", "50%", "75%", "100%"), (0 until 4).map { brightness.getJSONArray("options").getString(it) })
        assertEquals(3, brightness.getInt("value"))
        // Set: the answer is the new list.
        val set = a.handle(req("POST", "/api/settings", """{"key":"brightness","value":1}"""))
        assertEquals(200, set.status)
        assertEquals(1, f.settings.brightness)
        assertTrue(String(set.body).contains("\"settings\""))
        assertEquals(400, a.handle(req("POST", "/api/settings", """{"key":"brightness","value":9}""")).status)
        assertEquals(400, a.handle(req("POST", "/api/settings", """{"key":"server","value":0}""")).status)
        assertEquals(400, a.handle(req("POST", "/api/settings", """{"key":"brightness"}""")).status)
        assertEquals(401, a.handle(req("GET", "/api/settings", headers = emptyMap())).status)
    }

    @Test
    fun realSocket() {
        val f = Fake()
        val server = HttpServer(api(f)::handle)
        val port = server.start(18080)
        try {
            val c = URL("http://127.0.0.1:$port/api/command").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("X-Code", "1234")
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write("""{"action":"toggle"}""".toByteArray()) }
            assertEquals(200, c.responseCode)
            assertTrue(c.inputStream.bufferedReader().readText().contains("\"ok\":true"))
            assertEquals("toggle" to null, f.commands.last())
            // A second instance: the port is taken, it picks the next one.
            val other = HttpServer(api(f)::handle)
            assertEquals(port + 1, other.start(port))
            other.stop()
        } finally {
            server.stop()
        }
    }
}
