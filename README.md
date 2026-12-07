<div align="center">

<img src="app/src/main/res/drawable/ic_neonmix_icon_1796331089431.jpg" width="160" alt="NeonMix App Icon" />

# NeonMix

**Lettore musicale ibrido per Android con estetica vetro-marmo e neon dinamico, pensato per collezioni locali offline e server self-hosted Navidrome.**

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Min SDK](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--36)-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![OpenSubsonic](https://img.shields.io/badge/Protocol-OpenSubsonic%20%2F%20Navidrome-00F5D4)](#protocolli-navidrome--opensubsonic)
[![Room](https://img.shields.io/badge/Database-Room%20v7-FF2E93)](#strumenti-e-librerie-utilizzati)

</div>

---

## Descrizione dell'applicazione

**NeonMix** è un client musicale nativo per Android sviluppato in Kotlin e Jetpack Compose, progettato per unire la gestione approfondita di cartelle musicali salvate sul dispositivo (**Storage Access Framework**) con l'accesso diretto al proprio server casalingo **Navidrome / OpenSubsonic**.

L'interfaccia adotta superfici traslucide effetto *vetro-marmo* abbinate a bagliori LED dinamici reattivi allo stato di riproduzione, mantenendo al tempo stesso coerenza nativa con il tema di sistema (Chiaro/Scuro e colori dinamici **Material You** nel widget Home e nei controlli di sistema). Tutto è studiato per eliminare la configurazione manuale macchinosa: dalle date reali di scaricamento dei file al recupero automatico delle icone canale e playlist degli artisti fino al controllo completo da schermata Home e barra delle notifiche.

---

## Funzioni primarie

- **Libreria locale SAF & Ricerca istantanea**: selezione di una o più cartelle del dispositivo (con scansione ricorsiva nelle sottocartelle e sincronizzazione silenziosa automatica), filtro testuale in tempo reale e doppio ordinamento **A–Z** o **Recenti** fedele alla reale data di scaricamento del file.
- **Preferiti ovunque & Riordino manuale**: pulsante cuore disponibile su ogni brano (in Libreria, nelle playlist Artisti e su Navidrome). Nella scheda **Preferiti** è presente una modalità dedicata di **Riordino** per spostare liberamente i brani verso l'alto o verso il basso salvando l'ordine personalizzato su database.
- **Artisti & Playlist dinamiche**: raggruppamento automatico dei brani dai metadati locali con generazione di viste artista, avvio diretto o casuale (*Casuale*) e abbinamento automatico delle icone canale e playlist.
- **Integrazione completa Navidrome (OpenSubsonic)**: pannello di accesso nella sezione *Account* che sblocca dinamicamente la scheda **Navidrome** nella barra di navigazione principale. Include una barra secondaria dedicata suddivisa in **Libreria**, **Preferiti (`Favourites`)** e **Recenti**, con sincronizzazione bidirezionale dei brani preferiti sul server.
- **Mini-Player nativo nella barra delle notifiche**: servizio in foreground (`mediaPlayback`) collegato a `MediaSession` e `Notification.MediaStyle` con copertina, barra di avanzamento di sistema e controlli Play/Pausa, Precedente, Successivo e Stop utilizzabili anche da schermata di blocco e pillole di sistema.
- **Widget ridimensionabile in 3 formati adattivi**:
  1. **Piccolo**: copertina a sinistra affiancata dai controlli essenziali (`Prev · Play/Pausa · Next`, con titolo/artista su barra estesa).
  2. **Medio**: copertina grande centrata in alto, metadati al centro e pulsantiera in basso.
  3. **Pagina intera**: copertina, controlli, scheda contesto dedicata (*"Sei in · Lista X"* con copertina dedicata e nome della playlist/sezione) e lista interattiva dei brani della coda attiva.
- **Wizard dei Consensi iniziali & Gestione rete**: finestra iniziale guidata per concedere subito i permessi alle cartelle musicali, alle notifiche del mini-player e verificare lo stato Wi-Fi o eventuali blocchi di rete imposti dal sistema all'app.

---

## Pregi e Difetti

### Pregi
- **Zero lock-in**: funziona sia al 100% offline con file locali SAF, sia in streaming/ibrido con un server personale Navidrome.
- **Ordinamento "Recenti" autentico**: legge i timestamp effettivi del filesystem e dei container audio invece di usare l'orario di scansione dell'app.
- **Automazione completa delle copertine**: combina *Mini-Browser Invidious* in-app, scansione automatizzata *Detect All*, importazione diretta di file locali e ricezione immagini via *Share* di sistema senza uscire dall'app.
- **Resilienza di rete avanzata**: client HTTP con binding verso la rete validata migliore e fallback DNS-over-HTTPS (DoH) automatico in caso di DNS locali instabili o bloccati.
- **Widget e notifiche di sistema curati**: grafica adattiva coerente col tema chiaro/scuro e Material You, zero collisioni di rendering lista su Android 12+ grazie a `RemoteCollectionItems`.
- **Trasparenza diagnostica**: test integrato di connettività e log persistente esportabile (`NeonWeatherLog`) direttamente leggibile in `.txt`.

### Difetti e limiti attuali
- **Dipendenza da mirror pubblici Invidious**: l'acquisizione automatica e tramite Mini-Browser dipende dalla disponibilità momentanea dei mirror pubblici, che talvolta possono rallentare o richiedere il cambio istanza in-app.
- **Server Navidrome in chiaro (`HTTP`)**: supportato per facilitare gli indirizzi LAN casalinghi (`usesCleartextTraffic="true"`), ma su reti pubbliche resta consigliato l'uso dietro reverse proxy `HTTPS`.
- **Funzioni grafiche avanzate legate ad Android 12+**: le viste adattive `SizeF`, `RemoteCollectionItems` e l'estrazione automatica delle tinte di sistema Material You nel widget esprimono il massimo su Android 12+ (API 31+); su Android 7–11 l'app ricade comunque su fallback dedicati completi ma con palette standard.
- **Assenza attuale di DSP avanzati**: non sono ancora integrati un equalizzatore parametrico a bande personalizzabili né il crossfade continuo (*gapless*) tra due istanze `MediaPlayer`.

---

## Strumenti e librerie utilizzati

Tutti i componenti dell'app sono realizzati esclusivamente con SDK nativi Android e librerie open-source consolidate:

| Categoria | Strumenti / Librerie | Versione / Ruolo |
| :--- | :--- | :--- |
| **Linguaggio & Build** | Kotlin, Android Gradle Plugin (AGP), KSP, Core Library Desugaring | Kotlin `2.4`, AGP `9.1`, `minSdk 24` → `targetSdk 36` |
| **UI & Design System** | Jetpack Compose, Material Design 3, Material Icons Extended | Compose BOM `2024.09.00`, componenti espressivi e animazioni |
| **Motore Grafico & Widget** | Android `Canvas`, `LinearGradient`, `RadialGradient`, `BlurMaskFilter`, `AppWidgetProvider`, `RemoteViews` (`SizeF` + `RemoteCollectionItems`) | Superfici vetro-marmo, aloni LED dinamici e layout multi-dimensione |
| **Persistenza Dati** | AndroidX Room (`room-runtime`, `room-ktx`, `room-compiler`), `SharedPreferences` | Database locale SQLite schema v7 e snapshot rapido ultimo stato player |
| **Rete & Parsing** | OkHttp (`4.10.0`), `ConnectivityManager`, DNS-over-HTTPS (JSON DoH API), Android `WebView` + `JavascriptInterface` | Streaming, chiamate REST, fallback DNS e automazione browser |
| **Media & Immagini** | Android `MediaPlayer`, `MediaSession`, `Notification.MediaStyle`, Foreground Service, Coil (`2.7.0`) | Riproduzione audio, mini-player sistema, cache immagini disco/RAM |
| **Metadati & Sorgenti** | Storage Access Framework (`DocumentsContract`), `Os.fstat`, API OpenSubsonic / Navidrome, Mirror Invidious | Indicizzazione locale, catalogo self-hosted e ricerca canali |

---

## Come funzionano gli aspetti avanzati ("Sotto il cofano")

### 1. Automazione delle copertine (Mini-Browser Invidious & *Detect All*)
NeonMix adotta una pipeline in-app studiata per associare automaticamente l'immagine corretta alle playlist degli artisti locali evitando passaggi manuali ripetitivi su browser esterni:

1. **Pulizia chiavi artista & Archivio locale condiviso (`Download/NeonMix/Canali/`)**: l'app normalizza il nome artista rimuovendo suffissi rumorosi (es. `"Topic"`, `"Official"`, tag tra parentesi) e salva ogni icona come `<NomeArtista>.png` nella cartella pubblica dedicata. Le playlist locali riallineano subito le icone salvate anche dopo una re-importazione cartelle, ed è supportata sia l'importazione manuale di file locali sia la condivisione diretta da altre app via Intent Android (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`).
2. **Mini-Browser Invidious con Javascript Bridge**: nella sezione *Account* è integrato un Mini-Browser basato su `WebView` che apre direttamente la ricerca artista su una lista di istanze **Invidious** commutabili al volo. Un ponte JavaScript iniettato nella pagina intercetta la pressione prolungata sulle miniature dei canali, risolve l'URL reale (o converte il canvas in PNG se necessario) e salva l'icona abbinandola all'istante alla playlist.
3. **Automazione sequenziale *Detect All***: cliccando **Detect All**, il Mini-Browser replica in sequenza ciò che l'utente farebbe manualmente artista per artista:
   - scorre la coda di tutti gli artisti ancora privi di icona;
   - naviga sulla pagina di ricerca Invidious dedicata a quell'artista;
   - esegue uno script di scansione DOM alla ricerca del selettore dell'avatar di canale;
   - acquisisce l'immagine, la salva abbinandola alla playlist e passa automaticamente all'artista successivo (mantenendo attivi i controlli manuali **Salta** e **Ferma**).

---

### 2. Protocolli Navidrome & OpenSubsonic
L'integrazione con server personali Navidrome rispetta la specifica **Subsonic / OpenSubsonic REST API**:

- **Autenticazione sicura senza salvataggio password**: al login, `NavidromeClient` tenta prima l'autenticazione sull'endpoint nativo Navidrome e, parallelamente o come fallback compatibile Subsonic standard, genera un *salt* casuale (`s`) calcolando l'hash di verifica `t = MD5(password + salt)`. Sul database locale vengono conservati esclusivamente utente, `salt` e `token` MD5 (mai la password in chiaro).
- **Mappatura completa delle sezioni**:
  - **Libreria**: scansione paginata dell'intero catalogo tracce (`getAlbumList2` / ricerca catalogo), con costruzione degli URL firmati per streaming diretto (`rest/stream`) e copertine (`rest/getCoverArt`).
  - **Preferiti (`Favourites`)**: sincronizzato direttamente con l'endpoint `getStarred2` in ingresso e con `star` / `unstar` quando si preme il cuore su un brano Navidrome.
  - **Recenti**: interrogazione di `getAlbumList2?type=recent` e `type=newest` per mantenere fedelmente l'ordine temporale del server casalingo.

---

### 3. Ordinamento "Recenti" basato sui dati reali (`AudioTimestampExtractor`)
A differenza dei lettori che mostrano i brani in base all'istante in cui vengono aggiunti al database dell'app, NeonMix imita il comportamento di *Google Files* combinando più fonti a livello di sistema operativo per ogni `Uri` SAF:

1. **`DocumentsContract.COLUMN_LAST_MODIFIED`**: prima verifica dai metadati esposti dal provider documenti Android.
2. **Chiamata POSIX `Os.fstat`**: apre un `ParcelFileDescriptor` in sola lettura sul file fisico per leggere i campi precisi al millisecondo `st_mtim` (modifica effettiva) e `st_ctim` (cambio inode/download).
3. **Parser binario dei container audio**: legge le intestazioni incorporate nei file alla ricerca dei frame temporali autentici di tagging/encoding:
   - frame **ID3v2** (`TDTG` *Tagging time*, `TDEN` *Encoding time*, `TDRC`) per file `.mp3`;
   - atomo **`mvhd`** (*Movie Header*) nei container `.m4a` / `.mp4` (convertendo dall'epoca QuickTime 1904 all'epoca Unix 1970).
4. **Query `MediaStore` (se accessibile)** come ulteriore conferma senza mai ricadere sull'orario di scansione interna dell'app in caso di assenza di dati.

---

### 4. Motore Widget Adattivo, `MediaSession` e Diagnostica di Rete
- **Sincronizzazione di contesto coda**: il `NeonPlayerController` mantiene sempre salvato su `SharedPreferences` l'ultimo contesto ascoltato (tipo sezione: `PLAYLIST`, `PREFERITI`, `LIBRERIA`, `NAVIDROME`; titolo; elenco URI della coda fino a 500 tracce; copertina della playlist). In questo modo, anche riavviando il dispositivo a freddo, sia il mini-player nella barra delle notifiche (`NeonPlaybackService`) sia la lista nel widget a pagina intera sanno esattamente quale lista mostrare e da quale brano ripartire.
- **Rendering GPU-style & `RemoteCollectionItems`**: `WidgetThemeRenderer` risolve i colori `system_neutral1_*` e `system_accent1_*` (su Android 12+) o le palette fallback Dark/Light, disegna il pannello vetro-marmo con alone `BlurMaskFilter` calibrato sui bordi e gestisce 5 breakpoint `SizeF` per evitare che nei formati medi compaia la lista sottostante. Su API 31+, l'elenco brani viene inviato tramite `RemoteViews.RemoteCollectionItems` condividendo un'unica cache bitmap deduplicata con background XML vettoriali/shape, azzerando sfarfallii e sovrapposizioni durante lo scorrimento.
- **Resilienza Rete & *Mappa Meteorologica* (`NeonWeatherLog`)**: `ResilientNetworkClient` integra un resolver DNS personalizzato per OkHttp che, se il resolver di sistema fallisce su reti Wi-Fi o mobili restrittive, interroga automaticamente endpoint **DNS-over-HTTPS (DoH)**. Ogni evento di rete, permesso, errore e scansione viene registrato in tempo reale in un file `.txt` consultabile e condivisibile direttamente dalla sezione Account per il debugging sul dispositivo reale.

---

## Processo creativo ed evoluzione dell'app

La versione attuale di NeonMix è il risultato di diverse iterazioni nate testando sul campo limiti di rete, permessi Android e usabilità quotidiana:

1. **Dalla scansione pura al recupero via NewPipe Extractor (poi accantonato)**: nelle prime fasi di sviluppo l'abbinamento delle icone canale si affidava all'estrazione diretta tramite `NewPipeExtractor`. Nei test su rete reale, però, i blocchi anti-scraping e le limitazioni sui nodi diretti hanno reso l'approccio troppo instabile rispetto a un flusso controllabile visivamente dall'utente.
2. **Dal browser esterno (Chrome) al Mini-Browser Invidious con *Detect All***: si è passati quindi a collegare un browser esterno tramite condivisione immagini, fino a sostituirlo completamente con il **Mini-Browser Invidious in-app** e la pressione prolungata assistita da JavaScript. L'ultimo passo è stato automatizzare quella stessa sequenza su tutte le playlist con **Detect All**, eliminando il passaggio manuale artista per artista.
3. **Ordinamento *Recenti* e Consensi immediati**: l'ordinamento iniziale basato sulla scansione si è evoluto nella lettura dei timestamp reali a livello `fstat`/container su modello *Google Files*, affiancata dal dialogo iniziale dei consensi per evitare di mandare l'utente a cercare permessi di archiviazione, notifiche e Wi-Fi nelle impostazioni Android.
4. **Espansione ibrida & Ecosistema Home**: alla libreria locale e ai *Preferiti* riordinabili si sono aggiunti l'accesso diretto al server **Navidrome** (allineato alla categoria *Favourites*), il servizio `MediaSession` nella barra notifiche e il widget adattivo su 3 livelli con colori di sistema e contesto coda sempre sincronizzato.
