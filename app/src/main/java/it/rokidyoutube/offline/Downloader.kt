package it.rokidyoutube.offline

import it.rokidyoutube.library.Format
import it.rokidyoutube.library.VideoItem
import it.rokidyoutube.tr
import it.rokidyoutube.youtube.ChunkedDataSource
import it.rokidyoutube.youtube.HttpDownloader
import it.rokidyoutube.youtube.YouTube
import it.rokidyoutube.youtube.YouTubeError
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import org.schabi.newpipe.extractor.stream.Stream

/** One file to save: "video.mp4" or "audio.m4a". [length] -1 = not known yet. */
class RemotePart(val name: String, val itag: Int, val url: String, val length: Long, val video: Boolean)

/** What to save for a video: the information to show and its files. */
class Pick(val item: VideoItem, val format: String, val parts: List<RemotePart>)

/** Where the files come from: YouTube in the app, a local server in the tests. */
fun interface StreamSource {
    /** [fresh]: the addresses have expired (HTTP 403), ask YouTube again. */
    fun pick(entry: DownloadEntry, fresh: Boolean): Pick
}

/** The streams chosen by [YouTube.forDownload]. */
object YouTubeSource : StreamSource {
    override fun pick(entry: DownloadEntry, fresh: Boolean): Pick {
        val l = YouTube.forDownload(entry.id, entry.maxHeight, entry.videoItag, entry.audioItag, fresh, entry.audioOnly)
        fun part(s: Stream, kind: String, itag: Int, ext: String, video: Boolean) =
            RemotePart("$kind." + (s.format?.suffix ?: ext), itag, s.content, s.itagItem?.contentLength ?: -1, video)
        return Pick(
            l.item,
            l.description,
            listOfNotNull(
                l.video?.let { part(it, "video", it.itag, "mp4", true) },
                l.audio?.let { part(it, "audio", it.itag, "m4a", false) },
            ),
        )
    }
}

/** A download in progress. [stop] can come from any thread: the download ends within moments. */
class DownloadJob(val entry: DownloadEntry) {
    @Volatile var stopped = false
        private set
    /** Stopped because the video was removed from the list: its files go too. */
    @Volatile var deleteFiles = false
        private set
    @Volatile internal var connection: HttpURLConnection? = null

    fun stop(delete: Boolean) {
        deleteFiles = delete
        stopped = true
        // Unblocks a read waiting for the network.
        runCatching { connection?.disconnect() }
    }

    internal fun check() {
        if (stopped) throw Stopped()
    }
}

internal class Stopped : Exception()

/** The server answered with an error code. */
class HttpStatusException(val code: Int) : IOException("HTTP $code")

/**
 * Saves a video's files in its folder, `<dir>/<id>/`, like the player reads them: in pieces of
 * at most [chunk] bytes, because YouTube throttles open-ended requests. The bytes arrive in
 * `name.part`, renamed when complete: an interrupted download continues from where it stopped,
 * also after the app is closed. Addresses that expire along the way (HTTP 403) are asked for
 * again. Runs on its own thread; [run] tells everything through `update`.
 */
