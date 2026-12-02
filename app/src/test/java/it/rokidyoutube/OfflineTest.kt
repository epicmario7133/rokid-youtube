package it.rokidyoutube

import it.rokidyoutube.library.Format
import it.rokidyoutube.library.JsonFile
import it.rokidyoutube.library.VideoItem
import it.rokidyoutube.offline.DownloadEntry
import it.rokidyoutube.offline.DownloadJob
import it.rokidyoutube.offline.DownloadList
import it.rokidyoutube.offline.DownloadState
import it.rokidyoutube.offline.Downloader
import it.rokidyoutube.offline.Offline
import it.rokidyoutube.offline.Pick
import it.rokidyoutube.offline.RemotePart
import it.rokidyoutube.offline.StreamSource
import it.rokidyoutube.ui.AppState
import it.rokidyoutube.ui.Pages
import it.rokidyoutube.ui.Screen
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.random.Random

class OfflineTest {
    private val id = "aqz-KE-bpKQ"
    private val video = Random(1).nextBytes(5_000_000)
    private val audio = Random(2).nextBytes(1_200_000)
    private lateinit var server: ServerSocket
    private lateinit var base: String
    private lateinit var dir: File

    /** Requests received: "video 0-999999". */
    private val requests: MutableList<String> = Collections.synchronizedList(ArrayList())
    /** Addresses with this token or older answer 403, as YouTube's do after a few hours. */
    @Volatile private var expiredUpTo = 0
    /** Addresses with token 1 expire after this many video requests. */
    @Volatile private var expireAfter = Int.MAX_VALUE
    /** The video request with this number breaks halfway (the Wi-Fi drops). */
    @Volatile private var breakRequest = -1
    /** Called at every video request, with its number. */
    @Volatile private var onVideoRequest: (Int) -> Unit = {}
    private val videoRequests = AtomicInteger()
    /** Requests for a new address ([StreamSource.pick] with fresh = true). */
    private val renewals = AtomicInteger()
    private var token = 1

