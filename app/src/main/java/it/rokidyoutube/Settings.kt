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
    val TINT = Choice(Opt("Green", "Verde", floatArrayOf(0.31f, 1f, 0.47f)), Opt("White", "Bianco", floatArrayOf(1f, 1f, 1f)))
    val SIZE = Choice(Opt("Fit", "Adatta", false), Opt("Full screen", "Tutto lo schermo", true))
    /** Maximum video height: the display is 480 pixels wide, 360p is more than enough. */
    val QUALITY = Choice(Opt("144p", 144), Opt("240p", 240), Opt("360p", 360), Opt("480p", 480), Opt("720p", 720))
    const val QUALITY_DEFAULT = 2
    val LANGUAGE = Choice(Opt("Automatic", "Automatica", 0), Opt("English", 1), Opt("Italiano", 2))
    /** "Keep level": off, on, or on with the sensor read the other way round (in case the glasses mount it so). */
    val LEVEL = Choice(Opt("Off", "No", 0), Opt("On", "Sì", 1), Opt("On, reversed", "Sì, al contrario", 2))
}

data class Settings(
    val style: Int = 0,
    val background: Int = 0,
    val brightness: Int = 3,
    val tint: Int = 0,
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
) {
    val levelOn get() = Choices.LEVEL.value(level) != 0
    val levelReversed get() = Choices.LEVEL.value(level) == 2
    val styleValue get() = Style.entries[style.coerceIn(0, Style.entries.size - 1)]
    val backgroundValue get() = Background.entries[background.coerceIn(0, Background.entries.size - 1)]
    val brightnessValue get() = Choices.BRIGHTNESS.value(brightness)
    val tintValue get() = Choices.TINT.value(tint)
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
        tint = sp.getInt("tint", 0),
        size = sp.getInt("size", 0),
        quality = sp.getInt("quality", Choices.QUALITY_DEFAULT),
        progress = sp.getBoolean("progress", false),
        resume = sp.getBoolean("resume", true),
        server = sp.getBoolean("server", true),
        needCode = sp.getBoolean("needCode", true),
        language = sp.getInt("language", 0),
        level = sp.getInt("level", 0),
        levelStraight = sp.getFloat("levelStraight", 0f),
    )

    fun save(s: Settings) {
        sp.edit()
            .putInt("style", s.style).putInt("background", s.background).putInt("brightness", s.brightness)
            .putInt("tint", s.tint).putInt("size", s.size).putInt("quality", s.quality)
            .putBoolean("progress", s.progress).putBoolean("resume", s.resume)
            .putBoolean("server", s.server).putBoolean("needCode", s.needCode)
            .putInt("language", s.language)
            .putInt("level", s.level).putFloat("levelStraight", s.levelStraight)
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
