package it.rokidyoutube.input

import android.view.KeyEvent

enum class MenuAction { NEXT, PREV, SELECT, BACK, CLOSE }

/** Commands during playback. */
enum class PlayCommand { TOGGLE, PLAY, PAUSE, FORWARD, BACKWARD, RESTART, NEXT_VIDEO, MENU }

interface InputSink {
    fun menu(action: MenuAction)
    fun play(command: PlayCommand)
}

/**
 * Glasses touchpad, controller, keyboard and media keys (Bluetooth headphones).
 *
 * During a video: tap = pause/resume, swipe = forward/back 10 seconds, BACK = menu.
 * In the menu: swipe = row, tap = choose, BACK = previous page.
 * Duplicate swipes are filtered (see [swipeDuplicate]).
 */
class InputRouter(private val sink: InputSink) {
    var menuOpen = false
    private var lastSwipe = 0
    private var lastSwipeAt = -1L

    /** [time]: KeyEvent.eventTime in ms, -1 if unknown. */
    fun onKey(keyCode: Int, down: Boolean, repeat: Int = 0, time: Long = -1): Boolean {
        if (keyCode in SYSTEM_KEYS) return false
        if (!down) return keyCode in HANDLED
        if (menuOpen) {
            val action = when (keyCode) {
                in PREV_KEYS -> if (swipeDuplicate(-1, repeat, time)) null else MenuAction.PREV
                in NEXT_KEYS -> if (swipeDuplicate(1, repeat, time)) null else MenuAction.NEXT
                in SELECT_KEYS -> if (repeat == 0) MenuAction.SELECT else null
                in BACK_KEYS -> if (repeat == 0) MenuAction.BACK else null
                in CLOSE_KEYS -> if (repeat == 0) MenuAction.CLOSE else null
                else -> null
            }
            action?.let { sink.menu(it) }
            return keyCode in HANDLED
        }
        val command = when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> PlayCommand.PLAY
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> PlayCommand.PAUSE
            KeyEvent.KEYCODE_MEDIA_NEXT -> PlayCommand.NEXT_VIDEO
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> PlayCommand.RESTART
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> PlayCommand.FORWARD
            KeyEvent.KEYCODE_MEDIA_REWIND -> PlayCommand.BACKWARD
            in PREV_KEYS -> if (swipeDuplicate(-1, repeat, time)) null else PlayCommand.BACKWARD
            in NEXT_KEYS -> if (swipeDuplicate(1, repeat, time)) null else PlayCommand.FORWARD
            in TOGGLE_KEYS -> if (repeat == 0) PlayCommand.TOGGLE else null
            in BACK_KEYS, in CLOSE_KEYS -> if (repeat == 0) PlayCommand.MENU else null
            else -> null
        }
        command?.let { sink.play(it) }
        return keyCode in HANDLED
    }

    /**
     * Android turns one swipe on the touchpad into several events (two equal keys a few ms
     * apart): it counts as one step. Holding keeps going, but no more than 4 steps a second.
     */
    private fun swipeDuplicate(dir: Int, repeat: Int, time: Long): Boolean {
        val gap = if (repeat > 0) REPEAT_GAP_MS else SWIPE_GAP_MS
        val duplicate = time >= 0 && lastSwipeAt >= 0 && dir == lastSwipe && time - lastSwipeAt in 0 until gap
        if (!duplicate) {
            lastSwipe = dir
            lastSwipeAt = time
        }
        return duplicate
    }

    companion object {
        /** Two events in the same direction closer than this are the same gesture. */
        const val SWIPE_GAP_MS = 150L
        const val REPEAT_GAP_MS = 250L

        val SYSTEM_KEYS = setOf(
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_CAMERA,
        )
        // Accept the common variants: Rokid does not document the touchpad key codes.
        val PREV_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_PAGE_UP,
            KeyEvent.KEYCODE_NAVIGATE_PREVIOUS, KeyEvent.KEYCODE_SYSTEM_NAVIGATION_UP,
            KeyEvent.KEYCODE_SYSTEM_NAVIGATION_LEFT, KeyEvent.KEYCODE_BUTTON_L1,
        )
        val NEXT_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_NAVIGATE_NEXT, KeyEvent.KEYCODE_SYSTEM_NAVIGATION_DOWN,
            KeyEvent.KEYCODE_SYSTEM_NAVIGATION_RIGHT, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_BUTTON_R1,
        )
        val SELECT_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_SPACE,
        )
        val TOGGLE_KEYS = SELECT_KEYS + setOf(
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_BUTTON_START,
        )
        val BACK_KEYS = setOf(
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_BUTTON_SELECT,
        )
        val CLOSE_KEYS = setOf(
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SETTINGS, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_MODE,
        )
        val MEDIA_KEYS = setOf(
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP,
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK,
        )
        val HANDLED = PREV_KEYS + NEXT_KEYS + SELECT_KEYS + TOGGLE_KEYS + BACK_KEYS + CLOSE_KEYS + MEDIA_KEYS
    }
}
