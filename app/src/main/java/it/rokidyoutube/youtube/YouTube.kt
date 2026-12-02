package it.rokidyoutube.youtube

import it.rokidyoutube.I18n
import it.rokidyoutube.library.VideoItem
import it.rokidyoutube.tr
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Stream
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import java.util.Locale

/** A video ready to play: the chosen streams and the information to show. */
class Loaded(
    val item: VideoItem,
    val live: Boolean,
    val video: VideoStream?,
    val audio: AudioStream?,
    val hlsUrl: String?,
    val durationSec: Long,
    /** A video saved on the glasses: its files (video, audio), played without Internet. */
    val files: List<File> = emptyList(),
    /** The format of the saved files ("360p avc1 + audio mp4a.40.2 128k"). */
    val savedFormat: String = "",
    /** The saved files include the picture (not "Music only"). */
    val savedPicture: Boolean = false,
) {
    val offline get() = files.isNotEmpty()

    /** There is something to show: false for "Music only" (only the audio stream or file). */
    val hasPicture get() = if (offline) savedPicture else video != null || hlsUrl != null

    /** For the Information page: "360p avc1 + audio mp4a.40.2 128k". */
    val description: String
        get() = when {
            // "Music only" on a saved video: only its audio part ("audio mp4a.40.2 128k").
            offline -> "offline" + (if (savedPicture) savedFormat else savedFormat.substringAfter(" + ")).let { if (it.isNotEmpty()) " · $it" else "" }
            live && hlsUrl != null -> tr("live (HLS)", "diretta (HLS)")
            else -> listOfNotNull(
                video?.let { "${it.height}p ${it.codec.substringBefore('.')}" + (if (it.fps > 30) " ${it.fps}fps" else "") },
                audio?.let { "audio ${it.codec} ${it.averageBitrate}k" },
            ).joinToString(" + ")
        }
}

class SearchResults(val items: List<VideoItem>, val more: Boolean)

