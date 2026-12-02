# YT Lite: lightweight YouTube for Rokid Glasses

A minimal YouTube client for the glasses, **controlled from your phone**. A small server runs
on the glasses: from the phone's browser you paste a link and that exact video starts, or you
search for a video, queue it and control it (pause, forward, back, seek bar, speed, volume).

[Italiano](README.it.md) · License: [GPL-3.0](COPYING)

![YT Lite through the lens](screenshots/lens-video.png)

- **Everything on the glasses.** No PC, no account, no keys. YouTube is read with
  [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor), the same engine as the
  NewPipe app, and the video goes through Android's player (ExoPlayer) with hardware decoding.
- **Lightweight.**
  - The APK is 3 MB.
  - While playing, the app uses about 50 MB of memory, where a WebView would use 150-250.
  - By default the video is 360p, because the display is 480 pixels wide.
- **Green display.** The image becomes shades of a single color on the graphics card, and black
  stays transparent. There are three styles: Normal, High contrast and Outlines.
- **No ads**, because there is no YouTube player.
- **Offline videos.** Save a video on the glasses and watch it without Internet: on a plane, on
  the train, away from Wi-Fi.
- **Music only and Repeat.** Just the audio, also with the display off, and a video or the
  whole queue round and round.
- **Easy on the battery.** The display stays on only while a video plays, and the Wi-Fi
  downloads in bursts: see [Battery](#battery).
- **Settings from the phone too**, with the same choices as the glasses' menus.
- **English and Italian**, on the glasses and on the phone page.

| On the glasses | On the phone |
|:---:|:---:|
| <img src="screenshots/video.png" width="300" alt="A video on the glasses"> | <img src="screenshots/phone.png" width="260" alt="The phone page"> |

## Contents

- [How it works](#how-it-works)
- [Installing](#installing)
- [From the phone](#from-the-phone)
- [On the glasses](#on-the-glasses)
- [Queue and history](#queue-and-history)
- [Offline videos](#offline-videos)
- [Music only and Repeat](#music-only-and-repeat)
- [Battery](#battery)
- [When YouTube changes](#when-youtube-changes)
- [Troubleshooting](#troubleshooting)
- [What was tested](#what-was-tested)
- [For developers](#for-developers)

## How it works

```
  Phone (browser)                       Glasses: "YT Lite" app
  ──────────────────                    ───────────────────────────────────────────────
  http://glasses-IP:8080  ──Wi-Fi──►    server (port 8080, 4-digit code)
   paste a link · search                 ├─ NewPipeExtractor: link → video/audio streams, search
   play/pause · ±10/30 s · seek bar      ├─ ExoPlayer: 360p H.264 video + AAC audio, in chunks
   speed · volume · queue                └─ OpenGL: shades of green, black = transparent
                                                    ▲
                                         YouTube ───┘ (directly, over the Internet)
```

The phone is only a remote control: the video goes from YouTube straight to the glasses.

## Installing

1. On the PC: double-click **`build-apk.bat`**. It creates `apk\YTLite.apk`, about 3 MB.
   - You need Android Studio (for the JDK and the Android SDK).
   - The first time, Gradle downloads the libraries.
2. Copy the APK to the glasses and install it the way you usually do.
   - The APK holds no keys and no personal data.
3. Connect the glasses to the **same Wi-Fi network as the phone**, or to the **phone's
   hotspot**.
4. Open **YT Lite**. At the top is the address to open on the phone, with the code:

<img src="screenshots/start.png" width="300" alt="Start page">

## From the phone

Open the address you see on the glasses in the phone's browser, for example
`http://192.168.1.23:8080`. The first time, the page asks for the **4-digit code** shown on the
glasses, then remembers it.

It's worth adding the page to the home screen ("Add to Home screen"), so it becomes an icon.

**What's on the page:**

| Part | What it does |
|---|---|
| **Now playing** | Thumbnail, title, channel and format (for example "360p avc1 + audio mp4a 128k"). **⬇ Download** saves it on the glasses: see [Offline videos](#offline-videos). |
| Seek bar | Drag it to go anywhere. |
| −30, −10, ⏯, +10, +30 | Back and forward by 30 or 10 seconds, play/pause. |
| ⏮ Restart · ⏹ Close · ⏭ Next | Starts over; closes the video; moves to the first in the queue. |
| Speed | From 0.5× to 2×. |
| 🔉 / 🔊 | The glasses' volume. |
| ♪ Music only · 🔁 Repeat | See [Music only and Repeat](#music-only-and-repeat). |
| **Paste a link** | **Watch now**, **Queue** or **Download**. |
| **Search** | Results with thumbnails. ▶ watches right away, ＋ queues, ⬇ downloads. At the bottom there is "More results". |
| **Queue** / **History** / **Offline** | See [below](#queue-and-history) and [Offline videos](#offline-videos). |
| **Glasses settings** | At the bottom, tap to open: the same settings as the glasses' menus (Display, Playback, Language), one button per option. They change on the glasses at once, and the page follows the changes made on the glasses. The server and the code stay on the glasses only: changed from the phone, they could cut it off. |

Three notes on links:
- **Formats.** Any YouTube link works:
  - `youtube.com/watch?v=…`, `youtu.be/…`, Shorts and live streams (`/live/…`), `m.` and `music.`;
  - also the whole text copied with the "Share" button of the YouTube app.
- **Starting point.** If the link contains a time (`&t=90`, `?t=1m30s`), the video starts
  there.
- **Playlists.** A playlist link (`list=…`) alone is not enough: you need a link to a video.

**Pasting is not automatic.** The page is plain HTTP, and on HTTP browsers don't let pages read
the clipboard: long-press the box and choose "Paste".

**Sending straight from the YouTube app.** With an HTTP shortcuts app, for example "HTTP
Shortcuts" for Android, you can send a video to the glasses from the **Share** button, without
opening the page. The address to call, with the GET method, is:

```
http://glasses-IP:8080/api/open?c=CODE&url={shared text}
```

Add `&queue=1` to queue it instead of watching it right away. To save it on the glasses
instead, call `http://glasses-IP:8080/api/download?c=CODE&url={shared text}`.

## On the glasses

| | During a video | In the menu |
|---|---|---|
| **Tap** | Pause / resume | Choose |
| **Swipe** | ±10 s (holding keeps going) | Item up / down |
| **BACK** | Menu (the video pauses) | Previous page |
| Headphones / media keys | Play/pause · forward/back · "next" = next in queue | — |

The volume can also be set with the glasses' buttons. When paused, the time bar appears with the
title:

<img src="screenshots/paused.png" width="300" alt="Paused">

**The menu** (BACK during a video):

| Item | What it does |
|---|---|
| Resume / Start over | |
| Next in queue | Moves to the first video in the queue. |
| Queue / History | Lists: tap a video to watch it. |
| Download for offline | Saves the video playing on the glasses. Next to it: how far it got, or "saved". |
| Offline videos | The saved videos: see [Offline videos](#offline-videos). |
| Display | Style, background, brightness, size and when the display turns off. The video stays visible behind. |
| Playback | Maximum quality, Music only, Repeat, "Resume where you left off" and an always-visible time bar. |
| Phone | Server on/off, code yes/no, new code. |
| Information | Video and format, frames per second, buffer, address, last key received, head tilt, the sensors on the glasses. |
| Close the video / Quit | |

The home page also has **Language · Lingua**: Automatic (the system language), English or
Italiano. The label is written in both languages, so it can be found whichever one is set. The
phone page follows the language of the glasses.

<img src="screenshots/menu.png" width="300" alt="Menu"> <img src="screenshots/home.png" width="300" alt="Home page with the history">

**Display** (from the left): Normal, High contrast, Outlines and the page with "Background:
Always dark":

![Styles](screenshots/styles.png)

| Option | Values | Notes |
|---|---|---|
| Style | Normal, High contrast, Outlines | "High contrast" turns off the dark tones, so you see more through the lens. "Outlines" keeps only the edges. |
| Background | Like the video, Always dark, Always inverted | "Always dark" inverts bright scenes (slides, white pages, tutorials), so the background stays transparent. |
| Brightness | 25-100% | |
| Size | Fit, Full screen | |
| Display off after | System, 15 s, 30 s, 1 min, 5 min, 10 min, Never | When no video plays (paused, menu pages, Music only); during a video the display stays on. "System" is the glasses' own time, shown next to it. Counted from the last touch or request from the phone. |
| Keep level | Off, On, On (reversed) | Turns the video against the sideways tilt of your head, with the gravity sensor, up to 30°, so it stays level with the world. The video is a little smaller, so it always fits. "Calibrate: head straight" sets the straight position and shows the live tilt. If the video turns the wrong way, choose "On, reversed". |

**Maximum quality**: 144p, 240p, **360p** (default), 480p or 720p.
- The app prefers H.264 (avc1), which decodes in hardware everywhere.
- Audio is AAC at 128 kbit/s, on the original track if the video is dubbed.
- A new quality applies from the next video.

**Live streams**: they work, through HLS.

## Queue and history

- **Queue.**
  - Filled from the phone, with "Queue" on a link or on a result.
  - When a video ends, the first in the queue starts by itself.
  - It stays saved even when the app is closed.
  - From the phone each video can be watched right away, moved up or removed.
- **History.** The last 50 videos, with the **point where you stopped**.
  - Opening a video again resumes from there, if "Resume where you left off" is on.
  - Except for videos just started (less than 10 s) or nearly finished (last 15 s), which start
    over.
  - The last 5 are on the glasses' home page, all of them in "History", both on the glasses
    and on the phone.

## Offline videos

Save a video on the glasses, and it plays without Internet.

- **To save one:**
  - on the glasses, during the video: menu → **Download for offline**;
  - from the phone: **⬇ Download** on the video playing, on a pasted link, on a search result or
    on a video in the history.
- **The download:**
  - one video at a time, in the background: you can keep watching something else;
  - at the "Maximum quality" of the moment (360p by default), H.264 with AAC audio, like
    streaming;
  - in pieces of at most 2 MB, as when streaming (see [What was tested](#what-was-tested));
  - it goes on while the app is open. Closed halfway, the app continues from where it stopped
    the next time it opens;
  - after a network error it tries again by itself a few times, then shows "error" with the
    reason; **Try again** continues from where it stopped.
- **Watching:** a saved video plays from the file every time, also with Internet, from the
  queue, the history or a link: it starts at once and uses no data. On the phone and in
  Information the format reads "offline · 360p …".
- **The list:** home page → **Offline videos**: the duration once saved, the percentage while it
  downloads, the space used and free. Tap a video for its page: **Watch**, **Try again**,
  **Delete** (or **Cancel the download**). Deleting asks for a second tap. From the phone:
  the **Offline** tab, with ▶, ＋, ✕ and ↻.
- **Size:** a 10-minute video at 360p takes about 30 MB; with
  [Music only](#music-only-and-repeat) only the audio is saved, about 1 MB a minute.
- **Where:** `Android/data/it.rokidyoutube/files/downloads/<video id>/` in the glasses' memory,
  one folder per video (`video.mp4` and `audio.m4a`). Uninstalling the app deletes them.
- **What cannot be saved:** live streams, and the rare videos that YouTube gives only in pieces
  (some just uploaded): the app says so.

## Music only and Repeat

In **Playback** on the glasses, or on the phone page: the two buttons below the controls, or
"Glasses settings".

- **Music only (no picture).**
  - Only the audio stream is downloaded: less data and battery. The display stays dark
    (transparent through the lens), with only the time bar.
  - It goes on **with the display off** (after the glasses' timeout, or with the power button)
    and with another app in front: a "YT Lite · Music only" notification keeps it alive. Pause,
    play, next and the rest work from the phone page, and the display stays off.
  - Turned on or off during a video, the video opens again at the same point.
  - New offline downloads save only the audio, which is much smaller. A video already saved
    with the picture plays only its audio.
- **Repeat.**

  | Value | At the end of a video |
  |---|---|
  | Off | The next in the queue, or the video closes. |
  | This video | It starts again, with no pause. |
  | The whole queue | The video goes back to the end of the queue and the next starts: the queue goes round and round. With an empty queue, the same video starts again. |

## Battery

What uses the most battery, and what to do about it:

| What | Advice |
|---|---|
| The display | **Display off after** 15 or 30 s. **Brightness** 50% or less (it is 100% by default). **Style** "High contrast" or "Outlines": fewer pixels lit. **Size** "Fit": the bands stay off. |
| Just listening | **Music only**: no picture, less data, and it goes on with the display off. |
| The Wi-Fi | **Offline videos**, downloaded while the glasses charge, play with no network. **240p** if the Wi-Fi is weak. |
| The phone page | Close it, or lock the phone, when you don't need it: while it is open it asks the glasses for news, every second while a video plays and every 3 s otherwise. |
| "Keep level" | Off if you don't need it: it reads the sensor all the time. |

What the app does by itself:
- **The display is kept on only while a video plays.** Paused, on the menu pages, after an error
  or with Music only, it turns off after "Display off after" (by default the glasses' own
  timeout). A video started from the phone turns it on again.
- **The Wi-Fi downloads in bursts.** The buffer fills up to 2 minutes, then waits until 30
  seconds are left: at 360p, about 6 MB at a time and then over a minute of rest, instead of a
  small piece every 15 seconds.
- **Nothing is drawn again when nothing changes.** The menu and the time bar are drawn only when
  they change (the time bar once a second), and "Always dark" measures the brightness on 1
  frame in 4.

## When YouTube changes

YouTube changes the way it serves videos every now and then, and then NewPipeExtractor needs
updating.

**The symptom**: every video gives an error like "YouTube answered in a way the app does not
understand".

**What to do:**
1. Look up the latest version at
   [github.com/TeamNewPipe/NewPipeExtractor/releases](https://github.com/TeamNewPipe/NewPipeExtractor/releases).
2. In `app\build.gradle.kts` change the line `val newpipe = "v0.27.0"` to the new version.
3. Run `build-apk.bat` again and reinstall the APK. Queue, history and settings are kept.

`build-apk.bat` also checks by itself that the APK doesn't use Java methods that the **glasses'
Android 12** lacks. New versions of the library sometimes add some, and on the glasses the app
would stop with "No static method…". If "WARNING" appears, the APK must be fixed before copying
it: see [For developers](#for-developers).

Before copying the APK you can check that it works on the PC (Internet needed):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest --tests *NetworkTest* -PnetworkTests=1
```

## Troubleshooting

| Problem | What to do |
|---|---|
| The phone can't open the page | Same Wi-Fi network? Some routers ("guest" networks, company Wi-Fi) isolate devices from each other. The **phone's hotspot** always works: connect the glasses to the hotspot and open the address shown. |
| "Wi-Fi not connected" on the glasses | The glasses have no network address: connect them to Wi-Fi. |
| "Wrong code" | Type the code shown on the glasses. Change it in Phone → New code; turn it off with "Ask for the code: No". |
| "Video not available" | Private, removed, age-restricted (an account is needed) or blocked in your country. |
| "YouTube asks you to confirm you are not a bot" | It happens with too many requests from the same network: wait a few minutes. |
| Every video gives an error | [When YouTube changes](#when-youtube-changes). |
| "No static method…", "No virtual method…" or "This APK uses a function the glasses' Android does not have" | The library uses a Java method that Android 12 lacks: it must be added to the automatic fix, see [For developers](#for-developers). |
| "Waiting for the network…" often | Slow Wi-Fi: lower the quality to 240p or 144p. |
| "Not enough space on the glasses" | The video does not fit, with 100 MB left free: delete some offline videos, lower the quality or save only the audio (Music only). |
| "YouTube gives this video only in pieces, so it cannot be saved" | It happens with some videos just uploaded: try again in a few days. |
| "The saved video cannot be read" | The file is damaged or was deleted by hand: delete it from "Offline videos" and download it again. |
| A download stays "waiting" | Downloads go one at a time, in order. They continue only while the app is open. |
| The display turns off on the menu or with the video paused | The app keeps the display on only while a video plays, to save battery. To keep it on longer: Display → Display off after. A tap on the touchpad turns it on. |
| "Music only" stops with the display off | Android closed the app. Check that the "YT Lite · Music only" notification appears; some systems close apps in the background anyway. |
| "This format cannot be decoded" | Try another quality: it changes the chosen format. |
| Faint image | Brightness 100%. |
| It covers too much of the view | Style "High contrast" or "Outlines", or a lower Brightness. |
| A touchpad key does nothing | Menu → Information → "last key", to see what arrives. |

## What was tested

**On Rokid glasses:** every APK is tested on the glasses before it is released.

**On the Android 12L emulator (API 32, the glasses' version), 480×640, with the release APK and
the real YouTube:** all the tests below, plus reproducing the "No static method decode…" error
with an APK without the fix. The first tests had only been run on Android 17: that is how the
error slipped through.

**On the Android 17 emulator (480×640), with the release APK and the real YouTube:**
- a pasted link with `&t=90`: the video starts at 1:30 in about 3 seconds;
- search from the phone (about 0.5 s), ▶ and ＋ queue, "Next", end of video → queue;
- every command:
  - pause, ±10/30 s, the seek bar (jump to 5:00 in under a second);
  - speed 1.5×, volume and closing the video;
- wrong code (401);
- live streams (HLS) and Shorts;
- history with resuming from the point left, also after restarting the app;
- simulated touchpad keys;
- error page (non-existent video);
- memory while playing: 48-51 MB.

**Offline videos, Music only and Repeat (1.2.0), on the Android 16 emulator (480×640), with the
debug APK and the real YouTube:**
- a 10-minute video saved from the phone page (28.5 MB in about 15 s), then the network turned
  off: it plays from the file, and the jump to 5:00 is immediate;
- "Music only" turned on halfway: it goes on from the same point, only the audio, display dark;
- "Repeat: this video": at the end it starts again; "Repeat: the whole queue": the video that
  ended goes back to the end of the queue;
- "Music only" with streaming: only the audio stream;
- a download with "Music only": only `audio.m4a` (300 KB for 19 s);
- deleting: refused while the video is playing from the file, then the folder is removed;
- the pages on the glasses and on the phone.

**Battery and settings from the phone (1.2.0), on the Android 16 emulator (480×640), with the
debug APK and the real YouTube:**
- the display turns off by itself after the timeout on the home page and with the video paused,
  stays on while a video plays, and turns on when a video is started from the phone;
- "Display off after", measured: 15 s with the system at 5 min, off after 16 s; 1 min with the
  system at 15 s, off after 62 s; 30 s with a touchpad key after 20 s, off after 52 s; Never, still
  on after 60 s; 15 s after pausing a video from the phone, off after 16 s; System, the glasses'
  15 s;
- the home page with nothing happening: 4 frames drawn in 10 seconds;
- the Wi-Fi traffic every 5 s with a 360p video: 6 MB at the start, then 85 s with nothing, then
  4 MB;
- Music only with the display off: the music goes on (with the player's wake and Wi-Fi locks),
  pause and play from the phone without turning the display on; Music only turned off from the
  phone: the display turns on and the video goes on from the same point;
- with a video playing, the player holds no wake lock of its own: the display on is enough;
- the phone page: 1 request a second while a video plays, 1 every 3 s otherwise;
- settings from the phone: brightness, the page following a change made on the glasses, the
  language (the page loads again in Italian).

**43 automated tests:**
- links in every format and time;
- stream choice;
- queue and history, including files saved by earlier versions;
- HTTP server and code, including the old route names;
- keys and pages, in both languages;
- the replacement methods for Android 12;
- "Keep level": the tilt from the sensor, the correction, and the turned video always inside the display;
- offline videos, against a small local server: pieces of at most 2 MB, an address that expires
  (HTTP 403) and is renewed, a connection that drops halfway, a download that continues from its
  `.part` file, other streams than last time, only the audio, removal during the download, the
  list saved and read again, files deleted by hand;
- the battery rules: when the display stays on, the music in the background, when a request
  from the phone turns the display on;
- the settings for the phone: every option of every setting, the `/api/settings` route, both
  languages;
- 3 tests against the real YouTube, one of them saving the audio of a video for real.

**On the network:** YouTube throttles "from start to end" requests heavily (8 MB in 139 s),
while bounded pieces arrive at once (8 MB in 0.6 s). That's why the app always downloads in
pieces of at most 2 MB, also the offline videos (10 MB of audio in under a second).

## For developers

```
rokid-youtube/
├─ build-apk.ps1 / .bat              builds apk\YTLite.apk (-Emulator: debug version)
├─ tools/check_api.py                checks that the APK uses no methods Android 12 lacks
├─ screenshots/                      screenshots from the emulator and of the phone page
└─ app/src/main/
   ├─ assets/phone/index.html        the phone page (a single file, no libraries)
   └─ java/it/rokidyoutube/
      ├─ MainActivity.kt             ties together player, menu, queue, history and server
      ├─ Settings.kt                 settings and code
      ├─ SettingsList.kt             the settings as the phone page shows and changes them
      ├─ I18n.kt                     English/Italian: tr("English", "Italiano")
      ├─ compat/Compat.java          Java methods missing on Android 12 (see below)
      ├─ youtube/Links.kt            pasted link → id and starting point
      ├─ youtube/YouTube.kt          NewPipeExtractor: streams, search, readable errors
      ├─ youtube/StreamChooser.kt    which video and audio stream (H.264, 360p, AAC)
      ├─ youtube/Sources.kt          DASH manifests for ExoPlayer, 2 MB chunked downloads
      ├─ youtube/HttpDownloader.kt   NewPipe's requests with HttpURLConnection
      ├─ player/Player.kt            ExoPlayer, buffer filled in bursts (Wi-Fi at rest in between)
      ├─ player/Power.kt             battery: when the display stays on, music in the background
      ├─ player/PlaybackService.kt   keeps the app alive for Music only with the display off
      ├─ player/VideoRenderer.kt     OpenGL: video → shades of green
      ├─ remote/HttpServer.kt        minimal HTTP server (ServerSocket)
      ├─ remote/RemoteApi.kt         the /api routes for the phone
      ├─ library/Library.kt          queue, history, JSON storage
      ├─ offline/Downloads.kt        the offline videos: list and states
      ├─ offline/Downloader.kt       saves a video's files, in pieces, resuming where it stopped
      ├─ offline/Offline.kt          one download at a time, the files, playing them
      ├─ input/InputRouter.kt        touchpad, controller, media keys
      └─ ui/                         menu, pages, drawing over the video
```

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest                      # 40 tests without network
.\gradlew.bat :app:testDebugUnitTest -PnetworkTests=1     # + 3 tests against the real YouTube
.\build-apk.bat -Emulator                                 # debug APK for the emulator
```

**Android 12 and the libraries.** NewPipeExtractor is written for Java 17 and uses
`URLDecoder.decode(String, Charset)` and `URLEncoder.encode(String, Charset)`, which on Android
only exist from Android 13 (API 33).
- The `AndroidCompat` class in `app/build.gradle.kts` rewrites these calls at build time, inside
  the libraries, so they point to `compat/Compat.java`, which does the same thing with the
  methods available.
- If `build-apk.bat` reports a new method, add it in both places.
- `-PnoCompat` builds without the fix, to reproduce the problem on an Android 12 emulator.
- Errors of this kind no longer close the app: they become a message on the glasses and on the
  phone.

**Translations.** Every string sits next to the code that uses it, as `tr("English",
"Italiano")` (see `I18n.kt`). The phone page carries its Italian strings in a small dictionary
keyed by the English text, and the glasses serve it with `<html lang="it">` when their language
is Italian.

**The server routes**, also handy for shortcuts and automations. The code goes in the `X-Code`
header or in the `c` parameter.

| Route | What it does |
|---|---|
| `GET /api/state` | State, video, position, duration, speed, volume, queue. |
| `POST /api/open` `{url, queue}` | Opens a link (or `GET /api/open?url=…&queue=1`). |
| `POST /api/command` `{action, value}` | `toggle`, `play`, `pause`, `forward`/`back` (seconds), `seek` (ms), `restart`, `next`, `stop`, `speed`, `volume` (+1/−1), `volumeTo` (absolute value), `audioOnly` (0/1), `repeat` (0 off, 1 this video, 2 the whole queue). |
| `GET /api/search?q=…` | Results (`&more=1` for the next page). |
| `POST /api/queue` `{action, index}` | `play`, `remove`, `up`, `down`, `clear`. |
| `GET /api/history` | The last videos watched (`POST {action:"clear"}` to clear it). |
| `GET /api/settings` | The glasses' settings, each with its options and the one chosen (`POST {key, value}`: `value` is the option's index, from 0). |
| `POST /api/download` `{url}` | Saves a video on the glasses (or `GET /api/download?url=…`). |
| `GET /api/downloads` | The offline videos, with state and progress, and the space used and free (`POST {action, id}`: `remove`, `retry`). |

The Italian route names of the first version (`/api/apri`, `/api/stato`…), the `coda=1`
parameter and the `X-Codice` header still work, so shortcuts made with them keep working.

**License.** NewPipeExtractor is GPLv3, and so is this app: see [`COPYING`](COPYING). It is for
personal use. Using YouTube without its player goes against YouTube's terms of service, as with
NewPipe. The screenshots show Blender Foundation open movies (Big Buck Bunny, Sintel, Tears of
Steel, Spring, Elephants Dream), released under Creative Commons Attribution.
