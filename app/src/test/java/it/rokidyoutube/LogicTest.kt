package it.rokidyoutube

import android.view.KeyEvent
import it.rokidyoutube.input.InputRouter
import it.rokidyoutube.input.InputSink
import it.rokidyoutube.input.MenuAction
import it.rokidyoutube.input.PlayCommand
import it.rokidyoutube.library.Format
import it.rokidyoutube.library.History
import it.rokidyoutube.library.PlayQueue
import it.rokidyoutube.library.VideoItem
import it.rokidyoutube.player.Power
import it.rokidyoutube.ui.AppState
import it.rokidyoutube.ui.Pages
import it.rokidyoutube.ui.Screen
import it.rokidyoutube.youtube.AudioOption
import it.rokidyoutube.youtube.ChunkedDataSource
import it.rokidyoutube.youtube.Links
import it.rokidyoutube.youtube.StreamChooser
import it.rokidyoutube.youtube.VideoOption
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class LogicTest {
    @Before
    fun english() {
        I18n.choice = 1
        I18n.systemItalian = false
    }

    @After
    fun automatic() {
        I18n.choice = 0
        I18n.systemItalian = java.util.Locale.getDefault().language == "it"
    }

    // ------------------------------------------------------------------ links

    @Test
    fun linksOfEveryKind() {
        val id = "aqz-KE-bpKQ"
        for (text in listOf(
            "https://www.youtube.com/watch?v=$id",
            "https://youtube.com/watch?v=$id&list=PL123&index=2",
            "https://m.youtube.com/watch?feature=share&v=$id",
            "https://music.youtube.com/watch?v=$id&si=abc",
            "https://youtu.be/$id",
            "https://youtu.be/$id?si=XyZ123",
            "youtu.be/$id",
            "www.youtube.com/watch?v=$id",
            "https://www.youtube.com/shorts/$id",
            "https://youtube.com/shorts/$id?feature=share",
            "https://www.youtube.com/live/$id?si=1",
            "https://www.youtube.com/embed/$id",
            "https://www.youtube-nocookie.com/embed/$id",
            "Watch this video: https://youtu.be/$id?si=abc  it's great",
            id,
            "  $id\n",
        )) {
            assertEquals(text, id, Links.parse(text)?.id)
        }
    }

    @Test
    fun startTimeFromTheLink() {
        val id = "aqz-KE-bpKQ"
        assertEquals(90_000L, Links.parse("https://youtu.be/$id?t=90")?.startMs)
        assertEquals(90_000L, Links.parse("https://youtu.be/$id?t=90s")?.startMs)
        assertEquals(3_723_000L, Links.parse("https://www.youtube.com/watch?v=$id&t=1h2m3s")?.startMs)
        assertEquals(150_000L, Links.parse("https://www.youtube.com/watch?v=$id#t=2m30s")?.startMs)
        assertEquals(42_000L, Links.parse("https://www.youtube.com/embed/$id?start=42")?.startMs)
        assertNull(Links.parse("https://youtu.be/$id")?.startMs)
        assertNull(Links.parseTime("tomorrow"))
    }

    @Test
    fun notYouTubeLinks() {
        assertNull(Links.parse(""))
        assertNull(Links.parse("hello"))
        assertNull(Links.parse("https://vimeo.com/123456"))
        assertNull(Links.parse("https://www.youtube.com/"))
        assertNull(Links.parse("https://www.youtube.com/playlist?list=PL123"))
        assertNull(Links.parse("https://www.youtube.com/watch?v=short"))
        assertEquals("a b+c/é", Links.decode("a+b%2Bc%2F%C3%A9"))
        assertEquals("100%", Links.decode("100%"))
    }

    // ------------------------------------------------------------------ choosing the streams

    @Test
    fun h264AtTheRightHeight() {
        // Like Big Buck Bunny on YouTube: H.264, VP9 and AV1 at every height.
        val v = listOf(
            VideoOption(1080, 60, "avc1.64002A", 6_933_529),
            VideoOption(720, 60, "vp9", 2_766_749),
            VideoOption(480, 30, "avc1.4D401F", 1_098_569),
            VideoOption(480, 30, "vp9", 952_794),
            VideoOption(360, 30, "av01.0.08M.08", 500_000),
            VideoOption(360, 30, "vp9", 573_512),
            VideoOption(360, 30, "avc1.4D401E", 643_723),
            VideoOption(240, 30, "avc1.4D4015", 245_550),
            VideoOption(144, 30, "avc1.4D400C", 111_153),
        )
        assertEquals(6, StreamChooser.video(v, 360))
        assertEquals(2, StreamChooser.video(v, 480))
        assertEquals(8, StreamChooser.video(v, 144))
        // Lower than everything: the smallest there is.
        assertEquals(8, StreamChooser.video(v, 100))
        // No H.264 at the same height but H.264 much lower: VP9 is better.
        val onlyVp9 = listOf(VideoOption(360, 30, "vp9", 500_000), VideoOption(144, 30, "avc1", 100_000))
        assertEquals(0, StreamChooser.video(onlyVp9, 360))
        // 30 frames instead of 60, with the same height and format.
        val fps = listOf(VideoOption(720, 60, "avc1", 4_000_000), VideoOption(720, 30, "avc1", 2_000_000))
        assertEquals(1, StreamChooser.video(fps, 720))
        assertNull(StreamChooser.video(emptyList(), 360))
    }

    @Test
    fun aacOriginalTrack() {
        val a = listOf(
            AudioOption("mp4a.40.5", 48),
            AudioOption("mp4a.40.2", 128, original = false),
            AudioOption("mp4a.40.2", 128),
            AudioOption("opus", 160),
        )
        assertEquals(2, StreamChooser.audio(a))
        assertEquals(1, StreamChooser.audio(listOf(AudioOption("opus", 50), AudioOption("opus", 160))))
        assertNull(StreamChooser.audio(emptyList()))
    }

    @Test
    fun compatMethodsBehaveLikeJava() {
        // The same results as the Java methods missing on the glasses (Android 12).
        val utf8 = Charsets.UTF_8
        for (t in listOf("cats and dogs", "è+più&c=1/?", "日本語", "100% true")) {
            assertEquals(java.net.URLEncoder.encode(t, utf8), it.rokidyoutube.compat.Compat.urlEncode(t, utf8))
            val enc = java.net.URLEncoder.encode(t, utf8)
            assertEquals(java.net.URLDecoder.decode(enc, utf8), it.rokidyoutube.compat.Compat.urlDecode(enc, utf8))
        }
        assertEquals(123, it.rokidyoutube.compat.Compat.intValueExact(java.math.BigInteger.valueOf(123)))
        assertEquals(Int.MIN_VALUE, it.rokidyoutube.compat.Compat.intValueExact(java.math.BigInteger.valueOf(Int.MIN_VALUE.toLong())))
        try {
            it.rokidyoutube.compat.Compat.intValueExact(java.math.BigInteger.valueOf(Int.MAX_VALUE.toLong() + 1))
            org.junit.Assert.fail("should have failed")
        } catch (_: ArithmeticException) {
        }
    }

    @Test
    fun contentRangeTotal() {
        assertEquals(51234567L, ChunkedDataSource.totalLength(mapOf("content-range" to listOf("bytes 0-2097151/51234567"))))
        assertNull(ChunkedDataSource.totalLength(mapOf("Content-Range" to listOf("bytes 0-99/*"))))
        assertNull(ChunkedDataSource.totalLength(emptyMap()))
    }

    // ------------------------------------------------------------------ queue and history

    @Test
    fun queueOperations() {
        val q = PlayQueue()
        listOf("a", "b", "c").forEach { q.add(VideoItem(it.repeat(11))) }
        assertTrue(q.move(2, -1))
        assertEquals(listOf("a", "c", "b"), q.items.map { it.id.take(1) })
        assertFalse(q.move(0, -1))
        assertEquals("c", q.take(1)?.id?.take(1))
        q.update(VideoItem("b".repeat(11), "Title B", "Channel", 60))
        assertEquals("Title B", q.items[1].title)
        val copy = PlayQueue().apply { load(org.json.JSONArray(q.toJson().toString())) }
        assertEquals(q.items, copy.items)
        assertEquals("a", q.next()?.id?.take(1))
        assertEquals(1, q.size)
    }

    @Test
    fun historyKeepsPositionAndOrder() {
        val h = History(max = 3)
        val a = VideoItem("a".repeat(11), "A", durationSec = 600)
        val b = VideoItem("b".repeat(11), "B", durationSec = 600)
        h.touch(a, 1)
        h.setPosition(a.id, 125_000)
        h.touch(b, 2)
        h.touch(a.copy(title = "A new"), 3)
        assertEquals(listOf("A new", "B"), h.entries.map { it.item.title })
        assertEquals(125_000L, h.resumePoint(a.id))
        h.setPosition(a.id, 5_000)
        assertEquals(0L, h.resumePoint(a.id))       // just started: from the start
        h.setPosition(a.id, 595_000)
        assertEquals(0L, h.resumePoint(a.id))       // nearly finished: from the start
        listOf("c", "d").forEach { h.touch(VideoItem(it.repeat(11)), 4) }
        assertEquals(3, h.size)
        val copy = History().apply { load(org.json.JSONArray(h.toJson().toString())) }
        assertEquals(h.entries, copy.entries)
    }

    @Test
    fun filesOfEarlierVersionsAreStillRead() {
        val dir = File.createTempFile("ytlite", "").let { it.delete(); it.mkdirs(); it }
        // History saved by an earlier version: Italian keys, Italian file name.
        File(dir, "cronologia.json").writeText(
            """[{"id":"aqz-KE-bpKQ","titolo":"Big Buck Bunny","canale":"Blender","durata":635,"live":false,"posizione":125000,"visto":7}]"""
        )
        val file = it.rokidyoutube.library.JsonFile(File(dir, "history.json"), oldName = "cronologia.json")
        val h = History().apply { load(file.read()!!) }
        val e = h.entries.single()
        assertEquals("Big Buck Bunny", e.item.title)
        assertEquals("Blender", e.item.channel)
        assertEquals(635L, e.item.durationSec)
        assertEquals(125_000L, e.positionMs)
        assertEquals(7L, e.watchedAt)
        // Saved again with the new names, it reads back the same.
        file.write(h.toJson())
        assertTrue(File(dir, "history.json").readText().contains("\"title\""))
        assertEquals(h.entries, History().apply { load(file.read()!!) }.entries)
    }

    @Test
    fun readableTimes() {
        assertEquals("3:39", Format.time(219_400L))
        assertEquals("1:02:03", Format.time(3_723_000L))
        assertEquals("0:00", Format.time(-5L))
    }

    // ------------------------------------------------------------------ keys

    private class Sink : InputSink {
        val menu = ArrayList<MenuAction>()
        val play = ArrayList<PlayCommand>()
        override fun menu(action: MenuAction) { menu.add(action) }
        override fun play(command: PlayCommand) { play.add(command) }
    }

    @Test
    fun touchpadSwipeCountsOnce() {
        val s = Sink()
        val r = InputRouter(s)
        r.onKey(KeyEvent.KEYCODE_DPAD_RIGHT, true, 0, 1000)
        r.onKey(KeyEvent.KEYCODE_DPAD_RIGHT, true, 0, 1030)     // same gesture
        r.onKey(KeyEvent.KEYCODE_DPAD_RIGHT, true, 0, 1400)     // new gesture
        r.onKey(KeyEvent.KEYCODE_ENTER, true, 0, 1500)
        r.onKey(KeyEvent.KEYCODE_BACK, true, 0, 1600)
        assertEquals(listOf(PlayCommand.FORWARD, PlayCommand.FORWARD, PlayCommand.TOGGLE, PlayCommand.MENU), s.play)
        r.menuOpen = true
        r.onKey(KeyEvent.KEYCODE_DPAD_LEFT, true, 0, 2000)
        r.onKey(KeyEvent.KEYCODE_DPAD_CENTER, true, 0, 2100)
        assertEquals(listOf(MenuAction.PREV, MenuAction.SELECT), s.menu)
        assertFalse(r.onKey(KeyEvent.KEYCODE_VOLUME_UP, true))
    }

    // ------------------------------------------------------------------ glasses pages

    @Test
    fun homeShowsTheAddressAndTheHistory() {
        val st = AppState(
            address = "http://192.168.1.23:8080",
            code = "4821",
            history = (1..8).map { it.toString().repeat(11) }.mapIndexed { i, id ->
                it.rokidyoutube.library.HistoryEntry(VideoItem(id, "Video $i", durationSec = 60))
            },
        )
        val p = Pages.page(Screen.HOME, st)
        assertEquals(listOf("On your phone open:", "http://192.168.1.23:8080", "code 4821"), p.banner)
        assertEquals("h:0", p.rows[1].id)
        assertTrue(p.rows.any { it.id == "history" })
        val off = Pages.page(Screen.HOME, st.copy(settings = Settings(server = false)))
        assertTrue(off.banner.isEmpty())
        val noWifi = Pages.page(Screen.HOME, st.copy(address = null))
        assertTrue(noWifi.lines.first().startsWith("Wi-Fi"))
        val pause = Pages.page(Screen.PAUSE, st.copy(current = "A video"))
        assertFalse(pause.rows.first { it.id == "next" }.enabled)
        assertTrue(p.rows.any { it.id == "language" && it.value == "Automatic (English)" })
    }

    @Test
    fun italianFollowsTheSetting() {
        I18n.choice = 2
        val st = AppState(address = "http://192.168.1.23:8080", code = "4821")
        assertEquals(listOf("Dal telefono apri:", "http://192.168.1.23:8080", "codice 4821"), Pages.page(Screen.HOME, st).banner)
        assertEquals("Contorni", Style.EDGES.label)
        assertEquals("Riprendi", Pages.page(Screen.PAUSE, st.copy(current = "x")).rows.first().label)
        I18n.choice = 0
        I18n.systemItalian = true
        assertEquals("Coda", Pages.page(Screen.HOME, st).rows.first().label)   // automatic: system language
    }

    @Test
    fun settingsForThePhone() {
        val s = Settings()
        val items = SettingsList.items(s, levelSensor = true)
        // The same settings as the glasses' menus, without the server and the code.
        assertEquals(
            listOf("style", "background", "brightness", "size", "screenOff", "level", "quality", "audioOnly", "repeat", "resume", "progress", "language"),
            items.map { it.key },
        )
        assertTrue(items.none { it.key == "server" || it.key == "needCode" })
        // Every option of every setting can be set, and reads back as chosen.
        for (item in items) {
            for (i in item.options.indices) {
                val changed = SettingsList.set(s, item.key, i)!!
                assertEquals(item.key, i, SettingsList.items(changed, levelSensor = true).first { it.key == item.key }.value)
            }
            assertNull(SettingsList.set(s, item.key, item.options.size))
            assertNull(SettingsList.set(s, item.key, -1))
        }
        assertNull(SettingsList.set(s, "server", 0))
        assertEquals(true, SettingsList.set(s, "audioOnly", 1)!!.audioOnly)
        assertEquals(360, SettingsList.set(s, "quality", 2)!!.maxHeight)
        assertEquals(60_000L, SettingsList.set(s, "screenOff", 3)!!.screenOffMs)
        // "System" with the glasses' own time, when it is known.
        assertEquals("System (30 s)", SettingsList.items(s, true, systemScreenOffMs = 30_000).first { it.key == "screenOff" }.options[0])
        assertEquals("System", SettingsList.items(s, true).first { it.key == "screenOff" }.options[0])
        assertEquals(listOf("15 s", "2 min", "1 min 30 s", "never"), listOf(15_000L, 120_000L, 90_000L, Int.MAX_VALUE.toLong()).map(Choices::duration))
        // No tilt sensor: "Keep level" shown but not changeable.
        assertFalse(SettingsList.items(s, levelSensor = false).first { it.key == "level" }.enabled)
        // In the glasses' language.
        I18n.choice = 2
        val italian = SettingsList.items(s, levelSensor = true)
        assertEquals("Luminosità", italian.first { it.key == "brightness" }.label)
        assertEquals(listOf("No", "Sì"), italian.first { it.key == "audioOnly" }.options)
        assertEquals("Riproduzione", italian.first { it.key == "repeat" }.group)
    }

    @Test
    fun batteryRules() {
        // The display is kept on only while a video with a picture plays or loads.
        assertTrue(Power.keepScreenOn(hasVideo = true, failed = false, loading = false, wantsToPlay = true, picture = true))
        assertTrue(Power.keepScreenOn(hasVideo = true, failed = false, loading = true, wantsToPlay = false, picture = true))
        assertFalse(Power.keepScreenOn(hasVideo = true, failed = false, loading = false, wantsToPlay = false, picture = true))  // paused
        assertFalse(Power.keepScreenOn(hasVideo = false, failed = false, loading = false, wantsToPlay = true, picture = true))  // menu pages
        assertFalse(Power.keepScreenOn(hasVideo = true, failed = true, loading = false, wantsToPlay = true, picture = true))    // error page
        assertFalse(Power.keepScreenOn(hasVideo = true, failed = false, loading = false, wantsToPlay = true, picture = false))  // Music only

        // "Display off after", when no video is watched. The app holds the display only for what
        // Android's own time (counted again when the app lets go) does not cover.
        assertEquals(0L, Power.holdMs(timeoutMs = 0, systemMs = 30_000))          // System
        assertEquals(45_000L, Power.holdMs(timeoutMs = 60_000, systemMs = 15_000))  // longer than the glasses' time
        assertEquals(0L, Power.holdMs(timeoutMs = 15_000, systemMs = 300_000))     // shorter: the window asks Android
        assertEquals(Long.MAX_VALUE, Power.holdMs(timeoutMs = -1, systemMs = 15_000))  // Never
        assertEquals(0L, Power.holdMs(timeoutMs = 60_000, systemMs = 0))           // the glasses' time unknown

        // "Music only" goes on in the background, also when paused (it can be resumed from the phone).
        assertTrue(Power.playInBackground(hasVideo = true, failed = false, audioOnly = true))
        assertFalse(Power.playInBackground(hasVideo = true, failed = false, audioOnly = false))
        assertFalse(Power.playInBackground(hasVideo = false, failed = false, audioOnly = true))
        assertFalse(Power.playInBackground(hasVideo = true, failed = true, audioOnly = true))

        // A request from the phone turns the display on only when there is something to see.
        assertTrue(Power.wakeForPhone(screenOn = false, keepScreenOn = true, background = false, serviceRunning = false, wantsToPlay = true))
        assertFalse(Power.wakeForPhone(screenOn = true, keepScreenOn = true, background = false, serviceRunning = false, wantsToPlay = true))
        assertFalse(Power.wakeForPhone(screenOn = false, keepScreenOn = false, background = false, serviceRunning = false, wantsToPlay = false))
        // Music in the background: the display stays off...
        assertFalse(Power.wakeForPhone(screenOn = false, keepScreenOn = false, background = true, serviceRunning = true, wantsToPlay = true))
        // ...unless the service could not start yet (the app must be on screen for that).
        assertTrue(Power.wakeForPhone(screenOn = false, keepScreenOn = false, background = true, serviceRunning = false, wantsToPlay = true))
        assertFalse(Power.wakeForPhone(screenOn = false, keepScreenOn = false, background = true, serviceRunning = false, wantsToPlay = false))
    }
}
