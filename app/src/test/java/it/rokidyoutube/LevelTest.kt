package it.rokidyoutube

import it.rokidyoutube.player.LevelMath
import it.rokidyoutube.player.VideoFit
import it.rokidyoutube.ui.AppState
import it.rokidyoutube.ui.Pages
import it.rokidyoutube.ui.Screen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** "Keep level": the video turns against the tilt of the head and always fits the display. */
class LevelTest {
    @Before
    fun english() {
        I18n.choice = 1
    }

    @After
    fun automatic() {
        I18n.choice = 0
    }

    /** Gravity as the sensor reads it with the display turned clockwise by [deg] (upright: 0, +9.81). */
    private fun gravity(deg: Double): Pair<Float, Float> {
        val r = Math.toRadians(deg)
        return (-9.81 * sin(r)).toFloat() to (9.81 * cos(r)).toFloat()
    }

    @Test
    fun tiltFromGravity() {
        assertEquals(0f, LevelMath.tilt(0f, 9.81f), 0.01f)
        val (x, y) = gravity(10.0)
        assertEquals(10f, LevelMath.tilt(x, y), 0.01f)          // head to the right: clockwise, positive
        val (x2, y2) = gravity(-25.0)
        assertEquals(-25f, LevelMath.tilt(x2, y2), 0.01f)
        assertEquals(90f, LevelMath.tilt(-9.81f, 0f), 0.01f)    // lying on the right side
    }

    @Test
    fun correctionWithDeadZoneLimitAndCalibration() {
        assertEquals(0f, LevelMath.correction(1f, 0f, false), 0f)                      // dead zone
        assertEquals(8.5f, LevelMath.correction(10f, 0f, false), 0.001f)               // turns the other way
        assertEquals(-8.5f, LevelMath.correction(10f, 0f, true), 0.001f)               // "reversed"
        assertEquals(LevelMath.MAX_DEG, LevelMath.correction(80f, 0f, false), 0.001f)  // at most 30°
        assertEquals(0f, LevelMath.correction(12f, 12f, false), 0f)                    // calibrated: 12° is straight
        // Across ±180° (a sensor mounted upside down): 179° and -179° are 2° apart.
        assertEquals(-0.5f, LevelMath.correction(179f, -179f, false), 0.001f)
        assertEquals(-170f, LevelMath.wrap(190f), 0.001f)
    }

    @Test
    fun turnedVideoStaysInsideTheDisplay() {
        // A 16:9 video on the 480×640 display, as on the glasses.
        val r = VideoFit.drawRect(480, 640, 1280, 720, fill = false, level = true)
        assertEquals(0.872f, (r[2] - r[0]) / 480f, 0.005f)          // a little smaller, always the same size
        for (angle in listOf(-30f, -15f, 0f, 15f, 30f)) {
            val m = LevelMath.quadMatrix(480f, 640f, r, angle)
            for ((px, py) in listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f)) {
                val x = m[0] * px + m[4] * py + m[12]
                val y = m[1] * px + m[5] * py + m[13]
                assertTrue("corner x=$x at $angle°", x in -1.001f..1.001f)
                assertTrue("corner y=$y at $angle°", y in -1.001f..1.001f)
            }
        }
        // Off: the same rectangle as before, and the matrix at 0° maps the quad onto it.
        val plain = VideoFit.drawRect(480, 640, 1280, 720, fill = false, level = false)
        assertEquals(0f, plain[0], 0f)
        assertEquals(185f, plain[1], 0f)
        val m = LevelMath.quadMatrix(480f, 640f, plain, 0f)
        assertEquals(-1f, m[0] * -1f + m[12], 0.001f)                        // left edge
        assertEquals(1f - 2f * 455f / 640f, m[5] * -1f + m[13], 0.001f)      // bottom edge (y=455 px)
        // The time bar goes below the area the turned video can cover.
        val cover = VideoFit.coverRect(480, 640, 1280, 720, fill = false, level = true)
        assertTrue(cover[3] > plain[3].toInt())
    }

    @Test
    fun displayPageShowsTheSettingAndTheLiveTilt() {
        val on = Pages.page(Screen.DISPLAY, AppState(settings = Settings(level = 1), tilt = 7.4f))
        assertEquals("On", on.rows.first { it.id == "level" }.value)
        val calibrate = on.rows.first { it.id == "level_calibrate" }
        assertTrue(calibrate.enabled)
        assertEquals("+7°", calibrate.value)
        val off = Pages.page(Screen.DISPLAY, AppState())
        assertFalse(off.rows.first { it.id == "level_calibrate" }.enabled)
        val none = Pages.page(Screen.DISPLAY, AppState(levelSensor = false))
        assertEquals("no sensor", none.rows.first { it.id == "level" }.value)
        assertFalse(none.rows.first { it.id == "level" }.enabled)
        assertTrue(Settings(level = 2).levelReversed)
    }
}
