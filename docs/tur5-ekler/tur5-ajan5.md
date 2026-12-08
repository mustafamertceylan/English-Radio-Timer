# Tur 5 — Ajan 5 (Denetçi) teknik ön raporu

Tarih: 2026-12-03 · Dal: `tur3` (HEAD `f472450`) · Kod değiştirilmedi.
Kaynaklar: CLAUDE.md (sözleşme, Backlog 1), `docs/adim1-kararlar.md` §1, `docs/tur2-kararlar.md` §1.1 ve tablo (B2, T6), `docs/tur3-kararlar.md` (C6, D2, V1), `RadioService.java` (1739 satır), Activity alıcıları, `MiniPlayerController`.
Sürüm doğrulaması: developer.android.com Media3 sürüm notları ve **Google Maven AAR'larının içindeki `aar-metadata.properties` ile manifestleri**. Bu bölümde tahmin yok, değerler AAR'lardan okundu. API imzaları `javap` ile `media3-session-1.9.4` üzerinden kontrol edildi.

---

## 0. Özet karar (net mimari önerisi)

**(a) seçeneğini öneriyorum: mevcut `RadioService` kalsın, içine Media3 `MediaSession` eklensin. Tam `MediaSessionService` geçişi (b) önerilmez.**
- Session, ExoPlayer'ın üstüne konan bir `ForwardingPlayer` sarmalayıcısıyla kurulur. Dışarıdan gelen her komut, mevcut intent komutlarıyla aynı servis metotlarına gider: `toggle`, `handleStop`, `seekEpisode`, `handleSetSpeed`.
- Bildirimi ve ön plan (foreground) yönetimini yine `RadioService` yapar. Bildirim `MediaStyleNotificationHelper.MediaStyle(session)` ile session token'a bağlanır.
- Broadcast sözleşmesi aynen korunur ve UI için **tek kaynak** olarak kalır. Session yalnızca dış dünyaya açılır: kilit ekranı, Bluetooth, sistem medya kartı.
- `PlaybackStateStore` broadcast'le beslenir, `MediaController`'a bağlanmaz. Bu, adim1 §1'deki "kaynağı MediaController olur" cümlesinden bilinçli bir sapmadır (gerekçe A5-58). PM kararı gerekir.
- Media3 hedefi **1.9.4**: `minCompileSdk=35`, `minSdk=23`. 1.10.x ve 1.11.x `minCompileSdk=36` istediği için kapsam dışında kalır.

---

## A5-50 — Media3 sürümü (doğrulandı)

| Sürüm | Tarih | minCompileSdk | minSdk | Not |
|---|---|---|---|---|
| **1.9.4** | 2026-05-16 | **35** | **23** | compileSdk 35 ile uyumlu en yeni kararlı sürüm → **hedef** |
| 1.10.1 | 2026-05-12 | 36 | 23 | compileSdk 36 ister |
| 1.11.1 | 2026-09-10 | 36 | 23 | en yeni kararlı sürüm, compileSdk 36 ister |

- Bizim minSdk 24 olduğu için sorun yok. Media3, 1.5.0'da minSdk'yı 21'e, 1.9'da 23'e çıkardı. Not: 1.12-alpha Gradle minSdk'sını 24'e çekiyor, yani ileride de sınırdayız.
- 1.9.4'ün geçişli bağımlılıkları: `androidx.core 1.8.0`, `androidx.media 1.7.0`, `guava 33.3.1-android`, **`kotlin-stdlib 2.0.20`** (exoplayer üzerinden).
  - Uygulama turunda `./gradlew :app:dependencies` ile kotlin-stdlib-jdk7/jdk8 "Duplicate class" çakışması olup olmadığı kontrol edilmeli.
  - APK boyutu artar. R8 (A5-53) bu artışı büyük ölçüde geri alır.
- Eklenecek bağımlılık: `media3-session` (version.ref = media3). Exoplayer, hls ve common modüllerinin hepsi 1.9.4'e çıkar; sürümler aynı olmalı.

## A5-51 — 1.2.1 → 1.9.4: bizi etkileyen değişiklikler

