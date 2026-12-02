package it.rokidyoutube.youtube

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeOtfDashManifestCreator
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Stream
import java.io.ByteArrayInputStream

/**
 * From the chosen streams to the ExoPlayer source, as the NewPipe app does: a small DASH
 * manifest for each stream (so the player downloads in pieces and jumps straight to the right
 * point), then video and audio merged.
 */
@UnstableApi
class Sources {
    private val http = DefaultHttpDataSource.Factory()
        .setUserAgent(HttpDownloader.USER_AGENT)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(20_000)
        .setAllowCrossProtocolRedirects(true)

    private val youtube = DataSource.Factory { ChunkedDataSource(http.createDataSource()) }

    fun build(l: Loaded): MediaSource {
        if (l.offline) {
            // A video saved on the glasses: plain files, no network.
            val parts = l.files.map { ProgressiveMediaSource.Factory(FileDataSource.Factory()).createMediaSource(MediaItem.fromUri(Uri.fromFile(it))) }
            return if (parts.size == 1) parts[0] else MergingMediaSource(true, *parts.toTypedArray())
        }
        l.hlsUrl?.let { url ->
            return HlsMediaSource.Factory(youtube).createMediaSource(
                MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build(),
            )
        }
        val parts = listOfNotNull(l.video?.let { dash(it, l.durationSec) }, l.audio?.let { dash(it, l.durationSec) })
        require(parts.isNotEmpty()) { "No stream" }
        return if (parts.size == 1) parts[0] else MergingMediaSource(true, *parts.toTypedArray())
    }

    private fun dash(s: Stream, durationSec: Long): MediaSource {
        val itag = s.itagItem
        val xml = runCatching {
            when {
                itag == null || durationSec <= 0 -> null
                s.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP ->
                    YoutubeProgressiveDashManifestCreator.fromProgressiveStreamingUrl(s.content, itag, durationSec)
                s.deliveryMethod == DeliveryMethod.DASH ->
                    YoutubeOtfDashManifestCreator.fromOtfStreamingUrl(s.content, itag, durationSec)
                else -> null
            }
        }.getOrNull()
        val uri = Uri.parse(s.content)
        if (xml == null) return ProgressiveMediaSource.Factory(youtube).createMediaSource(MediaItem.fromUri(uri))
        val manifest = DashManifestParser().parse(uri, ByteArrayInputStream(xml.toByteArray()))
        return DashMediaSource.Factory(youtube).createMediaSource(
            manifest,
            MediaItem.Builder().setUri(uri).setMimeType(MimeTypes.APPLICATION_MPD).build(),
        )
    }
}

/**
 * YouTube throttles "from here to the end" requests heavily (test on the PC: 8 MB in 139 s),
 * while bounded pieces arrive at once (8 MB in 0.6 s). This source turns every open-ended read
 * into a series of [chunk]-byte requests. Only for googlevideo streams.
 */
@UnstableApi
class ChunkedDataSource(private val upstream: HttpDataSource, private val chunk: Long = CHUNK) : DataSource {
    private var spec: DataSpec? = null
    private var position = 0L
    private var end = UNSET
    private var chunkEnd = 0L
    private var passthrough = false

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        passthrough = !isStream(dataSpec.uri) || (dataSpec.length != UNSET && dataSpec.length <= chunk)
        if (passthrough) return upstream.open(dataSpec)
        spec = dataSpec
        position = dataSpec.position
        end = if (dataSpec.length != UNSET) dataSpec.position + dataSpec.length else UNSET
        openChunk()
        if (end == UNSET) totalLength(upstream.responseHeaders)?.let { end = it }
        return if (end != UNSET) end - dataSpec.position else UNSET
    }

    private fun openChunk() {
        val len = if (end != UNSET) minOf(chunk, end - position) else chunk
        val sub = spec!!.buildUpon().setPosition(position).setLength(len).build()
        val n = upstream.open(sub)
        chunkEnd = position + if (n != UNSET) n else len
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (passthrough) return upstream.read(buffer, offset, length)
        if (length == 0) return 0
        if (end != UNSET && position >= end) return C.RESULT_END_OF_INPUT
        var r = upstream.read(buffer, offset, length)
        if (r == C.RESULT_END_OF_INPUT) {
            // The server gave less than requested: it was the end of the file.
            if (position < chunkEnd) return C.RESULT_END_OF_INPUT
            upstream.close()
            try {
                openChunk()
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                if (e.responseCode == 416) return C.RESULT_END_OF_INPUT
                throw e
            }
            r = upstream.read(buffer, offset, length)
            if (r == C.RESULT_END_OF_INPUT) return r
        }
        position += r
        return r
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() = upstream.close()

    companion object {
        const val CHUNK = 2L * 1024 * 1024
        private const val UNSET = C.LENGTH_UNSET.toLong()

        fun isStream(uri: Uri) = uri.host.orEmpty().endsWith("googlevideo.com") && uri.path.orEmpty().contains("videoplayback")

        /** "Content-Range: bytes 0-2097151/51234567" → 51234567. */
        fun totalLength(headers: Map<String, List<String>>): Long? {
            val v = headers.entries.firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }?.value?.firstOrNull() ?: return null
            return v.substringAfterLast('/', "").trim().toLongOrNull()
        }
    }
}
