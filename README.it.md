# YT Lite: YouTube leggero per Rokid Glasses

Un client YouTube minimo per gli occhiali, **comandato dal telefono**. Sugli occhiali gira un
piccolo server: dal browser del telefono si incolla un link e parte quel video esatto, oppure si
cerca un video, si mette in coda e lo si comanda (pausa, avanti, indietro, barra, velocità,
volume).

[English](README.md) · Licenza: [GPL-3.0](COPYING)

![YT Lite attraverso la lente](screenshots/lens-video.png)

- **Tutto sugli occhiali.** Niente PC, niente account, niente chiavi. YouTube si legge con
  [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor), lo stesso motore
  dell'app NewPipe, e il video passa dal lettore di Android (ExoPlayer) con decodifica hardware.
- **Leggero.**
  - L'APK pesa 3 MB.
  - Durante un video l'app usa circa 50 MB di memoria, mentre una WebView ne userebbe 150-250.
  - Di base il video è a 360p, perché il display è largo 480 pixel.
- **Display verde.** L'immagine diventa toni di un solo colore sulla scheda grafica, e il nero
  resta trasparente. Ci sono tre stili: Normale, Contrasto alto e Contorni.
- **Niente pubblicità**, perché non c'è il lettore di YouTube.
- **Italiano e inglese**, sugli occhiali e nella pagina del telefono.

| Sugli occhiali | Sul telefono |
|:---:|:---:|
| <img src="screenshots/video.png" width="300" alt="Un video sugli occhiali"> | <img src="screenshots/phone.png" width="260" alt="La pagina del telefono"> |

Le schermate sono in inglese, tranne `home-it.png`.

## Indice

