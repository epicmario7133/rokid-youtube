package it.rokidyoutube

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.media.AudioManager
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings as SystemSettings
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import it.rokidyoutube.input.InputRouter
import it.rokidyoutube.input.InputSink
import it.rokidyoutube.input.MenuAction
import it.rokidyoutube.input.PlayCommand
import it.rokidyoutube.library.Format
import it.rokidyoutube.library.History
import it.rokidyoutube.library.JsonFile
import it.rokidyoutube.library.PlayQueue
import it.rokidyoutube.library.VideoItem
import it.rokidyoutube.offline.DownloadState
import it.rokidyoutube.offline.Offline
import it.rokidyoutube.player.HeadLevel
import it.rokidyoutube.player.LevelMath
import it.rokidyoutube.player.PlaybackService
import it.rokidyoutube.player.Player
import it.rokidyoutube.player.Power
import it.rokidyoutube.player.RenderParams
import it.rokidyoutube.player.VideoRenderer
import it.rokidyoutube.remote.HttpServer
import it.rokidyoutube.remote.Network
import it.rokidyoutube.remote.RemoteApi
import it.rokidyoutube.remote.RemoteControl
import it.rokidyoutube.ui.AppState
import it.rokidyoutube.ui.MenuController
import it.rokidyoutube.ui.MenuEffect
import it.rokidyoutube.ui.OverlayView
import it.rokidyoutube.ui.Pages
import it.rokidyoutube.ui.Screen
import it.rokidyoutube.youtube.Loaded
import it.rokidyoutube.youtube.Sources
import it.rokidyoutube.youtube.VideoLink
import it.rokidyoutube.youtube.YouTube
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@UnstableApi
class MainActivity : Activity(), InputSink, Player.Listener, RemoteControl {
    private lateinit var prefs: Prefs
    private var settings = Settings()
    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: VideoRenderer
    private lateinit var overlay: OverlayView
    private lateinit var player: Player
    private lateinit var audio: AudioManager
    private val sources = Sources()
    private val menu = MenuController()
    private val router = InputRouter(this)
    private val handler = Handler(Looper.getMainLooper())
    /** Extraction of the video to open. */
    private val io = Executors.newSingleThreadExecutor()
    /** Titles of queued links: they must not hold up the video being opened. */
    private val bg = Executors.newSingleThreadExecutor()

    /** "Keep level": the tilt of the head, from the gravity sensor. */
    private lateinit var headLevel: HeadLevel
    private var resumed = false
    /** Take the next reading as the straight position (just turned on, or "Calibrate"). */
    private var calibrateNext = false

    private val queue = PlayQueue()
    private val history = History()
    private lateinit var queueFile: JsonFile
    private lateinit var historyFile: JsonFile
    /** Videos saved on the glasses, to watch without Internet. */
    private lateinit var offline: Offline
    /** The offline video whose page is open on the glasses. */
    private var downloadPage: String? = null
    /** "Delete" chosen once on that page: the next tap confirms. */
    private var confirmDelete = false

    private var server: HttpServer? = null
    private var serverError: String? = null
    @Volatile private var requiredCode: String? = null
    private var code = ""
    private var address: String? = null
    private var addressAt = 0L
    private val phonePageEnglish: String by lazy { assets.open("phone/index.html").use { it.readBytes().toString(Charsets.UTF_8) } }

    /** The phone page, in the language of the glasses (the page reads <html lang>). */
    private fun phonePage(): ByteArray =
        (if (I18n.italian) phonePageEnglish.replaceFirst("<html lang=\"en\">", "<html lang=\"it\">") else phonePageEnglish).toByteArray()

    // The current video.
    private var current: VideoItem? = null
    private var loaded: Loaded? = null
    private var loading = false
    private var loadToken = 0
    private var retried = false
    private var errorMessage = ""
    /** The video being opened stays paused when ready (it was paused before "Music only" changed). */
    private var startPaused = false

    // Battery: the display kept on only while a video is watched; "Music only" goes on with it off.
    private var screenKept = false
    /** The service that keeps the app alive for "Music only" in the background is running. */
    private var serviceOn = false
    private var serviceTitle = ""
    /** "Display off after" counts from here: a key, a request from the phone, the app back on screen, a video that stops. */
    private var lastActivity = SystemClock.uptimeMillis()
    private var videoKept = false
    private val powerCheck = Runnable { updatePower() }
    /** The time the window asks Android for (see setWindowTimeout); null: never set. */
    private var windowTimeout: Long? = null

    private var lastKey = ""
    private var showProgressUntil = 0L
    private var lastSave = 0L
    private var backCallback: Any? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The display is kept on only while a video plays (updatePower), not on the menu pages.
        prefs = Prefs(this)
        settings = prefs.load()
        I18n.choice = Choices.LANGUAGE.value(settings.language)
        code = prefs.code()
        audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // The Italian names are those of earlier versions: still read the first time.
        queueFile = JsonFile(File(filesDir, "queue.json"), oldName = "coda.json")
        historyFile = JsonFile(File(filesDir, "history.json"), oldName = "cronologia.json")
        queueFile.read()?.let { queue.load(it) }
        historyFile.read()?.let { history.load(it) }
        // App folder on the shared memory (it can be copied to a PC); the internal one if it is missing.
        offline = Offline(
            dir = File(getExternalFilesDir(null) ?: filesDir, "downloads"),
            file = JsonFile(File(filesDir, "downloads.json")),
            post = { block -> handler.post(block) },
            changed = { onDownloadsChanged() },
        )

