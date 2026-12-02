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