class Downloader(
    private val dir: File,
    private val source: StreamSource = YouTubeSource,
    private val chunk: Long = ChunkedDataSource.CHUNK,
    /** Pauses before trying again after a network error, in ms. */
    private val retryDelays: List<Long> = listOf(2_000, 5_000, 10_000, 20_000, 30_000, 30_000),
) {
    /**
     * Downloads [job]. `update` receives the entry as it changes: format and size once known,
     * then the progress (at most twice a second), then DONE or FAILED. Nothing after [DownloadJob.stop].
     */
    fun run(job: DownloadJob, update: (DownloadEntry) -> Unit) {
        var last = job.entry.copy(state = DownloadState.RUNNING, error = "")
        val report = { e: DownloadEntry ->
            last = e
            if (!job.stopped) update(e)
        }
        try {
            val e = fetchAll(job, last, report)
            job.check()
            report(e.copy(state = DownloadState.DONE, doneBytes = e.totalBytes, error = ""))
        } catch (_: Stopped) {
        } catch (t: Throwable) {
            if (!job.stopped) report(last.copy(state = DownloadState.FAILED, error = message(t)))
        } finally {
            if (job.deleteFiles) folder(job.entry.id).deleteRecursively()
        }
    }

    fun folder(id: String) = File(dir, id)

    private fun fetchAll(job: DownloadJob, start: DownloadEntry, report: (DownloadEntry) -> Unit): DownloadEntry {
        var pick = source.pick(start, fresh = false)
        job.check()
        val video = pick.parts.firstOrNull { it.video }
        val audio = pick.parts.firstOrNull { !it.video }
        val folder = folder(start.id)
        // Other streams than last time: the bytes already saved belong to other files.
        if ((video?.itag ?: 0) != start.videoItag || (audio?.itag ?: 0) != start.audioItag || (video?.name != start.videoFile) || (audio?.name != start.audioFile)) {
            folder.deleteRecursively()
        }
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException(tr("Cannot create the folder ", "Non riesco a creare la cartella ") + folder)

        val sizes = pick.parts.map { if (it.length > 0) it.length else probeLength(job, it.url) }
        val have = LongArray(pick.parts.size) { savedBytes(File(folder, pick.parts[it].name), sizes[it]) }
        val total = sizes.sum()
        val missing = total - have.sum()
        val free = dir.usableSpace
        if (free > 0 && free < missing + SPACE_MARGIN) {
            throw YouTubeError(
                tr("Not enough space on the glasses: ", "Spazio insufficiente sugli occhiali: ") +
                    Format.size(missing) + tr(" needed, ", " necessari, ") + Format.size(free) + tr(" free.", " liberi."),
            )
        }
        var e = start.copy(
            item = if (pick.item.title.isNotBlank()) pick.item else start.item,
            state = DownloadState.RUNNING,
            format = pick.format,
            videoFile = video?.name,
            audioFile = audio?.name,
            videoItag = video?.itag ?: 0,
            audioItag = audio?.itag ?: 0,
            totalBytes = total,
            doneBytes = have.sum(),
            error = "",
        )
        report(e)

        var lastReport = 0L
        for (i in pick.parts.indices) {
            val name = pick.parts[i].name
            fetchFile(
                job,
                File(folder, name),
                sizes[i],
                url = { pick.parts.first { it.name == name }.url },
                renew = {
                    pick = source.pick(e, fresh = true)
                    if (pick.parts.none { it.name == name && it.itag == (if (it.video) e.videoItag else e.audioItag) }) {
                        throw YouTubeError(tr("YouTube changed the video's streams: try again.", "YouTube ha cambiato i flussi del video: riprova."))
                    }
                },
                progress = { bytes ->
                    have[i] = bytes
                    val now = System.currentTimeMillis()
                    if (now - lastReport >= 500) {
                        lastReport = now
                        e = e.copy(doneBytes = have.sum())
                        report(e)
                    }
                },
            )
        }
        return e.copy(doneBytes = total)
    }

    /** Bytes of a file already saved: whole, or in its ".part". */
    private fun savedBytes(target: File, size: Long): Long {
        if (target.isFile && target.length() == size) return size
        val part = File(target.path + PART)
        return if (part.isFile && part.length() <= size) part.length() else 0
    }

    private fun fetchFile(job: DownloadJob, target: File, size: Long, url: () -> String, renew: () -> Unit, progress: (Long) -> Unit) {
        if (target.isFile && target.length() == size) {
            progress(size)
            return
        }
        target.delete()
        val part = File(target.path + PART)
        if (part.length() > size) part.delete()
        progress(part.length())
        var failures = 0
        var renewed = 0
        FileOutputStream(part, true).use { out ->
            while (part.length() < size) {
                job.check()
                // The file says where to start again: after a broken connection, the bytes received are already in it.
                val from = part.length()
                val to = minOf(from + chunk, size) - 1
                try {
                    readRange(job, url(), from, to, out, progress)
                    failures = 0
                } catch (e: HttpStatusException) {
                    job.check()
                    when {
                        (e.code == 403 || e.code == 410) && renewed < MAX_RENEW -> {
                            renewed++
                            renew()
                        }
                        e.code >= 500 && failures < retryDelays.size -> pause(job, retryDelays[failures++])
                        else -> throw e
                    }
                } catch (e: IOException) {
                    job.check()
                    if (failures >= retryDelays.size) throw e
                    pause(job, retryDelays[failures++])
                }
            }
        }
        if (part.length() != size) throw IOException(tr("Incomplete file", "File incompleto"))
        if (!part.renameTo(target)) throw IOException(tr("Cannot rename ", "Non riesco a rinominare ") + part.name)
        progress(size)
    }

    private fun open(job: DownloadJob, url: String, range: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        job.connection = c
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.instanceFollowRedirects = true
        c.useCaches = false
        c.setRequestProperty("User-Agent", HttpDownloader.USER_AGENT)
        c.setRequestProperty("Range", "bytes=$range")
        return c
    }

    /** Bytes [from]..[to] (included) at the end of [out]; [progress] receives the new length of the file. */
    private fun readRange(job: DownloadJob, url: String, from: Long, to: Long, out: OutputStream, progress: (Long) -> Unit) {
        val c = open(job, url, "$from-$to")
        try {
            val code = c.responseCode
            // 200: the server ignored the range and sends everything; fine only from the start.
            if (code != 206 && !(code == 200 && from == 0L)) throw HttpStatusException(code)
            var pos = from
            val end = to + 1
            val buf = ByteArray(64 * 1024)
            c.inputStream.use { input ->
                while (pos < end) {
                    job.check()
                    val n = input.read(buf, 0, minOf(buf.size.toLong(), end - pos).toInt())
                    if (n < 0) break
                    out.write(buf, 0, n)
                    pos += n
                    progress(pos)
                }
            }
            if (pos == from) throw IOException(tr("Empty answer", "Risposta vuota"))
        } finally {
            job.connection = null
            c.disconnect()
        }
    }

    /** The size of a file, from the "Content-Range" of a 1-byte request. */
    private fun probeLength(job: DownloadJob, url: String): Long {
        job.check()
        val c = open(job, url, "0-0")
        try {
            val code = c.responseCode
            if (code != 206 && code != 200) throw HttpStatusException(code)
            val total = ChunkedDataSource.totalLength(c.headerFields.filterKeys { it != null })
                ?: c.contentLengthLong.takeIf { code == 200 && it > 0 }
            return total ?: throw IOException(tr("Unknown file size", "Dimensione del file sconosciuta"))
        } finally {
            job.connection = null
            c.disconnect()
        }
    }

    /** Waits before trying again, a little at a time, so that a stop is not held up. */
    private fun pause(job: DownloadJob, ms: Long) {
        var left = ms
        while (left > 0) {
            job.check()
            Thread.sleep(minOf(left, 250))
            left -= 250
        }
    }

    private fun message(t: Throwable): String {
        val text = t.message.orEmpty()
        return when {
            t is YouTubeError -> text
            t is HttpStatusException -> tr("YouTube refused the download (HTTP ${t.code}).", "YouTube ha rifiutato lo scaricamento (HTTP ${t.code}).")
            text.contains("ENOSPC") || text.contains("No space", ignoreCase = true) ->
                tr("The glasses' memory is full.", "La memoria degli occhiali è piena.")
            t is IOException -> YouTube.explain(t).message.orEmpty()
            else -> tr("Download stopped: ", "Scaricamento interrotto: ") + (t.message ?: t.javaClass.simpleName)
        }
    }

    companion object {
        const val PART = ".part"
        /** Room left free on the glasses, beyond the video. */
        const val SPACE_MARGIN = 100L * 1024 * 1024
        private const val MAX_RENEW = 3
    }
}