        player = Player(this, this)
        renderer = VideoRenderer(
            onSurface = { s -> handler.post { player.setSurface(s) } },
            requestRender = { glView.requestRender() },
        )
        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        }
        overlay = OverlayView(this)
        @Suppress("DEPRECATION")
        headLevel = HeadLevel(this, rotation = { windowManager.defaultDisplay.rotation }, onTilt = ::onTilt)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        root.addView(glView, FrameLayout.LayoutParams(-1, -1))
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        hideSystemBars()
        applySettings()

        menu.open(Screen.HOME)
        updateServer()
        refresh()
        registerBack()
        handler.post(ticker)
        // NewPipe ready before the first link: the first video starts a little sooner.
        io.execute { runCatching { YouTube.init() } }
        // Downloads left halfway the last time continue.
        offline.start()
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }
    }

    /** Android 13+: the back button arrives as a callback instead of a key. */
    private fun registerBack() {
        if (Build.VERSION.SDK_INT < 33) return
        val cb = OnBackInvokedCallback { router.onKey(KeyEvent.KEYCODE_BACK, true) }
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
        backCallback = cb
    }

    // ------------------------------------------------------------------ server for the phone

    private fun updateServer() {
        requiredCode = if (settings.needCode) code else null
        if (settings.server && server == null) {
            val api = RemoteApi(
                control = this,
                onMain = { block -> onMain(block) },
                code = { requiredCode },
                page = { phonePage() },
                search = { q, more -> if (more) YouTube.searchMore(q) else YouTube.search(q) },
            )
            val s = HttpServer(api::handle)
            server = s
            serverError = null
            Thread {
                val result = runCatching { s.start(PORT) }
                handler.post {
                    result.onFailure {
                        Log.w(TAG, "Server not started", it)
                        serverError = it.message ?: it.javaClass.simpleName
                        if (server === s) server = null
                    }
                    addressAt = 0
                    refresh()
                }
            }.start()
        } else if (!settings.server && server != null) {
            server?.stop()
            server = null
        }
        addressAt = 0
    }

    /** The address to open on the phone; checked again every 3 seconds (the Wi-Fi can change). */
    private fun currentAddress(): String? {
        val now = SystemClock.uptimeMillis()
        if (addressAt == 0L || now - addressAt > 3000) {
            addressAt = now
            val s = server
            val port = s?.port ?: 0
            address = if (s != null && port > 0) Network.addresses().firstOrNull()?.let { "http://$it:$port" } else null
        }
        return address
    }

    /** Runs on the main thread and waits (at most 2 s): for the phone's requests. */
    private fun onMain(block: () -> Any?): Any? {
        if (Looper.myLooper() == Looper.getMainLooper()) return block().also { lastActivity = SystemClock.uptimeMillis(); updatePower(fromPhone = true) }
        val latch = CountDownLatch(1)
        var result: Any? = null
        var error: Throwable? = null
        handler.post {
            try {
                result = block()
                lastActivity = SystemClock.uptimeMillis()
                updatePower(fromPhone = true)
            } catch (t: Throwable) {
                error = t
            } finally {
                latch.countDown()
            }
        }
        if (!latch.await(2, TimeUnit.SECONDS)) return null
        error?.let { throw it }
        return result
    }

    // ------------------------------------------------------------------ commands from the phone

    override fun state(): JSONObject {
        val v = current
        val state = when {
            v == null -> "idle"
            loading -> "loading"
            menu.screen == Screen.MESSAGE -> "error"
            !player.isReady -> "loading"
            player.wantsToPlay && player.isBuffering -> "buffering"
            player.wantsToPlay -> "playing"
            else -> "paused"
        }
        val o = JSONObject()
            .put("state", state)
            .put("position", if (v != null && player.isReady) player.position else 0)
            .put("duration", if (v != null && player.isReady && player.duration > 0) player.duration else (v?.durationSec ?: 0) * 1000)
            .put("speed", player.speed.toDouble())
            .put("volume", audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            .put("volumeMax", audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
            .put("error", if (state == "error") errorMessage else "")
            .put("stream", loaded?.description ?: "")
            .put("quality", Choices.QUALITY.label(settings.quality))
            .put("queue", JSONArray().apply { queue.items.forEach { put(RemoteApi.itemJson(it)) } })
            .put("offline", loaded?.offline == true)
            .put("audioOnly", settings.audioOnly)
            .put("repeat", settings.repeat)
            // Changes when any setting changes (also from the glasses' menu): the phone reads them again.
            .put("settingsStamp", settings.hashCode())
            .put("downloads", offline.entries.size)
        if (v != null) {
            o.put("video", RemoteApi.itemJson(v))
            // The video playing in the offline list: "" (no), waiting, running, done, failed.
            val d = offline.get(v.id)
            o.put("download", d?.state?.key ?: "").put("downloadPercent", d?.percent ?: 0)
        }
        return o
    }

    override fun open(link: VideoLink, item: VideoItem?, enqueue: Boolean) {
        val known = item ?: history.get(link.id)?.item ?: offline.get(link.id)?.item ?: VideoItem(link.id)
        if (enqueue) {
            queue.add(known)
            saveQueue()
            if (known.title.isBlank()) fetchTitle(link.id)
            overlay.showToast(tr("Queued: ", "In coda: ") + known.label)
            refresh()
        } else {
            openVideo(known, link.startMs)
        }
    }

    override fun command(action: String, value: Double?): String? {
        when (action) {
            "volume", "volumeTo" -> {
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val now = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                val target = if (action == "volume") now + (value?.toInt() ?: 1) else value?.toInt() ?: now
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, target.coerceIn(0, max), 0)
                return null
            }
            "next" -> return if (nextInQueue()) null else tr("The queue is empty.", "La coda è vuota.")
            // value: 0/1 (no value: switch).
            "audioOnly" -> {
                val on = value?.let { it != 0.0 } ?: !settings.audioOnly
                update(settings.copy(audioOnly = on))
                overlay.showToast(if (on) tr("Music only: no picture", "Solo musica: niente immagine") else tr("Music only: off", "Solo musica: spento"))
                return null
            }
            // value: 0 off, 1 this video, 2 the whole queue (no value: the next one).
            "repeat" -> {
                val r = value?.toInt()?.let { Choices.REPEAT.clamp(it) } ?: Choices.REPEAT.next(settings.repeat)
                update(settings.copy(repeat = r))
                overlay.showToast(tr("Repeat: ", "Ripeti: ") + Choices.REPEAT.label(r))
                return null
            }
            "stop" -> {
                if (current != null) closeVideo()
                return null
            }
        }
        if (current == null || loading) return tr("No video playing.", "Nessun video in riproduzione.")
        if (!player.isReady) return tr("The video is still loading.", "Il video sta ancora caricando.")
        when (action) {
            "toggle" -> {
                if (player.wantsToPlay) player.pause() else resumeFromPhone()
            }
            "play" -> resumeFromPhone()
            "pause" -> player.pause()
            "forward" -> player.seekBy(((value ?: 10.0) * 1000).toLong())
            "back" -> player.seekBy(-((value ?: 10.0) * 1000).toLong())
            "seek" -> player.seekTo((value ?: 0.0).toLong())
            "restart" -> player.seekTo(0)
            "speed" -> player.setSpeed((value ?: 1.0).toFloat())
            else -> return tr("Unknown command: ", "Comando sconosciuto: ") + action
        }
        if (!player.wantsToPlay) savePosition()
        flashProgress()
        refresh()
        return null
    }

    /** Play from the phone: if the pause menu is on the glasses, close it so the video shows. */
    private fun resumeFromPhone() {
        if (menu.screen != null && menu.screen != Screen.MESSAGE) menu.close()
        player.play()
        refresh()
    }

    override fun queue(action: String, index: Int): String? {
        val ok = when (action) {
            "play" -> queue.take(index)?.let { openVideo(it, null); true } ?: false
            "remove" -> queue.remove(index)
            "up" -> queue.move(index, -1)
            "down" -> queue.move(index, 1)
            "clear" -> {
                queue.clear()
                true
            }
            else -> return tr("Unknown command: ", "Comando sconosciuto: ") + action
        }
        if (!ok) return tr("The video is no longer in the queue.", "Video non più in coda.")
        saveQueue()
        refresh()
        return null
    }

    override fun history(): JSONArray = JSONArray().apply {
        history.entries.forEach { put(RemoteApi.itemJson(it.item).put("position", it.positionMs).put("watched", it.watchedAt)) }
    }

    override fun clearHistory() {
        history.clear()
        saveHistory()
        refresh()
    }

    // ------------------------------------------------------------------ offline videos

    override fun download(link: VideoLink, item: VideoItem?): String? {
        val known = item ?: current?.takeIf { it.id == link.id } ?: history.get(link.id)?.item ?: VideoItem(link.id)
        return startDownload(known)
    }

    /** Adds a video to the offline list (or tries again a failed one). null if it went fine, otherwise the reason. */
    private fun startDownload(item: VideoItem): String? {
        if (item.live) return tr("Live streams cannot be downloaded.", "Le dirette non si possono scaricare.")
        val e = offline.get(item.id)
        when (e?.state) {
            null -> offline.add(item, settings.maxHeight, audioOnly = settings.audioOnly)
            DownloadState.FAILED -> offline.retry(item.id)
            DownloadState.DONE -> {
                overlay.showToast(tr("Already saved: ", "Già salvato: ") + item.label)
                return null
            }
            else -> Unit
        }
        overlay.showToast(tr("Downloading: ", "Scarico: ") + item.label)
        refresh()
        return null
    }

    override fun downloads(): JSONObject = JSONObject()
        .put("downloads", JSONArray().apply { offline.entries.forEach { put(RemoteApi.downloadJson(it)) } })
        .put("used", offline.usedBytes)
        .put("free", offline.freeBytes)

    override fun downloadAction(action: String, id: String): String? {
        val ok = when (action) {
            "remove" -> {
                removeDownload(id)?.let { return it }
                true
            }
            "retry" -> offline.retry(id)
            else -> return tr("Unknown command: ", "Comando sconosciuto: ") + action
        }
        return if (ok) null else tr("The video is no longer in the list.", "Il video non è più nella lista.")
    }

    /** null if it went fine, otherwise the reason. */
    private fun removeDownload(id: String): String? {
        // The player reads the files again at every jump: they cannot go while the video is open.
        if (current?.id == id && loaded?.offline == true) {
            return tr("Close the video first: it is playing from the saved file.", "Prima chiudi il video: sta andando dal file salvato.")
        }
        if (!offline.remove(id)) return tr("The video is no longer in the list.", "Il video non è più nella lista.")
        return null
    }

    private fun onDownloadsChanged() {
        when (menu.screen) {
            Screen.DOWNLOADS, Screen.DOWNLOAD, Screen.PAUSE, Screen.HOME -> refresh()
            else -> Unit
        }
    }

    // ------------------------------------------------------------------ settings from the phone

    override fun settings(): JSONObject = RemoteApi.settingsJson(SettingsList.items(settings, headLevel.available, systemScreenOff()))

    override fun setSetting(key: String, value: Int): String? {
        if (key == "level" && !headLevel.available) {
            return tr("These glasses have no tilt sensor.", "Questi occhiali non hanno il sensore d'inclinazione.")
        }
        val s = SettingsList.set(settings, key, value)
            ?: return tr("Unknown setting or value: ", "Impostazione o valore sconosciuti: ") + "$key = $value"
        // As on the glasses: "Keep level" just turned on, the head is straight now.
        if (key == "level" && !settings.levelOn && s.levelOn) calibrateNext = true
        update(s)
        refresh()
        SettingsList.items(settings, headLevel.available, systemScreenOff()).firstOrNull { it.key == key }?.let {
            overlay.showToast(it.label + ": " + it.options[it.value])
        }
        return null
    }

    private fun storageLine() = Format.size(offline.usedBytes) + tr(" used · ", " occupati · ") +
        Format.size(offline.freeBytes) + tr(" free", " liberi")

    private fun fetchTitle(id: String) {
        bg.execute {
            val info = runCatching { YouTube.info(id) }.getOrNull() ?: return@execute
            val item = YouTube.itemOf(info)
            handler.post {
                queue.update(item)
                saveQueue()
                refresh()
            }
        }
    }

    // ------------------------------------------------------------------ playback

    /**
     * Opens a video: extraction in the background, then the player. [startMs] null = from the history.
     * [keepMenu]: the menu stays open (a setting changed from there); [paused]: it does not start by itself.
     */
    private fun openVideo(item: VideoItem, startMs: Long?, fresh: Boolean = false, keepMenu: Boolean = false, paused: Boolean = false) {
        if (!fresh) {
            savePosition()
            retried = false
        }
        player.stop()
        renderer.clear()
        val token = ++loadToken
        current = item
        loaded = null
        loading = true
        errorMessage = ""
        overlay.progress = null
        overlay.status = tr("Loading the video…\n", "Carico il video…\n") + item.label
        startPaused = paused
        if (!keepMenu) menu.close()
        refresh()
        updatePower()
        val audioOnly = settings.audioOnly
        // Saved on the glasses: straight from the files, no Internet needed.
        offline.local(item.id, audioOnly)?.let {
            onLoaded(Result.success(it), startMs)
            return
        }
        val maxHeight = settings.maxHeight
        io.execute {
            val result = runCatching { YouTube.load(item.id, maxHeight, fresh, audioOnly) }
            handler.post { if (token == loadToken) onLoaded(result, startMs) }
        }
    }

    private fun onLoaded(result: Result<Loaded>, startMs: Long?) {
        loading = false
        val l = result.getOrElse {
            Log.w(TAG, "Extraction failed", it)
            showError(it.message ?: it.javaClass.simpleName)
            return
        }
        loaded = l
        current = l.item.copy(live = l.live)
        history.touch(current!!, System.currentTimeMillis())
        saveHistory()
        queue.update(l.item)
        val start = when {
            l.live -> 0
            startMs != null -> startMs
            settings.resume -> history.resumePoint(l.item.id)
            else -> 0
        }
        overlay.status = tr("Loading the video…\n", "Carico il video…\n") + l.item.label
        try {
            if (!l.hasPicture) clearPicture()
            player.open(sources.build(l), start, play = menu.screen == null && !startPaused)
        } catch (e: Exception) {
            Log.w(TAG, "Source not created", e)
            showError(tr("Cannot prepare the video: ", "Non riesco a preparare il video: ") + (e.message ?: e.javaClass.simpleName))
            return
        }
        refresh()
    }

    /** No picture ("Music only"): nothing on the display but the time bar, at the bottom. */
    private fun clearPicture() {
        renderer.clear()
        overlay.videoWidth = 0
        overlay.videoHeight = 0
        overlay.invalidate()
    }

    /** "Music only" changed during a video: opened again at the same point, with or without the picture. */
    private fun reopenCurrent() {
        val v = current ?: return
        if (v.live) {
            if (settings.audioOnly) clearPicture()
            return
        }
        val at = if (!loading && player.isReady) player.position else null
        val paused = !loading && player.isReady && !player.wantsToPlay
        openVideo(v, at, keepMenu = menu.screen != Screen.MESSAGE, paused = paused)
    }

    private fun showError(message: String) {
        errorMessage = message
        loading = false
        overlay.status = null
        overlay.progress = null
        player.stop()
        renderer.clear()
        menu.open(Screen.MESSAGE)
        refresh()
        updatePower()
    }

    override fun onReady() {
        overlay.status = null
        current?.let { overlay.showToast(it.label, 3000) }
        flashProgress(3000)
        refresh()
    }

    override fun onVideoSize(width: Int, height: Int) {
        renderer.videoWidth = width
        renderer.videoHeight = height
        overlay.videoWidth = width
        overlay.videoHeight = height
        glView.requestRender()
        overlay.invalidate()
    }

    override fun onStateChanged() {
        updateProgress()
        updatePower()
    }

    /**
     * Battery. The display stays on while a video with a picture plays or loads; otherwise for
     * "Display off after" (or the glasses' own time). With "Music only" a foreground service
     * lets the music go on with the display off, and the player keeps the processor (and the
     * Wi-Fi) awake while it plays. [fromPhone]: a request from the phone page, which turns the
     * display on when there is something to see.
     */
    private fun updatePower(fromPhone: Boolean = false) {
        val v = current
        val failed = errorMessage.isNotEmpty()
        val video = Power.keepScreenOn(
            hasVideo = v != null,
            failed = failed,
            loading = loading,
            wantsToPlay = player.wantsToPlay,
            picture = !settings.audioOnly && loaded?.hasPicture != false,
        )
        val now = SystemClock.uptimeMillis()
        // The time counts from when the video stops (paused, ended, closed).
        if (video || videoKept) lastActivity = now
        videoKept = video
        val timeout = settings.screenOffMs
        val hold = Power.holdMs(timeout, systemScreenOff())
        val awake = now - lastActivity < hold
        handler.removeCallbacks(powerCheck)
        if (awake && hold != Long.MAX_VALUE) handler.postAtTime(powerCheck, lastActivity + hold + 50)
        setWindowTimeout(if (timeout > 0) timeout else -1)
        val keep = video || awake
        if (keep != screenKept) {
            screenKept = keep
            if (keep) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        val background = Power.playInBackground(v != null, failed, settings.audioOnly)
        if (background && v != null) {
            when {
                // Android starts the service only while the app is on screen: otherwise at the next onResume.
                !serviceOn && resumed -> {
                    serviceOn = PlaybackService.start(this, v.label)
                    serviceTitle = v.label
                }
                serviceOn && serviceTitle != v.label -> {
                    PlaybackService.update(this, v.label)
                    serviceTitle = v.label
                }
            }
        } else if (serviceOn) {
            PlaybackService.stop(this)
            serviceOn = false
        }
        player.wakeMode = when {
            !serviceOn -> C.WAKE_MODE_NONE
            loaded?.offline == true -> C.WAKE_MODE_LOCAL
            else -> C.WAKE_MODE_NETWORK
        }

        if (fromPhone) {
            val pm = getSystemService(PowerManager::class.java) ?: return
            if (Power.wakeForPhone(pm.isInteractive, video, background, serviceOn, loading || player.wantsToPlay)) {
                // Still the way for an app to turn the display on by itself; the lock ends after 3 s.
                @Suppress("DEPRECATION")
                val flags = PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP
                pm.newWakeLock(flags, "YTLite:phone").acquire(3_000)
            } else if (pm.isInteractive && timeout > 0 && !keep) {
                // "Display off after" counts from this request too: Android counts its time
                // again when a lock like this one goes (the request is not a touch for Android).
                @Suppress("DEPRECATION")
                val flags = PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ON_AFTER_RELEASE
                pm.newWakeLock(flags, "YTLite:phone").apply {
                    acquire(1_000)
                    release()
                }
            }
        }
    }

    /**
     * The glasses' own display timeout would keep the display on longer than "Display off
     * after": the window asks Android for a shorter time ([ms]; -1: the system's), through a
     * field of the window that Android does not list for apps. Without it, the longer time
     * stays (the display is kept on at least as long as chosen, through FLAG_KEEP_SCREEN_ON).
     */
    @SuppressLint("DiscouragedPrivateApi", "PrivateApi")
    private fun setWindowTimeout(ms: Long) {
        if (windowTimeout == ms) return
        windowTimeout = ms
        try {
            val lp = window.attributes
            WindowManager.LayoutParams::class.java.getField("userActivityTimeout").setLong(lp, ms)
            window.attributes = lp
        } catch (e: ReflectiveOperationException) {
            Log.w(TAG, "Display timeout not set", e)
        }
    }

    /** The glasses' own display timeout, in ms (0 if unknown). */
    private fun systemScreenOff(): Long =
        runCatching { SystemSettings.System.getLong(contentResolver, SystemSettings.System.SCREEN_OFF_TIMEOUT) }.getOrDefault(0L)

    override fun onFinished() {
        current?.let {
            history.setPosition(it.id, 0)
            saveHistory()
            // "Repeat: the whole queue": the video that ended goes back to the end of the queue (alone, it starts again).
            if (settings.repeatValue == Choices.REPEAT_ALL && !it.live) {
                queue.add(it)
                saveQueue()
            }
        }
        if (!nextInQueue()) {
            overlay.showToast(tr("End of the video", "Fine del video"))
            closeVideo()
        }
    }

    override fun onFailed(message: String, expired: Boolean) {
        val v = current ?: return
        if (loaded?.offline == true) {
            showError(
                tr(
                    "The saved video cannot be read: delete it from \"Offline videos\" and download it again.",
                    "Il video salvato non si riesce a leggere: eliminalo da \"Video offline\" e scaricalo di nuovo.",
                ),
            )
            return
        }
        if (expired && !retried) {
            // Expired addresses (the video was paused for hours): new extraction, same point.
            retried = true
            val at = player.position
            Log.i(TAG, "Stream expired, extracting again from ${Format.time(at)}")
            openVideo(v, at, fresh = true)
            return
        }
        showError(message)
    }

    private fun nextInQueue(): Boolean {
        val next = queue.next() ?: return false
        saveQueue()
        openVideo(next, null)
        return true
    }

    private fun closeVideo() {
        savePosition()
        ++loadToken
        player.stop()
        current = null
        loaded = null
        loading = false
        errorMessage = ""
        renderer.clear()
        overlay.status = null
        overlay.progress = null
        menu.open(Screen.HOME)
        refresh()
        updatePower()
    }

    private fun savePosition() {
        val v = current ?: return
        if (loading || !player.isReady || v.live) return
        history.setPosition(v.id, player.position)
        saveHistory()
    }

    private fun saveQueue() = queueFile.write(queue.toJson())
    private fun saveHistory() = historyFile.write(history.toJson())

    override fun play(command: PlayCommand) {
        if (current == null || loading || !player.isReady) {
            if (command == PlayCommand.MENU) openMenu()
            if (command == PlayCommand.NEXT_VIDEO) nextInQueue()
            return
        }
        when (command) {
            PlayCommand.TOGGLE -> player.toggle()
            PlayCommand.PLAY -> player.play()
            PlayCommand.PAUSE -> player.pause()
            PlayCommand.FORWARD -> player.seekBy(10_000)
            PlayCommand.BACKWARD -> player.seekBy(-10_000)
            PlayCommand.RESTART -> player.seekTo(0)
            PlayCommand.NEXT_VIDEO -> {
                nextInQueue()
                return
            }
            PlayCommand.MENU -> {
                openMenu()
                return
            }
        }
        if (!player.wantsToPlay) savePosition()
        flashProgress()
    }

    private fun flashProgress(ms: Long = 2500) {
        showProgressUntil = SystemClock.uptimeMillis() + ms
        updateProgress()
    }

    private fun updateProgress() {
        val v = current
        val ready = v != null && !loading && player.isReady
        val buffering = ready && player.wantsToPlay && player.isBuffering
        // With no picture ("Music only") the time bar is all there is: always visible.
        val noPicture = loaded?.hasPicture == false || (v != null && settings.audioOnly)
        val visible = ready && (settings.progress || noPicture || !player.wantsToPlay || buffering || SystemClock.uptimeMillis() < showProgressUntil)
        // Whole seconds, like the time shown: the bar is drawn again once a second, not 4 times.
        overlay.progress = v?.takeIf { visible }?.let {
            OverlayView.Progress(player.position / 1000 * 1000, player.duration, !player.wantsToPlay, it.label)
        }
        if (ready) overlay.status = if (buffering && menu.screen == null) tr("Waiting for the network…", "Attendo la rete…") else null
    }

    /** Time bar 4 times a second (every 5 s with the app off screen); position saved every 5 seconds. */
    private val ticker = object : Runnable {
        override fun run() {
            updateProgress()
            when (menu.screen) {
                Screen.INFO, Screen.PAUSE, Screen.HOME, Screen.PHONE, Screen.DISPLAY, Screen.DOWNLOADS, Screen.DOWNLOAD -> refresh()
                else -> Unit
            }
            val now = SystemClock.uptimeMillis()
            if (now - lastSave > 5000) {
                lastSave = now
                if (player.isPlaying) savePosition()
            }
            handler.postDelayed(this, if (resumed) 250 else 5_000)
        }
    }

    // ------------------------------------------------------------------ settings and menu

    private fun applySettings() {
        val s = settings
        renderer.params = RenderParams(
            style = s.styleValue,
            background = s.backgroundValue,
            brightness = s.brightnessValue,
            fill = s.fillScreen,
            level = s.levelOn && headLevel.available,
        )
        overlay.fillScreen = s.fillScreen
        overlay.level = s.levelOn && headLevel.available
        player.videoEnabled = !s.audioOnly
        player.repeatOne = s.repeatValue == Choices.REPEAT_ONE
        updateLevelSensor()
        glView.requestRender()
        overlay.invalidate()
    }

    // ------------------------------------------------------------------ keep level

    /** The sensor runs only while the app is on screen and "Keep level" is on. */
    private fun updateLevelSensor() {
        if (resumed && settings.levelOn) headLevel.start() else headLevel.stop()
        if (!headLevel.running) renderer.levelAngle = 0f
    }

    private fun onTilt(tilt: Float) {
        if (calibrateNext) {
            calibrateNext = false
            update(settings.copy(levelStraight = tilt))
            overlay.showToast(tr("Straight position saved", "Posizione dritta salvata"), 2000)
        }
        val angle = LevelMath.correction(tilt, settings.levelStraight, settings.levelReversed)
        // Redraw only for a visible change: with the video paused, frames don't arrive by themselves.
        if (kotlin.math.abs(angle - renderer.levelAngle) >= 0.2f) {
            renderer.levelAngle = angle
            glView.requestRender()
        }
    }

    private fun update(s: Settings) {
        val serverChanged = s.server != settings.server || s.needCode != settings.needCode
        val audioChanged = s.audioOnly != settings.audioOnly
        settings = s
        I18n.choice = Choices.LANGUAGE.value(s.language)
        prefs.save(s)
        applySettings()
        if (serverChanged) updateServer()
        if (audioChanged) reopenCurrent()
        updatePower()
    }

    private fun appState() = AppState(
        settings = settings,
        address = if (settings.server) currentAddress() else null,
        serverError = serverError,
        code = code,
        queue = queue.items,
        history = history.entries,
        current = current?.label,
        positionMs = if (player.isReady) player.position else 0,
        durationMs = if (player.isReady) player.duration else 0,
        message = errorMessage,
        info = infoLines(),
        levelSensor = headLevel.available,
        tilt = headLevel.tilt?.takeIf { headLevel.running }?.let { LevelMath.wrap(it - settings.levelStraight) },
        downloads = offline.entries,
        download = downloadPage?.let { offline.get(it) },
        confirmDelete = confirmDelete,
        currentDownload = current?.let { offline.get(it.id) },
        currentLive = current?.live == true,
        storage = storageLine(),
        systemScreenOffMs = if (menu.screen == Screen.DISPLAY) systemScreenOff() else 0,
    )

    private fun infoLines(): List<String> {
        val dm = resources.displayMetrics
        val v = current
        val l = loaded
        val none = tr("none", "nessuno")
        return listOf(
            "Video: " + (v?.let { "${it.label} (${it.id})" } ?: none),
            tr("Stream: ", "Flusso: ") + (l?.description ?: "-"),
            tr("Image: ", "Immagine: ") + (if (player.width > 0) "${player.width}x${player.height}" else "-") +
                " · ${renderer.fps} " + tr("frames/s", "fotogrammi/s"),
            tr("Position: ", "Posizione: ") + "${Format.time(player.position)} / ${Format.time(player.duration)} · buffer ${player.buffered / 1000} s",
            tr("Phone: ", "Telefono: ") + when {
                !settings.server -> tr("off", "spento")
                serverError != null -> tr("error", "errore") + " ($serverError)"
                else -> currentAddress() ?: tr("no network", "nessuna rete")
            },
            "Display ${dm.widthPixels}x${dm.heightPixels} · " + tr("last key: ", "ultimo tasto: ") + lastKey.ifBlank { none },
            tr("Tilt: ", "Inclinazione: ") + when {
                !headLevel.available -> tr("no sensor", "nessun sensore")
                !headLevel.running -> tr("off", "spenta") + " (" + headLevel.sensorName + ")"
                else -> "%+.1f° · ".format(java.util.Locale.ROOT, LevelMath.wrap((headLevel.tilt ?: 0f) - settings.levelStraight)) +
                    tr("video turned ", "video girato ") + "%+.1f°".format(java.util.Locale.ROOT, renderer.levelAngle)
            },
            tr("Sensors: ", "Sensori: ") + headLevel.allSensors.joinToString(", ").ifBlank { none },
            tr("Offline videos: ", "Video offline: ") + "${offline.entries.count { it.done }} · " + storageLine(),
            tr("Version ", "Versione ") + "${BuildConfig.VERSION_NAME} · NewPipeExtractor ${BuildConfig.NEWPIPE_VERSION}",
        )
    }

    private fun refresh() {
        val screen = menu.screen
        router.menuOpen = screen != null
        if (screen == null) {
            overlay.page = null
            updateProgress()
            return
        }
        val page = Pages.page(screen, appState())
        overlay.page = page
        overlay.selected = menu.selected(page.rows)
    }

    private fun openMenu() {
        if (current == null) {
            menu.open(Screen.HOME)
        } else {
            if (!loading) {
                player.pause()
                savePosition()
            }
            menu.open(Screen.PAUSE)
        }
        refresh()
    }

    private fun closeMenu() {
        menu.close()
        if (current != null && player.isReady) {
            player.play()
            flashProgress()
        } else if (current == null) {
            menu.open(Screen.HOME)
        }
        refresh()
    }

    override fun menu(action: MenuAction) {
        val screen = menu.screen ?: return
        val page = Pages.page(screen, appState())
        when (val e = menu.handle(action, page.rows)) {
            is MenuEffect.Select -> select(e.id)
            MenuEffect.RootBack -> rootBack(screen)
            MenuEffect.Close -> if (screen == Screen.PAUSE) closeMenu()
            MenuEffect.None -> Unit
        }
        refresh()
    }

    private fun rootBack(screen: Screen) {
        when (screen) {
            Screen.PAUSE -> closeMenu()
            Screen.HOME -> {
                savePosition()
                finish()
            }
            Screen.MESSAGE -> closeVideo()
            else -> if (current != null) menu.open(Screen.PAUSE) else menu.open(Screen.HOME)
        }
    }

    private fun select(id: String) {
        val s = settings
        when {
            id == "resume" -> closeMenu()
            id == "restart" -> {
                player.seekTo(0)
                closeMenu()
            }
            id == "next" -> if (!nextInQueue()) overlay.showToast(tr("The queue is empty", "La coda è vuota"))
            id == "close" || id == "home" -> closeVideo()
            id == "retry" -> current?.let { openVideo(it, null, fresh = true) }
            id == "back" -> if (menu.depth > 1) menu.pop() else rootBack(menu.screen ?: Screen.HOME)
            id == "queue" -> menu.push(Screen.QUEUE)
            id == "history" -> menu.push(Screen.HISTORY)
            id == "downloads" -> menu.push(Screen.DOWNLOADS)
            id.startsWith("d:") -> {
                downloadPage = id.substringAfter(':')
                confirmDelete = false
                menu.push(Screen.DOWNLOAD)
            }
            id == "dl_watch" -> downloadPage?.let { offline.get(it) }?.let { openVideo(it.item, null) }
            id == "dl_retry" -> downloadPage?.let { offline.retry(it) }
            id == "dl_delete" -> confirmDelete = true
            id == "dl_delete_yes" -> {
                confirmDelete = false
                val label = downloadPage?.let { offline.get(it) }?.item?.label.orEmpty()
                val problem = downloadPage?.let { removeDownload(it) }
                if (problem != null) {
                    overlay.showToast(problem)
                } else {
                    overlay.showToast(tr("Deleted: ", "Eliminato: ") + label)
                    menu.pop()
                }
            }
            id == "download" -> current?.let { v ->
                val e = offline.get(v.id)
                when {
                    e == null || e.state == DownloadState.FAILED -> startDownload(v)?.let { overlay.showToast(it) }
                    e.done -> overlay.showToast(tr("Already saved: it plays without Internet.", "Già salvato: si vede anche senza Internet."))
                    else -> overlay.showToast(tr("Downloading: ", "Scaricamento: ") + Pages.downloadValue(e))
                }
            }
            id == "display" -> menu.push(Screen.DISPLAY)
            id == "playback" -> menu.push(Screen.PLAYBACK)
            id == "phone" -> menu.push(Screen.PHONE)
            id == "info" -> menu.push(Screen.INFO)
            id == "quit" -> {
                savePosition()
                finish()
            }
            id.startsWith("h:") -> history.entries.getOrNull(id.substringAfter(':').toIntOrNull() ?: -1)?.let { openVideo(it.item, null) }
            id.startsWith("q:") -> queue.take(id.substringAfter(':').toIntOrNull() ?: -1)?.let {
                saveQueue()
                openVideo(it, null)
            }
            id == "clear_queue" -> {
                queue.clear()
                saveQueue()
                overlay.showToast(tr("Queue cleared", "Coda svuotata"))
            }
            id == "clear_history" -> {
                clearHistory()
                overlay.showToast(tr("History cleared", "Cronologia svuotata"))
            }
            id == "language" -> update(s.copy(language = Choices.LANGUAGE.next(s.language)))

            id == "style" -> update(s.nextStyle())
            id == "background" -> update(s.nextBackground())
            id == "brightness" -> update(s.copy(brightness = Choices.BRIGHTNESS.next(s.brightness)))
            id == "size" -> update(s.copy(size = Choices.SIZE.next(s.size)))
            id == "screenOff" -> update(s.copy(screenOff = Choices.SCREEN_OFF.next(s.screenOff)))
            id == "level" -> {
                if (!s.levelOn) calibrateNext = true      // just turned on: the head is straight now
                update(s.copy(level = Choices.LEVEL.next(s.level)))
            }
            id == "level_calibrate" -> {
                calibrateNext = true
                if (!headLevel.running) updateLevelSensor()
            }
            id == "quality" -> update(s.copy(quality = Choices.QUALITY.next(s.quality)))
            id == "resume_pos" -> update(s.copy(resume = !s.resume))
            id == "audio_only" -> update(s.copy(audioOnly = !s.audioOnly))
            id == "repeat" -> update(s.copy(repeat = Choices.REPEAT.next(s.repeat)))
            id == "progress" -> update(s.copy(progress = !s.progress))
            id == "server" -> update(s.copy(server = !s.server))
            id == "need_code" -> update(s.copy(needCode = !s.needCode))
            id == "new_code" -> {
                code = prefs.newCode()
                updateServer()
                overlay.showToast(tr("New code: ", "Nuovo codice: ") + code)
            }
        }
    }

    // ------------------------------------------------------------------ keys and lifecycle

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return super.dispatchKeyEvent(event)
        val down = event.action == KeyEvent.ACTION_DOWN
        if (down) touched()
        if (down && event.repeatCount == 0) {
            lastKey = KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_") + tr(" from ", " da ") + (event.device?.name ?: "?")
        }
        if (router.onKey(event.keyCode, down, event.repeatCount, event.eventTime)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) touched()
        return super.dispatchTouchEvent(event)
    }

    /** A key or a touch: "Display off after" starts again. */
    private fun touched() {
        lastActivity = SystemClock.uptimeMillis()
        if (!screenKept && settings.screenOffMs != 0L) updatePower()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        lastActivity = SystemClock.uptimeMillis()
        updateLevelSensor()
        glView.onResume()
        hideSystemBars()
        refresh()
        // Back on screen: the time bar at full pace again, and the "Music only" service if it could not start.
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        updatePower()
    }

    override fun onPause() {
        super.onPause()
        // Leaving the app (or the display turning off) stops the video; on return it is paused,
        // one tap to resume. "Music only" goes on, kept alive by its service.
        if (current != null && !loading && !serviceOn) player.pause()
        savePosition()
        resumed = false
        updateLevelSensor()
        glView.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        if (Build.VERSION.SDK_INT >= 33) {
            (backCallback as? OnBackInvokedCallback)?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        }
        server?.stop()
        server = null
        io.shutdownNow()
        bg.shutdownNow()
        offline.stop()
        if (serviceOn) PlaybackService.stop(this)
        player.release()
    }

    companion object {
        private const val TAG = "YTLite"
        const val PORT = 8080
    }
}
