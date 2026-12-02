package it.rokidyoutube

import it.rokidyoutube.library.VideoItem
import it.rokidyoutube.offline.DownloadEntry
import it.rokidyoutube.offline.DownloadJob
import it.rokidyoutube.offline.DownloadState
import it.rokidyoutube.offline.Downloader
import it.rokidyoutube.youtube.HttpDownloader
import it.rokidyoutube.youtube.YouTube
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Test against the real YouTube, along the same path as the glasses: only with
 * .\gradlew.bat :app:testDebugUnitTest --tests *NetworkTest* -PnetworkTests=1
 */
class NetworkTest {
    companion object {
        /** Big Buck Bunny, Blender Foundation (Creative Commons). */
        const val VIDEO = "aqz-KE-bpKQ"

        @BeforeClass @JvmStatic
        fun init() {
            assumeTrue("needs -PnetworkTests=1", System.getProperty("networkTests") != null)
        }
    }

    /** A bounded piece of the stream, as the player asks for it. */
    private fun piece(url: String, from: Long, bytes: Int): Triple<Int, Int, Long> {
        val t0 = System.currentTimeMillis()
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", HttpDownloader.USER_AGENT)
        c.setRequestProperty("Range", "bytes=$from-${from + bytes - 1}")
        val code = c.responseCode
        val n = if (code < 400) c.inputStream.use { it.readBytes().size } else 0
        c.disconnect()
        return Triple(code, n, System.currentTimeMillis() - t0)
    }

    @Test
    fun videoForTheGlasses() {
        val t0 = System.currentTimeMillis()
        val l = YouTube.load(VIDEO, maxHeight = 360)
        println("Extraction: ${System.currentTimeMillis() - t0} ms · ${l.item.title} · ${l.description}")
        val v = assertNotNull(l.video).let { l.video!! }
        val a = l.audio!!
        assertEquals(360, v.height)
        assertTrue(v.codec, v.codec.startsWith("avc1"))
        assertTrue(a.codec, a.codec.startsWith("mp4a.40.2"))
        for ((name, url) in listOf("video" to v.content, "audio" to a.content)) {
            val (code, n, ms) = piece(url, 3_000_000, 2 * 1024 * 1024)
            println("2 MB piece of the $name: HTTP $code, $n bytes in $ms ms")
            assertEquals(206, code)
            assertEquals(2 * 1024 * 1024, n)
        }
        // The DASH manifest the player receives.
        val xml = org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator
            .fromProgressiveStreamingUrl(v.content, v.itagItem!!, l.durationSec)
        assertTrue(xml.contains("<SegmentBase"))
        // Second time: from the cache, instant.
        val t1 = System.currentTimeMillis()
        YouTube.load(VIDEO, maxHeight = 360)
        assertTrue(System.currentTimeMillis() - t1 < 100)
    }

    @Test
    fun saveForOffline() {
        // The streams for a download: whole files, with their size known in advance.
        val l = YouTube.forDownload(VIDEO, maxHeight = 360)
        println("For download: ${l.description}")
        assertEquals(360, l.video!!.height)
        assertTrue(l.video?.itagItem!!.contentLength > 0)
        assertEquals(null, YouTube.forDownload(VIDEO, maxHeight = 360, audioOnly = true).video)
        // The audio for real, as "Music only" saves it (about 10 MB), in 2 MB pieces.
        val dir = File.createTempFile("ytlite-net", "").let { it.delete(); it.mkdirs(); it }
        try {
            val t0 = System.currentTimeMillis()
            val updates = ArrayList<DownloadEntry>()
            Downloader(dir).run(DownloadJob(DownloadEntry(VideoItem(VIDEO), audioOnly = true))) { updates.add(it) }
            val last = updates.last()
            println("Audio saved: ${last.totalBytes} bytes in ${System.currentTimeMillis() - t0} ms · ${last.format} · ${last.error}")
            assertEquals(last.error, DownloadState.DONE, last.state)
            val f = File(dir, "$VIDEO/${last.audioFile}")
            assertEquals(last.totalBytes, f.length())
            // A real MP4 file: "ftyp" at the start.
            assertEquals("ftyp", String(f.readBytes().copyOfRange(4, 8)))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun search() {
        val r = YouTube.search("big buck bunny")
        println("Search: ${r.items.size} results, more: ${r.more}")
        r.items.take(5).forEach { println("  ${it.id} ${it.title} · ${it.channel} · ${it.durationSec} s") }
        assertTrue(r.items.size >= 5)
        val more = YouTube.searchMore("big buck bunny")
        println("More: ${more.items.size}")
        assertTrue(more.items.isNotEmpty())
    }
}