- [Come funziona](#come-funziona)
- [Installazione](#installazione)
- [Dal telefono](#dal-telefono)
- [Sugli occhiali](#sugli-occhiali)
- [Coda e cronologia](#coda-e-cronologia)
- [Quando YouTube cambia](#quando-youtube-cambia)
- [Risoluzione dei problemi](#risoluzione-dei-problemi)
- [Cosa è stato provato](#cosa-è-stato-provato)
- [Per chi modifica il codice](#per-chi-modifica-il-codice)

## Come funziona

```
  Telefono (browser)                    Occhiali: app "YT Lite"
  ──────────────────                    ───────────────────────────────────────────────
  http://IP-occhiali:8080  ──Wi-Fi──►   server (porta 8080, codice a 4 cifre)
   incolla link · cerca                  ├─ NewPipeExtractor: link → flussi video/audio, ricerca
   play/pausa · ±10/30 s · barra         ├─ ExoPlayer: video 360p H.264 + audio AAC, a pezzi
   velocità · volume · coda              └─ OpenGL: toni di verde, nero = trasparente
                                                    ▲
                                         YouTube ───┘ (direttamente, via Internet)
```

Il telefono serve solo da telecomando: il video arriva da YouTube direttamente agli occhiali.

## Installazione

1. Sul PC: doppio clic su **`build-apk.bat`**. Crea `apk\YTLite.apk`, di circa 3 MB.
   - Serve Android Studio (per il JDK e l'SDK Android).
   - La prima volta Gradle scarica le librerie.
   - I messaggi dello script sono in inglese.
2. Copia l'APK sugli occhiali e installalo come fai di solito.
   - Nell'APK non ci sono chiavi né dati personali.
3. Collega gli occhiali alla **stessa rete Wi-Fi del telefono**, oppure all'**hotspot del
   telefono**.
4. Apri **YT Lite**. In alto c'è l'indirizzo da aprire sul telefono, con il codice:

<img src="screenshots/home-it.png" width="300" alt="Pagina iniziale in italiano">

## Dal telefono

Apri nel browser del telefono l'indirizzo che vedi sugli occhiali, per esempio
`http://192.168.1.23:8080`. La prima volta la pagina chiede il **codice a 4 cifre** mostrato
sugli occhiali, poi lo ricorda.

Conviene aggiungere la pagina alla schermata Home ("Aggiungi a schermata Home"), così diventa
un'icona.

**Cosa c'è nella pagina:**

| Parte | Cosa fa |
|---|---|
| **In riproduzione** | Miniatura, titolo, canale e formato (per esempio "360p avc1 + audio mp4a 128k"). |
| Barra | Trascinala per andare in un punto qualsiasi. |
| −30, −10, ⏯, +10, +30 | Indietro e avanti di 30 o 10 secondi, play/pausa. |
| ⏮ Da capo · ⏹ Chiudi · ⏭ Prossimo | Ricomincia; chiude il video; passa al primo della coda. |
| Velocità | Da 0,5× a 2×. |
| 🔉 / 🔊 | Volume degli occhiali. |
| **Incolla un link** | **Guarda ora** o **In coda**. |
| **Cerca** | Risultati con miniatura. ▶ guarda subito, ＋ mette in coda. In fondo c'è "Altri risultati". |
| **Coda** / **Cronologia** | Vedi [sotto](#coda-e-cronologia). |

Tre note sui link:
- **Formati.** Vanno bene tutti i link di YouTube:
  - `youtube.com/watch?v=…`, `youtu.be/…`, Shorts e dirette (`/live/…`), `m.` e `music.`;
  - anche il testo intero copiato dal tasto "Condividi" dell'app YouTube.
- **Punto di partenza.** Se il link contiene un tempo (`&t=90`, `?t=1m30s`), il video parte da
  lì.
- **Playlist.** Un link di playlist (`list=…`) da solo non basta: serve il link a un video.

**Incollare non è automatico.** La pagina è in HTTP semplice, e su HTTP i browser non lasciano
leggere gli appunti: tieni premuto nella casella e scegli "Incolla".

**Invio diretto dall'app YouTube.** Con un'app di scorciatoie HTTP, per esempio "HTTP Shortcuts"
per Android, si può mandare un video agli occhiali dal tasto **Condividi**, senza aprire la
pagina. L'indirizzo da chiamare, con il metodo GET, è:

```
http://IP-occhiali:8080/api/open?c=CODICE&url={testo condiviso}
```

Aggiungi `&queue=1` per metterlo in coda invece di guardarlo subito. Le scorciatoie fatte con la
prima versione (`/api/apri`, `&coda=1`) funzionano ancora.

## Sugli occhiali

| | Durante il video | Nel menu |
|---|---|---|
| **Tocco** | Pausa / riprendi | Scegli |
| **Scorri** | ±10 s (tenendo premuto continua) | Voce su / giù |
| **INDIETRO** | Menu (il video si ferma) | Pagina precedente |
| Cuffie / tasti multimediali | Play/pausa · avanti/indietro · "successivo" = prossimo in coda | — |

Il volume si regola anche con i tasti degli occhiali. In pausa compare la barra del tempo con il
titolo:

<img src="screenshots/paused.png" width="300" alt="Pausa">

**Il menu** (INDIETRO durante il video):

| Voce | Cosa fa |
|---|---|
| Riprendi / Ricomincia dall'inizio | |
| Prossimo in coda | Passa al primo video della coda. |
| Coda / Cronologia | Elenchi: tocca un video per vederlo. |
| Schermo | Stile, sfondo, luminosità, colore e dimensione. Il video resta visibile dietro. |
| Riproduzione | Qualità massima, "Riprendi da dove eri" e barra del tempo sempre visibile. |
| Telefono | Server acceso/spento, codice sì/no, nuovo codice. |
| Informazioni | Video e formato, fotogrammi al secondo, buffer, indirizzo, ultimo tasto ricevuto, inclinazione della testa, i sensori degli occhiali. |
| Chiudi il video / Esci | |

Nella pagina iniziale c'è anche **Language · Lingua**: Automatica (la lingua del sistema),
English o Italiano. La voce è scritta in tutte e due le lingue, così si trova qualunque sia
quella attiva. La pagina del telefono segue la lingua degli occhiali.

<img src="screenshots/menu.png" width="300" alt="Menu"> <img src="screenshots/home.png" width="300" alt="Pagina iniziale con la cronologia">

**Schermo** (da sinistra): Normale, Contrasto alto, Contorni e la pagina con "Sfondo: Sempre
scuro":

![Stili](screenshots/styles.png)

| Opzione | Valori | Note |
|---|---|---|
| Stile | Normale, Contrasto alto, Contorni | "Contrasto alto" spegne i toni scuri, quindi attraverso la lente si vede di più. "Contorni" lascia solo i bordi. |
| Sfondo | Come il video, Sempre scuro, Sempre invertito | "Sempre scuro" inverte le scene chiare (slide, pagine bianche, tutorial), così lo sfondo resta trasparente. |
| Luminosità | 25-100% | |
| Colore | Verde, Bianco | Se sugli occhiali sembra fioco, prova Bianco. |
| Dimensione | Adatta, Tutto lo schermo | |
| Video sempre dritto | No, Sì, Sì al contrario | Gira il video al contrario dell'inclinazione laterale della testa, con il sensore di gravità, fino a 30°: così resta dritto rispetto al mondo. Il video è un po' più piccolo, per starci sempre tutto. "Calibra: testa dritta" fissa la posizione dritta e mostra l'inclinazione in diretta. Se il video gira dal lato sbagliato, scegli "Sì, al contrario". |

**Qualità massima**: 144p, 240p, **360p** (predefinita), 480p o 720p.
- L'app preferisce H.264 (avc1), che si decodifica in hardware ovunque.
- L'audio è AAC a 128 kbit/s, nella traccia originale se il video è doppiato.
- La qualità nuova vale dal video successivo.

**Dirette**: funzionano, attraverso HLS.

## Coda e cronologia

- **Coda.**
  - Si riempie dal telefono, con "In coda" su un link o su un risultato.
  - A fine video parte da sola il primo della coda.
  - Resta salvata anche chiudendo l'app.
  - Dal telefono si può guardare subito, spostare in su o togliere ogni video.
- **Cronologia.** Gli ultimi 50 video, con il **punto in cui ti eri fermato**.
  - Riaprendo un video riparte da lì, se "Riprendi da dove eri" è attivo.
  - Fanno eccezione i video appena iniziati (meno di 10 s) o quasi finiti (ultimi 15 s), che
    ripartono da capo.
  - Gli ultimi 5 sono nella pagina iniziale degli occhiali, tutti gli altri in "Cronologia",
    sia sugli occhiali sia sul telefono.

## Quando YouTube cambia

YouTube ogni tanto cambia il modo in cui dà i video, e allora NewPipeExtractor va aggiornato.

**Il sintomo**: tutti i video danno un errore tipo "YouTube ha risposto in un modo che l'app non
capisce".

**Cosa fare:**
1. Guarda l'ultima versione su
   [github.com/TeamNewPipe/NewPipeExtractor/releases](https://github.com/TeamNewPipe/NewPipeExtractor/releases).
2. In `app\build.gradle.kts` cambia la riga `val newpipe = "v0.27.0"` con la versione nuova.
3. Lancia di nuovo `build-apk.bat` e reinstalla l'APK. Coda, cronologia e impostazioni restano.

`build-apk.bat` controlla anche da solo che l'APK non usi metodi Java che l'**Android 12 degli
occhiali** non ha. Le versioni nuove della libreria a volte ne introducono, e sugli occhiali
l'app si fermerebbe con "No static method…". Se compare "WARNING", l'APK va corretto prima di
copiarlo: vedi [Per chi modifica il codice](#per-chi-modifica-il-codice).

Prima di copiare l'APK puoi controllare che funzioni sul PC (serve Internet):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest --tests *NetworkTest* -PnetworkTests=1
```

## Risoluzione dei problemi

| Problema | Cosa fare |
|---|---|
| Il telefono non apre la pagina | Stessa rete Wi-Fi? Alcuni router (reti "ospiti", Wi-Fi aziendali) isolano i dispositivi tra loro. Con l'**hotspot del telefono** funziona sempre: collega gli occhiali all'hotspot e apri l'indirizzo mostrato. |
| "Wi-Fi non collegato" sugli occhiali | Gli occhiali non hanno un indirizzo di rete: collegali al Wi-Fi. |
| "Codice sbagliato" | Scrivi il codice mostrato sugli occhiali. Si cambia in Telefono → Nuovo codice; si toglie con "Chiedi il codice: No". |
| "Video non disponibile" | Video privato, rimosso, vietato ai minori (serve un account) o bloccato nel tuo paese. |
| "YouTube chiede di confermare che non sei un robot" | Succede con troppe richieste dalla stessa rete: aspetta qualche minuto. |
| Tutti i video danno errore | [Quando YouTube cambia](#quando-youtube-cambia). |
| "No static method…", "No virtual method…" o "Questo APK usa una funzione che l'Android degli occhiali non ha" | La libreria usa un metodo Java che Android 12 non ha: va aggiunto alla correzione automatica, vedi [Per chi modifica il codice](#per-chi-modifica-il-codice). |
| "Attendo la rete…" spesso | Wi-Fi lento: abbassa la qualità a 240p o 144p. |
| "Questo formato non si riesce a decodificare" | Prova un'altra qualità: cambia il formato scelto. |
| Immagine fioca | Colore Bianco, Luminosità 100%. |
| Copre troppo la vista | Stile "Contrasto alto" o "Contorni", oppure Luminosità più bassa. |
| Un tasto del touchpad non fa niente | Menu → Informazioni → "ultimo tasto", per vedere cosa arriva. |

## Cosa è stato provato

**Sugli occhiali Rokid:** ogni APK viene provato sugli occhiali prima della release.

**Sull'emulatore Android 12L (API 32, la versione degli occhiali), 480×640, con l'APK di release
e YouTube vero:** tutte le prove qui sotto, più la riproduzione dell'errore "No static method
decode…" con un APK senza correzione. Prima le prove erano state fatte solo su Android 17: per
questo l'errore era sfuggito.

**Sull'emulatore Android 17 (480×640), con l'APK di release e YouTube vero:**
- link incollato con `&t=90`: il video parte da 1:30 in circa 3 secondi;
- ricerca dal telefono (circa 0,5 s), ▶ e ＋ coda, "Prossimo", fine video → coda;
- tutti i comandi:
  - pausa, ±10/30 s, la barra (salto a 5:00 in meno di un secondo);
  - velocità 1,5×, volume e chiusura del video;
- codice sbagliato (401);
- dirette (HLS) e Shorts;
- cronologia con ripresa dal punto lasciato, anche dopo il riavvio dell'app;
- tasti del touchpad simulati;
- pagina d'errore (video inesistente);
- memoria in riproduzione: 48-51 MB.

**26 test automatici:**
- link in tutti i formati e tempi;
- scelta dei flussi;
- coda e cronologia, compresi i file salvati dalle versioni precedenti;
- server HTTP e codice, comprese le vecchie rotte;
- tasti e pagine, in tutte e due le lingue;
- i metodi sostitutivi per Android 12;
- "Video sempre dritto": l'inclinazione dal sensore, la correzione e il video girato sempre dentro il display;
- 2 test con YouTube vero.

**Sulla rete:** YouTube rallenta moltissimo le richieste "dall'inizio alla fine" (8 MB in 139 s),
mentre i pezzi delimitati arrivano subito (8 MB in 0,6 s). Per questo l'app scarica sempre a
pezzi di al massimo 2 MB.

## Per chi modifica il codice

Codice, commenti e messaggi degli script sono in inglese. I testi dell'app sono in tutte e due
le lingue, scritti accanto al codice che li usa come `tr("English", "Italiano")` (vedi
`I18n.kt`). La pagina del telefono ha le frasi italiane in un piccolo dizionario, con il testo
inglese come chiave, e gli occhiali la servono con `<html lang="it">` quando sono in italiano.

```
rokid-youtube/
├─ build-apk.ps1 / .bat              crea apk\YTLite.apk (-Emulator: versione di debug)
├─ tools/check_api.py                controlla che l'APK non usi metodi che Android 12 non ha
├─ screenshots/                      schermate dall'emulatore e della pagina del telefono
└─ app/src/main/
   ├─ assets/phone/index.html        la pagina del telefono (un solo file, niente librerie)
   └─ java/it/rokidyoutube/
      ├─ MainActivity.kt             collega lettore, menu, coda, cronologia e server
      ├─ Settings.kt                 impostazioni e codice
      ├─ I18n.kt                     inglese/italiano
      ├─ compat/Compat.java          metodi Java mancanti su Android 12 (vedi sotto)
      ├─ youtube/Links.kt            link incollato → id e punto di partenza
      ├─ youtube/YouTube.kt          NewPipeExtractor: flussi, ricerca, errori comprensibili
      ├─ youtube/StreamChooser.kt    quale flusso video e audio (H.264, 360p, AAC)
      ├─ youtube/Sources.kt          manifest DASH per ExoPlayer, download a pezzi da 2 MB
      ├─ youtube/HttpDownloader.kt   le richieste di NewPipe con HttpURLConnection
      ├─ player/Player.kt            ExoPlayer con buffer piccoli
      ├─ player/VideoRenderer.kt     OpenGL: video → toni di verde
      ├─ remote/HttpServer.kt        server HTTP minimale (ServerSocket)
      ├─ remote/RemoteApi.kt         le rotte /api per il telefono
      ├─ library/Library.kt          coda, cronologia, salvataggio JSON
      ├─ input/InputRouter.kt        touchpad, controller, tasti multimediali
      └─ ui/                         menu, pagine, disegno sopra il video
```

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest                      # 24 test senza rete
.\gradlew.bat :app:testDebugUnitTest -PnetworkTests=1     # + 2 test con YouTube vero
.\build-apk.bat -Emulator                                 # APK di debug per l'emulatore
```

**Android 12 e le librerie.** NewPipeExtractor è scritto per Java 17 e usa
`URLDecoder.decode(String, Charset)` e `URLEncoder.encode(String, Charset)`, che su Android
esistono solo da Android 13 (API 33).
- La classe `AndroidCompat` in `app/build.gradle.kts` riscrive queste chiamate durante la
  compilazione, nelle librerie, perché puntino a `compat/Compat.java`, che fa la stessa cosa
  con i metodi disponibili.
- Se `build-apk.bat` segnala un metodo nuovo, aggiungilo in tutti e due i posti.
- `-PnoCompat` compila senza la correzione, per riprodurre il problema su un emulatore Android 12.
- Errori di questo tipo non chiudono più l'app: diventano un messaggio sugli occhiali e sul
  telefono.

**Le rotte del server**, utili anche per scorciatoie e automazioni. Il codice va nell'header
`X-Code` o nel parametro `c`.

| Rotta | Cosa fa |
|---|---|
| `GET /api/state` | Stato, video, posizione, durata, velocità, volume, coda. |
| `POST /api/open` `{url, queue}` | Apre un link (oppure `GET /api/open?url=…&queue=1`). |
| `POST /api/command` `{action, value}` | `toggle`, `play`, `pause`, `forward`/`back` (secondi), `seek` (ms), `restart`, `next`, `stop`, `speed`, `volume` (+1/−1), `volumeTo` (valore assoluto). |
| `GET /api/search?q=…` | Risultati (`&more=1` per la pagina dopo). |
| `POST /api/queue` `{action, index}` | `play`, `remove`, `up`, `down`, `clear`. |
| `GET /api/history` | Ultimi video visti (`POST {action:"clear"}` per svuotarla). |

Le rotte con i nomi italiani della prima versione (`/api/apri`, `/api/stato`…), il parametro
`coda=1` e l'header `X-Codice` funzionano ancora.

**Licenza.** NewPipeExtractor è GPLv3, quindi lo è anche quest'app: vedi [`COPYING`](COPYING).
È per uso personale. Usare YouTube senza il suo lettore va contro i termini di servizio di
YouTube, come per NewPipe. Le schermate mostrano i film open source della Blender Foundation
(Big Buck Bunny, Sintel, Tears of Steel, Spring, Elephants Dream), con licenza Creative Commons
Attribution.
