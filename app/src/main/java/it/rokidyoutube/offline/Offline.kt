package it.rokidyoutube.offline

import it.rokidyoutube.library.JsonFile
import it.rokidyoutube.library.VideoItem
import it.rokidyoutube.tr
import it.rokidyoutube.youtube.Loaded
import java.io.File
import java.util.concurrent.Executors

/**
 * Videos saved on the glasses, to watch without Internet: the list, the files in [dir] (one
 * folder per video) and the downloads, one at a time on a thread of their own.
 *
 * Everything here is called on the app's main thread; the downloader's news is brought there
 * by [post], then [changed] says that the list has changed. Downloads continue while the app
 * is open; closed in the middle, they continue from where they stopped the next time.
 */
class Offline(
    val dir: File,
    private val file: JsonFile,
    private val post: (() -> Unit) -> Unit,
    private val changed: () -> Unit,
    source: StreamSource = YouTubeSource,
) {
    private val list = DownloadList()
    private val downloader = Downloader(dir, source)
    private val worker = Executors.newSingleThreadExecutor()
    private var job: DownloadJob? = null
    private var lastSave = 0L
    private var lastState: DownloadState? = null
    private var free = 0L
    private var freeAt = 0L

    val entries: List<DownloadEntry> get() = list.entries
    /** A download is on its way. */
    val busy get() = job != null
    fun get(id: String): DownloadEntry? = list.get(id)

    init {
        dir.mkdirs()
        file.read()?.let { list.load(it) }
        list.requeueRunning()
        // Saved videos whose files are gone (deleted by hand, memory cleared): to download again.
        for (e in list.entries) {
            if (e.done && local(e.id) == null) {
                list.replace(e.copy(state = DownloadState.FAILED, doneBytes = 0, error = tr("The files are gone: download it again.", "I file non ci sono più: scaricalo di nuovo.")))
            }
        }
    }

    /** Continues the downloads left in line. */
    fun start() = pump()

    /** Adds a video to download, at [maxHeight] at most ([audioOnly]: only the audio). false if it is already in the list. */
    fun add(item: VideoItem, maxHeight: Int, audioOnly: Boolean = false, now: Long = System.currentTimeMillis()): Boolean {
        if (!list.add(DownloadEntry(item, maxHeight = maxHeight, addedAt = now, audioOnly = audioOnly))) return false
        save()
        pump()
        changed()
        return true
    }

    /** A failed download goes back in line, and continues from where it stopped. */
    fun retry(id: String): Boolean {
        val e = list.get(id)?.takeIf { it.state == DownloadState.FAILED } ?: return false
        list.replace(e.copy(state = DownloadState.WAITING, error = ""))
        save()
        pump()
        changed()
        return true
    }

    /** Removes a video from the list, with its files; a download in progress stops. */
    fun remove(id: String): Boolean {
        list.remove(id) ?: return false
        freeAt = 0L
        val j = job
        if (j != null && j.entry.id == id) {
            j.stop(delete = true)                   // the downloader deletes the files when it stops
        } else {
            downloader.folder(id).deleteRecursively()
        }
        save()
        changed()
        return true
    }

    /**
     * A saved video ready to play from its files, or null if it is not saved (or its files are gone).
     * [audioOnly]: "Music only", the audio file alone when there is one.
     */
    fun local(id: String, audioOnly: Boolean = false): Loaded? {
        val e = list.get(id)?.takeIf { it.done } ?: return null
        val folder = downloader.folder(id)
        val names = if (audioOnly && e.audioFile != null) listOf(e.audioFile) else listOfNotNull(e.videoFile, e.audioFile)
        val files = names.map { File(folder, it) }
        if (files.isEmpty() || files.any { !it.isFile }) return null
        return Loaded(
            e.item, false, null, null, null, e.item.durationSec,
            files = files, savedFormat = e.format, savedPicture = e.videoFile != null && e.videoFile in names,
        )
    }

    /** Space taken by the downloads. */
    val usedBytes: Long get() = list.entries.sumOf { if (it.done) it.totalBytes else it.doneBytes }
    /** Free space, read again at most every 10 s (the pages ask for it several times a second). */
    val freeBytes: Long
        get() {
            val now = System.nanoTime()
            if (freeAt == 0L || now - freeAt > FREE_EVERY_NS) {
                free = dir.usableSpace
                freeAt = now
            }
            return free
        }

    /** The app is closing: the download stops, its files stay (it continues the next time). */
    fun stop() {
        job?.stop(delete = false)
        job = null
        worker.shutdownNow()
        save()
    }

    private fun pump() {
        if (job != null || worker.isShutdown) return
        val next = list.nextWaiting() ?: return
        val j = DownloadJob(next.copy(state = DownloadState.RUNNING, error = ""))
        job = j
        list.replace(j.entry)
        save()
        worker.execute {
            downloader.run(j) { e -> post { onUpdate(j, e) } }
            post { onEnded(j) }
        }
    }

    private fun onUpdate(j: DownloadJob, e: DownloadEntry) {
        if (job !== j || j.stopped) return
        if (!list.replace(e)) return
        // The progress is saved every few seconds; the rest right away.
        val now = System.currentTimeMillis()
        if (e.state != lastState || e.state != DownloadState.RUNNING || now - lastSave > 5_000) save()
        lastState = e.state
        changed()
    }

    private fun onEnded(j: DownloadJob) {
        if (job !== j) return
        job = null
        // Removed just as it finished: the downloader had already looked, the files go now.
        // (A new download of the same video waits for this moment, so its files are not touched.)
        if (j.deleteFiles) downloader.folder(j.entry.id).deleteRecursively()
        freeAt = 0L
        save()
        pump()
        changed()
    }

    private fun save() {
        lastSave = System.currentTimeMillis()
        file.write(list.toJson())
    }

    private companion object {
        const val FREE_EVERY_NS = 10_000_000_000L
    }
}
