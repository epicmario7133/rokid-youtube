package it.rokidyoutube

import android.content.Context
import android.content.SharedPreferences
import kotlin.random.Random

/** One value of a multi-value option: the label shown in the menu (English, Italian) and the value the code uses. */
class Opt<T>(private val en: String, private val ita: String, val value: T) {
    /** A label that is the same in both languages ("25%", "360p"). */
    constructor(both: String, value: T) : this(both, both, value)
    val label get() = tr(en, ita)
}

/** A multi-value option. The saved index is always brought back into the valid range. */
class Choice<T>(vararg val entries: Opt<T>) {
    val size get() = entries.size
    fun label(index: Int) = entries[clamp(index)].label
    fun value(index: Int) = entries[clamp(index)].value
    fun next(index: Int) = (clamp(index) + 1) % entries.size
    fun clamp(index: Int) = index.coerceIn(0, entries.size - 1)
}

/** Image style, in the same order as the shader (uStyle). */
enum class Style(private val en: String, private val ita: String) {
    NORMAL("Normal", "Normale"),
    CONTRAST("High contrast", "Contrasto alto"),
    EDGES("Outlines", "Contorni");

    val label get() = tr(en, ita)
}

/** What to do with bright scenes. */
enum class Background(private val en: String, private val ita: String) {
    ORIGINAL("Like the video", "Come il video"),
    AUTO("Always dark", "Sempre scuro"),
    INVERTED("Always inverted", "Sempre invertito");

    val label get() = tr(en, ita)
}

object Choices {
    val BRIGHTNESS = Choice(Opt("25%", 0.25f), Opt("50%", 0.5f), Opt("75%", 0.75f), Opt("100%", 1f))
    val SIZE = Choice(Opt("Fit", "Adatta", false), Opt("Full screen", "Tutto lo schermo", true))
    /** Maximum video height: the display is 480 pixels wide, 360p is more than enough. */
    val QUALITY = Choice(Opt("144p", 144), Opt("240p", 240), Opt("360p", 360), Opt("480p", 480), Opt("720p", 720))
    const val QUALITY_DEFAULT = 2
    val LANGUAGE = Choice(Opt("Automatic", "Automatica", 0), Opt("English", 1), Opt("Italiano", 2))
    /** "Keep level": off, on, or on with the sensor read the other way round (in case the glasses mount it so). */
    val LEVEL = Choice(Opt("Off", "No", 0), Opt("On", "Sì", 1), Opt("On, reversed", "Sì, al contrario", 2))
    /** At the end of a video: stop (or the next in the queue), the same video again, or the whole queue round and round. */
    val REPEAT = Choice(Opt("Off", "No", 0), Opt("This video", "Questo video", 1), Opt("The whole queue", "Tutta la coda", 2))
    const val REPEAT_ONE = 1
    const val REPEAT_ALL = 2
    /**
     * "Display off after", when no video is watched, in ms: 0 the glasses' own time, -1 never
     * (while the app is open).
     */
    val SCREEN_OFF = Choice(
        Opt("System", "Sistema", 0L), Opt("15 s", 15_000L), Opt("30 s", 30_000L), Opt("1 min", 60_000L),
        Opt("5 min", 300_000L), Opt("10 min", 600_000L), Opt("Never", "Mai", -1L),
    )

    /** The labels of [SCREEN_OFF], the first one with the glasses' own time ([systemMs], 0 if unknown): "System (1 min)". */
    fun screenOffLabels(systemMs: Long): List<String> = SCREEN_OFF.entries.mapIndexed { i, o ->
        if (i == 0 && systemMs > 0) "${o.label} (${duration(systemMs)})" else o.label
    }

    /** "15 s", "1 min", "1 min 30 s"; a day or more is "never" (some systems keep the display on so). */
    fun duration(ms: Long): String {
        val s = ms / 1000
        return when {
            s >= 86_400 -> tr("never", "mai")
            s < 60 -> "$s s"
            s % 60 == 0L -> "${s / 60} min"
            else -> "${s / 60} min ${s % 60} s"
        }
    }
}

data class Settings(
    val style: Int = 0,
    val background: Int = 0,
    val brightness: Int = 3,
    val size: Int = 0,
    val quality: Int = Choices.QUALITY_DEFAULT,
    val progress: Boolean = false,
    val resume: Boolean = true,
    val server: Boolean = true,
    val needCode: Boolean = true,
    val language: Int = 0,
    val level: Int = 0,
    /** Tilt of the head, in degrees, that counts as "straight" (set by "Calibrate"). */
    val levelStraight: Float = 0f,
    /** "Music only": just the audio, no picture (less data and battery); downloads save only the audio. */
    val audioOnly: Boolean = false,
    /** [Choices.REPEAT]. */
    val repeat: Int = 0,
    /** [Choices.SCREEN_OFF]. */
    val screenOff: Int = 0,
) {
    val screenOffMs get() = Choices.SCREEN_OFF.value(screenOff)
    val repeatValue get() = Choices.REPEAT.value(repeat)
    val levelOn get() = Choices.LEVEL.value(level) != 0
    val levelReversed get() = Choices.LEVEL.value(level) == 2
    val styleValue get() = Style.entries[style.coerceIn(0, Style.entries.size - 1)]
    val backgroundValue get() = Background.entries[background.coerceIn(0, Background.entries.size - 1)]
    val brightnessValue get() = Choices.BRIGHTNESS.value(brightness)
    val fillScreen get() = Choices.SIZE.value(size)
    val maxHeight get() = Choices.QUALITY.value(quality)

    fun nextStyle() = copy(style = (style + 1) % Style.entries.size)
    fun nextBackground() = copy(background = (background + 1) % Background.entries.size)
}

class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("rokidyoutube", Context.MODE_PRIVATE)

    fun load() = Settings(
        style = sp.getInt("style", 0),
        background = sp.getInt("background", 0),
        brightness = sp.getInt("brightness", 3),
        size = sp.getInt("size", 0),
        quality = sp.getInt("quality", Choices.QUALITY_DEFAULT),
        progress = sp.getBoolean("progress", false),
        resume = sp.getBoolean("resume", true),
        server = sp.getBoolean("server", true),
        needCode = sp.getBoolean("needCode", true),
        language = sp.getInt("language", 0),
        level = sp.getInt("level", 0),
        levelStraight = sp.getFloat("levelStraight", 0f),
        audioOnly = sp.getBoolean("audioOnly", false),
        repeat = sp.getInt("repeat", 0),
        screenOff = sp.getInt("screenOff", 0),
    )

    fun save(s: Settings) {
        sp.edit()
            .putInt("style", s.style).putInt("background", s.background).putInt("brightness", s.brightness)
            .putInt("size", s.size).putInt("quality", s.quality)
            .putBoolean("progress", s.progress).putBoolean("resume", s.resume)
            .putBoolean("server", s.server).putBoolean("needCode", s.needCode)
            .putInt("language", s.language)
            .putInt("level", s.level).putFloat("levelStraight", s.levelStraight)
            .putBoolean("audioOnly", s.audioOnly).putInt("repeat", s.repeat)
            .putInt("screenOff", s.screenOff)
            .apply()
    }

    /** 4-digit code the phone must know: created the first time, then it stays the same. */
    fun code(): String = sp.getString("code", null) ?: newCode()

    fun newCode(): String {
        val c = Random.nextInt(1000, 10000).toString()
        sp.edit().putString("code", c).apply()
        return c
    }
}
