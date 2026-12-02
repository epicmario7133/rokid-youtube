package it.rokidyoutube

/**
 * The glasses' settings as the phone page shows them: each one with all its options, in the
 * glasses' language, and the one chosen. The same choices as the glasses' menus, except the
 * server and the code: they stay on the glasses, because changed from the phone they could cut
 * the phone off.
 */
object SettingsList {
    class Item(
        val key: String,
        val group: String,
        val label: String,
        val options: List<String>,
        /** Index of the chosen option. */
        val value: Int,
        val enabled: Boolean = true,
        val help: String = "",
    )

    /** [systemScreenOffMs]: the glasses' own display timeout (0 if unknown), shown next to "System". */
    fun items(s: Settings, levelSensor: Boolean, systemScreenOffMs: Long = 0): List<Item> {
        val display = tr("Display", "Schermo")
        val playback = tr("Playback", "Riproduzione")
        val general = tr("General", "Generale")
        return listOf(
            Item(
                "style", display, tr("Style", "Stile"), Style.entries.map { it.label }, s.styleValue.ordinal,
                help = tr(
                    "\"High contrast\" turns off the dark tones: you see more through the lens, and it uses less battery.",
                    "\"Contrasto alto\" spegne i toni scuri: si vede di più attraverso la lente, e consuma meno batteria.",
                ),
            ),
            Item(
                "background", display, tr("Background", "Sfondo"), Background.entries.map { it.label }, s.backgroundValue.ordinal,
                help = tr(
                    "\"Always dark\" inverts bright scenes (slides, white pages): the background stays transparent.",
                    "\"Sempre scuro\" inverte le scene chiare (slide, pagine bianche): lo sfondo resta trasparente.",
                ),
            ),
            Item(
                "brightness", display, tr("Brightness", "Luminosità"), labels(Choices.BRIGHTNESS), Choices.BRIGHTNESS.clamp(s.brightness),
                help = tr("Lower, it uses less battery.", "Più bassa consuma meno batteria."),
            ),
            Item("size", display, tr("Size", "Dimensione"), labels(Choices.SIZE), Choices.SIZE.clamp(s.size)),
            Item(
                "screenOff", display, tr("Display off after", "Spegni schermo dopo"),
                Choices.screenOffLabels(systemScreenOffMs), Choices.SCREEN_OFF.clamp(s.screenOff),
                help = tr(
                    "When no video plays: during a video the display stays on. Shorter, it uses less battery.",
                    "Quando non va un video: durante un video lo schermo resta acceso. Più breve consuma meno batteria.",
                ),
            ),
            Item(
                "level", display, tr("Keep level", "Video sempre dritto"), labels(Choices.LEVEL), Choices.LEVEL.clamp(s.level),
                enabled = levelSensor,
                help = if (levelSensor) {
                    tr(
                        "It turns the video against the tilt of your head. Calibrate on the glasses: Display → Calibrate.",
                        "Gira il video al contrario dell'inclinazione della testa. Si calibra sugli occhiali: Schermo → Calibra.",
                    )
                } else {
                    tr("These glasses have no tilt sensor.", "Questi occhiali non hanno il sensore d'inclinazione.")
                },
            ),
            Item(
                "quality", playback, tr("Maximum quality", "Qualità massima"), labels(Choices.QUALITY), Choices.QUALITY.clamp(s.quality),
                help = tr(
                    "The display is 480 pixels wide: 360p is enough. A new quality applies from the next video.",
                    "Il display è largo 480 pixel: 360p basta. La qualità nuova vale dal prossimo video.",
                ),
            ),
            Item(
                "audioOnly", playback, tr("Music only (no picture)", "Solo musica (niente immagine)"), yesNo(), index(s.audioOnly),
                help = tr(
                    "Just the audio: less data and battery. It goes on with the display off.",
                    "Solo l'audio: meno dati e batteria. Continua anche a schermo spento.",
                ),
            ),
            Item("repeat", playback, tr("Repeat", "Ripeti"), labels(Choices.REPEAT), Choices.REPEAT.clamp(s.repeat)),
            Item("resume", playback, tr("Resume where you left off", "Riprendi da dove eri"), yesNo(), index(s.resume)),
            Item("progress", playback, tr("Always show the time bar", "Barra del tempo sempre visibile"), yesNo(), index(s.progress)),
            Item("language", general, tr("Language", "Lingua"), labels(Choices.LANGUAGE), Choices.LANGUAGE.clamp(s.language)),
        )
    }

    /** The settings with [key] set to option [index]; null if there is no such setting or option. */
    fun set(s: Settings, key: String, index: Int): Settings? {
        fun fits(size: Int) = index in 0 until size
        return when (key) {
            "style" -> if (fits(Style.entries.size)) s.copy(style = index) else null
            "background" -> if (fits(Background.entries.size)) s.copy(background = index) else null
            "brightness" -> if (fits(Choices.BRIGHTNESS.size)) s.copy(brightness = index) else null
            "size" -> if (fits(Choices.SIZE.size)) s.copy(size = index) else null
            "screenOff" -> if (fits(Choices.SCREEN_OFF.size)) s.copy(screenOff = index) else null
            "level" -> if (fits(Choices.LEVEL.size)) s.copy(level = index) else null
            "quality" -> if (fits(Choices.QUALITY.size)) s.copy(quality = index) else null
            "audioOnly" -> if (fits(2)) s.copy(audioOnly = index == 1) else null
            "repeat" -> if (fits(Choices.REPEAT.size)) s.copy(repeat = index) else null
            "resume" -> if (fits(2)) s.copy(resume = index == 1) else null
            "progress" -> if (fits(2)) s.copy(progress = index == 1) else null
            "language" -> if (fits(Choices.LANGUAGE.size)) s.copy(language = index) else null
            else -> null
        }
    }

    private fun yesNo() = listOf(tr("No", "No"), tr("Yes", "Sì"))
    private fun index(b: Boolean) = if (b) 1 else 0
    private fun <T> labels(c: Choice<T>) = c.entries.map { it.label }
}
