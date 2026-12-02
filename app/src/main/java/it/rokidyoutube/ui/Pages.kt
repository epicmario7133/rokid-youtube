package it.rokidyoutube.ui

import it.rokidyoutube.Choices
import it.rokidyoutube.I18n
import it.rokidyoutube.Settings
import it.rokidyoutube.library.Format
import it.rokidyoutube.library.HistoryEntry
import it.rokidyoutube.library.VideoItem
import it.rokidyoutube.offline.DownloadEntry
import it.rokidyoutube.offline.DownloadState
import it.rokidyoutube.tr

/** Everything needed to draw the menu, as plain values. */
data class AppState(
    val settings: Settings = Settings(),
    /** "http://192.168.1.23:8080", or null if the server is off or there is no network. */
    val address: String? = null,
    val serverError: String? = null,
    val code: String = "",
    val queue: List<VideoItem> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val current: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val message: String = "",
    val info: List<String> = emptyList(),
    /** The glasses have a sensor for "Keep level". */
    val levelSensor: Boolean = true,
    /** Current tilt of the head relative to the straight position, null if the sensor is not running. */
    val tilt: Float? = null,
    /** The offline videos, the newest first. */
    val downloads: List<DownloadEntry> = emptyList(),
    /** The offline video whose page is open. */
    val download: DownloadEntry? = null,
    /** "Delete" was chosen once: the next tap confirms. */
    val confirmDelete: Boolean = false,
    /** The current video in the offline list (saved or on its way), or null. */
    val currentDownload: DownloadEntry? = null,
    val currentLive: Boolean = false,
    /** "340 MB used · 12.3 GB free". */
    val storage: String = "",
    /** The glasses' own display timeout, in ms (0 if unknown): shown next to "System". */
    val systemScreenOffMs: Long = 0,
)

object Pages {
    /** How many history videos fit on the home page. */
    const val HOME_HISTORY = 5

    private fun yes(b: Boolean) = if (b) tr("Yes", "Sì") else tr("No", "No")
    private fun back() = Row("back", tr("Back", "Indietro"))
    private fun queueValue(s: AppState) = if (s.queue.isEmpty()) tr("empty", "vuota") else "${s.queue.size}"
    private fun serverValue(s: AppState) = if (s.settings.server) tr("on", "attivo") else tr("off", "spento")

    fun page(screen: Screen, s: AppState): Page = when (screen) {
        Screen.HOME -> home(s)
        Screen.PAUSE -> pause(s)
        Screen.QUEUE -> queue(s)
        Screen.HISTORY -> history(s)
        Screen.DISPLAY -> display(s, s.current != null)
        Screen.PLAYBACK -> playback(s.settings)
        Screen.PHONE -> phone(s)
        Screen.INFO -> Page(tr("Information", "Informazioni"), listOf(back()), s.info)
        Screen.DOWNLOADS -> downloads(s)
        Screen.DOWNLOAD -> download(s)
        Screen.MESSAGE -> Page(
            tr("Cannot play the video", "Video non riproducibile"),
            listOfNotNull(
                Row("retry", tr("Try again", "Riprova")),
                if (s.queue.isNotEmpty()) Row("next", tr("Next in queue", "Prossimo in coda"), s.queue[0].label) else null,
                Row("home", tr("Back to the start", "Torna all'inizio")),
            ),
            s.message.lines().filter { it.isNotBlank() },
        )
    }

    /** The address to open on the phone, in large type. */
    fun banner(s: AppState): List<String> = when {
        !s.settings.server -> emptyList()
        s.address != null -> listOfNotNull(
            tr("On your phone open:", "Dal telefono apri:"),
            s.address,
            if (s.settings.needCode) tr("code ", "codice ") + s.code else null,
        )
        else -> emptyList()
    }

    private fun serverLines(s: AppState): List<String> = when {
        !s.settings.server -> listOf(tr("Phone control is off: Phone → Server on.", "Il comando dal telefono è spento: Telefono → Server attivo."))
        s.serverError != null -> listOf(tr("Phone server not started: ", "Server per il telefono non avviato: ") + s.serverError)
        s.address == null -> listOf(
            tr(
                "Wi-Fi not connected: connect the glasses to the same network as the phone (or to its hotspot).",
                "Wi-Fi non collegato: collega gli occhiali alla stessa rete del telefono (o al suo hotspot).",
            )
        )
        else -> listOf(tr("Paste a YouTube link or search for a video from the phone page.", "Incolla un link di YouTube o cerca un video dalla pagina del telefono."))
    }

