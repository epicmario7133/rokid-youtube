package it.rokidyoutube.player

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * "Keep level": the math, with no Android (tested on the PC).
 *
 * The glasses' display turns with the head. When the head tilts sideways (roll), the video is
 * turned the other way by the same angle, so it stays level with the world.
 */
object LevelMath {
    /** Largest correction: beyond this the video follows the head again. */
    const val MAX_DEG = 30f

    /** Small tilts are ignored, so the video doesn't wobble with every tiny head movement. */
    const val DEAD_ZONE_DEG = 1.5f

    /**
     * Clockwise tilt of the display, as seen by the wearer, in degrees, from the gravity sensor in
     * screen coordinates (x right, y up: upright it reads about 0, +9.8).
     */
    fun tilt(gx: Float, gy: Float): Float = Math.toDegrees(atan2(-gx, gy).toDouble()).toFloat()

    /** An angle brought into -180..180. */
    fun wrap(deg: Float): Float {
        var d = deg % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    /**
     * Rotation to give the video (counterclockwise, degrees) for the current [tilt], relative to
     * the calibrated straight position [straight]: dead zone, then at most [MAX_DEG].
     * [reversed] for glasses whose sensor turns the other way.
     */
    fun correction(tilt: Float, straight: Float, reversed: Boolean): Float {
        val rel = wrap(tilt - straight)
        val a = abs(rel)
        if (a <= DEAD_ZONE_DEG) return 0f
        val c = (a - DEAD_ZONE_DEG).coerceAtMost(MAX_DEG) * Math.signum(rel)
        return if (reversed) -c else c
    }

    /** Scale that makes a [w]×[h] rectangle, rotated by up to [maxDeg], fit in the [viewW]×[viewH] view. */
    fun fitScale(viewW: Float, viewH: Float, w: Float, h: Float, maxDeg: Float = MAX_DEG): Float {
        if (w <= 0f || h <= 0f) return 1f
        // The bounding box of a rotated rectangle is largest at the maximum angle (up to 90°).
        val r = Math.toRadians(maxDeg.toDouble())
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        val bw = w * c + h * s
        val bh = w * s + h * c
        return minOf(1f, viewW / bw, viewH / bh)
    }

    /**
     * Matrix (column-major, for OpenGL) that takes the quad -1..1 to the rectangle [rect]
     * (left, top, right, bottom in view pixels, y down), turned by [angleDeg] counterclockwise
     * around its center.
     */
    fun quadMatrix(viewW: Float, viewH: Float, rect: FloatArray, angleDeg: Float): FloatArray {
        val hw = (rect[2] - rect[0]) / 2f
        val hh = (rect[3] - rect[1]) / 2f
        val cx = (rect[0] + rect[2]) / 2f
        val cy = (rect[1] + rect[3]) / 2f
        val r = Math.toRadians(angleDeg.toDouble())
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        val m = FloatArray(16)
        m[0] = 2f * c * hw / viewW
        m[1] = 2f * s * hw / viewH
        m[4] = -2f * s * hh / viewW
        m[5] = 2f * c * hh / viewH
        m[10] = 1f
        m[12] = 2f * cx / viewW - 1f
        m[13] = 1f - 2f * cy / viewH
        m[15] = 1f
        return m
    }
}

/**
 * The tilt of the head from the gravity sensor (or the accelerometer, if there is no gravity
 * sensor), smoothed. [onTilt] gets the clockwise tilt in degrees, on the main thread.
 */
class HeadLevel(context: Context, private val rotation: () -> Int, private val onTilt: (Float) -> Unit) : SensorEventListener {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = manager.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var gx = 0f
    private var gy = 0f
    private var started = false

    val available get() = sensor != null
    val sensorName: String get() = sensor?.name ?: ""
    var running = false
        private set
    /** Last tilt, null before the first reading. */
    var tilt: Float? = null
        private set

    /** Every sensor on the device, by type ("accelerometer, gyroscope, gravity..."). */
    val allSensors: List<String> by lazy {
        manager.getSensorList(Sensor.TYPE_ALL).map { it.stringType.removePrefix("android.sensor.").replace('_', ' ') }.distinct()
    }

    fun start() {
        val s = sensor ?: return
        if (running) return
        started = false
        tilt = null
        running = manager.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (!running) return
        manager.unregisterListener(this)
        running = false
    }

    override fun onSensorChanged(e: SensorEvent) {
        // From the device's natural orientation to the screen as it is shown.
        val x = e.values[0]
        val y = e.values[1]
        val (sx, sy) = when (rotation()) {
            Surface.ROTATION_90 -> -y to x
            Surface.ROTATION_180 -> -x to -y
            Surface.ROTATION_270 -> y to -x
            else -> x to y
        }
        // Low-pass: the accelerometer also feels the head's small jolts.
        val k = if (e.sensor.type == Sensor.TYPE_GRAVITY) 0.35f else 0.12f
        if (!started) {
            gx = sx
            gy = sy
            started = true
        } else {
            gx += (sx - gx) * k
            gy += (sy - gy) * k
        }
        val t = LevelMath.tilt(gx, gy)
        tilt = t
        onTilt(t)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