| Konu | Etki | Yapılacak |
|---|---|---|
| `MediaSession.getSessionCompatToken()` | 1.9.4'te **yok** (javap) | Bildirimde `androidx.media.app.NotificationCompat.MediaStyle(compatToken)` kullanılamaz. **`androidx.media3.session.MediaStyleNotificationHelper.MediaStyle(session)`** kullanılır (`setShowActionsInCompactView`, `setCancelButtonIntent` var). |
| `setCustomLayout` / `setMediaButtonPreferences` | İkisi de 1.9.4'te var. Media button preferences 1.12-beta'da kararlı hale geliyor, yani 1.9'da `@UnstableApi` | `@OptIn(markerClass = UnstableApi.class)` gerekir (CLAUDE.md lint kuralı). |
| `MediaSession.setPlayer`, `setSessionActivity(PendingIntent)` | Var. 1.6'dan beri `null` da kabul ediyor | Mod değişince `setSessionActivity(contentIntentForMode())` çağrılır. |
| `MediaSession.Callback.onPlayerCommandRequest` | Var | Kullanılmaz. Yönlendirme `ForwardingPlayer` ile yapılır (A5-55). |
| Wake lock varsayılanı (1.9.0) | `WAKE_MODE_LOCAL` varsayılan oldu | Biz zaten `setWakeMode(C.WAKE_MODE_NETWORK)` (RadioService.java:419) kullanıyoruz, korunur. |
| Canlı yayında platform konumu ve seek (1.8.0) | Platform controller'lara canlı öğe için konum ve seek verilmiyor | İstenen davranışla aynı. Icecast MP3 "live" işaretli değil, ama seekable da değil. Yine de A5-55'te komut filtresiyle garantiye alınır. |
| Kaldırılan `Player.next()`/`hasNext()`/`previous()` (1.5, 1.8) | Kodumuzda kullanım yok | — |
| `Player.Listener` imzaları (`onPositionDiscontinuity`, `onPlaybackSuppressionReasonChanged`) | Değişmedi | — |
| Yeni suppression nedenleri (`UNSUITABLE_AUDIO_OUTPUT` vb.) | `PlaybackDecisions.isSuppressed` NONE dışındaki her nedeni `interrupted` sayar (PlaybackDecisions.java:20) | Doğru davranış. Testte kontrol edilir. |
| `@UnstableApi` sınıfları (`DefaultLoadControl.Builder`, `DefaultHttpDataSource.Factory`, `DefaultMediaSourceFactory`, `DefaultDataSource.Factory`) | `ensurePlayer`'da zaten `@OptIn` var (RadioService.java:394) | Session, ForwardingPlayer ve MediaStyle kullanan yeni metotlara da `@OptIn`. Lint `UnsafeOptInUsageError` yeni yerleri yakalar. |
| UA sabiti `RadioTimer/1.0 (Linux; Android) ExoPlayerLib/1.2.1` (RadioService.java:171) | Metin uygulamaya özgü, tarayıcı UA'sı değil | `ExoPlayerLib/1.9.4` yapılabilir. **17 istasyonun hepsi yeniden çalınmalı** (StreamTheWorld 32 KB kesme dersi). En güvenli seçenek sabiti olduğu gibi bırakmak. Önerim: sabit kalsın, yorumuna Media3 sürümü yazılsın. |
| 1.10'un `MediaSessionService extends LifecycleService` ve stale intent kontrolü, 1.11'in thread kuralları | 1.9.4'te yok | Gelecekteki 1.10+ yükseltmesi için not. (a) seçeneğinde MediaSessionService kullanmadığımızdan etkisi az. |

## A5-52 — (a) mı (b) mi? Media3'te MediaSessionService olmadan MediaSession

