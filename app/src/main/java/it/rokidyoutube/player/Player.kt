package it.rokidyoutube.player

import android.content.Context
import android.util.Log
import android.view.Surface
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.common.Player as Media3Player
import it.rokidyoutube.tr

/**
 * ExoPlayer (Media3): hardware decoding, separate video and audio always in sync.
 *
 * The buffer fills up to 2 minutes, then waits until only 30 seconds are left: the Wi-Fi
 * downloads in bursts and rests in between, which saves battery. At most 12 MB, as memory is
 * scarce on the glasses: at 360p (about 80 KB/s) the 2 minutes fit.
 */
@UnstableApi
class Player(context: Context, private val listener: Listener) {
    interface Listener {
        fun onReady()
        fun onVideoSize(width: Int, height: Int)
        fun onStateChanged()
        fun onFinished()
        /** [expired]: error 403/410, the stream addresses have expired (the extraction is redone). */
        fun onFailed(message: String, expired: Boolean)
    }

    private val exo: ExoPlayer = ExoPlayer.Builder(context)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(30_000, 120_000, 1_500, 3_000)
                .setTargetBufferBytes(12 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build(),
        )
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        // No wake lock of its own (ExoPlayer takes one by default when the app may): see wakeMode.
        .setWakeMode(C.WAKE_MODE_NONE)
        .setSeekBackIncrementMs(10_000)
        .setSeekForwardIncrementMs(10_000)
        .build()

    private var announced = false
    var width = 0
        private set
    var height = 0
        private set

    init {
        exo.addListener(object : Media3Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Media3Player.STATE_READY && !announced) {
                    announced = true
                    listener.onReady()
                }
                if (state == Media3Player.STATE_ENDED) listener.onFinished()
                listener.onStateChanged()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) = listener.onStateChanged()

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width <= 0 || videoSize.height <= 0) return
                width = (videoSize.width * videoSize.pixelWidthHeightRatio).toInt()
                height = videoSize.height
                listener.onVideoSize(width, height)
            }

            override fun onPlayerError(error: PlaybackException) {
                var cause: Throwable? = error
                var code = 0
                while (cause != null) {
                    if (cause is HttpDataSource.InvalidResponseCodeException) code = cause.responseCode
                    cause = cause.cause
                }
                Log.w(TAG, "Player error: ${error.errorCodeName} (HTTP $code)", error)
                val expired = code == 403 || code == 410
                val msg = when {
                    expired -> tr("YouTube refused the stream (HTTP $code).", "YouTube ha rifiutato il flusso (HTTP $code).")
                    code != 0 -> tr("Network error during the video (HTTP $code).", "Errore di rete durante il video (HTTP $code).")
                    error.errorCode in 2000..2999 -> tr("Network lost during the video: check the Wi-Fi.", "Rete persa durante il video: controlla il Wi-Fi.")
                    error.errorCode in 4000..4999 -> tr(
                        "This format cannot be decoded on the glasses: try another quality.",
                        "Questo formato non si riesce a decodificare sugli occhiali: prova un'altra qualità.",
                    )
                    else -> tr("The video stopped: ", "Il video si è interrotto: ") + error.errorCodeName + "."
                }
                listener.onFailed(msg, expired)
            }
        })
    }

    val isPlaying get() = exo.isPlaying
    val wantsToPlay get() = exo.playWhenReady
    val isBuffering get() = exo.playbackState == Media3Player.STATE_BUFFERING
    val isReady get() = announced
    val position: Long get() = exo.currentPosition.coerceAtLeast(0)
    val duration: Long get() = exo.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0) ?: 0
    val buffered: Long get() = exo.totalBufferedDuration
    val speed get() = exo.playbackParameters.speed

    fun setSurface(s: Surface) = exo.setVideoSurface(s)

    /** "Repeat: this video": the player starts again by itself, with no pause. */
    var repeatOne: Boolean
        get() = exo.repeatMode == Media3Player.REPEAT_MODE_ONE
        set(value) {
            exo.repeatMode = if (value) Media3Player.REPEAT_MODE_ONE else Media3Player.REPEAT_MODE_OFF
        }

    /** "Music only": the picture is not decoded (live streams and complete video streams, which have it anyway). */
    var videoEnabled: Boolean = true
        set(value) {
            field = value
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !value)
                .build()
        }

    /**
     * C.WAKE_MODE_*: while it plays, the player keeps the processor awake (LOCAL) and the Wi-Fi
     * too (NETWORK). Only for "Music only" with the display off; with the picture, the display
     * on does it already.
     */
    var wakeMode: Int = C.WAKE_MODE_NONE
        set(value) {
            if (value == field) return
            field = value
            exo.setWakeMode(value)
        }

    fun open(source: MediaSource, startMs: Long, play: Boolean = true) {
        announced = false
        width = 0
        height = 0
        exo.setMediaSource(source, startMs.coerceAtLeast(0))
        exo.prepare()
        exo.playWhenReady = play
    }

    fun play() {
        if (exo.playbackState == Media3Player.STATE_ENDED) exo.seekTo(0)
        exo.playWhenReady = true
    }

    fun pause() {
        exo.playWhenReady = false
    }

    fun toggle() = if (exo.playWhenReady) pause() else play()

    fun seekTo(ms: Long) {
        val d = duration
        val target = if (d > 0) ms.coerceIn(0, maxOf(0, d - 500)) else ms.coerceAtLeast(0)
        exo.seekTo(target)
    }

    fun seekBy(deltaMs: Long) = seekTo(position + deltaMs)

    fun setSpeed(speed: Float) {
        exo.playbackParameters = PlaybackParameters(speed.coerceIn(0.25f, 3f))
    }

    fun stop() {
        exo.stop()
        exo.clearMediaItems()
        announced = false
    }

    fun release() = exo.release()

    companion object {
        private const val TAG = "YTLite"
    }
}