    @Before
    fun start() {
        I18n.choice = 1
        dir = File.createTempFile("ytlite-offline", "").let { it.delete(); it.mkdirs(); it }
        server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val c = try {
                    server.accept()
                } catch (_: IOException) {
                    break
                }
                thread(isDaemon = true) { runCatching { c.use { serve(it) } } }
            }
        }
        base = "http://127.0.0.1:${server.localPort}"
    }

    /** Like googlevideo: byte ranges ("Range: bytes=a-b"), one request per connection. */
    private fun serve(c: Socket) {
        val input = c.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val target = (input.readLine() ?: return).split(' ')[1]
        val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
        val name = target.substringBefore('?').trim('/')
        val t = target.substringAfter("t=", "").toIntOrNull() ?: 0
        val data = if (name == "video") video else audio
        val range = headers.firstOrNull { it.startsWith("Range:", ignoreCase = true) }?.substringAfter(':')?.trim()?.removePrefix("bytes=") ?: "0-"
        val from = range.substringBefore('-').toLong()
        val to = minOf(range.substringAfter('-').toLongOrNull() ?: Long.MAX_VALUE, data.size - 1L)
        requests.add("$name $from-$to")
        val n = if (name == "video" && to > 0) videoRequests.incrementAndGet() else 0
        if (n > 0) onVideoRequest(n)
        val out = c.getOutputStream()
        if (t <= expiredUpTo || (t == 1 && n > expireAfter)) {
            out.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            return
        }
        val len = to - from + 1
        out.write("HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $from-$to/${data.size}\r\nContent-Length: $len\r\nConnection: close\r\n\r\n".toByteArray())
        // The Wi-Fi drops: half the piece, then the connection closes.
        out.write(data, from.toInt(), (if (n == breakRequest) len / 2 else len).toInt())
        out.flush()
    }

    @After
    fun stop() {
        server.close()
        dir.deleteRecursively()
        I18n.choice = 0
    }

    private val source = StreamSource { e, fresh ->
        if (fresh) {
            renewals.incrementAndGet()
            token++
        }
        val parts = listOfNotNull(
            if (e.audioOnly) null else RemotePart("video.mp4", 137, "$base/video?t=$token", video.size.toLong(), true),
            RemotePart("audio.m4a", 140, "$base/audio?t=$token", -1, false),     // size unknown: asked to the server
        )
        Pick(VideoItem(id, "Big Buck Bunny", "Blender", 635), if (e.audioOnly) "audio mp4a 128k" else "360p avc1 + audio mp4a 128k", parts)
    }

    private fun downloader() = Downloader(dir, source, chunk = 1_000_000, retryDelays = listOf(10, 10, 10))

    private fun run(entry: DownloadEntry, job: DownloadJob = DownloadJob(entry)): List<DownloadEntry> {
        val updates = ArrayList<DownloadEntry>()
        downloader().run(job) { updates.add(it) }
        return updates
    }

    private fun spans() = requests.filter { !it.endsWith(" 0-0") }.map { r ->
        val (a, b) = r.substringAfter(' ').split('-').map { it.toLong() }
        b - a + 1
    }

    @Test
    fun downloadsInPiecesAndRenewsExpiredAddresses() {
        // After the third piece of video, the address expires: a new one is asked for, and it goes on from there.
        expireAfter = 3
        val updates = run(DownloadEntry(VideoItem(id), maxHeight = 360))
        val last = updates.last()
        assertEquals(DownloadState.DONE, last.state)
        assertEquals("Big Buck Bunny", last.item.title)
        assertEquals(video.size + audio.size.toLong(), last.totalBytes)
        assertEquals(137, last.videoItag)
        assertEquals(140, last.audioItag)
        assertArrayEquals(video, File(dir, "$id/video.mp4").readBytes())
        assertArrayEquals(audio, File(dir, "$id/audio.m4a").readBytes())
        assertFalse(File(dir, "$id/video.mp4.part").exists())
        assertEquals(1, renewals.get())
        // Never more than one piece per request: YouTube throttles the open-ended ones.
        assertTrue(spans().all { it <= 1_000_000 })
        // The progress only goes forward.
        val done = updates.map { it.doneBytes }
        assertEquals(done.sorted(), done)
    }

    @Test
    fun aBrokenConnectionContinuesFromTheBytesReceived() {
        breakRequest = 2
        val last = run(DownloadEntry(VideoItem(id))).last()
        assertEquals(DownloadState.DONE, last.state)
        assertArrayEquals(video, File(dir, "$id/video.mp4").readBytes())
        // The piece after the break starts where the half received ends.
        assertTrue(requests.toString(), requests.contains("video 1500000-2499999"))
    }

    @Test
    fun anInterruptedDownloadContinuesFromItsPartFile() {
        val folder = File(dir, id).apply { mkdirs() }
        File(folder, "video.mp4.part").writeBytes(video.copyOf(2_345_678))
        val entry = DownloadEntry(VideoItem(id), videoFile = "video.mp4", audioFile = "audio.m4a", videoItag = 137, audioItag = 140)
        val last = run(entry).last()
        assertEquals(DownloadState.DONE, last.state)
        assertArrayEquals(video, File(folder, "video.mp4").readBytes())
        assertEquals("video 2345678-3345677", requests.first { it.startsWith("video") })
    }

    @Test
    fun otherStreamsThanLastTimeStartOver() {
        val folder = File(dir, id).apply { mkdirs() }
        File(folder, "video.mp4.part").writeBytes(ByteArray(1000) { 7 })
        val entry = DownloadEntry(VideoItem(id), videoFile = "video.mp4", audioFile = "audio.m4a", videoItag = 22, audioItag = 140)
        assertEquals(DownloadState.DONE, run(entry).last().state)
        assertArrayEquals(video, File(folder, "video.mp4").readBytes())
    }

    @Test
    fun audioOnlySavesOnlyTheAudio() {
        val last = run(DownloadEntry(VideoItem(id), audioOnly = true)).last()
        assertEquals(DownloadState.DONE, last.state)
        assertNull(last.videoFile)
        assertEquals(audio.size.toLong(), last.totalBytes)
        assertFalse(File(dir, "$id/video.mp4").exists())
        assertTrue(requests.none { it.startsWith("video") })
    }

    @Test
    fun removedWhileDownloadingLeavesNothing() {
        val entry = DownloadEntry(VideoItem(id))
        val job = DownloadJob(entry)
        // Removed from the phone while the second piece is on its way.
        onVideoRequest = { n -> if (n == 2) job.stop(delete = true) }
        val updates = run(entry, job)
        assertTrue(videoRequests.get() >= 2)
        assertTrue(updates.none { it.state == DownloadState.DONE || it.state == DownloadState.FAILED })
        assertFalse(File(dir, id).exists())
    }

    @Test
    fun errorsBecomeAReadableMessage() {
        expiredUpTo = 1_000           // every address refused, also the new ones
        val last = run(DownloadEntry(VideoItem(id))).last()
        assertEquals(DownloadState.FAILED, last.state)
        assertEquals("YouTube refused the download (HTTP 403).", last.error)
    }

    // ------------------------------------------------------------------ the list, on the "main thread" of the test

    /** The Offline class with its news run here, as on the app's main thread. */
    private class Main {
        val tasks = LinkedBlockingQueue<() -> Unit>()
        fun runUntil(timeoutMs: Long = 20_000, done: () -> Boolean) {
            val end = System.currentTimeMillis() + timeoutMs
            while (!done()) {
                val t = tasks.poll(end - System.currentTimeMillis(), TimeUnit.MILLISECONDS) ?: throw AssertionError("timeout")
                t()
            }
        }
    }

    @Test
    fun offlineListPlaysSavedFilesAndRemembersThem() {
        val main = Main()
        val json = JsonFile(File(dir, "downloads.json"))
        val store = File(dir, "store")
        val offline = Offline(store, json, post = { main.tasks.add(it) }, changed = {}, source = source)
        assertTrue(offline.add(VideoItem(id), 360))
        assertFalse(offline.add(VideoItem(id), 360))              // already there
        main.runUntil { offline.get(id)?.done == true }

        val local = offline.local(id)
        assertNotNull(local)
        assertTrue(local!!.offline)
        assertTrue(local.hasPicture)
        assertEquals(listOf("video.mp4", "audio.m4a"), local.files.map { it.name })
        assertTrue(local.description.startsWith("offline · 360p"))
        // "Music only": the audio file alone, no picture.
        val music = offline.local(id, audioOnly = true)!!
        assertEquals(listOf("audio.m4a"), music.files.map { it.name })
        assertFalse(music.hasPicture)
        assertEquals("offline · audio mp4a 128k", music.description)
        assertEquals(video.size + audio.size.toLong(), offline.usedBytes)
        offline.stop()

        // After a restart it is still there; with its files gone, it is to download again.
        assertTrue(Offline(store, json, post = { main.tasks.add(it) }, changed = {}, source = source).get(id)!!.done)
        File(store, "$id/video.mp4").delete()
        val again = Offline(store, json, post = { main.tasks.add(it) }, changed = {}, source = source)
        assertEquals(DownloadState.FAILED, again.get(id)!!.state)
        assertNull(again.local(id))
        assertTrue(again.retry(id))
        main.runUntil { again.get(id)?.done == true }
        assertNotNull(again.local(id))
        // Removed right as it finishes: the files go all the same.
        assertTrue(again.remove(id))
        main.runUntil { !again.busy }
        assertFalse(File(store, id).exists())
        again.stop()
    }

    @Test
    fun downloadListOrderAndStorage() {
        val l = DownloadList()
        l.add(DownloadEntry(VideoItem("a".repeat(11)), addedAt = 1))
        l.add(DownloadEntry(VideoItem("b".repeat(11)), addedAt = 2))
        l.add(DownloadEntry(VideoItem("c".repeat(11)), state = DownloadState.RUNNING, audioOnly = true, addedAt = 3))
        assertEquals(listOf("c", "b", "a"), l.entries.map { it.id.take(1) })     // newest first
        assertEquals("a", l.nextWaiting()?.id?.take(1))                             // the one waiting the longest
        l.requeueRunning()
        assertEquals(DownloadState.WAITING, l.get("c".repeat(11))?.state)
        assertTrue(l.replace(l.get("a".repeat(11))!!.copy(state = DownloadState.DONE, totalBytes = 10, doneBytes = 10)))
        assertEquals("b", l.nextWaiting()?.id?.take(1))
        assertEquals(100, l.get("a".repeat(11))!!.percent)
        val copy = DownloadList().apply { load(JSONArray(l.toJson().toString())) }
        assertEquals(l.entries, copy.entries)
        assertTrue(copy.get("c".repeat(11))!!.audioOnly)
        assertNotNull(l.remove("b".repeat(11)))
        assertFalse(l.replace(DownloadEntry(VideoItem("b".repeat(11)))))           // removed in the meantime
    }

    @Test
    fun sizes() {
        assertEquals("717 KB", Format.size(734_003))
        assertEquals("24.3 MB", Format.size(25_480_000))
        assertEquals("1.4 GB", Format.size(1_500_000_000))
        I18n.choice = 2
        assertEquals("24,3 MB", Format.size(25_480_000))
    }

    // ------------------------------------------------------------------ glasses pages

    @Test
    fun offlinePagesOnTheGlasses() {
        val saved = DownloadEntry(VideoItem(id, "Big Buck Bunny", durationSec = 635), DownloadState.DONE, totalBytes = 30_000_000, doneBytes = 30_000_000)
        val running = DownloadEntry(VideoItem("b".repeat(11), "Sintel"), DownloadState.RUNNING, totalBytes = 100, doneBytes = 45)
        val st = AppState(downloads = listOf(running, saved))

        val home = Pages.page(Screen.HOME, st)
        assertEquals("downloading 45%", home.rows.first { it.id == "downloads" }.value)
        val list = Pages.page(Screen.DOWNLOADS, st)
        assertEquals(listOf("d:${"b".repeat(11)}", "d:$id", "back"), list.rows.map { it.id })
        assertEquals("10:35", list.rows[1].value)

        val page = Pages.page(Screen.DOWNLOAD, st.copy(download = saved))
        assertEquals(listOf("dl_watch", "dl_delete", "back"), page.rows.map { it.id })
        assertTrue(page.rows[0].enabled)
        // Deleting asks for a second tap.
        assertEquals("dl_delete_yes", Pages.page(Screen.DOWNLOAD, st.copy(download = saved, confirmDelete = true)).rows[1].id)
        // Still downloading: it cannot be watched yet.
        val wait = Pages.page(Screen.DOWNLOAD, st.copy(download = running))
        assertFalse(wait.rows.first { it.id == "dl_watch" }.enabled)
        assertEquals("Cancel the download", wait.rows.first { it.id == "dl_delete" }.label)
        val failed = Pages.page(Screen.DOWNLOAD, st.copy(download = running.copy(state = DownloadState.FAILED, error = "No Internet")))
        assertTrue(failed.rows.any { it.id == "dl_retry" })
        assertEquals("Error: No Internet", failed.lines.first())

        // Pause menu: download the video playing; not for live streams.
        val pause = Pages.page(Screen.PAUSE, st.copy(current = "Big Buck Bunny", currentDownload = saved))
        assertEquals("saved", pause.rows.first { it.id == "download" }.value)
        assertFalse(Pages.page(Screen.PAUSE, st.copy(current = "Live", currentLive = true)).rows.first { it.id == "download" }.enabled)

        val empty = Pages.page(Screen.DOWNLOADS, AppState())
        assertEquals(listOf("back"), empty.rows.map { it.id })
        assertTrue(empty.lines.first().startsWith("No videos saved yet"))
    }

    @Test
    fun musicOnlyAndRepeatInThePlaybackPage() {
        val p = Pages.page(Screen.PLAYBACK, AppState(settings = Settings(audioOnly = true, repeat = Choices.REPEAT_ALL)))
        assertEquals("Yes", p.rows.first { it.id == "audio_only" }.value)
        assertEquals("The whole queue", p.rows.first { it.id == "repeat" }.value)
        assertEquals(0, Choices.REPEAT.next(Choices.REPEAT_ALL))
        I18n.choice = 2
        assertEquals("Questo video", Choices.REPEAT.label(Choices.REPEAT_ONE))
    }
}