/** An error explained in plain words, to show on the glasses and on the phone. */
class YouTubeError(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * YouTube through NewPipeExtractor, with no keys or accounts. The calls use the network:
 * never from the main thread.
 */
object YouTube {
    private val yt get() = ServiceList.YouTube
    @Volatile private var ready = false
    private val cache = LinkedHashMap<String, Pair<Long, StreamInfo>>()
    private var lastSearch: Pair<String, Page?>? = null

    /** Stream addresses are valid for about 6 hours: the information is reused for 30 minutes. */
    private const val CACHE_MS = 30 * 60_000L

    @Synchronized
    fun init() {
        if (ready) return
        try {
            // Titles and search results in the app's language, for the device's country.
            val system = Locale.getDefault()
            val language = if (I18n.italian) "it" else system.language.ifEmpty { "en" }
            val country = system.country.ifEmpty { if (I18n.italian) "IT" else "US" }
            NewPipe.init(HttpDownloader(), Localization(language, country), ContentCountry(country))
        } catch (e: LinkageError) {
            throw explain(e)
        }
        ready = true
    }

    /** Information and streams of a video. [fresh]: ignore the cache (expired addresses, error 403). */
    fun info(id: String, fresh: Boolean = false): StreamInfo {
        init()
        val now = System.currentTimeMillis()
        if (!fresh) synchronized(cache) {
            cache[id]?.let { (at, info) -> if (now - at < CACHE_MS) return info }
        }
        val info = try {
            StreamInfo.getInfo(yt, VideoLink(id).url)
        } catch (e: Exception) {
            throw explain(e)
        } catch (e: LinkageError) {
            throw explain(e)
        }
        synchronized(cache) {
            cache[id] = now to info
            while (cache.size > 6) cache.remove(cache.keys.first())
        }
        return info
    }

    /** [audioOnly]: "Music only", just the audio stream (live streams keep their HLS, the player leaves out the picture). */
    fun load(id: String, maxHeight: Int, fresh: Boolean = false, audioOnly: Boolean = false): Loaded {
        val info = info(id, fresh)
        val item = itemOf(info)
        val live = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM
        if (live) {
            val hls = info.hlsUrl?.takeIf { it.isNotEmpty() } ?: throw YouTubeError(tr("Live stream with no playable stream.", "Diretta senza flusso riproducibile."))
            return Loaded(item, true, null, null, hls, 0)
        }
        val videos = info.videoOnlyStreams.filter { it.isUrl }.ifEmpty { info.videoStreams.filter { it.isUrl } }
        val audios = info.audioStreams.filter { it.isUrl }
        val vi = StreamChooser.video(videos.map { VideoOption(it.height, it.fps, it.codec ?: "", it.bitrate) }, maxHeight)
        val ai = StreamChooser.audio(
            audios.map {
                val type = it.audioTrackType
                AudioOption(it.codec ?: "", it.averageBitrate, type == null || type == AudioTrackType.ORIGINAL)
            },
        )
        val video = if (audioOnly && ai != null) null else vi?.let { videos[it] }
        // With a "complete" video stream (audio included) the separate audio is not needed.
        val audio = if (video != null && !video.isVideoOnly()) null else ai?.let { audios[it] }
        if (video == null && audio == null) {
            val hls = info.hlsUrl?.takeIf { it.isNotEmpty() }
                ?: throw YouTubeError(tr("YouTube gave no playable streams for this video.", "YouTube non ha dato flussi riproducibili per questo video."))
            return Loaded(item, false, null, null, hls, info.duration)
        }
        return Loaded(item, false, video, audio, null, info.duration)
    }

    /**
     * The streams to save on the glasses, chosen like [load] but only among whole files:
     * no live streams, no streams that YouTube serves only in pieces ("OTF", recent videos).
     * [videoItag]/[audioItag]: the streams of an interrupted download (0 = none), taken again
     * if they are still there, so the bytes already saved still fit.
     */
    fun forDownload(id: String, maxHeight: Int, videoItag: Int = 0, audioItag: Int = 0, fresh: Boolean = false, audioOnly: Boolean = false): Loaded {
        val info = info(id, fresh)
        val item = itemOf(info)
        if (info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM) {
            throw YouTubeError(tr("Live streams cannot be downloaded.", "Le dirette non si possono scaricare."))
        }
        fun whole(s: Stream) = s.isUrl && s.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
        val videos = info.videoOnlyStreams.filter(::whole).ifEmpty { info.videoStreams.filter(::whole) }
        val audios = info.audioStreams.filter(::whole)
        val video = if (audioOnly) null else videos.firstOrNull { videoItag > 0 && it.itag == videoItag }
            ?: StreamChooser.video(videos.map { VideoOption(it.height, it.fps, it.codec ?: "", it.bitrate) }, maxHeight)?.let { videos[it] }
        val audio = when {
            video != null && !video.isVideoOnly -> null
            else -> audios.firstOrNull { audioItag > 0 && it.itag == audioItag } ?: StreamChooser.audio(
                audios.map {
                    val type = it.audioTrackType
                    AudioOption(it.codec ?: "", it.averageBitrate, type == null || type == AudioTrackType.ORIGINAL)
                },
            )?.let { audios[it] }
        }
        if (audioOnly && audio == null) {
            throw YouTubeError(tr("YouTube gave no audio to save for this video.", "YouTube non ha dato un audio da salvare per questo video."))
        }
        if (video == null && audio == null) {
            throw YouTubeError(
                tr(
                    "YouTube gives this video only in pieces, so it cannot be saved: try again in a few days.",
                    "YouTube dà questo video solo a pezzi, quindi non si può salvare: riprova tra qualche giorno.",
                ),
            )
        }
        return Loaded(item, false, video, audio, null, info.duration)
    }

    fun itemOf(info: StreamInfo) = VideoItem(
        id = info.id,
        title = info.name ?: "",
        channel = info.uploaderName ?: "",
        durationSec = info.duration,
    )

    fun search(query: String): SearchResults {
        init()
        try {
            val handler = yt.searchQHFactory.fromQuery(query, listOf("videos"), "")
            val r = SearchInfo.getInfo(yt, handler)
            synchronized(this) { lastSearch = query to r.nextPage }
            return SearchResults(items(r.relatedItems), Page.isValid(r.nextPage))
        } catch (e: Exception) {
            throw explain(e)
        } catch (e: LinkageError) {
            throw explain(e)
        }
    }

    /** The next page of the last search. */
    fun searchMore(query: String): SearchResults {
        init()
        val page = synchronized(this) { lastSearch?.takeIf { it.first == query }?.second }
        if (!Page.isValid(page)) return search(query)
        try {
            val handler = yt.searchQHFactory.fromQuery(query, listOf("videos"), "")
            val r = SearchInfo.getMoreItems(yt, handler, page)
            synchronized(this) { lastSearch = query to r.nextPage }
            return SearchResults(items(r.items), Page.isValid(r.nextPage))
        } catch (e: Exception) {
            throw explain(e)
        } catch (e: LinkageError) {
            throw explain(e)
        }
    }

    private fun items(list: List<*>): List<VideoItem> = list.filterIsInstance<StreamInfoItem>().mapNotNull { s ->
        val link = Links.parse(s.url) ?: return@mapNotNull null
        VideoItem(
            id = link.id,
            title = s.name ?: "",
            channel = s.uploaderName ?: "",
            durationSec = s.duration.coerceAtLeast(0),
            live = s.streamType == StreamType.LIVE_STREAM || s.streamType == StreamType.AUDIO_LIVE_STREAM,
        )
    }

    /** YouTube's reason (in English) explained for the common cases. */
    fun unavailable(reason: String?): String {
        val r = reason.orEmpty().replace("Got error", "").replace("ERROR:", "").trim(' ', ':', '"', '.')
        val base = tr("Video not available", "Video non disponibile")
        return when {
            r.isEmpty() || r.contains("video is unavailable", ignoreCase = true) ->
                base + tr(": removed, private or wrong link.", ": rimosso, privato o link sbagliato.")
            r.contains("members", ignoreCase = true) -> base + tr(": for channel members only.", ": riservato agli abbonati del canale.")
            r.contains("country", ignoreCase = true) -> base + tr(" in this country.", " in questo paese.")
            r.contains("premiere", ignoreCase = true) || r.contains("live event", ignoreCase = true) ->
                base + tr(": it is a premiere or a live stream that has not started yet.", ": è una prima o una diretta che non è ancora iniziata.")
            r.contains("age", ignoreCase = true) -> ageRestricted()
            else -> base + tr(" (YouTube says: \"$r\").", " (YouTube dice: \"$r\").")
        }
    }

    private fun ageRestricted() = tr("Age-restricted video: it cannot be watched without an account.", "Video vietato ai minori: senza account non si può vedere.")

    fun explain(e: Throwable): YouTubeError = when (e) {
        is YouTubeError -> e
        is AgeRestrictedContentException -> YouTubeError(ageRestricted(), e)
        is GeographicRestrictionException -> YouTubeError(tr("Video not available in your country.", "Video non disponibile nel tuo paese."), e)
        is PrivateContentException -> YouTubeError(tr("Private video.", "Video privato."), e)
        is PaidContentException -> YouTubeError(tr("Paid video (for members only).", "Video a pagamento (riservato agli abbonati)."), e)
        is SignInConfirmNotBotException -> YouTubeError(
            tr(
                "YouTube asks you to confirm you are not a bot: try again in a few minutes, maybe from another network.",
                "YouTube chiede di confermare che non sei un robot: riprova tra qualche minuto, magari da un'altra rete.",
            ),
            e,
        )
        is ReCaptchaException -> YouTubeError(tr("YouTube asks for an anti-bot check: try again later.", "YouTube chiede un controllo anti-robot: riprova più tardi."), e)
        is ContentNotAvailableException -> YouTubeError(unavailable(e.message), e)
        is LinkageError -> YouTubeError(
            tr("This APK uses a function the glasses' Android does not have (", "Questo APK usa una funzione che l'Android degli occhiali non ha (") +
                (e.message ?: e.javaClass.simpleName).take(160) +
                tr("). The APK needs fixing: please report the message.", "). Va corretto l'APK: segnala il messaggio."),
            e,
        )
        is UnknownHostException -> YouTubeError(tr("No Internet connection: check the glasses' Wi-Fi.", "Nessuna connessione a Internet: controlla il Wi-Fi degli occhiali."), e)
        is IOException -> YouTubeError(tr("Network problem: ", "Problema di rete: ") + (e.message ?: e.javaClass.simpleName), e)
        else -> YouTubeError(
            tr("YouTube answered in a way the app does not understand (", "YouTube ha risposto in un modo che l'app non capisce (") +
                (e.message ?: e.javaClass.simpleName) +
                tr(
                    "). If it happens with every video, an updated APK is needed: build-apk.bat with a newer NewPipeExtractor.",
                    "). Se succede con tutti i video, serve un APK aggiornato: build-apk.bat con NewPipeExtractor nuovo.",
                ),
            e,
        )
    }
}
