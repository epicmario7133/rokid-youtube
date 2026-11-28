package it.rokidyoutube

import it.rokidyoutube.youtube.HttpDownloader
import it.rokidyoutube.youtube.YouTube
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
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
