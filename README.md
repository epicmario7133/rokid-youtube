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
| **Now playing** | Thumbnail, title, channel and format (for example "360p avc1 + audio mp4a 128k"). |
| Seek bar | Drag it to go anywhere. |
| −30, −10, ⏯, +10, +30 | Back and forward by 30 or 10 seconds, play/pause. |
| ⏮ Restart · ⏹ Close · ⏭ Next | Starts over; closes the video; moves to the first in the queue. |
| Speed | From 0.5× to 2×. |
| 🔉 / 🔊 | The glasses' volume. |
| **Paste a link** | **Watch now** or **Queue**. |
| **Search** | Results with thumbnails. ▶ watches right away, ＋ queues. At the bottom there is "More results". |
| **Queue** / **History** | See [below](#queue-and-history). |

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

Add `&queue=1` to queue it instead of watching it right away.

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
| Display | Style, background, brightness, color and size. The video stays visible behind. |
| Playback | Maximum quality, "Resume where you left off" and an always-visible time bar. |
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
| Color | Green, White | If it looks faint on the glasses, try White. |
| Size | Fit, Full screen | |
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
| "This format cannot be decoded" | Try another quality: it changes the chosen format. |
| Faint image | Color White, Brightness 100%. |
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

**26 automated tests:**
- links in every format and time;
- stream choice;
- queue and history, including files saved by earlier versions;
- HTTP server and code, including the old route names;
- keys and pages, in both languages;
- the replacement methods for Android 12;
- "Keep level": the tilt from the sensor, the correction, and the turned video always inside the display;
- 2 tests against the real YouTube.

**On the network:** YouTube throttles "from start to end" requests heavily (8 MB in 139 s),
while bounded pieces arrive at once (8 MB in 0.6 s). That's why the app always downloads in
pieces of at most 2 MB.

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
      ├─ I18n.kt                     English/Italian: tr("English", "Italiano")
      ├─ compat/Compat.java          Java methods missing on Android 12 (see below)
      ├─ youtube/Links.kt            pasted link → id and starting point
      ├─ youtube/YouTube.kt          NewPipeExtractor: streams, search, readable errors
      ├─ youtube/StreamChooser.kt    which video and audio stream (H.264, 360p, AAC)
      ├─ youtube/Sources.kt          DASH manifests for ExoPlayer, 2 MB chunked downloads
      ├─ youtube/HttpDownloader.kt   NewPipe's requests with HttpURLConnection
      ├─ player/Player.kt            ExoPlayer with small buffers
      ├─ player/VideoRenderer.kt     OpenGL: video → shades of green
      ├─ remote/HttpServer.kt        minimal HTTP server (ServerSocket)
      ├─ remote/RemoteApi.kt         the /api routes for the phone
      ├─ library/Library.kt          queue, history, JSON storage
      ├─ input/InputRouter.kt        touchpad, controller, media keys
      └─ ui/                         menu, pages, drawing over the video
```

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest                      # 24 tests without network
.\gradlew.bat :app:testDebugUnitTest -PnetworkTests=1     # + 2 tests against the real YouTube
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
| `POST /api/command` `{action, value}` | `toggle`, `play`, `pause`, `forward`/`back` (seconds), `seek` (ms), `restart`, `next`, `stop`, `speed`, `volume` (+1/−1), `volumeTo` (absolute value). |
| `GET /api/search?q=…` | Results (`&more=1` for the next page). |
| `POST /api/queue` `{action, index}` | `play`, `remove`, `up`, `down`, `clear`. |
| `GET /api/history` | The last videos watched (`POST {action:"clear"}` to clear it). |

The Italian route names of the first version (`/api/apri`, `/api/stato`…), the `coda=1`
parameter and the `X-Codice` header still work, so shortcuts made with them keep working.

**License.** NewPipeExtractor is GPLv3, and so is this app: see [`COPYING`](COPYING). It is for
personal use. Using YouTube without its player goes against YouTube's terms of service, as with
NewPipe. The screenshots show Blender Foundation open movies (Big Buck Bunny, Sintel, Tears of
Steel, Spring, Elephants Dream), released under Creative Commons Attribution.