    private fun historyRow(i: Int, e: HistoryEntry): Row {
        val dur = e.item.durationSec * 1000
        val value = when {
            e.item.live -> tr("live", "diretta")
            e.positionMs >= 10_000 && dur > 0 -> Format.time(e.positionMs) + "/" + Format.time(dur)
            dur > 0 -> Format.time(dur)
            else -> ""
        }
        return Row("h:$i", e.item.label, value)
    }

    /** "Automatic" also says which language that means on this device. */
    private fun languageValue(st: Settings): String {
        val label = Choices.LANGUAGE.label(st.language)
        if (Choices.LANGUAGE.value(st.language) != 0) return label
        return label + if (I18n.systemItalian) " (Italiano)" else " (English)"
    }

    private fun home(s: AppState): Page {
        val rows = ArrayList<Row>()
        rows.add(Row("queue", tr("Queue", "Coda"), queueValue(s)))
        s.history.take(HOME_HISTORY).forEachIndexed { i, e -> rows.add(historyRow(i, e)) }
        if (s.history.size > HOME_HISTORY) rows.add(Row("history", tr("Full history", "Tutta la cronologia"), "${s.history.size}"))
        rows.add(Row("downloads", tr("Offline videos", "Video offline"), downloadsValue(s)))
        rows.add(Row("display", tr("Display", "Schermo"), s.settings.styleValue.label))
        rows.add(Row("playback", tr("Playback", "Riproduzione"), Choices.QUALITY.label(s.settings.quality)))
        rows.add(Row("phone", tr("Phone", "Telefono"), serverValue(s)))
        rows.add(Row("info", tr("Information", "Informazioni")))
        // Always in both languages, so it can be found even when the other one is set.
        rows.add(Row("language", "Language · Lingua", languageValue(s.settings)))
        rows.add(Row("quit", tr("Quit", "Esci")))
        return Page("YT Lite", rows, serverLines(s), banner = banner(s))
    }

    private fun pause(s: AppState): Page {
        val time = if (s.durationMs > 0) "${Format.time(s.positionMs)} / ${Format.time(s.durationMs)}" else ""
        return Page(
            s.current ?: tr("Paused", "Pausa"),
            listOf(
                Row("resume", tr("Resume", "Riprendi"), time),
                Row("restart", tr("Start over", "Ricomincia dall'inizio")),
                Row("next", tr("Next in queue", "Prossimo in coda"), s.queue.firstOrNull()?.label ?: "", enabled = s.queue.isNotEmpty()),
                Row("queue", tr("Queue", "Coda"), queueValue(s)),
                Row("history", tr("History", "Cronologia")),
                Row(
                    "download",
                    tr("Download for offline", "Scarica per offline"),
                    s.currentDownload?.let { if (it.done) tr("saved", "salvato") else downloadValue(it) } ?: "",
                    enabled = !s.currentLive,
                ),
                Row("downloads", tr("Offline videos", "Video offline"), downloadsValue(s)),
                Row("display", tr("Display", "Schermo"), s.settings.styleValue.label),
                Row("playback", tr("Playback", "Riproduzione"), Choices.QUALITY.label(s.settings.quality)),
                Row("phone", tr("Phone", "Telefono"), serverValue(s)),
                Row("info", tr("Information", "Informazioni")),
                Row("close", tr("Close the video", "Chiudi il video")),
                Row("quit", tr("Quit", "Esci")),
            ),
            banner = banner(s),
        )
    }

    private fun queue(s: AppState): Page {
        val rows = ArrayList<Row>()
        s.queue.forEachIndexed { i, v -> rows.add(Row("q:$i", v.label, if (v.durationSec > 0) Format.time(v.durationSec * 1000) else "")) }
        if (s.queue.isNotEmpty()) rows.add(Row("clear_queue", tr("Clear the queue", "Svuota la coda")))
        rows.add(back())
        val lines = if (s.queue.isEmpty()) {
            listOf(
                tr(
                    "The queue is empty. From the phone: \"Queue\" on a link or on a search result.",
                    "La coda è vuota. Dal telefono: \"In coda\" su un link o su un risultato della ricerca.",
                )
            )
        } else {
            listOf(tr("Tap a video to watch it now. When a video ends, the first in the queue starts.", "Tocca un video per vederlo subito. A fine video parte il primo della coda."))
        }
        return Page(tr("Queue", "Coda"), rows, lines)
    }

