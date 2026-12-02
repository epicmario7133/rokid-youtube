package it.rokidyoutube.offline

import it.rokidyoutube.library.VideoItem
import org.json.JSONArray
import org.json.JSONObject

enum class DownloadState(val key: String) {
    /** In line: it starts when the ones before it have finished. */
    WAITING("waiting"),
    RUNNING("running"),
    /** Saved: it plays without Internet. */
    DONE("done"),
    FAILED("failed");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: WAITING
    }
}

/** A video saved (or being saved) on the glasses. */
data class DownloadEntry(
    val item: VideoItem,
    val state: DownloadState = DownloadState.WAITING,
    /** The "Maximum quality" when it was added: a resumed download keeps it. */
    val maxHeight: Int = 360,
    val doneBytes: Long = 0,
    val totalBytes: Long = 0,
    /** "360p avc1 + audio mp4a.40.2 128k". */
    val format: String = "",
    /** File names inside the video's folder; null = that part is not there (complete video stream: no separate audio). */
    val videoFile: String? = null,
    val audioFile: String? = null,
    /** YouTube's stream numbers: an interrupted download continues with the same streams, so the bytes already saved still fit. */
    val videoItag: Int = 0,
    val audioItag: Int = 0,
    val error: String = "",
    val addedAt: Long = 0,
    /** Only the audio ("Music only" was on): much smaller. */
    val audioOnly: Boolean = false,
) {
    val id get() = item.id
    val done get() = state == DownloadState.DONE
    val percent: Int get() = if (totalBytes > 0) (doneBytes * 100 / totalBytes).toInt().coerceIn(0, 100) else 0

    fun toJson(): JSONObject = item.toJson()
        .put("state", state.key)
        .put("maxHeight", maxHeight)
        .put("doneBytes", doneBytes)
        .put("totalBytes", totalBytes)
        .put("format", format)
        .put("videoFile", videoFile ?: "")
        .put("audioFile", audioFile ?: "")
        .put("videoItag", videoItag)
        .put("audioItag", audioItag)
        .put("error", error)
        .put("added", addedAt)
        .put("audioOnly", audioOnly)

    companion object {
        fun fromJson(o: JSONObject) = DownloadEntry(
            item = VideoItem.fromJson(o),
            state = DownloadState.of(o.optString("state")),
            maxHeight = o.optInt("maxHeight", 360),
            doneBytes = o.optLong("doneBytes"),
            totalBytes = o.optLong("totalBytes"),
            format = o.optString("format"),
            videoFile = o.optString("videoFile").ifEmpty { null },
            audioFile = o.optString("audioFile").ifEmpty { null },
            videoItag = o.optInt("videoItag"),
            audioItag = o.optInt("audioItag"),
            error = o.optString("error"),
            addedAt = o.optLong("added"),
            audioOnly = o.optBoolean("audioOnly"),
        )
    }
}

/** The offline videos, the newest first. Pure logic: the files and the network are elsewhere ([Offline]). */
class DownloadList {
    private val list = ArrayList<DownloadEntry>()
    val entries: List<DownloadEntry> get() = list.toList()
    val size get() = list.size

    fun get(id: String): DownloadEntry? = list.firstOrNull { it.id == id }

    /** false if the video is already in the list. */
    fun add(e: DownloadEntry): Boolean {
        if (get(e.id) != null) return false
        list.add(0, e)
        return true
    }

    /** Puts a newer version of an entry in its place; false if it was removed in the meantime. */
    fun replace(e: DownloadEntry): Boolean {
        val i = list.indexOfFirst { it.id == e.id }
        if (i < 0) return false
        list[i] = e
        return true
    }

    fun remove(id: String): DownloadEntry? {
        val i = list.indexOfFirst { it.id == id }
        return if (i >= 0) list.removeAt(i) else null
    }

    /** The next to download: the one waiting the longest (the list is newest first). */
    fun nextWaiting(): DownloadEntry? = list.lastOrNull { it.state == DownloadState.WAITING }

    /** After a restart: a download that was running goes back in line, and continues from where it stopped. */
    fun requeueRunning() {
        for (i in list.indices) if (list[i].state == DownloadState.RUNNING) list[i] = list[i].copy(state = DownloadState.WAITING)
    }

    fun toJson() = JSONArray().apply { list.forEach { put(it.toJson()) } }

    fun load(a: JSONArray) {
        list.clear()
        for (i in 0 until a.length()) runCatching { list.add(DownloadEntry.fromJson(a.getJSONObject(i))) }
    }
}