**Mümkün mü?** Evet. `new MediaSession.Builder(context, player).build()` herhangi bir `Service` içinde, ana looper'da kurulabilir. MediaSessionService olmadan:
- **Bildirim ve foreground sorumluluğu tamamen bizde.** Media3'ün `MediaNotificationManager` / `DefaultMediaNotificationProvider` sınıfları yalnız MediaSessionService içinde çalışır, bu yüzden **çift bildirim riski yoktur**.
- Platform `MediaSession` (legacy stub) yine oluşur ve aktiftir. Kilit ekranı, SystemUI medya kartı (Android 13+), Bluetooth AVRCP, kablolu kulaklık tuşu ve `adb input keyevent` bu platform token üzerinden çalışır.
- **Çalışmayacak olanlar**, hepsi kapsam dışı ve Backlog'a gider:
  - Uygulama süreci yokken Bluetooth "play" ile oynatmanın sürdürülmesi (playback resumption: `MediaButtonReceiver` + `MediaSessionService` + `onPlaybackResumption` gerekir).
  - Başka uygulamaların Media3 `MediaController` ile bağlanması (servis intent-filter'ı yok).
  - Android Auto (`MediaLibraryService` ister).

**(b) neden riskli?**
1. `MediaSessionService` foreground'u player durumuna göre kendisi açıp kapatıyor. 1.6+'da duraklatıldıktan 10 dk sonra foreground'u bırakıyor, hata ya da durmada bildirim kalıyor. Bu, sözleşmemizdeki iki kuralla çakışır: "duraklatınca foreground'da kalır, Kapat veya uyku bitince tamamen durur" ve "URL'siz PLAY_STATION önce startForeground".
2. Bildirim içeriği (hedefe kalan süre, uyku alt metni, "Bitince +x dk", connecting/error metinleri) `MediaNotification.Provider` yazmadan taşınamaz. Özel provider yazmak, kendi bildirimimizi korumaktan daha fazla kod demek. Ayrıca 1.10'da provider'a zorunlu bir metot ekleniyor.
3. `onStartCommand` media button intent'lerini işliyor. Bizim 9 intent eylemimiz `super`'e dokunmadan araya alınmalı. Ayrıca 5 sn kuralı ve `startForegroundCompat` sıralaması yeniden kurulmalı.
4. 1739 satırlık durum makinesinin (`PlaybackDecisions`, kredi, uyku, gün değişimi) servis iskeletiyle birlikte taşınması büyük bir gerileme yüzeyi açar.

**Karar: (a).** T6 için Media3'ün sağladığı tek kazanım (10 dk sonra arka plana inme) A5-60'ta ~40 satırla elde ediliyor.

## A5-53 — Release'de R8

- `app/build.gradle.kts` release bloğu: `isMinifyEnabled = true`, `isShrinkResources = true`. Mevcut `proguardFiles(... "proguard-rules.pro")` kalır.
- **Kural ihtiyacı düşük.** Kodda yansıma, Gson ya da `@Keep` yok. JSON için `org.json` kullanılıyor, o da platformda.
  - **Room 2.6.1:** AAR içindeki tüketici kuralı `-keep class * extends androidx.room.RoomDatabase`. Bu kural `AppDatabase_Impl`'i koruyor (AAR'dan okundu). Entity ve DAO'lar derlenmiş koddan doğrudan çağrılıyor, ek kural gerekmez.
  - **Media3:** exoplayer AAR'ı kendi `proguard.txt`'sini taşıyor (eklenti renderer'ları için `-dontnote`/`-keepclassmembers`). Session tarafında ek kural yok.
  - **Material, AppCompat, core-splashscreen:** tüketici kurallarını kendileri taşıyor. Manifest bileşenleri, layout'taki özel View'lar (`WeekBarsView`) ve `android:onClick` kullanılan 5 layout AAPT keep kurallarıyla otomatik korunuyor.
  - `proguard-rules.pro`'ya eklenecekler: `-keepattributes SourceFile,LineNumberTable` ve `-renamesourcefileattribute SourceFile` (okunabilir stack trace için). `mapping.txt` arşivlenmeli.
- **İmzasız release testi.** `assembleRelease` imzasız APK üretir, cihaza kurulamaz. Önerilen yol: `apksigner sign --ks ~/.android/debug.keystore --ks-pass pass:android --key-pass pass:android app-release-unsigned.apk`, ardından `adb install -r`.
  - Debug build da aynı anahtarla imzalandığı için **imza değişmez ve Room geçmişi silinmez.** Başka bir anahtarla imzalanırsa `adb uninstall` gerekir ve **dinleme geçmişi kaybolur**. Redmi'de kesinlikle yapılmamalı.
  - Alternatif: kalıcı bir `signingConfig` yerine geçici bir yerel Gradle özelliği. Debug anahtarı repoya yazılmamalı.
- R8 testi: tüm akışlar release APK'da da duman testinden geçmeli. Özellikle Room açılışı, podcast JSON, indirme, HLS ve ICY metadata.

## A5-54 — Session kurulumu (somut)

Hepsi `RadioService` içinde.
- `ensurePlayer()` (RadioService.java:395–475), `exoPlayer` kurulduktan sonra:
  - `sessionPlayer = new AppForwardingPlayer(exoPlayer, this)` (A5-55)
  - `mediaSession = new MediaSession.Builder(this, sessionPlayer).setId("radio_timer").setSessionActivity(contentIntentForMode()).setCallback(callback).build()`
  - ExoPlayer.Builder'a `.setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000)` eklenir (⟲10/⟳10 standart `COMMAND_SEEK_BACK/FORWARD`).
- Kapatma sırası her yerde **önce session, sonra player**: `handleStop()` (560–591, `exoPlayer.release()` öncesi) ve `onDestroy()` (359–378). Release edilmiş player'a bağlı session kalırsa IllegalStateException alınır.
- Metadata: `MediaItem.fromUri(...)` yerine (RadioService.java:541) `new MediaItem.Builder().setUri(url).setMediaMetadata(...)`.
  - Canlı: `title`=istasyon adı, `artist`/`station`=istasyon adı, `subtitle`="Canlı · <bölge>".
  - ICY `StreamTitle` ExoPlayer tarafından `title`'a birleştirilir ve istasyon adını ezer. Bu yüzden istasyon adı **`artist`'te de** tutulmalı.
  - Bölüm (`prepareEpisodeAt`, ~1372): `title`=bölüm başlığı, `artist`=dizi adı, `durationMs`.
- Hedef/kalan süre gibi uygulamaya özgü metinler session'a konmaz, yalnız bizim bildirimimizde görünür.

## A5-55 — Komut yönlendirme: `AppForwardingPlayer` (çift kaynağı önleyen ana önlem)

Session'ın dış komutları **asla doğrudan ExoPlayer'a gitmemeli**. Gitseydi `PlaybackDecisions.decideToggle` (30 sn bayat duraklatmada REPREPARE), `decideEpisodeToggle` (COMPLETED → RESTART), bölüm henüz çözülmemişken yok sayma, kredi ve oturum kuralları atlanırdı.

Yeni dosya `AppForwardingPlayer extends ForwardingPlayer`, Backend. Sınıfa bir arayüz verilir (`Commands { onExternalPlay(); onExternalPause(); onExternalStop(); onExternalSeekTo(long); onExternalSeekBy(long); onExternalSpeed(float); boolean isEpisodeMode(); }`), servis bu arayüzü uygular. Davranış:

| Override | Yönlendirme |
|---|---|
| `play()` | `isPlayingIntent()` ise no-op (interrupted dahil), değilse `toggle()`. **Önce `startForegroundCompat`** (T6 sonrası arka planda olabilir, A5-60). |
| `pause()` | `isPlayingIntent()` ise `toggle()` (canlı: PAUSE, bölüm: PAUSE dalı) |
| `prepare()` | **no-op.** Media3 play tuşunda `Util.handlePlayButtonAction` çağırır: IDLE'da `prepare()`, ENDED'de `seekToDefaultPosition()`. Hazırlık kararı `toggle()`'da. |
| `seekToDefaultPosition()` | Bölüm COMPLETED ise no-op (play → toggle → RESTART). Canlı modda no-op. |
| `stop()` | `handler.post(this::handleStop)`. Player'ı session callback'i içinde release etmemek için, D2'deki `setState` hilesiyle aynı yöntem (RadioService.java:677). |
| `seekTo(long)` / `seekBack()` / `seekForward()` | Yalnız bölüm modunda: `seekEpisode(target, false)` ve `livePositionMs() ± 10 000`. Canlı modda no-op. |
| `setPlaybackSpeed(float)` / `setPlaybackParameters` | `handleSetSpeed` (`EpisodeProgressMath.normalizeSpeed` ile 4 hıza yuvarlanır) |
| `seekToNext/Previous*`, `setMediaItem*` | no-op (komut listesinden de çıkarılır) |
| `getAvailableCommands()` / `isCommandAvailable()` | **Canlı:** `PLAY_PAUSE`, `STOP`, `GET_CURRENT_MEDIA_ITEM`, `GET_METADATA`. **Bölüm:** bunlara ek olarak `SEEK_IN_CURRENT_MEDIA_ITEM`, `SEEK_BACK`, `SEEK_FORWARD`, `SET_SPEED_AND_PITCH`. Her iki modda NEXT/PREVIOUS, `PREPARE`, `SET_MEDIA_ITEM`, `CHANGE_MEDIA_ITEMS`, `SET_VOLUME` yok. |

- **Uyarı:** filtrelenmiş komut seti değişince session'ın haberdar olması gerekir. Mod geçişi her zaman `setMediaItem` ile birlikte olduğu için ExoPlayer `onAvailableCommandsChanged` yayar ve session yeniden sorgular. Bu davranış `dumpsys media_session`'da actions alanından doğrulanmalı (A5-64). Sorun çıkarsa mod geçişinde `mediaSession.setPlayer(sessionPlayer)` ile tazeleme yapılır.
- **Uyarı:** `startForegroundCompat()` başarısız olunca `stopSelf()` çağırıyor (RadioService.java:1009). Session yolunda (arka plan, Android 12+ FGS yasağı) bu, aktif oturumu öldürür. Session yolu için `stopSelf` çağırmayan bir varyant gerekir: log at, durumu koru, çalmaya geçme. Platform, medya tuşu dağıtımında paketi FGS için geçici izin listesine aldığından çoğu durumda başarılı olur. Cihazda doğrulanmalı.
- Kapat ve hız için özel komutlar: `SessionCommand("rt.STOP")` → `ICON_STOP` (1.9.4'te var). Callback `onConnect`'te bu iki özel komut `availableSessionCommands`'a eklenir. `onCustomCommand` ilgili servis metodunu çağırır.
- Özel komutlar `setMediaButtonPreferences([⟲10 SLOT_BACK (yalnız bölüm), Kapat SLOT_OVERFLOW])` ile yayınlanır. Hız düğmesi isteğe bağlı: `ICON_PLAYBACK_SPEED`, 0,75→0,9→1→1,25 döngüsü, `SLOT_OVERFLOW`.

## A5-56 — Bildirim + C6 (MIUI daraltılmış bildirim, Kapat erişimi)

- Bugünkü durum (RadioService.java:1118–1157): düz `NotificationCompat` ve 3 eylem (⟲10, Oynat/Duraklat, Kapat). MIUI/HyperOS daraltılmış görünümde eylem göstermiyor, yani **Kapat'a erişilemiyor (C6).**
- Çözüm, `buildPlaybackNotification()` içinde:
  - `.setStyle(new MediaStyleNotificationHelper.MediaStyle(mediaSession).setShowActionsInCompactView(...))`. Canlıda `0,1` (Oynat/Duraklat, Kapat), bölümde `0,1,2`.
  - Session henüz yokken (ilk `startForegroundCompat`, `ensurePlayer`'dan önce) stil eklenmez. Session kurulunca `updateNotification(true)` çağrılır.
- **Android 13+ ve HyperOS medya kartı** eylemleri bildirimden değil **session'dan** alır: Oynat/Duraklat standart komuttan, ⟲10 `SEEK_BACK`'ten gelir. Kapat yalnız A5-55'teki özel komut (`rt.STOP`) olarak orada görünür. **Bu yüzden C6'nın kalıcı çözümü bildirim eylemi değil, session özel komutudur.** İkisi de yapılmalı: Android 7–12'de bildirim eylemleri, 13+'da session düğmeleri.
- `setDeleteIntent(serviceIntent(ACTION_STOP))`: bildirim kaydırılabilir hale geldiğinde (T6 sonrası ya da Android 14+ kullanıcı kaydırması) temiz kapanış sağlar. Burada `getService` kullanılmalı, `getForegroundService` değil.
- **Bonus (T1'in kalıcı çözümü):** Android 13+'da medya oturumuna bağlı bildirimler `POST_NOTIFICATIONS` izninden muaf. İzin reddedilse de kontroller görünür. Redmi'de izin kapatılarak doğrulanmalı.
- `setSessionActivity`, `contentIntentForMode()` ile aynı PendingIntent'i (RadioService.java:1089) kullanmalı. Kilit ekranından dokunulduğunda canlı modda MainActivity, bölüm modunda PlayerActivity açılır.

## A5-57 — Broadcast sözleşmesi ve çift kaynak riski

- **Broadcast korunur.** `ACTION_STATE_UPDATE` ve CLAUDE.md'deki tüm extra'lar değişmez. Bunlar uygulamaya özgü alanlar (günlük süre, hedef, kredi, uyku, `interrupted`, `completed`, `date_key`) ve session'da karşılıkları yok. Hepsini session extras'a kopyalamak ikinci bir kanal açardı.
- Kurallar:
  1. UI durumu **yalnız** broadcast'ten okur (PlaybackStateStore üzerinden).
  2. Session dış komutları **yalnız** servis metotlarına yönlendirir (A5-55).
  3. Bildirim yalnız `RadioService` tarafından kurulur.
  4. Servis içinde kendi kodumuz `exoPlayer`'ı doğrudan çağırmaya devam eder, `sessionPlayer` sarmalayıcısını çağırmaz. Böylece özyineleme olmaz.
- Kalan küçük tutarsızlıklar (kabul edilebilir, belgelenmeli):
  - `interrupted` (playWhenReady + suppression) kilit ekranında "duraklatıldı" görünebilir. ▶'a basmak no-op olur.
  - `error` durumunda ExoPlayer'ın `PlaybackException` mesajı sistem kartında İngilizce görünebilir.
  - B2'nin bekleme süresinde session "hata" gösterir. İstenirse `getPlayerError()` ve `getPlaybackState()` override edilip BUFFERING gösterilir. İlk sürümde gerekli değil.
- `RadioService.sessionActive` statik alanı korunur (ReminderReceiver.java:69 ve MainActivity.java:378 kullanıyor).

## A5-58 — PlaybackStateStore tasarımı

**Neden kaynak MediaController değil?**
- `MediaController` asenkron bağlanır (`ListenableFuture`). Uygulamaya özgü alanları taşımaz, onları da session extras'a koymak gerekir ki bu çift kanal demektir.
- MediaSessionService olmadan aynı süreç içinde token elde etmek, servise bind edip `getToken()` almayı gerektirir.
- Kazanım yalnız "konum interpolasyonu". Saniyelik broadcast bunu zaten veriyor.
- LiveData arayüzü sabit kaldığı sürece kaynak ileride değiştirilebilir, adim1'in "UI yeniden yazılmaz" hedefi korunur.

**Sınıflar**
- `PlaybackSnapshot`: **saf** ve değişmez. CLAUDE.md'deki tüm extra'ları taşır, türetilmiş alanları da içerir: `isEpisode`, `isActive` (idle değil), `isPlayingIntent`, `remainingToGoalMs`, `retryInMs` (B2).
  - `static PlaybackSnapshot parse(Extras e)`. `Extras` küçük bir arayüzdür (`getString/getLong/getBoolean/getFloat`).
  - Intent adaptörü Store içinde. JUnit testleri Robolectric'siz `Map` tabanlı bir sahte nesneyle çalışır; projede Robolectric yok ve eklenmemeli.
- `PlaybackStateStore`: süreç tekili (`get(Context)`, applicationContext).
  - `LiveData<PlaybackSnapshot> state()`. Gösterilecek bir şey yoksa `PlaybackSnapshot.EMPTY` ve `hasServiceState=false` döner.
  - `LiveData<Event<Credit>> credits()`. Tek seferlik olaydır. `PlayerActivity.takeNewCredit` ve prefs dedupe mantığı buraya taşınır (PlayerActivity.java:~243).
  - `void requestRefresh()`: `ACTION_REQUEST_STATE`, `startService` + try/catch (sözleşmedeki gibi).
  - `void resetDateFilter()`: TIME/TIMEZONE değişince çağrılır (MainActivity.java:137–148'deki D5 mantığı).
- **Kim besler?** Store'un içindeki `MediatorLiveData`, `onActive()`'de app context'e **tek bir** `RECEIVER_NOT_EXPORTED` alıcı kaydeder ve `requestRefresh()` çağırır. `onInactive()`'de kaydı siler. Böylece üç Activity'deki üç alıcı kalkar (MainActivity.java:405, EpisodeListActivity.java:171, PlayerActivity.java:412).
- **T5 filtresi Store'da:** son kabul edilen `date_key`'den küçük olan yayın yok sayılır (MainActivity.java:157'den taşınır).
- Tüketiciler: MainActivity, EpisodeListActivity, PlayerActivity ve `MiniPlayerController.bind(Intent)` (MiniPlayerController.java:154 → `bind(PlaybackSnapshot)`). SettingsActivity yayın dinlemiyor.
- Bağımlılık: `androidx.lifecycle:lifecycle-livedata` appcompat üzerinden zaten var. Doğrudan bağımlılık olarak sürümle birlikte catalog'a yazılmalı.
- Testler: `PlaybackSnapshotTest` (parse, eksik extra varsayılanları, `retry_in_ms` yokken 0, error dışında `error_code` null) ve `DateFilterTest` (eski anahtarı yok sayma, sıfırlama). Bunlar saf JUnit testleri.
- Davranış değişmemeli. Kabul ölçütü, aynı ekran görüntüleri ve A5-63 gerileme listesi.

## A5-59 — B2: otomatik yeniden bağlanma

- **Katman 1, ExoPlayer içi kısa kopmalar:** `DefaultMediaSourceFactory.setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(6))` (ensurePlayer, RadioService.java:404). HLS segment ve progressive yükleme hataları hata yüzeye çıkmadan birkaç kez denenir.
- **Katman 2, uygulama düzeyi:** yeni **saf** `ReconnectPolicy` (Backend + test).
  - `shouldRetry(errorCode, attempt, sinceFirstFailureMs)`: `ERROR_NETWORK` için evet. `ERROR_SOURCE` + `STATE_ENDED` (canlı yayını sunucu kapattı) için 1 deneme. Diğer `ERROR_SOURCE` durumlarında hayır.
  - `delayMs(attempt)`: 1, 2, 4, 8, 16, 30, 30… sn. En fazla ~5 dk ya da 10 deneme.
- `handlePlayerError()` (RadioService.java:711–727) içinde, `inError=true` atanmadan önce:
  - `ReconnectPolicy` evet derse `retryAttempt++`, ardından `handler.postDelayed(retryRunnable, delay)`.
  - Durum `STATE_RETRYING` olur. Yeni durumdur, `isPlayingIntent()`'e eklenir: `is_playing=true`, sayaç durur.
  - Yayına `EXTRA_RETRY_IN_MS` ve `EXTRA_RETRY_ATTEMPT` eklenir.
  - `retryRunnable`: canlı modda `startPlayback(true)`, bölüm modunda `prepareEpisodeAt(episodePosMs)`.
- **Kısayol:** `ConnectivityManager.registerDefaultNetworkCallback` (API 24'te var) yalnız retry beklerken kayıtlı tutulur. `onAvailable` ana thread'e post edilir ve bekleme hemen tetiklenir. `ACCESS_NETWORK_STATE` izni manifestte **yok, eklenmeli.**
- **İptal:** `ACTION_STOP`, `PLAY_STATION`, `PLAY_EPISODE`, `TOGGLE` (kullanıcı duraklatırsa sayaç sıfırlanır), uyku bitişi, `handleStop`, `onDestroy`. READY'ye ulaşınca `retryAttempt=0`.
- **Sözleşme değişikliği:** `player_state`'e `retrying` eklenir. UI'da yalnız `PlayerActivity.stateLabel`, `StationAdapter` göstergesi ve `MiniPlayerController` etkilenir. Store bunu tek yerde eşler. Bildirim metni `notif_retrying` ("Yeniden bağlanıyor… (4 sn)").
- **Alternatif (daha az sözleşme değişikliği):** state `connecting` kalır, yalnız `retry_in_ms` eklenir. Önerim yeni durum, çünkü tur2 §tablo da `STATE_RETRYING` öngörmüştü ve "hata"dan ayırt edilebilir olmalı.
- Odak: retry sırasında `setPlayWhenReady(true)` odak ister. Telefon görüşmesindeyken istek reddedilir ve durum `interrupted` olur. Bu doğru davranış.

## A5-60 — T6: foreground yaşam döngüsü

- **Sorun:** duraklatılmış servis süresiz foreground'da kalıyor (tur2 tablo T6).
- **Öneri (PM kararı, sözleşme değişikliği):** PAUSED, ERROR ya da COMPLETED durumunda **10 dk** (Media3 1.6 ile aynı süre) beklenir, sonra `ServiceCompat.stopForeground(this, STOP_FOREGROUND_DETACH)` çağrılır. Bildirim kalır ama `setOngoing(false)` olur ve kaydırılabilir.
  - `setState()` (RadioService.java:674): aktif olmayan duruma geçişte `handler.postDelayed(detachRunnable, 10 dk)`, aktif duruma geçişte `removeCallbacks`.
  - `updateNotification()` şu an `!isForeground` iken çıkıyor (RadioService.java:1170). Yeni `notificationDetached` bayrağıyla detach edilmiş bildirim de güncellenmeli.
  - Detach sonrası her "devam" yolu yeniden `startForegroundCompat()` çağırır. Bildirim eylemi (`getForegroundService`, Android 12+ istisnası: bildirim etkileşimi) ve session `play()` (A5-55) bunu yapar.
  - **Süreç ölürse:** bildirimdeki ▶ (TOGGLE) yeni serviste `restoreLastStation` ile **canlı** son istasyonu çalar. Bölüm modunda bu yanlış olur. Detach edilmiş bildirimde ▶ eylemi, `show_id`/`episode_id` taşıyan `ACTION_PLAY_EPISODE` olmalı (kaldığın yerden devam eder).
  - `setDeleteIntent` → STOP (A5-56).
- Uyku zamanlayıcı ve `handleStop` aynen kalır. "Kapat" yine tamamen durdurur.
- Sözleşme cümlesi şöyle güncellenir: "duraklatınca servis 10 dk foreground'da kalır, sonra bildirim kaydırılabilir hale gelir; Kapat ya da uyku bitişi tamamen durdurur."

## A5-61 — D2: uyku zamanlayıcının derin uykuda kesinliği

- **Bugünkü durum:** `sleepHandler.postDelayed` (RadioService.java:625–632) uptime saatine bağlı ve derin uykuda ilerlemiyor. Telafi kontrolleri var: `onStartCommand` (302), `setState` (675), `onTick` (773).
- **Analiz:** çalarken ExoPlayer `WAKE_MODE_NETWORK` partial wake lock tuttuğu için Handler pratikte kesin. Sorun özellikle **duraklatılmış ya da kalıcı odak kaybı sonrası** durumlarda: wake lock bırakılıyor ve oturum geç kapanıyor.
- **Öneri:**
  1. Önce cihazda ölç. Bitişte `Log` ile gecikme yazılır: `elapsedRealtime - sleepEndElapsed`.
  2. **Yedek alarm:** `scheduleSleepTimer` içinde `AlarmManager.setAndAllowWhileIdle(ELAPSED_REALTIME_WAKEUP, sleepEndElapsed, PI)` kurulur. PI = `getService(ACTION_SLEEP_EXPIRE)` ve yeni bir iç eylemdir. `onStartCommand`'da süresi geçmişse `handleStop`. `cancelSleepTimer`'da alarm iptal edilir.
     - `setExactAndAllowWhileIdle` ve `setAlarmClock` Android 12+'da `SCHEDULE_EXACT_ALARM` istiyor, bu izin almak uygun değil.
     - Doze'da allow-while-idle gecikmesi birkaç dakikayı bulabilir. Kabul edilebilir, çünkü bu durumda ses zaten çalmıyor.
  3. Sönümleme (`sleepFadeRunnable`) Handler'da kalır, çünkü yalnız çalarken anlamlı.
- **Gerileme:** V1 kuralı (süresi geçmiş zamanlayıcıyla PLAY/TOGGLE gelirse zamanlayıcı iptal, komut uygulanır) yeni eylemde korunmalı. `ACTION_SLEEP_EXPIRE` yalnız zamanlayıcı hâlâ kuruluysa ve süresi geçmişse durdurur.

## A5-62 — Riskler

| # | Risk | Olasılık / etki | Önlem |
|---|---|---|---|
| R1 | Session komutu ExoPlayer'a doğrudan giderse durum makinesi atlanır | O / Y | A5-55'teki tam override listesi, `prepare()` no-op, keyevent testleri |
| R2 | Session yolunda `startForegroundCompat` → `stopSelf` | O / Y | stopSelf'siz varyant |
| R3 | Release edilmiş player'a bağlı session | O / O | Kapatma sırası: önce session sonra player, `stop()` post edilir |
| R4 | UA ya da Media3 davranış değişikliğiyle istasyon kesilmesi (StreamTheWorld, ICY, HLS) | O / Y | 17 istasyon çalma testi, gerekirse `EventLogger` |
| R5 | kotlin-stdlib çakışması, APK boyutu | D / O | `dependencies` ağacı, R8 |
| R6 | R8 sonrası çalışma zamanı kopması | D / Y | Release duman testi |
| R7 | Debug olmayan anahtarla kurulum → Room geçmişinin silinmesi | D / **çok Y** | Yalnız debug keystore ile imzalama |
| R8 | MIUI'nin kendi medya kartı özel komutu göstermeyebilir | O / O | Cihazda görüntü al. Bildirim eylemi ve deleteIntent yedeği var. |
| R9 | T6 detach sonrası süreç ölümü + bölüm modu | O / O | PLAY_EPISODE PendingIntent |
| R10 | `retrying` yeni durum değerini tanımayan UI yolu (idle sayılır) | O / O | Store'da tek eşleme, grep ile tüm `STATE_` switch'lerinin denetimi |
| R11 | Kulaklık HEADSETHOOK çift tıkı → `seekToNext` | D / D | NEXT komutu kaldırıldığı için no-op |

## A5-63 — Gerileme listesi (CLAUDE.md sözleşmesinin her maddesi)

1. `ACTION_STATE_UPDATE`, `setPackage` ve `RECEIVER_NOT_EXPORTED` korunur. Store tek alıcı kaydeder.
2. Tüm extra'lar (`millis_played` … `now_playing`, podcast extra'ları, `covered_ms`) aynı adlarla taşınır. Yeni olanlar: `retry_in_ms`, `retry_attempt`.
3. `player_state` değerleri ve `retrying`. `error_code` yalnız error durumunda dolu.
4. `is_playing` = playWhenReady (`retrying` dahil true).
5. `daily_goal` = `getGoalFor(currentDayKey)`. `goal_reached` = DB bayrağı veya eşik. Gece yarısı eski günün kaydı eski günün hedefiyle yazılır.
6. Hatırlatmadaki "Dinlemeye başla" son istasyonu çalar, zaten çalıyorsa dokunmaz. Receiver servisi başlatmaz.
7. Podcast: `PLAY_EPISODE`, `SEEK` (delta/to + play), `SET_SPEED`, `completed` + TOGGLE ile yeniden başlatma, kredi tekilliği (`last_credit_id` bir kez gösterilir), günde en çok 2 kez, radyo ve podcast birbirini dışlar.
8. `date_key` filtresi (artık Store'da). TIME/TIMEZONE değişince sıfırlanır.
9. UI → servis: `PLAY_STATION`, `TOGGLE` (startForegroundService), `STOP`, `SLEEP_TIMER` (yalnız startService, yalnız idle değilken), `REQUEST_STATE` (servis boşsa startForeground çağırmadan kapanır).
10. URL'siz `PLAY_STATION`: önce startForeground, oturum yoksa durur.
11. `START_NOT_STICKY`. Duraklatma, Kapat ve uyku bitişi kuralları (T6 ile güncellenen metin).
12. Uyku: son 30 sn ses kısma, bitince `handleStop`. V1 ve D2 kuralları.
13. ⟲10 bildirim eylemi, bildirimden oynatıcıya geçiş (P7), tamamlanma sayfası yalnız COMPLETED'e geçişte.
14. Sayaç yalnız `STATE_PLAYING`'de ilerler. Podcast'te tamamlanınca yavaşlatılmamış süre eklenir.
15. ICY "şu an çalan" bilgisi canlı modda gösterilir.
16. Bildirim izni yalnız bir kez sorulur. Kapalıysa uyarı satırı çıkar (Android 13+'da medya bildirimi muaf olsa da satır kalmalı mı? UI kararı).
17. `onTaskRemoved` ve `onDestroy` kaydı (D4) ve `awaitQuietly`.

## A5-64 — Doğrulama planı

**Otomatik:** `assembleDebug testDebugUnitTest lintDebug`. Yeni testler: `ReconnectPolicyTest`, `PlaybackSnapshotTest`, `DateFilterTest`, `AppForwardingPlayer` komut filtresi (saf yardımcıya çıkarılırsa). Ardından `assembleRelease` ve debug keystore ile imzalama (A5-53).

**Cihaz (Redmi API 35/HyperOS) ve emülatör (`research`, API 34).** Git Bash'te `MSYS_NO_PATHCONV=1`, testte `svc power stayon usb`, test bitince `false`.
- Medya tuşları (Bluetooth yerine):
  - `adb shell input keyevent KEYCODE_MEDIA_PLAY_PAUSE` (85), `KEYCODE_MEDIA_PAUSE` (127), `KEYCODE_MEDIA_PLAY` (126), `KEYCODE_MEDIA_STOP` (86), `KEYCODE_HEADSETHOOK` (79, çift tık), `KEYCODE_MEDIA_NEXT` (87, no-op beklenir).
  - Ayrıca `adb shell cmd media_session dispatch play-pause` (`pause`, `play`, `stop`).
- Session durumu: `adb shell dumpsys media_session`. Kontrol edilecekler: paketin oturumu `active=true`, `state=PLAYING/PAUSED`, metadata başlığı. **actions** canlıda SEEK_TO/FAST_FORWARD/REWIND içermemeli, bölümde içermeli. Custom actions'ta `rt.STOP` görünmeli.
- Senaryolar:
  - Canlı çal → 85 → duraklat → 85 → devam. Sayaç ilerliyor ve duruyor mu?
  - 30 sn+ duraklat → 85 → REPREPARE (yeni bağlantı, `connecting`).
  - Bölüm COMPLETED → 85 → baştan başlar, kredi tekrarlanmaz.
  - Bölüm çözülürken 85 → no-op.
  - 86 → servis tamamen durur, bildirim kaybolur.
- Kilit ekranı: `adb shell input keyevent KEYCODE_POWER`, ardından `KEYCODE_WAKEUP`, ardından `adb exec-out screencap -p > lock.png`. Redmi kilitliyse görüntü siyah gelir, kullanıcıdan açması istenir. Ayrıca bildirim çekmecesi ve HyperOS medya kartının görüntüsü (Kapat görünüyor mu?) alınır.
- `adb shell dumpsys notification --noredact | grep -A30 radio_timer`: MediaStyle ve `android.mediaSession` extra'sı.
- T6: duraklat, 10 dk bekle (test için geçici sabit 1 dk), sonra `adb shell dumpsys activity services com.example.radio_timer` ile `isForeground=false` doğrulanır. Bildirim kaydırılabilir mi? ▶ ile foreground'a dönüyor mu? `am kill` (süreç ölümü) sonrası ▶ → bölüm kaldığı yerden devam ediyor mu?
- B2:
  - `adb shell cmd connectivity airplane-mode enable`: `retrying` ve geri sayım görünmeli. `disable`: NetworkCallback ile hemen bağlanmalı. **Test sonunda mutlaka disable.**
  - Aynı test `svc wifi disable/enable` ile. Bölüm akışında da (indirilmemiş bölüm) denenir.
- D2: uyku 1 dk, duraklat, ekran kapalı. `adb shell dumpsys battery unplug`, ardından `adb shell dumpsys deviceidle force-idle`, 2 dk bekle, `dumpsys alarm | grep radio_timer` ve logcat'te gecikme. Ardından `deviceidle unforce`, `battery reset`.
- Bildirim izni kapalı (Ayarlar): Android 13+'da medya kontrolleri yine görünmeli.
- 17 istasyonun çalma turu (debug ve release APK'da). ICY bilgisi KEXP ve CNA938'de denenir.
- Android 7.x hiç denenmedi. Emülatörde API 24 AVD açılabiliyorsa MediaStyle compact görünümü ve kulaklık tuşu kontrol edilir.

## A5-65 — Fazlama ve efor

| Faz | İçerik | Sahip | Efor | Bağımlılık |
|---|---|---|---|---|
| **5a** | Media3 1.9.4 + `media3-session` bağımlılığı, R8/release (A5-50, 51, 53), 17 istasyon ve podcast gerileme testi. Davranış değişmez. | Backend | 0,5–1 gün | — |
| **5s** (paralel) | `PlaybackStateStore` + `PlaybackSnapshot` (A5-58), Activity'lerin ve MiniPlayer'ın Store'a geçişi. Davranış değişmez. | Backend (sınıf + test) + UI (tüketiciler) | ~1 gün | — (Faz B'nin ön koşulu) |
| **5b** | MediaSession + `AppForwardingPlayer` + MediaStyle bildirimi + özel komutlar (Kapat, hız) + metadata + C6 (A5-54…57) | Backend | 1,5–2 gün | 5a |
| **5c** | B2 `ReconnectPolicy` + NetworkCallback + `retrying` (UI etiketleri Store üzerinden), T6 detach, D2 yedek alarm (A5-59…61) | Backend (+ UI etiket) | 1,5 gün | 5b (T6 session `play()` yoluna bağlı) |
| **5d** | Cihaz doğrulaması (A5-64), kısa düzeltme turu, CLAUDE.md ve sözleşme güncellemesi | Hepsi | 0,5–1 gün | 5b, 5c |

Toplam ~5–6,5 gün. Her faz ayrı commit'lenebilir ve ayrı geri alınabilir. 5a ile 5s birbirinden bağımsız.

**PM'in karar vermesi gerekenler:**
- (1) (a) mimarisi.
- (2) Store'un kaynağı broadcast mı olsun (adim1 §1 metninden sapma)?
- (3) T6: 10 dk sonra detach ve kaydırılabilir bildirim (sözleşme metni değişir).
- (4) B2: yeni `retrying` durumu mu, yoksa `connecting` + `retry_in_ms` mi?
- (5) Hız düğmesi sistem kartında olsun mu?
- (6) Backlog'a gidecekler: playback resumption (süreç yokken Bluetooth ▶), Android Auto, canlıda NEXT/PREV ile istasyon değiştirme.
