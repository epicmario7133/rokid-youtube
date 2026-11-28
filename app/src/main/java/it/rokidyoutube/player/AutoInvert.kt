package it.rokidyoutube.player

import it.rokidyoutube.Background

/**
 * "Always dark": inverts the image when it is mostly bright, so the background stays off,
 * that is transparent on the glasses.
 *
 * Useful for videos on a white background (tutorials, slides, screen recordings): on the display
 * white is full light in front of the eye. The switch uses hysteresis (no flicker near the
 * threshold) and a short fade (no flash).
 */
class AutoInvert(private val fadeMs: Float = 220f) {
    var mode = Background.ORIGINAL
    private var target = 0f
    /** Value for the shader: 0 = like the video, 1 = inverted, in between during the fade. */
    var value = 0f
        private set

    /** [meanLuma]: mean brightness of the frame (0-1), or null if not measured. */
    fun update(meanLuma: Float?, elapsedMs: Float) {
        target = when (mode) {
            Background.ORIGINAL -> 0f
            Background.INVERTED -> 1f
            Background.AUTO -> when {
                meanLuma == null -> target
                target < 0.5f && meanLuma > 0.58f -> 1f
                target >= 0.5f && meanLuma < 0.42f -> 0f
                else -> target
            }
        }
        val step = if (fadeMs <= 0f) 1f else (elapsedMs / fadeMs).coerceIn(0f, 1f)
        value = when {
            value < target -> minOf(target, value + step)
            value > target -> maxOf(target, value - step)
            else -> value
        }
    }

    /** Still fading: it needs redrawing even without new frames (video paused). */
    val animating get() = value != target

    /** Hard jump (for example when a new video opens). */
    fun snap() {
        value = target
    }
}