    private fun history(s: AppState): Page {
        val rows = ArrayList<Row>()
        s.history.forEachIndexed { i, e -> rows.add(historyRow(i, e)) }
        if (s.history.isNotEmpty()) rows.add(Row("clear_history", tr("Clear the history", "Svuota la cronologia")))
        rows.add(back())
        val lines = if (s.history.isEmpty()) listOf(tr("No videos watched yet.", "Ancora nessun video visto.")) else emptyList()
        return Page(tr("History", "Cronologia"), rows, lines)
    }

    /** In the lists: the duration once saved, otherwise how far it got. */
    fun downloadValue(e: DownloadEntry): String = when (e.state) {
        DownloadState.DONE -> (if (e.audioOnly) "audio " else "") +
            if (e.item.durationSec > 0) Format.time(e.item.durationSec * 1000) else Format.size(e.totalBytes)
        DownloadState.RUNNING -> if (e.totalBytes > 0) "${e.percent}%" else "0%"
        DownloadState.WAITING -> tr("waiting", "in attesa")
        DownloadState.FAILED -> tr("error", "errore")
    }

    /** "Offline videos" row: the download in progress, or how many are saved. */
    private fun downloadsValue(s: AppState): String {
        val running = s.downloads.firstOrNull { it.state == DownloadState.RUNNING }
        return when {
            running != null -> tr("downloading ", "scarico ") + downloadValue(running)
            s.downloads.isEmpty() -> tr("none", "nessuno")
            else -> "${s.downloads.count { it.done }}"
        }
    }

    private fun downloads(s: AppState): Page {
        val rows = ArrayList<Row>()
        s.downloads.forEach { e -> rows.add(Row("d:${e.id}", e.item.label, downloadValue(e))) }
        rows.add(back())
        val lines = if (s.downloads.isEmpty()) {
            listOf(
                tr(
                    "No videos saved yet. During a video: menu → \"Download for offline\". From the phone: \"Download\" on a link, a result or the video playing.",
                    "Ancora nessun video salvato. Durante un video: menu → \"Scarica per offline\". Dal telefono: \"Scarica\" su un link, un risultato o il video in corso.",
                ),
                tr("Saved videos play without Internet.", "I video salvati si vedono anche senza Internet."),
            )
        } else {
            listOfNotNull(s.storage.ifBlank { null })
        }
        return Page(tr("Offline videos", "Video offline"), rows, lines)
    }

    private fun download(s: AppState): Page {
        val e = s.download ?: return Page(
            tr("Offline videos", "Video offline"),
            listOf(back()),
            listOf(tr("This video is no longer in the list.", "Questo video non è più nella lista.")),
        )
        val rows = ArrayList<Row>()
        rows.add(Row("dl_watch", tr("Watch", "Guarda"), if (e.item.durationSec > 0) Format.time(e.item.durationSec * 1000) else "", enabled = e.done))
        if (e.state == DownloadState.FAILED) rows.add(Row("dl_retry", tr("Try again", "Riprova")))
        rows.add(
            when {
                s.confirmDelete && e.done -> Row("dl_delete_yes", tr("Tap again to delete", "Tocca di nuovo per eliminare"))
                s.confirmDelete -> Row("dl_delete_yes", tr("Tap again to stop it", "Tocca di nuovo per annullare"))
                e.done -> Row("dl_delete", tr("Delete", "Elimina"), Format.size(e.totalBytes))
                else -> Row("dl_delete", tr("Cancel the download", "Annulla lo scaricamento"))
            },
        )
        rows.add(back())
        val progress = if (e.totalBytes > 0) "${e.percent}% (${Format.size(e.doneBytes)} / ${Format.size(e.totalBytes)})" else ""
        val status = when (e.state) {
            DownloadState.DONE -> tr("Saved: it plays without Internet.", "Salvato: si vede anche senza Internet.")
            DownloadState.RUNNING -> tr("Downloading: ", "Scaricamento: ") + progress.ifEmpty { "…" }
            DownloadState.WAITING -> tr("Waiting: it starts after the others.", "In attesa: parte dopo gli altri.") +
                if (progress.isNotEmpty()) " $progress" else ""
            DownloadState.FAILED -> tr("Error: ", "Errore: ") + e.error
        }
        val lines = listOfNotNull(status, e.item.channel.ifBlank { null }, e.format.ifBlank { null })
        return Page(e.item.label, rows, lines)
    }

