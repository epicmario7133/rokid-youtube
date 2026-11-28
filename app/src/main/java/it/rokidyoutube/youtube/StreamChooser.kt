package it.rokidyoutube.youtube

/** A video stream as the chooser sees it: no NewPipe objects, so it can be tested on the PC. */
data class VideoOption(val height: Int, val fps: Int, val codec: String, val bitrate: Int)

/** An audio stream. [original]: the original (not dubbed) track, or the only one. */
data class AudioOption(val codec: String, val bitrate: Int, val original: Boolean = true)

/**
 * Picks the streams that suit the glasses best: a 480-pixel-wide display, hardware decoding,
 * little data. Returns the indexes in the lists.
 */
object StreamChooser {
    /** avc1 (H.264) works everywhere with hardware decoding; then VP9, then AV1. */
    fun codecRank(codec: String): Int {
        val c = codec.lowercase()
        return when {
            c.startsWith("avc1") || c.startsWith("avc3") -> 0
            c.startsWith("vp9") || c.startsWith("vp09") -> 1
            c.startsWith("av01") -> 2
            else -> 3
        }
    }

    fun video(options: List<VideoOption>, maxHeight: Int): Int? {
        if (options.isEmpty()) return null
        val indexed = options.withIndex().filter { it.value.height > 0 }
        if (indexed.isEmpty()) return 0
        val allowed = indexed.filter { it.value.height <= maxHeight }.ifEmpty {
            // All taller than the maximum: the lowest there is.
            val min = indexed.minOf { it.value.height }
            indexed.filter { it.value.height == min }
        }
        val order = compareByDescending<IndexedValue<VideoOption>> { it.value.height }
            .thenBy { codecRank(it.value.codec) }
            .thenBy { it.value.fps }
            .thenBy { it.value.bitrate }
        val best = allowed.sortedWith(order).first()
        // H.264 even at a slightly lower resolution, if there is one: it is the safest to decode.
        val avc = allowed.filter { codecRank(it.value.codec) == 0 }.sortedWith(order).firstOrNull()
        if (avc != null && avc.value.height * 3 >= best.value.height * 2) return avc.index
        return best.index
    }

    fun audio(options: List<AudioOption>): Int? {
        if (options.isEmpty()) return null
        val pool = options.withIndex().filter { it.value.original }.ifEmpty { options.withIndex().toList() }
        // AAC (m4a) close to 128 kbit/s; then Opus; then whatever there is.
        fun rank(a: AudioOption): Int {
            val c = a.codec.lowercase()
            return when {
                c.startsWith("mp4a.40.2") -> 0
                c.startsWith("mp4a") -> 1
                c.startsWith("opus") -> 2
                else -> 3
            }
        }
        return pool.minWith(
            compareBy<IndexedValue<AudioOption>> { rank(it.value) }
                .thenBy { kotlin.math.abs(it.value.bitrate - 128) },
        ).index
    }
}
