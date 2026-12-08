# Faz B2 — Ajan 5 (Denetçi) teknik ön raporu: podcast oynatıcısı sayfada

Tarih: 2026-12-06 · Dal `tur3` @ `df0072c` (1.3.0) · Kod değiştirilmedi.
Girdi: CLAUDE.md, `docs/fazb-kararlar.md` (S1–S12, §4), `docs/fazb-ekler/fazb-ajan5.md` (A5-70…83, §9–10), `docs/fazb-ekler/fazb1-dogrulama.md` (V5-70…80).
Okunan kod: `PlayerActivity` (1441), `activity_player.xml`, `PlayerSheetController`, `PlayerSheetBehavior`, `MiniPlayerController`, `MainActivity`, `EpisodeListActivity`, `RadioService` (PendingIntent'ler, STOP, kapsam/konum), `PlaybackStateStore`, `TranscriptFormatter`, `TranscriptSelectionCallback`, `EpisodeProgressMath`.
Şiddet: **K** kritik · **Y** yüksek · **O** orta · **D** düşük · **B** bilgi.

---

## 1. PlayerActivity → sayfa

**A5-90 (Y) — Öneri: Fragment değil, `PodcastPlayerController` + ortak `view_player_podcast.xml`**

| Ölçüt | Fragment (`PodcastPlayerFragment`) | Controller + view (önerilen) |
|---|---|---|
| Bölüm değişimi (liste → başka bölüm, "Sonraki bölüm", servis başka bölüme geçti) | Fragment'ı değiştirme ya da arg güncelleme; transaction | Tek `setEpisode(showId, episodeId)` sıfırlaması |
| `onNewIntent` / bildirimden `expand` (state kaydedildikten sonra) | `commit()` → `IllegalStateException` riski, `commitAllowingStateLoss` gerekir | Transaction yok |
| Yaşam döngüsü | Hazır (`getViewLifecycleOwner`) | `DefaultLifecycleObserver` (host lifecycle'ına eklenir) |
| savedInstanceState | `onSaveInstanceState` | `SavedStateRegistry.registerSavedStateProvider("podcast_player", …)` — host'a iletim gerekmez |
| Bağımlılık | `androidx.fragment` şu an yalnız appcompat 1.6.1 üzerinden **1.3.6** (eski, geçişli) → açık sürüm sabitlemek gerekir (Backend, gradle) | Yok |
| B1 ile tutarlılık | Yeni desen | `PlayerSheetController` ile aynı desen |

- **Yapı:** `view_player_podcast.xml` = `activity_player.xml`'in toolbar'sız gövdesi (tipBanner, transcriptInfoBar, metin alanı, controlsPanel). Sayfada `playerFull` içinde radyo görünümünün kardeşi olur (biri GONE). `PlayerActivity` aynı layout'u `<include>` eder ve aynı controller'ı kurar. **Kod tekrarı yok**; PlayerActivity ~120 satırlık bir host olur (toolbar, inset, palet `recreate`).
- `PodcastPlayerController(AppCompatActivity host, View root, Host callbacks)`; **bütün `findViewById` çağrıları `root.findViewById`** olur (A5-92).
- Host arayüzü: `onCollapseRequested()`, `onOpenEpisode(show, ep)` ("Sonraki bölüm"), `snackbarAnchor()`, `onOpenSettings()` (⋮).
- B2-b: plan geçtikten sonra PlayerActivity **trampolin** olur (Main + OPEN_PLAYER + kimlikler, `finish()`). Eski sürümün bildirimlerindeki PendingIntent'ler için manifestte kalır.

**A5-91 (Y) — Taşınacaklar (PlayerActivity.java satırları)**
- Controller'a giden alanlar: `:89-200` (oynatıcı durumu, senkron metin, kredi, autoplay), `handler` ve runnable'lar `:202-203`.
- Controller'a giden metotlar:
  - veri: `loadEpisode` / `loadEpisodeFromFeed` / `bindEpisode` / `loadTranscript` / `loadStates` (`:454-543`)
  - durum: `onState`, `resolveAutoplay`, `startEpisodeAt`, `seek*`, `seekAndPlay` (`:547-702`)
  - kontroller: slider, hız, `render*`, `progressLine`, `creditLine` (`:704-865`)
  - metin: senkron metin, vurgu, a11y eylemleri, `scrollToParagraph` (`:869-1320`)
  - tamamlanma sayfası, `relistenFromStart`, `findNextEpisode` (`:1324-1440`)
- Ortak statik yardımcılar (`:207-294`) yeni iki sınıfa ayrılır:
  - **`PlaybackCommands`**: `playEpisode`, `toggle`, `startForegroundCompat`, `startServiceSafe`, yeni `stop` / `undoStop` / `seek`. Sözleşmenin UI tarafıdır, bu yüzden **Backend** sahiplenir.
  - **`PlaybackLabels`**: `stateLabel`, `retryLabel`, `formatEpisodeLength`, `takeNewCredit`. **UI** sahiplenir.
- Çağrı yeri: 22 nokta, 8 dosyada (grep). `PlaybackStateStoreLogicTest` de `PlayerActivity`'ye başvuruyor. Geçişte PlayerActivity'de `@Deprecated` delegeler bırakılabilir; ama tek PR'da taşımak daha temiz.
- `finish()` çağrıları (`:324`, `:476`, `:1371`) host callback'ine döner. Sayfada "bölüm bulunamadı" durumunda sayfa küçülür ve Snackbar çıkar, ekran kapanmaz.
- `isFinishing()` korumaları (`:467,509,534,1325,1417`) `destroyed || token != episodeToken` olur (A5-94).

**A5-92 (Y) — Kimlik çakışması: `@id/playerStatus` iki layout'ta var**
- `activity_player.xml:327` ve `view_player_full_radio.xml:132` aynı kimliği kullanıyor. İkisi aynı hiyerarşiye girince iki sorun çıkar:
  - (1) `PlayerSheetController.java:137` `activity.findViewById(R.id.playerStatus)` ilk eşleşmeyi döndürür. Bu podcast görünümünün durum satırı olabilir.
  - (2) Activity'nin görünüm durumu kaydı kimliğe göre `SparseArray` tutar. Aynı kimlikli iki view birbirinin durumunu ezer (NestedScrollView konumu, V5-11).
- Çözüm:
  - Podcast layout'unda bütün kimliklere `pod…` öneki verilir (`podStatus`, `podScroll`…). Radyo görünümünün kaydırıcısı `playerScroll` olarak kalır.
  - Her iki controller'da da bağlama `root.findViewById` ile yapılır (B1 controller'ı da `full.findViewById`'e çevrilmeli).
  - Lint'e `DuplicateIds` kontrolü yetmez (include'lar ayrı dosyada); `comm` ile kimlik kesişimi derleme sonrası kontrol listesine konur.

**A5-93 (Y) — Sayfa hangi bölümü gösterir? Kural: "servisin bölümü, iyimser köprüyle"**
- PlayerActivity bölümü intent'ten sabit alıyor (`:321-322`). Sayfada bölüm değişkendir.
- Bütün giriş noktaları ya **çalan** bölümü (mini, bildirim) ya da **autoplay** bölümü (liste, "Devam et") açar. Bu yüzden kural şu:
  - `snapshot.isEpisode()` ise podcast görünümü `snapshot.getEpisodeId()`'yi gösterir.
  - Liste dokunuşundan ilk yayına kadar hedef bölüm iyimser gösterilir (`showPendingEpisode(show, ep)`, B1 `showPending(station)` deseni). İlk yayın aynı kimliği getirince köprü kalkar. 5 sn içinde gelmezse ya da `error` gelirse köprü bırakılır.
- `setEpisode()` sıfırlaması:
  - alanlar: `transcript`, `formatted`, `highlightedIndex`, `highlightTargetMs`, `coveredMs`, `sessionCreditMs`, `savedPositionMs`, `creditsToday`, `lastStatusText`
  - `removeA11yActions()`, `selectionCallback.setResult(null)`, metin temizliği, `transcriptScroll.scrollTo(0,0)`
  - `following=true`, yeni `episodeToken`
- Canlıya geçişte (istasyona dokunma) podcast görünümü GONE olur, radyo görünümü gelir. Controller `setEpisode(null)` ile ağ geri çağrılarını geçersiz kılar.
- Boşta (idle) durumda bölüm görünümü gösterilmez. Main'de boştaki sayfa radyo "son istasyon" düzenindedir (S9). Son dinlenen podcast'i boşta göstermek kapsam dışı (D, backlog).

**A5-94 (Y) — Bayat geri çağrılar**
- `PodcastRepository` geri çağrıları (`loadTranscript :508`, `loadStates :533`, `loadEpisodes :466/1416`) bölüm değişse de gelir.
- Activity'de bölüm sabit olduğu için bu bir sorun değildi. Sayfada ise A bölümünün metni B bölümünün görünümüne yazılabilir.
- Çözüm: her istekte `final int token = episodeToken; final String id = episodeId;` yakalanır; geri çağrıda `destroyed || token != episodeToken` ise dönülür. `findNextEpisode` de aynı korumayı alır.

**A5-95 (O) — Yaşam döngüsü eşlemesi (controller, host lifecycle gözlemcisi)**

| PlayerActivity | Controller |
|---|---|
| `onCreate` gövdesi `:338-404` | Kurucu: view bağlama, listener'lar, `PlaybackStateStore.observe(host, …)` **yok**. Host kendi `onState`'inden `sheet.bind(snapshot)` → `podcast.bind(snapshot)` çağırır (tek gözlemci, sıra belirli). |
| `onResume :414-424` | `onResume(owner)`: `receivedState=false`, autoplay zaman aşımı, TalkBack dinleyicisi, `renderSyncNotes`, `loadStates`. `requestRefresh` host'ta zaten var (Main `requestServiceState`), ikinci kez gönderilmez. |
| `onPause :428-436` | `onPause(owner)`: dinleyiciyi çıkar, `autoplayTimeout` iptal. |
| `onSaveInstanceState :439-443` | SavedStateRegistry sağlayıcısı: `following`, `autoNoteExpanded`, `showId`/`episodeId` (süreç ölümü), `autoplayPending=false`. |
| `onDestroy :446-450` | `onDestroy(owner)`: `handler.removeCallbacksAndMessages(null)`, `removeA11yActions()`, `destroyed=true`, açık `BottomSheetDialog` kapat (pencere sızıntısı). |

- `resumedNow` hesabı (`:552`) `host.getLifecycle()` ile aynen çalışır.
- **restoreGuard (V5-11):** Kayıtlı durum varsa ve `following` true ise kurulur (`:332-335`). NestedScrollView konumunu Activity geri yüklediği için kural aynen geçerli. Kimliklerin tekil olması şarttır (A5-92).
- Döndürmede sayfa durumunu CoordinatorLayout korur. Podcast görünümü, ilk yayın gelene kadar kayıtlı bölümü iyimser gösterir. Bu yüzden süreç ölümünde boş kalmaz.
  - Store `EMPTY` ve servis yoksa: Main'de radyo boşta düzenine düşülür (S9; kabul).
  - EpisodeList'te sayfa gizlenir.
- **a11y eylem kimlikleri:** `ViewCompat.addAccessibilityAction` görünüm başına 32 kimlik havuzu kullanır. Sayfada aynı `transcriptText` birçok bölümde yeniden kullanılır. Bu yüzden `setEpisode` ve `onDestroy` sırasında `removeA11yActions()` çağrılması **zorunlu** (aksi halde havuz dolar ve `0` döner; `:1282`).

**A5-96 (O) — `autoplayPending`**
- **Sayfada çoğunlukla gereksiz:** host `store.current()`'ı bilir. Liste dokunuşunda `playStation` deseni uygulanır:
  - aynı bölüm çalıyorsa yalnız `expand`;
  - duraklatılmışsa `toggle` + `expand`;
  - değilse `playEpisode` + `showPendingEpisode` + `expand`.
- **Soğuk açılışta gerekli:** bildirimdeki "Devam et" ile Main açıldığında store `EMPTY`. Bu durumda `autoplayPending` + `AUTOPLAY_WAIT_MS` (700 ms) kuralı (`:611-628`) aynen kullanılır; bayrak yalnız `savedInstanceState==null` iken kurulur.
- `playFromParagraph` bekleyen autoplay'i iptal eder (`:1163-1165`). Bu kural korunur.

**A5-97 (Y) — Kredi Snackbar'ı ve tamamlanma sayfası tek kez**
- Bugün Main (`:200`), EpisodeList (`:389`) ve PlayerActivity (`:596`) ayrı ayrı `takeNewCredit` çağırıyor; ilk çağıran krediyi tüketir. B1'de bu sorun değildi, çünkü üstteki ekrandan başkası STARTED olmaz.
- B2'de host ve sayfa aynı Activity'de. Host önce tüketirse controller'ın `sessionCreditMs`'i (`:598`) 0 kalır ve tamamlanma sayfası "+X eklendi" yerine "kapsam yetmedi" ya da düz "Tamamlandı" yazar. **Hatalı başlık.**
- **Çözüm:**
  - (a) Kredi Snackbar'ını yalnız host gösterir (tek `takeNewCredit`). Sayfa açıkken çapa `snackbarAnchor()` olur (podcast'te `controlsPanel`'in üstü).
  - (b) Controller oturum kredisini **tüketmeden** hesaplar. Bölüm etkin ve COMPLETED değilken görülen `lastCreditId` saklanır (`creditIdAtStart`). COMPLETED geçişinde `snapshot.getLastCreditId()` farklıysa ve `episodeId + "@"` ile başlıyorsa kredi bu oturumundur, süre `getLastCreditMs()`'tir. Servis `completionId = guid@sessionStart` (`RadioService.java:2806`).
- **Tamamlanma sayfası:** geçiş kuralı aynı (`:605-609`; `previousState != null`, döndürmede yeniden açılmaz).
  - Çoklu pencerede (API 29+ multi-resume) Main ve EpisodeList aynı anda STARTED olabilir. İkisi de sayfayı açmasın diye store'a bellek içi `consumeCompletion(key)` eklenir; `key = episodeId + "|" + lastCreditId-ya-da-geçiş zamanı`. **D**: yalnız çoklu pencere.
- "Sonraki bölüm" (`:1368-1372`): `startActivity + finish` yerine `host.onOpenEpisode(next)` → `playEpisode` + `setEpisode` (sayfa açık kalır).

**A5-98 (O) — Diğer taşıma notları**
- Renk/stil context'i: `TranscriptFormatter.format(host, …)` ve `ParagraphHighlightSpan(host)` her zaman Activity context'iyle çağrılır (palet, CLAUDE.md kuralı). Application context kullanılmaz.
- **İnset'ler:** PlayerActivity `appBar` üst payını ve `controlsPanel` alt payını kendisi veriyor (`:310-318`). Sayfada üst pay `playerFull`'a, alt pay sayfa köküne veriliyor (`PlayerSheetController.java:285-290`). Ortak view inset'e karışmamalı; payları host verir.
- **Kompakt düzen** (`:931-943`): `screenHeightDp < 500` kuralı sayfada da geçerli. Sayfa tam açıkken ekranın tamamını kapladığı için ölçüt değişmez.
- **Canlı bölge:** `podStatus` `polite`. Sayfa daraltılmışken `NONE` olmalı, B1'deki radyo `status` (`PlayerSheetController.java:336`) gibi. Aksi halde mini ile birlikte iki kez okunur.
- **Saniyelik güncelleme:** slider ve konum metni de saniyede bir güncelleniyor. Bu, uiautomator'ın idle beklemesini düşürüyor (V5-76); test planı buna göre yazıldı.
- **⚠ Regresyon (O):** B1 mini'deki ☾ düğmesini kaldırdı (S6), PlayerActivity'de de uyku yok. Bu yüzden **podcast'te uygulama içinden uyku kurulamıyor**; yalnız medya kartındaki `rt.SLEEP` ile kurulabiliyor. B2 podcast görünümüne Uyku eklemeli: ⋮ ya da kontrol satırı, `mini.showSleepTimerDialog()` yeniden kullanılır.

## 2. Kaydırma çakışması

**A5-100 (Y) — Sürükleme kapısı tek view'a bağlı**
- `PlayerSheetBehavior.setDragRegion(topBar)` (`PlayerSheetController.java:167`) radyonun `playerTopBar`'ını bölge yapıyor. Podcast görünümünün üst şeridi bu bölgenin dışında kalır; açık podcast sayfası hiçbir yerden aşağı sürüklenemez.
- **Öneri:** üst şerit (tutamaç + ⌄ + başlık + ⋮) `view_player_full_radio.xml`'den çıkarılır, `playerFull`'ün içinde **ortak şerit** olur; altında radyo/podcast içerik kabı durur.
  - Tek sürükleme bölgesi, tek ⌄ ve tek ⋮ olur.
  - Başlık moda göre değişir (V5-72).
  - PlayerActivity host'u bu şeridi değil kendi toolbar'ını kullanır.
- Şeritteki düğmeler (⌄, ⋮, metin göster/gizle) bölge içinde tıklanabilir kalır. ViewDragHelper dokunma eşiği aşılmadan yakalamaz (B1'de ⌄ ile doğrulandı).

**A5-101 (B) — Material 1.12 nested scroll: kapı yeterli, ek iş az**
- (A5-73/74 bytecode notları geçerli.) Açıkken bölge dışındaki ACTION_DOWN `draggable=false` yapar. Bu durumda:
  - `onInterceptTouchEvent` olayları yok sayar;
  - `onNestedPreScroll` ve `onNestedScroll` (aşağı yön, `!draggable` dönüşü) sayfayı taşımaz;
  - `onNestedPreFling`, hedef referansla eşleşmezse false döner.
- Sonuç: senkron metin kaydırması ve fırlatması, Slider, `HorizontalScrollView` hız şeridi (nested değil) ve metin seçim tutamaçları (ayrı popup penceresi) sayfayı kapatmaz.
- **Tek nested child sınırı:** `onLayoutChild` → `findScrollingChild` VISIBLE olan **ilk** nested-scroll view'u seçer, sırayla derinlemesine arar. Sayfada iki aday var: `playerScroll` (radyo) ve `podScroll` (metin). Görünmeyen içerik **GONE** olmalı, INVISIBLE yetmez. Modu değiştirince `sheet.requestLayout()` çağrılmalı ki referans yenilensin.
- Referansın yanlış olmasının etkisi yalnız şudur: açıkken bölgeden başlayan sürüklemede `tryCaptureView`, kaydırılmış içerik varken (`canScrollVertically(-1)`) yakalamayı reddedebilir. Kapı bu sorunu gizler, ama referans doğru tutulmalı.

**A5-102 (O) — Daraltılmışken bayat nested referansı (V5-79 adayı)**
- Sayfa DRAGGING/SETTLING sırasında yerleşirse `playerFull` VISIBLE olduğu için referans `playerScroll`'a kurulur. COLLAPSED'da `full` INVISIBLE yapılır; bu `requestLayout` tetiklemez, referans kalır.
- Daraltılmış sayfada ACTION_DOWN bu görünmez kaydırıcının sınırları içine düşerse (büyük yazı, yatay ekran, nav payı bölgesi) `touchingScrollingChild=true` olur ve sürükleme yakalanmaz.
- **Öneri (ucuz):** `applyState` yerleşik durumda kaydırıcılara `setNestedScrollingEnabled(expanded)` + `sheet.requestLayout()`. Ayrıca `BuildConfig.DEBUG`'da `onInterceptTouchEvent` DOWN günlüğü (durum, draggable, locked, isShown) eklenir; V5-79 emülatörde yeniden denenir.

**A5-103 (O) — Geri hareketi ve metin seçimi (`enableOnBackInvokedCallback="true"`, manifest :21)**
- API 33+'ta geri tuşu view'lara KEYCODE_BACK olarak gelmez. Metin seçimi açıkken (TextView/Editor ActionMode) geri hareketini sistem geri çağrıları sırasıyla kimin alacağı **belirsiz**:
  - beklenen: önce seçim kapanır;
  - risk: sayfanın `OnBackPressedCallback`'i küçültür, seçim menüsü sahipsiz kalır.
- Öneri: `TranscriptSelectionCallback` `onCreateActionMode`/`onDestroyActionMode`'da host'a "seçim açık" bildirir. Açıkken sayfa geri çağrısı `setEnabled(false)` yapılır. Emülatörde test edilir (§7 T9).
- Tamamlanma `BottomSheetDialog`'u ayrı pencere olduğu için geri önce onu kapatır (sorun yok).

**A5-104 (D) — Slider dokunma yayılımı**
- Slider ACTION_DOWN'da `isInScrollingContainer()` true ise basmayı geciktirir (dokunma eşiği). NestedScrollView dışında, `controlsPanel`'de olduğu için gecikme olmaz. Kapı açıkken bölge dışında kaldığı için sayfa sürüklenmez. Ek iş yok; test edilir.

## 3. Kaydırarak kapatma + Geri al

**A5-105 (Y) — Mevcut servis davranışı (Geri al'ın kaybettirdikleri)**
- `handleStop` (`RadioService.java:1281-1318`) şunları yapar: uyku zamanlayıcısını (`cancelSleepTimer`) ve yeniden bağlanmayı iptal eder, ICY başlığını siler, player'ı bırakır, `stopSelf` çağırır.
- Bölümde önce `captureEpisodePosition` + `saveEpisodeProgress` çağrılır. Bu kayıt **kapsamı ve `sessionStart`'ı da yazar** (`:2827-2843`; `sessionEvaluated` ise boş).
- **Kapsam oturum başına sıfırlanmıyor, kalıcı:** `onEpisodeResolved` (`:2505-2512`) `savedSession > 0 && resume > 0` ise kapsamı geri yükler. Yani STOP → `PLAY_EPISODE` kaldığın yerden ile kapsam ve kredi hakkı **korunur**.
  - **İstisna:** konum son 30 sn içindeyse `resumePosition` 0 döner → `newSession()` → kapsam kaybolur. Eşik dolmuş ama ENDED gelmemiş bir bölüm kredisiz kalır. Bugünkü Kapat düğmesinde de aynı. (D)
- Sıra güvenli: STOP'un kaydı ile yeni `PLAY_EPISODE`'un okuması aynı tek thread'li `diskIO` üzerinde sırayla çalışır.
- Radyo "tekrar çal" (`PLAY_STATION`) aynı servis örneği hâlâ yaşıyorsa `url.equals(currentStationUrl)` → `toggle()` (`:1210-1212`). `hasMedia=false` iken yeniden hazırlamalı; bu yol test edilmeli.

**A5-106 (Y) — İki seçenek**

| | **A. Anında STOP + Geri al = yeniden çal** (servis değişmez) | **B. Ertelenmiş STOP (önerilen)** |
|---|---|---|
| Sözleşme | Yok. Geri al: radyo `PLAY_STATION(url,name)`, bölüm `PLAY_EPISODE` (seek yok; kaldığı yerden) | `ACTION_STOP` + `EXTRA_STOP_GRACE_MS` (5000). Servis duraklatır, `stopPending` olur, süre sonunda `handleStop(false)`. `ACTION_UNDO_STOP` iptal eder ve durdurmadan önce çalıyorsa devam ettirir. |
| Uyku zamanlayıcı | Kaybolur. Kalan süre dakikaya yuvarlanıp yeniden gönderilebilir (`SLEEP_MIN_MINUTES=1`). | Korunur. |
| Duraklatılmış oturumu kapatma | Geri al **çalmaya başlar**. Önlem: Geri al yalnız `isPlayingIntent()` iken sunulur. | Durum aynen geri gelir (duraklatılmış kalır). |
| Radyo | 1–3 sn yeniden bağlanma; ICY ve yeniden deneme sayacı sıfırlanır. | 5 sn duraklatma → `decideToggle` RESUME (`STALE_PAUSE_MS` 30 sn); yeniden bağlanma yok. |
| Bölüm kapsamı | Korunur (son 30 sn istisnası). | Tam korunur. |
| Kilit ekranı ve bildirim | Hemen kalkar. | 5 sn "duraklatıldı" görünür. |
| Riskler | Düşük, test kolay. | Yeni durum bayrağı. Diğer her oynatma komutu bekleyen STOP'u iptal etmeli (TOGGLE, PLAY_*, SEEK play, NEXT/PREV, `AppForwardingPlayer` play). `handleStop`/`onDestroy` runnable'ı temizlemeli. |

- **Öneri: B.** Kullanıcının kaybını sıfırlayan tek seçenek bu; servis değişikliği ~40 satır. Bekleyen STOP kararı saf yardımcıya çıkarılıp test edilebilir: `PlaybackDecisions.cancelsPendingStop(action)`.
- Backend kapasitesi yoksa A uygulanır ve Geri al yalnız çalarken sunulur.
- B'nin ayrıntıları:
  - `player_state` `paused` kalır (yeni durum yok, bütün `switch`'ler etkilenmez). Yayına `stop_pending` (boolean) eklenir.
  - Snackbar süresi 4 sn, grace 5 sn olur; böylece Geri al her zaman grace içinde kalır.
  - Grace bitince "Devam et" bildirimi **bırakılmaz** (kullanıcı kapattı).
  - 10 dk kuralı (`scheduleForegroundDetach`) duraklatmada kurulur, `handleStop` → `stopForegroundCompat` onu iptal eder; ek iş yok.
  - Grace içinde uyku biterse normal `handleStop` çalışır.
  - Grace içinde süreç ölürse oturum zaten biter; kabul.
- B1 ✕ Kapat da aynı yolu kullanır: "Oynatma kapatıldı · Geri al".

**A5-107 (Y) — UI kuralları**
- **Main (hideable=false kuralı):** Sayfa yalnız COLLAPSED'tayken ve oturum etkinken (idle/completed değil) gizlenebilir. ACTION_DOWN'da (sayfa daraltılmış, oturum var) `setHideable(true)`, aksi halde false; `isHideableWhenDragging()` aynı bayrağı döner.
  - HIDDEN'a **kullanıcı sürüklemesiyle** gelindiyse (önceki durum DRAGGING/SETTLING, programatik bayrak yok) STOP gönderilir ve Snackbar "Oynatma kapatıldı · Geri al" çıkar. Çapa yok: `setAnchorView(null)`, alt boşluk nav payı.
  - Snackbar `onDismissed` (Geri al değilse): `COLLAPSED` + boşta son istasyon, `setHideable(false)`.
  - Geri al: `COLLAPSED` + komut.
  - `userDismissed` bayrağı varken `bind()` sayfa durumuna dokunmaz. Aksi halde gelen `paused`/`idle` yayını sayfayı hemen geri fırlatır.
- **EpisodeList:** hideable zaten true. HIDDEN kalır, Geri al'da COLLAPSED'a döner.
- **Geri sarmalayıcı** (`PlayerSheetController.java:200-206`) hideable'ı geçici kapatmaya devam eder. Hideable'ın dinamik hâle gelmesi bunu bozmaz.
- **Yanlışlıkla kapatma:** Material `shouldHide` ancak sayfa peek'in yarısından fazla aşağı inerse gizler. Ek olarak `setHideFriction` varsayılanda (0.1) bırakılır, `significantVelocityThreshold` yükseltilir. Liste kaydırırken mini'ye denk gelen fırlatma test edilir.
- **a11y:** Hideable iken Behavior sayfa düğümüne "kapat" eylemi ekler. Etiket "Oynatmayı kapat" olmalı (`replaceAccessibilityAction(ACTION_DISMISS)`). Tek dokunuş karşılığı ✕ Kapat (WCAG 2.5.7).
- Karar mantığı saf yardımcıya çıkarılır: `SheetStateRules.canSwipeDismiss(state, sessionActive, locked)`, `offerUndo(wasPlaying, stopPending)` + birim testi.

## 4. Giriş noktaları

**A5-108 (Y) — Hedef tablosu ve request code'lar**

| Giriş | Bugün (1.3.0) | B2 |
|---|---|---|
| Çalma bildirimi + session activity, bölüm (`RadioService.java:2147-2158`) | TaskStack → PlayerActivity, rc 4 | Main + OPEN_PLAYER + `EXTRA_OPEN_SHOW_ID/EPISODE_ID`, **rc 4** (bileşen Main'e döndüğü için eski PI ile kimlik çakışmaz), SINGLE_TOP\|CLEAR_TOP, UPDATE_CURRENT; TaskStackBuilder gereksiz |
| Aynısı, radyo | Main + OPEN, rc 12 | değişmez |
| "Devam et" bildirimi, bölüm (`:2178-2182`) | PlayerActivity autoplay, rc 14 | Main + OPEN + kimlikler + **`EXTRA_OPEN_AUTOPLAY`**, rc 14. Uyarı: `ReminderScheduler.EXTRA_AUTO_PLAY` **kullanılmaz**, çünkü `handleAutoPlay` son *istasyonu* çalar (`MainActivity.java:425-440`). |
| "Devam et", radyo | Main + AUTO_PLAY + OPEN, rc 13 | değişmez |
| Kutlama bildirimi (`:2348`) | Main, rc 0, OPEN yok | değişmez |
| Hatırlatma (Reminder rc 10/11) | değişmez | değişmez |
| Podcast sekmesi "Devam et/Son bölüm" (`MainActivity.java:293`) | PlayerActivity autoplay | sayfa: A5-96 kuralı |
| Bölüm listesinde satır (`EpisodeListActivity.java:314`) | PlayerActivity autoplay | EpisodeList'in **kendi** sayfası (A5-114) |
| Mini gövde, podcast (`MiniPlayerController.java:303-304`) | PlayerActivity | `expand()` |
| Tamamlanma "Sonraki bölüm" (`PlayerActivity.java:1370`) | PlayerActivity | `host.onOpenEpisode` |

- getActivity rc kullanımı: 0 (kutlama), 4, 12, 13, 14 (servis); 10, 11 (Reminder). Yeni rc gerekmez; 15+ boş.
- PendingIntent kimliğinde tür (activity/service) ayrıdır; getService rc'leri 1–10 çakışmaz.
- **Main'de işleme:** `consumeOpenPlayer` (`:366-370`) kimlikleri de okuyup siler.
  - Kimlik varsa `sheet.openEpisode(show, ep, autoplay)` çağrılır: iyimser podcast görünümü + expand; autoplay varsa A5-96 soğuk açılış kuralı.
  - Kimlik yoksa B1 yolu.
  - Son uygulamalardan açılışta (`LAUNCHED_FROM_HISTORY`) yok sayılır.
- **CLEAR_TOP etkisi:** EpisodeList üstteyken bildirime dokunmak listeyi yığından siler (V5-80 ile aynı). ÜS'e bilgi.
- `expand()` bugün `episodeMode`'da yok sayılıyor (`PlayerSheetController.java:265`); B2'de kaldırılır. Store `EMPTY` iken OPEN gelirse ve kimlik yoksa, ilk yayına kadar (en çok 700 ms) bekleyen `pendingExpand` kurulur. Bu, palet restart'ında radyo → podcast titremesini önler.

## 5. ⋮ menüsü

**A5-109 (O)**
- **Yer ve araç:** Ortak üst şeritte (A5-100), `androidx.appcompat.widget.PopupMenu` (PlayerActivity `:1030-1053` deseni) ve sabit öğe kimlikleri.
- **Öğeler:**
  - Podcast: Yazı büyüt/küçült, Web'de aç (yalnız `https://`), Uyku (A5-98), Metni gizle/göster (şeritte değilse).
  - Radyo: Uyku zaten düğmede; istasyon web sayfası yok.
  - Her iki mod: Ayarlar.
- **Ayarlar ve palet (V5-77):** ⋮ → Ayarlar → dönüşte `MainActivity.onResume` restart intent'i (`:447-457`).
  - Sayfa açıksa OPEN_PLAYER eklenir; B2'de **podcast modundaysa kimlikler de eklenir**, yoksa yeni örnek önce radyo boşta görünümünü gösterir.
  - EpisodeList `recreate()` kullandığı için SavedState korunur. Controller, SavedStateRegistry'den bölümü geri yükler.
- **PopupMenu ömrü:**
  - Döndürmede kapanır (kabul).
  - Sayfa küçülünce ya da mod değişince `dismiss()` çağrılır. Menü açıkken gelen idle yayını "Web'de aç" ile bayat bölüme gitmesin; geri çağrıda `episodeToken` kontrol edilir.
- **TalkBack:** ⋮ `contentDescription` "Diğer seçenekler"; düğme 48dp.

## 6. B1 kalanları

| ID | Şiddet | Teknik çözüm |
|---|---|---|
| **A5-110 / V5-72** | D | Başlık ortak şeritte, durumdan hesaplanır. Radyo: çalıyor/bağlanıyor → "Şu an çalıyor"; duraklatıldı → "Duraklatıldı"; boşta/süreç ölümü → "Son dinlenen". Podcast: "Podcast · {dizi adı}". Başlık erişilebilirlik başlığı olarak kalır, odak hedefi değişmez. |
| **A5-111 / V5-73** | D | Yatayda tutamaç ile başlık tek satır olur (tutamaç 48dp genişlik, sola). Üst şerit ~56dp'ye iner. `playerColumns` yatayda `gravity=top`, kontrol sütunu üstten başlar. Ölçüt: 1080×2400 yatayda Uyku/Kapat ilk görünümde ekranda. |
| **A5-112 / V5-74** | D | Neden: `playerColumns` `fillViewport` + `gravity="center"` (`view_player_full_radio.xml:66-72`). İçerik dikeyde ortalandığı için ♪ satırı (en çok 2 satır) gelip gidince her şey yarı yüksekliği kadar kayıyor. Çözüm: dikeyde `gravity="top\|center_horizontal"` ya da canlıda ♪ satırını boşken INVISIBLE tutmak (yalnız idle/hata durumunda GONE). |
| **A5-113 / V5-79** | D | A5-102 (bayat nested referans) + DEBUG günlüğü. Emülatörde `input motionevent DOWN/MOVE/UP` ile 10 tekrar; Kapat'tan hemen sonra ve süreç geri yüklemesinden hemen sonra. |
| **A5-114 / V5-80** | D | EpisodeList sayfası **genişleyebilir** olur (`new PlayerSheetController(this, true, true)`; radyo ve podcast). Radyo mini'si Main'e gitmez; `MiniPlayerController.java:309-311`'deki CLEAR_TOP dalı kalkar. Radyo görünümü hedef bloğunu snapshot'tan kendisi hesaplar (`showProgress` Main'e bağlı olmamalı; hafta sonu bilgisi `GoalRules`/`PreferenceHelper`'dan); seri satırı EpisodeList'te gizli. Geri çağrısı genişleyebilen sayfada zaten kayıtlı (`:213`). |

## 7. Emülatör doğrulama planı (AVD `research`, API 34)

**Hazırlık**
- Soğuk açılış: `emulator -avd research -no-snapshot`.
- Wi-Fi bağlanmadıysa: `adb root` + `adb shell cmd wifi connect-network AndroidWifi open`.
- Git Bash'te: `export MSYS_NO_PATHCONV=1`.
- Ekranı açık tut: `adb shell svc power stayon true`.

**Ölçüm**
- Sayfa durumu: `adb shell dumpsys activity top | grep -E "playerSheet|playerFull|podScroll|playerScroll"`. Görünürlük bayrağı ve `top` değeri okunur. EXPANDED'da sayfa `top` 0, COLLAPSED'da ekran yüksekliği − peek.
- Metin ve düğümler: `uiautomator dump --compressed /sdcard/u.xml`. Başarısızsa 3 kez yeniden denenir (V5-76). Koordinatlar `bounds`'tan hesaplanır, sabit sayı kullanılmaz.
- Servis: `dumpsys media_session` (durum, konum, hız). Kayıt: `adb exec-out run-as com.example.radio_timer cat files/podcasts/state.json` (debug derleme).
- Sağlamlık: `adb logcat -b crash -d` her testten sonra boş olmalı.

| # | Test | Komut / adım | Beklenen |
|---|---|---|---|
| T1 | Listeden bölüme dokunma | Podcast sekmesi → dizi → satır | Bölüm çalar, EpisodeList'in sayfası açılır; PlayerActivity **açılmaz** (`dumpsys activity activities \| grep mResumed`) |
| T2 | Aynı bölüme tekrar dokunma | Çalarken aynı satır | Duraklamaz, yalnız açılır |
| T3 | Metin kaydırma | Açıkken metin ortasında `input swipe x 1800 x 600 300`, ters yön, hızlı `… 80` | Sayfa `top` değişmez, metin kayar, "Takip et" görünür |
| T4 | Şeritten kapatma | `input swipe x {şerit} x 2000 300` | COLLAPSED |
| T5 | Slider | Slider üzerinde yatay `input swipe x1 y x2 y 500` | Konum değişir (media_session), sayfa sabit |
| T6 | Hız şeridi | Yatayda/font 1.3'te hız şeridinde yatay kaydırma + 1,25× | Hız 1,25 (media_session), sayfa sabit |
| T7 | Dokun-atla | Paragrafa tek dokunuş | Konum paragraf başı ±1 sn; vurgu |
| T8 | Uzun basma seçimi | `input swipe x y x y 1200` | "Kopyala/Çevir" menüsü sayfanın üstünde |
| T9 | Seçim + geri (A5-103) | T8 sonrası `input keyevent 4` | Önce seçim kapanır, sayfa açık kalır; ikinci geri küçültür |
| T10 | ⟲10/⟳10 ve oynat/duraklat | düğmeler | Konum ±10 sn, durum doğru |
| T11 | Tamamlanma (kredisiz) | Slider'ı sona çek | Sayfa bir kez açılır ("süre eklenmedi"); geri önce dialog'u kapatır |
| T12 | Tamamlanma (kredili) | En kısa SEND bölümü 1,25× ile sonuna kadar | Snackbar "+X eklendi" **bir kez**; tamamlanma başlığı "+X eklendi" (A5-97); `listening_logs` artışı |
| T13 | Tekrar dinle | T12 sayfasında | Baştan çalar, yeni oturum; ikinci tamamlamada kredi (günde 2 sınırı) |
| T14 | Sonraki bölüm | T11/T12 sayfasında | Sayfa açık kalır, yeni bölüm, metin yeniden yüklenir, eski metin görünmez (A5-94) |
| T15 | Döndürme | `settings put system accelerometer_rotation 0; settings put system user_rotation 1`, sonra 0 | Sayfa açık, aynı paragraf, takip durumu korunur (V5-11), kompakt düzen |
| T16 | Süreç ölümü | Duraklat → Kapat → Home → `am kill com.example.radio_timer` → son uygulamalardan dön | Çökme yok; Main radyo boşta düzeni ya da EpisodeList gizli sayfa |
| T17 | Bildirim içeriği (bölüm) | `cmd statusbar expand-notifications` → bildirime dokun | Main açılır, sayfa açık, **doğru bölüm** (A5-108) |
| T18 | Devam et (bölüm) | Geçici `FOREGROUND_DETACH_DELAY_MS` kısaltmasıyla debug APK ya da 10 dk bekleme | Main + sayfa + kaldığı yerden çalar (son istasyon **çalmaz**) |
| T19 | Kaydırarak kapatma (Main) | Çalarken COLLAPSED mini'den `input swipe x {mini} x 2390 150` | Sayfa gizlenir, Snackbar "Geri al"; Geri al → aynı durum (B: duraklatılmış kalır / çalan devam eder; uyku korunur); beklenirse mini boşta son istasyonla geri gelir |
| T20 | Boşta mini kaydırma | idle iken aynı swipe | Gizlenmez (hideable=false) |
| T21 | EpisodeList kaydırarak kapatma | aynı | Gizli kalır; Geri al'da geri gelir |
| T22 | Kapsam korunumu | Uzun bölümde %30 dinle → kaydırarak kapat → bekle → yeniden çal | İlerleme satırı ≈%30 (state.json `coverage`) |
| T23 | ⋮ → Ayarlar → palet | Sayfa açıkken (podcast) | Main yeniden açılır; sayfa açık ve podcast görünümünde (radyo titremesi yok) — V5-77 |
| T24 | Radyo ⇄ podcast | Podcast sayfası açıkken istasyona dokun (sayfayı küçültüp) ve tersi | Görünüm değişir; ikisi aynı anda görünmez; nested hedef doğru (T3 radyo yatayda tekrar) |
| T25 | TalkBack | `settings put secure enabled_accessibility_services com.google.android.marvin.talkback/com.google.android.marvin.talkback.TalkBackService; settings put secure accessibility_enabled 1` (eğitim çıkarsa bir kez elle geç) | Açılınca odak başlıkta; paragraf eylemleri (3 eylem) çalışır, tek dokunuş atlamaz; daraltılınca odak mini'de; durum metni iki kez okunmaz; "Oynatmayı kapat" eylemi. Sonunda TalkBack kapatılır. |
| T26 | Font 1.3 + yatay | `settings put system font_scale 1.3` | Kontroller kesilmez; V5-73 ölçütü |
| T27 | İndirilmiş bölüm uçak modunda | `cmd connectivity airplane-mode enable` → çal → **disable** | Çalar, metin görünür |
| T28 | V5-79 tekrarı | A5-113 | 10/10 açılır |
| T29 | Gerileme | Radyo B1 testleri 2,3,5,8,9,10,12 (fazb1-dogrulama) | B1 ile aynı |

Sonda: uçak modu kapatılır, TalkBack kapatılır, `font_scale 1.0`, döndürme otomatik, `svc power stayon false`.

## 8. Riskler, dosya sahipliği, sözleşme

**A5-115 — Risk tablosu**

| # | Risk | Etki | Önlem |
|---|---|---|---|
| R-B2-1 | `playerStatus` kimlik çakışması; `activity.findViewById` yanlış view'u döndürür, durum kaydı ezilir (A5-92) | Y, kesin | `pod` öneki + `root.findViewById` |
| R-B2-2 | Sürükleme bölgesi yalnız radyo şeridi; podcast açıkken kapanamaz (A5-100) | Y, kesin | ortak üst şerit |
| R-B2-3 | Bayat repo geri çağrısı başka bölüme metin yazar (A5-94) | Y | `episodeToken` |
| R-B2-4 | Host krediyi tüketir, tamamlanma başlığı yanlış olur (A5-97) | Y | tek tüketici + `creditIdAtStart` |
| R-B2-5 | Kaydırarak kapatmada Geri al uyku/duraklatma/kapsam kaybettirir (A5-105/106) | O | ertelenmiş STOP (B) |
| R-B2-6 | `bind()` yayını gizlenen sayfayı geri fırlatır (A5-107) | O | `userDismissed` bayrağı, `onDismissed`'a bağlı |
| R-B2-7 | "Devam et" bölümde son istasyonu çalar (yanlış extra) | Y | `EXTRA_OPEN_AUTOPLAY`, `EXTRA_AUTO_PLAY` değil |
| R-B2-8 | Seçim açıkken geri hareketi sayfayı küçültür (A5-103) | O | seçimde geri çağrısı kapalı |
| R-B2-9 | Bayat nested referans daraltılmış sürüklemeyi yutar (A5-102, V5-79) | D–O | nested kapat + requestLayout |
| R-B2-10 | a11y eylem kimlik havuzu dolar (A5-95) | D | `setEpisode`/`onDestroy`'da kaldır |
| R-B2-11 | Podcast'te uyku kurulamıyor (B1 regresyonu, A5-98) | O | ⋮/kontrol satırında Uyku |
| R-B2-12 | OPEN + store EMPTY: radyo → podcast titremesi | D | bildirim/restart intent'inde kimlik + `pendingExpand` |
| R-B2-13 | Fragment seçilirse eski geçişli fragment 1.3.6 + transaction state-loss | O | controller deseni (ya da sürüm sabitle) |
| R-B2-14 | Tek PR'da 22 çağrı yerinin taşınması (gerileme) | O | derleme + 249 test + T29 |
| R-B2-15 | Çoklu pencerede iki tamamlanma sayfası | D | `consumeCompletion` |

**A5-116 — Dosya sahipliği**
- **UI (Ajan 2):**
  - yeni `PodcastPlayerController.java`, `view_player_podcast.xml`, `PlaybackLabels.java`
  - `PlayerActivity.java` (ince host → B2-b'de trampolin), `activity_player.xml` (include)
  - `PlayerSheetController`, `PlayerSheetBehavior` (dinamik hideable, nested kapatma, bölge), `MiniPlayerController`
  - `MainActivity` (OPEN + kimlik, restart intent, liste dokunuşu kuralı, Snackbar çapası)
  - `EpisodeListActivity` (genişleyebilen sayfa)
  - `view_player_sheet.xml` (ortak üst şerit + içerik kabı), `view_player_full_radio.xml` (şerit çıkarılır, V5-72/73/74), `strings.xml`
  - `PodcastShowAdapter` ve `EpisodeAdapter` (yalnız çağrı yerleri)
- **Backend (Ajan 3):**
  - `RadioService`: bölüm içerik intent'i ve session activity → Main (rc 4); Devam et bölüm → Main (rc 14); ertelenmiş STOP (`EXTRA_STOP_GRACE_MS`, `ACTION_UNDO_STOP`, `EXTRA_STOP_PENDING`, iptal kuralları)
  - yeni `PlaybackCommands.java`
  - `PlaybackSnapshot` (`isStopPending`), `PlaybackStateStore` (`consumeCompletion`)
  - `PlaybackDecisions.cancelsPendingStop` + yeni saf `SheetStateRules`
  - testler: `PlaybackDecisionsTest`, yeni `SheetStateRulesTest`, `PlaybackSnapshotTest`, `PlaybackStateStoreLogicTest` (PlayerActivity başvurusu güncellenir)
  - doğrulamadan sonra `app/build.gradle.kts`: `versionCode 5`, `"1.4.0"`. Fragment seçilirse `androidx.fragment` sabitleme.
- `ReminderReceiver`: değişiklik yok.
- Sözleşme dosyası ilk iş olarak sabitlenir; UI sabitleri `MainActivity`'de tanımlar, Backend onlara başvurur (B1 deseni).

**A5-117 — Arayüz sözleşmesi (yeni)**

| Sabit | Değer | Tür / yön |
|---|---|---|
| `MainActivity.EXTRA_OPEN_SHOW_ID` | `"open_show_id"` | String; OPEN_PLAYER ile; servis → Main |
| `MainActivity.EXTRA_OPEN_EPISODE_ID` | `"open_episode_id"` | String |
| `MainActivity.EXTRA_OPEN_AUTOPLAY` | `"open_autoplay"` | boolean; yalnız Devam et (bölüm). Tek kullanımlık, `LAUNCHED_FROM_HISTORY`'de yok sayılır. |
| `RadioService.EXTRA_STOP_GRACE_MS` | `"stop_grace_ms"` | long; `ACTION_STOP` ile (startService). 0/yok = bugünkü anında STOP. |
| `RadioService.ACTION_UNDO_STOP` | `"com.example.radio_timer.action.UNDO_STOP"` | startService (grace içinde servis ön planda). Bekleyen STOP yoksa REQUEST_STATE gibi davranır. |
| `RadioService.EXTRA_STOP_PENDING` | `"stop_pending"` | boolean; her yayında; `player_state` `paused` kalır |

- Kural: grace sırasında oynatma başlatan her komut (TOGGLE, PLAY_STATION, PLAY_EPISODE, SEEK+play, NEXT/PREV, session play) bekleyen STOP'u iptal eder. REQUEST_STATE, SLEEP_TIMER ve SET_SPEED iptal etmez. Grace bitince "Devam et" bildirimi bırakılmaz.
- CLAUDE.md "UI → Servis" satırına `ACTION_STOP` (startService; `stop_grace_ms` isteğe bağlı) ve `ACTION_UNDO_STOP` eklenir.

---

## Net B2 mimari önerisi
1. **Yapı:** `PodcastPlayerController` (Fragment değil) + `view_player_podcast.xml`, bütün bağlamalar `root.findViewById` ile ve `pod` önekli kimliklerle. Sayfa ve PlayerActivity aynı controller'ı barındırır; doğrulamadan sonra PlayerActivity trampolin olur.
2. **Sayfa:** `playerFull` = ortak üst şerit (tek sürükleme bölgesi, ⌄, durum başlığı, ⋮) + içerik kabı (radyo | podcast; biri GONE, modda `requestLayout`).
3. **Gösterilen bölüm:** servisin bölümü (iyimser köprüyle). `setEpisode` tam sıfırlama + `episodeToken`. Kredi Snackbar'ını yalnız host gösterir; tamamlanma başlığı `lastCreditId` farkından hesaplanır.
4. **Giriş noktaları:** bütün bölüm girişleri Main/EpisodeList sayfasına. Bildirim rc 4/14 → Main + kimlikler (+ `open_autoplay`); `EXTRA_AUTO_PLAY` bölümde kullanılmaz.
5. **Kaydırarak kapatma:** yalnız daraltılmış ve etkin oturumda; ertelenmiş STOP (5 sn) + Geri al (4 sn Snackbar). Main'de boşta hideable=false korunur.
6. **Önce düzeltilecekler:** podcast uyku girişi (B1 regresyonu), EpisodeList sayfasının genişleyebilmesi (V5-80), V5-72/73/74 düzen düzeltmeleri.