    private fun display(s: AppState, video: Boolean): Page {
        val st = s.settings
        val level = if (s.levelSensor) Choices.LEVEL.label(st.level) else tr("no sensor", "nessun sensore")
        // The live tilt helps to check the sensor and the direction on the glasses.
        val tilt = s.tilt?.let { "%+.0f°".format(java.util.Locale.ROOT, it) } ?: ""
        return Page(
            tr("Display", "Schermo"),
            listOf(
                Row("style", tr("Style", "Stile"), st.styleValue.label),
                Row("background", tr("Background", "Sfondo"), st.backgroundValue.label),
                Row("brightness", tr("Brightness", "Luminosità"), Choices.BRIGHTNESS.label(st.brightness)),
                Row("size", tr("Size", "Dimensione"), Choices.SIZE.label(st.size)),
                Row("screenOff", tr("Display off after", "Spegni schermo dopo"), Choices.screenOffLabels(s.systemScreenOffMs)[Choices.SCREEN_OFF.clamp(st.screenOff)]),
                Row("level", tr("Keep level", "Video sempre dritto"), level, enabled = s.levelSensor),
                Row("level_calibrate", tr("Calibrate: head straight", "Calibra: testa dritta"), tilt, enabled = s.levelSensor && st.levelOn),
                back(),
            ),
            if (video) emptyList() else listOf(
                tr(
                    "\"High contrast\" turns off the dark tones: you see more through the lens. With a lower brightness, it also uses less battery.",
                    "\"Contrasto alto\" spegne i toni scuri: si vede di più attraverso la lente. Con una luminosità più bassa, consuma anche meno batteria.",
                ),
                tr(
                    "\"Always dark\" inverts bright scenes (slides, white pages): the background stays transparent.",
                    "\"Sempre scuro\" inverte le scene chiare (slide, pagine bianche): lo sfondo resta trasparente.",
                ),
                tr(
                    "\"Display off after\": when no video plays. During a video the display stays on.",
                    "\"Spegni schermo dopo\": quando non va un video. Durante un video lo schermo resta acceso.",
                ),
                tr(
                    "\"Keep level\" turns the video against the tilt of your head. If it turns the wrong way, choose \"On, reversed\".",
                    "\"Video sempre dritto\" gira il video al contrario dell'inclinazione della testa. Se gira dal lato sbagliato, scegli \"Sì, al contrario\".",
                ),
            ),
            hint = if (video) tr("Changes show right away on the video behind.", "Le modifiche si vedono subito sul video qui dietro.") else "",
            seeThrough = video,
        )
    }

    private fun playback(st: Settings) = Page(
        tr("Playback", "Riproduzione"),
        listOf(
            Row("quality", tr("Maximum quality", "Qualità massima"), Choices.QUALITY.label(st.quality)),
            Row("audio_only", tr("Music only (no picture)", "Solo musica (niente immagine)"), yes(st.audioOnly)),
            Row("repeat", tr("Repeat", "Ripeti"), Choices.REPEAT.label(st.repeat)),
            Row("resume_pos", tr("Resume where you left off", "Riprendi da dove eri"), yes(st.resume)),
            Row("progress", tr("Always show the time bar", "Barra del tempo sempre visibile"), yes(st.progress)),
            back(),
        ),
        listOf(
            tr(
                "The display is 480 pixels wide: 360p is enough and uses less data and battery. A new quality applies from the next video.",
                "Il display è largo 480 pixel: 360p basta, consuma meno dati e batteria. La qualità nuova vale dal prossimo video.",
            ),
            tr(
                "\"Music only\" plays just the audio: less data and battery. It goes on with the display off, controlled from the phone. Downloads then save only the audio.",
                "\"Solo musica\" fa sentire solo l'audio: meno dati e batteria. Continua anche a schermo spento, con i comandi dal telefono. I download allora salvano solo l'audio.",
            ),
        ),
    )

    private fun phone(s: AppState): Page {
        val st = s.settings
        return Page(
            tr("Phone", "Telefono"),
            listOf(
                Row("server", tr("Server on", "Server attivo"), yes(st.server)),
                Row("need_code", tr("Ask for the code", "Chiedi il codice"), yes(st.needCode)),
                Row("new_code", tr("New code", "Nuovo codice"), s.code, enabled = st.needCode),
                back(),
            ),
            listOf(
                tr("Phone and glasses on the same Wi-Fi network (the phone's hotspot works too).", "Telefono e occhiali sulla stessa rete Wi-Fi (va bene anche l'hotspot del telefono)."),
                tr(
                    "The code stops others on the same network from controlling the glasses; the phone remembers it.",
                    "Il codice evita che altri sulla stessa rete comandino gli occhiali; il telefono lo ricorda.",
                ),
            ),
            banner = banner(s),
        )
    }
}
