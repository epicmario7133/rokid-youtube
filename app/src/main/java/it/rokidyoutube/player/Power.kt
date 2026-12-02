package it.rokidyoutube.player

/**
 * When the app lets the glasses rest. The rules are kept apart from the activity so that the
 * tests can check them.
 */
object Power {
    /**
     * The display is kept on only while a video with a picture plays or is about to: paused, on
     * the menu pages, after an error or with "Music only", the glasses' own timeout turns it off.
     */
    fun keepScreenOn(hasVideo: Boolean, failed: Boolean, loading: Boolean, wantsToPlay: Boolean, picture: Boolean): Boolean =
        hasVideo && !failed && picture && (loading || wantsToPlay)

    /**
     * "Display off after" ([timeoutMs], [it.rokidyoutube.Choices.SCREEN_OFF]) when no video is
     * watched: how long the app itself keeps the display on after the last thing done. When the
     * app lets go, Android counts its own time again: the glasses' one ([systemMs], 0 if unknown),
     * or [timeoutMs] if shorter, since the window asks for it. So the app holds only the rest.
     * 0: the glasses' own time decides; -1: always on.
     */
    fun holdMs(timeoutMs: Long, systemMs: Long): Long = when {
        timeoutMs < 0 -> Long.MAX_VALUE
        timeoutMs == 0L || systemMs <= 0 -> 0
        else -> (timeoutMs - systemMs).coerceAtLeast(0)
    }

    /** "Music only" with a video open: it goes on with the display off or with another app in front. */
    fun playInBackground(hasVideo: Boolean, failed: Boolean, audioOnly: Boolean): Boolean =
        hasVideo && !failed && audioOnly

    /**
     * A request from the phone while the display is off: it is turned on when there is something
     * to see, or when "Music only" could not yet go on in the background (the app must be on
     * screen to start its service).
     */
    fun wakeForPhone(screenOn: Boolean, keepScreenOn: Boolean, background: Boolean, serviceRunning: Boolean, wantsToPlay: Boolean): Boolean =
        !screenOn && (keepScreenOn || (background && !serviceRunning && wantsToPlay))
}
