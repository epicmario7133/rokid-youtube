package it.rokidyoutube.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import it.rokidyoutube.library.Format
import it.rokidyoutube.player.VideoFit
import it.rokidyoutube.tr

/**
 * Menu, time bar and notices, drawn over the video. Only shades of green on black:
 * on the glasses' display black is transparent.
 * It is drawn again only when something changes (the app sets the same values several times a
 * second).
 */
class OverlayView(context: Context) : View(context) {
    var page: Page? = null
        set(value) {
            if (value == field) return
            field = value
            invalidate()
        }
    var selected = 0
        set(value) {
            if (value == field) return
            field = value
            invalidate()
        }
    var fillScreen = false
    /** "Keep level": the time bar and the Display panel leave room for the turned video. */
    var level = false
    var videoWidth = 0
    var videoHeight = 0

    /** Time bar: null = hidden. */
    var progress: Progress? = null
        set(value) {
            if (value == field) return
            field = value
            invalidate()
        }

    data class Progress(val positionMs: Long, val durationMs: Long, val paused: Boolean, val title: String = "")

    /** Message in the middle, with no menu open (for example "Loading the video..."). null = none. */
    var status: String? = null
        set(value) {
            if (value == field) return
            field = value
            invalidate()
        }

    private var toast: String? = null
    private var toastUntil = 0L
    private val scroll = HashMap<String, Int>()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT }
    private val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }

    init {
        setBackgroundColor(Color.TRANSPARENT)
        isFocusable = false
    }

    fun showToast(message: String, ms: Long = 3500) {
        toast = message
        toastUntil = SystemClock.uptimeMillis() + ms
        invalidate()
        postDelayed({ invalidate() }, ms + 50)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val s = (minOf(w, h) / 480f).coerceAtLeast(0.6f)
        val p = page
        if (p == null) {
            status?.let { drawStatus(canvas, it, w, h, s) }
            progress?.let { drawProgress(canvas, it, w, h, s) }
        }
        p?.let { if (it.seeThrough) drawCompact(canvas, it, w, h, s) else drawFull(canvas, it, w, h, s) }
        drawToast(canvas, w, h, s)
    }

    // ---------------------------------------------------------------- full page

    private fun drawFull(c: Canvas, p: Page, w: Float, h: Float, s: Float) {
        c.drawColor(Color.argb(225, 0, 0, 0))
        val pad = 18f * s
        var y = pad + 30f * s
        bold.textSize = 30f * s
        bold.color = BRIGHT
        c.drawText(ellipsize(p.title, bold, w - 2 * pad), pad, y, bold)
        y += 10f * s
        paint.color = MID
        paint.strokeWidth = 2f * s
        c.drawLine(pad, y, w - pad, y, paint)
        y += 8f * s

        if (p.banner.isNotEmpty()) {
            y += 8f * s
            bold.color = BRIGHT
            for ((i, line) in p.banner.withIndex()) {
                bold.textSize = (if (i == 0) 20f else 27f) * s
                bold.color = if (i == 0) MID else BRIGHT
                y += (if (i == 0) 24f else 34f) * s
                c.drawText(ellipsize(line, bold, w - 2 * pad), pad, y, bold)
            }
            y += 10f * s
        }

        text.textSize = 17f * s
        text.color = MID
        for (line in p.lines.flatMap { wrap(it, text, w - 2 * pad, 6) }) {
            y += 22f * s
            c.drawText(line, pad, y, text)
        }
        if (p.lines.isNotEmpty()) y += 12f * s

        val bottom = h - pad - (if (p.hint.isNotEmpty()) 26f * s else 0f)
        drawRows(c, p, pad, y, w - pad, bottom, s)

        if (p.hint.isNotEmpty()) {
            text.textSize = 16f * s
            text.color = DIM
            c.drawText(ellipsize(p.hint, text, w - 2 * pad), pad, h - pad, text)
        }
    }

    private fun drawRows(c: Canvas, p: Page, left: Float, top: Float, right: Float, bottom: Float, s: Float) {
        val rowH = 40f * s
        val visible = ((bottom - top) / rowH).toInt().coerceAtLeast(1)
        val key = p.title
        var first = scroll[key] ?: 0
        if (selected < first) first = selected
        if (selected >= first + visible) first = selected - visible + 1
        first = first.coerceIn(0, maxOf(0, p.rows.size - visible))
        scroll[key] = first

        for (i in first until minOf(p.rows.size, first + visible)) {
            val row = p.rows[i]
            val y = top + (i - first) * rowH
            val sel = i == selected
            if (sel) {
                paint.color = BRIGHT
                paint.style = Paint.Style.FILL
                c.drawRoundRect(RectF(left - 6f * s, y + 3f * s, right + 6f * s, y + rowH - 3f * s), 8f * s, 8f * s, paint)
            }
            val color = when {
                sel -> Color.BLACK
                !row.enabled -> DIM
                else -> BRIGHT
            }
            val base = y + rowH * 0.68f
            bold.textSize = 22f * s
            bold.color = color
            text.textSize = 18f * s
            text.color = if (sel) Color.BLACK else MID
            val valueW = if (row.value.isNotEmpty()) minOf(text.measureText(row.value), (right - left) * 0.48f) else 0f
            c.drawText(ellipsize(row.label, bold, right - left - valueW - 14f * s), left + 4f * s, base, bold)
            if (row.value.isNotEmpty()) {
                val v = ellipsize(row.value, text, (right - left) * 0.48f)
                c.drawText(v, right - text.measureText(v) - 4f * s, base, text)
            }
        }
        // Scroll bar when the rows don't all fit.
        if (p.rows.size > visible) {
            val trackH = visible * rowH
            val thumbH = trackH * visible / p.rows.size
            val thumbY = top + (trackH - thumbH) * first / (p.rows.size - visible)
            paint.color = DIM
            paint.style = Paint.Style.FILL
            c.drawRect(right + 8f * s, top, right + 11f * s, top + trackH, paint)
            paint.color = BRIGHT
            c.drawRect(right + 7f * s, thumbY, right + 12f * s, thumbY + thumbH, paint)
        }
    }

    // ---------------------------------------------------------------- compact page (Display)

    /** Only the selected row and its two neighbours, below the video: the effect stays visible. */
    private fun drawCompact(c: Canvas, p: Page, w: Float, h: Float, s: Float) {
        val video = VideoFit.coverRect(width, height, videoWidth, videoHeight, fillScreen, level)
        val below = h - video[3]
        val panelH = 150f * s
        val top = if (below >= panelH) video[3].toFloat() else h - panelH
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(215, 0, 0, 0)
        c.drawRect(0f, top, w, h, paint)
        paint.color = MID
        paint.strokeWidth = 2f * s
        c.drawLine(0f, top, w, top, paint)

        val pad = 16f * s
        bold.textSize = 18f * s
        bold.color = MID
        c.drawText("${p.title}  ·  ${selected + 1}/${p.rows.size}", pad, top + 24f * s, bold)

        val rowH = 36f * s
        val y0 = top + 34f * s
        for (k in -1..1) {
            val i = selected + k
            if (i < 0 || i >= p.rows.size) continue
            val row = p.rows[i]
            val y = y0 + (k + 1) * rowH
            val sel = k == 0
            if (sel) {
                paint.color = BRIGHT
                c.drawRoundRect(RectF(pad - 6f * s, y + 2f * s, w - pad + 6f * s, y + rowH - 2f * s), 8f * s, 8f * s, paint)
            }
            bold.textSize = (if (sel) 21f else 17f) * s
            bold.color = if (sel) Color.BLACK else DIM
            text.textSize = (if (sel) 19f else 16f) * s
            text.color = if (sel) Color.BLACK else DIM
            val base = y + rowH * 0.68f
            c.drawText(ellipsize(row.label, bold, w * 0.55f), pad, base, bold)
            if (row.value.isNotEmpty()) {
                val v = ellipsize(row.value, text, w * 0.4f)
                c.drawText(v, w - pad - text.measureText(v), base, text)
            }
        }
    }

    // ---------------------------------------------------------------- time bar

    /** Below the video (or at the bottom, if the video fills everything): elapsed time, total and pause. */
    private fun drawProgress(c: Canvas, pr: Progress, w: Float, h: Float, s: Float) {
        val video = VideoFit.coverRect(width, height, videoWidth, videoHeight, fillScreen, level)
        val pad = 16f * s
        val barH = 4f * s
        val textH = 22f * s
        val roomBelow = h - video[3]
        val top = if (roomBelow >= textH + barH + pad * 2) video[3] + pad else h - pad - textH - barH - pad
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
        c.drawRect(0f, top - pad / 2, w, top + barH + textH + pad, paint)
        val frac = if (pr.durationMs > 0) (pr.positionMs.toFloat() / pr.durationMs).coerceIn(0f, 1f) else 0f
        paint.color = DIM
        c.drawRect(pad, top, w - pad, top + barH, paint)
        paint.color = BRIGHT
        c.drawRect(pad, top, pad + (w - 2 * pad) * frac, top + barH, paint)
        bold.textSize = 18f * s
        bold.color = BRIGHT
        val base = top + barH + textH * 0.95f
        val time = Format.time(pr.positionMs) + " / " + Format.time(pr.durationMs)
        c.drawText(time, w - pad - bold.measureText(time), base, bold)
        if (pr.paused) {
            // Pause symbol: two bars.
            val bw = 5f * s
            val bh = 16f * s
            c.drawRect(pad, base - bh, pad + bw, base, bold)
            c.drawRect(pad + bw * 2.2f, base - bh, pad + bw * 3.2f, base, bold)
            text.textSize = 17f * s
            text.color = MID
            c.drawText(tr("Paused · tap to resume", "In pausa · tocca per riprendere"), pad + bw * 4.5f, base, text)
            // The title below, if there is room.
            val titleBase = base + 30f * s
            if (pr.title.isNotEmpty() && titleBase < h - 4f * s) {
                paint.color = Color.BLACK
                c.drawRect(0f, base + 6f * s, w, titleBase + 8f * s, paint)
                text.color = DIM
                c.drawText(ellipsize(pr.title, text, w - 2 * pad), pad, titleBase, text)
            }
        }
    }

    // ---------------------------------------------------------------- status in the middle

    private fun drawStatus(c: Canvas, msg: String, w: Float, h: Float, s: Float) {
        bold.textSize = 22f * s
        bold.color = BRIGHT
        val pad = 24f * s
        val lines = wrap(msg, bold, w - 2 * pad, 6)
        val lineH = 30f * s
        var y = h / 2 - lines.size * lineH / 2 + lineH * 0.7f
        for ((i, line) in lines.withIndex()) {
            bold.color = if (i == 0) BRIGHT else MID
            c.drawText(line, (w - bold.measureText(line)) / 2, y, bold)
            y += lineH
        }
    }

    // ---------------------------------------------------------------- notices

    private fun drawToast(c: Canvas, w: Float, h: Float, s: Float) {
        val msg = toast ?: return
        if (SystemClock.uptimeMillis() > toastUntil) {
            toast = null
            return
        }
        bold.textSize = 19f * s
        val pad = 14f * s
        val maxW = w - 4 * pad
        val lines = wrap(msg, bold, maxW)
        val lineH = 26f * s
        val boxH = lines.size * lineH + pad
        val top = 12f * s
        val r = RectF(pad, top, w - pad, top + boxH)
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
        c.drawRoundRect(r, 10f * s, 10f * s, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f * s
        paint.color = BRIGHT
        c.drawRoundRect(r, 10f * s, 10f * s, paint)
        paint.style = Paint.Style.FILL
        bold.color = BRIGHT
        lines.forEachIndexed { i, line -> c.drawText(line, 2 * pad, top + pad / 2 + (i + 0.8f) * lineH, bold) }
    }

    private fun wrap(msg: String, p: Paint, maxW: Float, maxLines: Int = 4): List<String> {
        val out = ArrayList<String>()
        for (para in msg.split('\n')) {
            // The leading indent (list rows) is kept on wrapped lines too.
            val indent = para.takeWhile { it == ' ' }
            var line = ""
            for (word in para.trimStart().split(' ')) {
                val t = if (line.isEmpty()) indent + word else "$line $word"
                if (p.measureText(t) <= maxW || line.isEmpty()) line = t else {
                    out.add(line)
                    line = indent + "  " + word
                }
            }
            out.add(line)
        }
        return out.take(maxLines)
    }

    private fun ellipsize(s: String, p: Paint, maxW: Float): String {
        if (maxW <= 0f) return ""
        if (p.measureText(s) <= maxW) return s
        var end = s.length
        while (end > 0 && p.measureText(s.substring(0, end) + "…") > maxW) end--
        return s.substring(0, end) + "…"
    }

    companion object {
        val BRIGHT = Color.rgb(90, 255, 130)
        val MID = Color.rgb(50, 190, 90)
        val DIM = Color.rgb(30, 125, 58)
    }
}
