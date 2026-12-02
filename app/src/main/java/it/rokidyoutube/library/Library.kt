package it.rokidyoutube.library

import it.rokidyoutube.I18n
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** A video in the queue, in the history or among search results. */
data class VideoItem(
    val id: String,
    val title: String = "",
    val channel: String = "",
    val durationSec: Long = 0,
    val live: Boolean = false,
) {
    /** The title, or the id until it is known (link just pasted). */
    val label get() = title.ifBlank { "Video $id" }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("channel", channel)
        .put("duration", durationSec).put("live", live)

    companion object {
        // Earlier versions saved Italian keys (titolo, canale, durata): still read.
        fun fromJson(o: JSONObject) = VideoItem(
            id = o.getString("id"),
            title = o.optString("title").ifEmpty { o.optString("titolo") },
            channel = o.optString("channel").ifEmpty { o.optString("canale") },
            durationSec = if (o.has("duration")) o.optLong("duration") else o.optLong("durata"),
            live = o.optBoolean("live"),
        )
    }
}

object Format {
    /** 219400 → "3:39"; 3723000 → "1:02:03". */
    fun time(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun time(ms: Int) = time(ms.toLong())

    /** 734003 → "717 KB"; 25480000 → "24.3 MB" ("24,3 MB" in Italian); 1500000000 → "1.4 GB". */
    fun size(bytes: Long): String {
        val b = bytes.coerceAtLeast(0).toDouble()
        val (v, unit) = when {
            b >= GB -> b / GB to "GB"
            b >= MB -> b / MB to "MB"
            else -> b / 1024 to "KB"
        }
        val n = if (unit == "KB" || v >= 100) "%.0f".format(Locale.ROOT, v) else "%.1f".format(Locale.ROOT, v)
        return (if (I18n.italian) n.replace('.', ',') else n) + " " + unit
    }

    private const val MB = 1024.0 * 1024
    private const val GB = 1024.0 * 1024 * 1024
}

/** Play queue: filled from the phone, emptied by moving on to the next video. */
class PlayQueue {
    private val list = ArrayList<VideoItem>()
    val items: List<VideoItem> get() = list.toList()
    val size get() = list.size
    fun isEmpty() = list.isEmpty()

    fun add(item: VideoItem) {
        list.add(item)
    }

    fun next(): VideoItem? = if (list.isEmpty()) null else list.removeAt(0)
    fun peek(): VideoItem? = list.firstOrNull()

    fun take(index: Int): VideoItem? = if (index in list.indices) list.removeAt(index) else null
    fun remove(index: Int): Boolean = take(index) != null

    /** Moves one place ([delta] -1 = up, +1 = down). */
    fun move(index: Int, delta: Int): Boolean {
        val to = index + delta
        if (index !in list.indices || to !in list.indices) return false
        val item = list.removeAt(index)
        list.add(to, item)
        return true
    }

    fun clear() = list.clear()

    /** Updates title and duration once they are known (pasted links: only the id is known). */
    fun update(item: VideoItem) {
        for (i in list.indices) if (list[i].id == item.id && list[i].title.isBlank()) list[i] = item
    }

    fun toJson() = JSONArray().apply { list.forEach { put(it.toJson()) } }

    fun load(a: JSONArray) {
        list.clear()
        for (i in 0 until a.length()) runCatching { list.add(VideoItem.fromJson(a.getJSONObject(i))) }
    }
}

/** A history entry: the video and where it was stopped. */
data class HistoryEntry(val item: VideoItem, val positionMs: Long = 0, val watchedAt: Long = 0)

/** The last videos watched, most recent first. */
class History(private val max: Int = 50) {
    private val list = ArrayList<HistoryEntry>()
    val entries: List<HistoryEntry> get() = list.toList()
    val size get() = list.size

    /** The video has just started: to the top, with updated data, keeping the position. */
    fun touch(item: VideoItem, now: Long) {
        val old = list.indexOfFirst { it.item.id == item.id }
        val pos = if (old >= 0) list.removeAt(old).positionMs else 0
        list.add(0, HistoryEntry(item, pos, now))
        while (list.size > max) list.removeAt(list.size - 1)
    }

    fun setPosition(id: String, ms: Long) {
        val i = list.indexOfFirst { it.item.id == id }
        if (i >= 0) list[i] = list[i].copy(positionMs = ms.coerceAtLeast(0))
    }

    fun get(id: String): HistoryEntry? = list.firstOrNull { it.item.id == id }

    /**
     * Where to resume: the point left, but not within the first 10 seconds or the last 15
     * (video finished or nearly: start over).
     */
    fun resumePoint(id: String): Long {
        val e = get(id) ?: return 0
        val durMs = e.item.durationSec * 1000
        if (e.positionMs < 10_000) return 0
        if (durMs > 0 && e.positionMs > durMs - 15_000) return 0
        return e.positionMs
    }

    fun clear() = list.clear()

    fun toJson() = JSONArray().apply {
        list.forEach { put(it.item.toJson().put("position", it.positionMs).put("watched", it.watchedAt)) }
    }

    fun load(a: JSONArray) {
        list.clear()
        for (i in 0 until a.length()) runCatching {
            val o = a.getJSONObject(i)
            val position = if (o.has("position")) o.optLong("position") else o.optLong("posizione")
            val watched = if (o.has("watched")) o.optLong("watched") else o.optLong("visto")
            list.add(HistoryEntry(VideoItem.fromJson(o), position, watched))
        }
    }
}

/**
 * Storage in a JSON file, replaced in one go (no half-written files).
 * [oldName]: the file name of earlier versions, read if the current file does not exist yet.
 */
class JsonFile(private val file: File, private val oldName: String? = null) {
    fun read(): JSONArray? = runCatching {
        val old = oldName?.let { File(file.parentFile, it) }
        val source = if (!file.exists() && old != null && old.exists()) old else file
        if (source.exists()) JSONArray(source.readText()) else null
    }.getOrNull()

    fun write(a: JSONArray) {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(a.toString())
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }
}
