# Hata araştırması: emülatörde RadioService ANR'ı ve V7-06 (font değişiminde süreç kapanması)

Tarih: 2026-12-08 · Rol: Denetçi (yalnız araştırma, kod değişikliği yok) · Ortam: AVD `research` (API 34, x86_64, **2 GB RAM**), debug APK (debuggable).
Ham veriler (scratchpad, kalıcı değil): `…/scratchpad/arastirma-anr/anr/` (11 iz dosyası), `logcat_all.txt`, `live6748.txt`, `fonttest1.txt`, `fonttest2.txt`.

---

## GÖREV A — `ANR: executing service com.example.radio_timer/.RadioService` (15:59:41)

### Bulgular

**1. Aynı pencerede 11 ANR var, bizimki 6.'sı.** `/data/anr/` sırası:

| Saat | Süreç | Konu |
|---|---|---|
| 15:57:37 | com.android.systemui | executing service SystemUIService |
| 15:58:00 | com.google.android.as | executing service AiAiSmartspaceService |
| 15:58:15 | gms.persistent | executing service auth.GetToken |
| 15:58:18 | settings.intelligence | executing service PruneDatabaseJobService |
| 15:59:22 | googlequicksearchbox:search | executing service KeepAliveService |
| **15:59:41** | **com.example.radio_timer** | **executing service RadioService** |
| 15:59:51 | com.android.chrome | executing service UsageStatsBrowserServiceProvider |
| 15:59:54 | com.android.phone | executing service OpportunisticNetworkService |
| 16:00:12 / 16:00:14 | gms / phone | Broadcast SIM_STATE_CHANGED / CARRIER_CONFIG_CHANGED |
| 16:01:23 | bluetooth | executing service AdapterService |

Konuların hepsi "executing service"/"broadcast", yani hepsi system_server'a geri dönen bir çağrının zaman aşımı. Tek bir uygulamanın hatası değil, sistemin genelinde aynı tıkanmanın izi.

**2. Uygulamanın ana thread'i (pid 2597) kendi kodumuzda hesap yapmıyor.** Binder çağrısı içinde, system_server'ı bekliyor:

```
"main" prio=5 tid=1 Native   state=S  schedstat=(14.42 s CPU, 14.62 s kuyrukta bekleme)
  at android.os.BinderProxy.transactNative(Native method)
  at android.app.IActivityManager$Stub$Proxy.startService(IActivityManager.java:5983)
  at android.app.ContextImpl.startService(ContextImpl.java:1900)
  at com.example.radio_timer.PlaybackStateStore.requestRefresh(PlaybackStateStore.java:93)
  at com.example.radio_timer.PlaybackStateStore$1.onReceive(PlaybackStateStore.java:67)   ← ACTION_TIME_CHANGED / TIMEZONE_CHANGED dalı
  at android.app.LoadedApk$ReceiverDispatcher$Args.lambda$getRunnable$0(LoadedApk.java:1802)
  at android.os.Looper.loop(Looper.java:294)
```
Soğuk açılışta emülatör saati eşitledi. `TIME_SET` yayını aynı saniyelerde GMS'te de işleniyor (logcat 15:59:54 `dvm_lock_sample … action android.intent.action.TIME_SET`). Bu yayın `PlaybackStateStore` alıcısını tetikledi, o da `startService(REQUEST_STATE)` çağırdı. Binder çağrısı eşzamanlı.

**3. system_server'da (pid 598) ActivityManagerService'in global kilidi tutuluyor. Onlarca binder thread'i bu kilidi bekliyor.**
- Kilidi tutan thread: `"android.bg" tid=22 Runnable … schedstat=(3.3 s CPU, 48.4 s kuyrukta bekleme)`, yığın `OomAdjuster.updateAppFreezeStateLSP ← updateOomAdjLocked ← ContentProviderHelper.handleProviderRemoval  - locked <0x0011e751> (ActivityManagerService)`. Thread çalışmaya hazır ama CPU alamıyor (48 sn kuyrukta). Kilidi bu yüzden bırakamıyor.
- Kilidi bekleyenler: `startService` (`binder:598_1D`, bizim çağrımız bunlardan birinde), `publishService`, `bindServiceInstance` (system_server ana thread'i), ve kritik olarak **`serviceDoneExecuting`** (`binder:598_1F`). "Executing service" ANR'ı tam da uygulamanın `serviceDoneExecuting` bildiriminin AMS'ye zamanında ulaşmamasıdır.
- Sonuç: ana thread'imiz boş olsaydı bile RadioService'in `onStartCommand` bitişi AMS kilidinde bekleyecekti. Diğer 10 süreç de aynı nedenle ANR verdi.

**4. Ortamı ağırlaştıran etkenler (sorunu bizim kodumuz başlatmadı):**
- Emülatör RAM'i yalnız 2 GB (`MemTotal: 2021096 kB`, MemFree ~150 MB). Soğuk açılışta GMS, Chrome ve SystemUI aynı anda kalkıyor.
- APK debuggable. ART, debuggable uygulamada framework kodunu da AOT olmadan yorumluyor (yığında `framework.jar (android.os.MessageQueue.next)` için `ExecuteSwitchImplCpp` çerçeveleri var). Bu yüzden ana thread ilk ~1 dakikada 14,4 sn CPU harcamış. Aynı süreç (6748) 25 dk'da 21,7 sn harcıyor. Release (R8) APK'da bu yük çok daha düşük olur.
- Açılışta `networkIO` havuzunun iki thread'i aynı anda RSS ayrıştırıyordu (`pool-3-thread-1/2`: `RssParser.parseEnclosureItem` regex + `parsePubDate`'te her öğe için 4 kez `new SimpleDateFormat`; her biri ~2,4 sn CPU). Bu iş ana thread'de değil ama aç kalan CPU'yu paylaşıyor.

### Kök neden ve güven düzeyi
**Ortam: emülatörde sistem genelinde CPU açlığı ve AMS kilit çekişmesi. Güven: yüksek.** Ana thread'imiz bloke ama kendi işimizde değil, sistemin `startService` binder'ında. ANR'ı tetikleyen `serviceDoneExecuting` da aynı kilitte bekliyor. Aynı pencerede 10 sistem/GMS süreci daha aynı tipte ANR verdi. Bizim payımız küçük: ana thread'den eşzamanlı `startService` çağrıları (aşağıda B1–B2) ve servisin ana thread'de yaptığı orta maliyetli işler. Bunlar ANR'ı yaratmadı ama tıkanık bir sistemde süreyi uzatabilir.

### RadioService'te ana thread'de yapılan pahalı/engelleyici işler (dosya:satır)
Hepsi `RadioService.java` içinde, aksi belirtilmedikçe.

| # | Yer | İş | Maliyet / risk |
|---|---|---|---|
| R1 | `onCreate` :441–450 | `new PreferenceHelper` (SharedPreferences, UI zaten yüklediği için genelde bellekte), `NotificationChannels.ensure` (`NotificationChannels.java:32–34`: 3 binder `createNotificationChannel`), `prefs.getGoalFor` | Düşük–orta. DB yüklemesi doğru şekilde diskIO'da (`loadInitialProgress` :1893). |
| R2 | `startForegroundInternal` :2083–2101 | `buildPlaybackNotification()` + `startForeground` binder | Zorunlu (5 sn kuralı). |
| R3 | `buildPlaybackNotification` :2380 civarı → `notificationLargeIcon` :887 → `paletteColors` :906 | **Her bildirim inşasında** yeni `ContextThemeWrapper` + tema uygulama + `obtainStyledAttributes`. İlk seferde 192 px `badgeBitmap`. | Orta. Saniyede birkaç kez çağrılabiliyor (bkz. R6). Renk çifti palete göre önbelleğe alınabilir. |
| R4 | `ensurePlayer` :611–698 | `ExoPlayer.Builder…build()` (sınıf yükleme, debug'da yavaş) | Orta, tek sefer. Media3 player'ı ana thread'de kurulmalı, değişmesin. |
| R5 | `createSession` :703–729 → `refreshSessionMetadata` :800–827 → `artworkFor` :865–884 | `MediaSession.Builder.build()` (binder), `MediaController.buildAsync`, **320 px bitmap + `Bitmap.compress(PNG, 100)`** (rozet/palet başına ilk seferde) | Orta–yüksek (debug emülatörde ~yüzlerce ms olabilir). Önbellekli, ama ilk PLAY'de tam kritik anda çalışıyor. |
| R6 | `updateNotification` :2438–2451, 35+ çağrı yeri (`force=true`) | Her `force` çağrısında bildirim yeniden inşa edilip `notify` (binder). `handlePlayEpisode` :2574–2576 → `deriveState`/`setState` :1595 → `prepareEpisodeAt` :2689–2694 zincirinde aynı tur içinde art arda. | **Gözlem:** pid 2597, 16:00'da 82, 16:01'de 99 `notification_enqueue` (dakikada). 16:00:04.936/.937/.938'de 2 ms içinde 3 tane. NMS paket başına ~5/sn sınırı koyar, ayrıca her biri binder + inşa maliyeti. |
| R7 | `broadcastState` :2020–2065 | `prefs.getGoalFor` + ~30 extra'lı Intent + `sendBroadcast` (binder). Saniyede bir (`onTick` :1841–1854) ve her durum değişiminde. | Düşük–orta. |
| R8 | `prepareEpisodeAt` :2667 | `new File(path).isFile()` (ana thread'de disk stat) | Düşük (StrictMode ihlali). |
| R9 | `onTaskRemoved` :554–559, `onDestroy` :565–600 | `awaitQuietly(...)` → `Future.get(300 ms)` (:1954–1963) | Sınırlı (en çok 300 ms + 300 ms). Kabul edilebilir, ama diskIO kuyruğu doluysa tam süre bekler. |
| R10 | `handlePlayEpisode` :2504–2595 | Disk işleri diskIO'da (doğru). Ana thread'de `exoPlayer.stop()`, `deriveState`, `broadcastState`, `updateNotification(true)` | Düşük. |

UI tarafında eşzamanlı binder çağrıları:
- **B1** `PlaybackStateStore.java:64–67`: `TIME_CHANGED`/`TIMEZONE_CHANGED` alıcısı doğrudan `requestRefresh` çağırıyor (`:90–97`, eşzamanlı `startService`). ANR yığınındaki çağrı bu.
- **B2** Her `onResume`'da iki ayrı `startService(REQUEST_STATE)` gidiyor: store'un `onActive`'i (`PlaybackStateStore.java:145`, onStart'ta) ve `MainActivity.requestServiceState` (`MainActivity.java:828`, onResume :537). `MainActivity`'nin kendi `timeChangeReceiver`'ı (:525) da var. Saat değişiminde iki alıcı birden çalışıyor.

### Mimariyi koruyan düzeltme önerileri (öncelik sırasıyla)
1. **`requestRefresh`'i birleştir ve ana thread'den çıkar** (`PlaybackStateStore.java:90–97`). Ana Handler'da tek bir `post`'a indir (ör. 100–200 ms içindeki istekler tek `startService`). `startService` çağrısının kendisini de tek thread'li küçük bir yürütücüye taşı (REQUEST_STATE idempotent, sırası önemli değil). `startService` her thread'den çağrılabilir. Sistem tıkandığında ana thread binder'da beklemez. Servis/yayın sözleşmesi değişmez. `try/catch` aynen kalır. Not: `PLAY_EPISODE`/`TOGGLE` gibi sıralı komutlar ana thread'de kalmalı (sıra garantisi).
2. **B2 çift isteği kaldır**: `MainActivity.onResume` → `requestServiceState()` (:828) store'un `onActive` isteğiyle çakışıyor. 1. madde uygulanırsa birleştirme bunu da kapsar.
3. **Bildirim güncellemesini tur başına teke indir** (`RadioService.java:2438`). `updateNotification(true)` doğrudan `notify` yapmasın, `handler.post(notifyRunnable)` ile tek bir bekleyen güncellemeye işaret koysun. Aynı looper turundaki 3–4 çağrı tek `notify` olur. `startForegroundInternal` doğrudan inşa etmeye devam eder (5 sn kuralı). Ek olarak en az ~250 ms aralık (NMS sınırının altında) konabilir.
4. **`paletteColors()` önbelleği** (:906): sonuç `prefs.getPalette()` anahtarıyla saklansın (palet değişince geçersizleşir). Her bildirimde ContextThemeWrapper kurulmasın.
5. **`artworkFor` PNG sıkıştırmasını ana thread'den çıkar** (:865). Kapak byte'larını diskIO/networkIO'da hazırla, hazır olunca `refreshSessionMetadata` → `invalidateMetadata` ile ekle (ilk metadata kapaksız gider). Alternatif: kalite 100 yerine PNG zaten kayıpsız. Boyutu 320'den 256'ya indirmek de maliyeti ~%35 düşürür.
6. (Arka plan, CPU) `RssParser.parsePubDate` (`RssParser.java:297–310`): her öğe için 4 `SimpleDateFormat` oluşturmak yerine thread başına önbellek (`ThreadLocal`) kullan. Soğuk açılıştaki CPU yükü azalır.
7. Test pratiği: performans/ANR doğrulamasını **release APK** ile ve AVD'de ≥4 GB RAM ile yap. Emülatörde soğuk açılıştan sonra sistem ANR fırtınası (SystemUI "isn't responding") geçmeden test başlatma (CLAUDE.md'de zaten not var).

---

## GÖREV B — V7-06: font 1.0→1.3 sonrası "süreç tamamen kapandı"

### Kayıt yeniden okundu
`docs/fazb-ekler/fazb3-dogrulama.md` satır 8: *"font 1.0 → 1.3 geçişinden birkaç saniye sonra **emülatör süreci** tamamen kapandı (`adb devices` listesinden düştü). Soğuk açılış yapıldı…"*. Yani kapanan uygulama süreci değil, **QEMU/emülatör sürecinin kendisi**. Android içindeki bir uygulama `adb devices`'tan cihazı düşüremez. Bu, ana makine/emülatör (SwiftShader/GPU, bellek) kaynaklı bir çöküş.

### Kod incelemesi (yapılandırma değişiminde yeniden kurulum)
- `MainActivity` manifestte `configChanges` bildirmiyor. Font değişince Activity yok edilip yeniden kuruluyor (beklenen).
- `PodcastPlayerController.java:281–282`: `consumeRestoredStateForKey` + `registerSavedStateProvider("podcast_player")`. Controller Activity başına bir kez kuruluyor (`PlayerSheetController.java:220` yapıcıda; `PlayerSheetController` `MainActivity.java:280` / `EpisodeListActivity.java:151` onCreate'te bir kez). Her yeniden kurulumda yeni bir `SavedStateRegistry` var. **Çift kayıt (IllegalArgumentException) yolu yok.**
- Handler/receiver/observer temizliği: `PodcastPlayerController.onDestroy` :478–487 (`removeCallbacksAndMessages(null)`, a11y eylemleri, diyalog/popup, dokunarak keşif dinleyicisi), `onPause` :466–475. `MainActivity.onPause` :541–549 (timeChangeReceiver, midnightHandler). LiveData `observe(this, …)` yaşam döngüsüne bağlı. `PlayerSheetController` yalnız `View.post/postDelayed` kullanıyor (görünümle birlikte düşer; :647'deki gecikmeli Snackbar `isFinishing/isDestroyed` kontrolü yapıyor). Statik Activity/View referansı yok. `PlaybackStateStore` yalnız `applicationContext` tutuyor.
- Sorun bulunmadı.

### Emülatörde deneme (emulator-5554, süreç 6748, kurulum/kaldırma yok)
| Senaryo | Adım | Sonuç |
|---|---|---|
| Sayfa açık, podcast **çalıyor** (Easy English, 1,25×) | 3 × (1.3 → 6 sn → 1.0 → 6 sn) | Süreç aynı (6748), 6 yeniden kurulum (`wm_on_destroy/create_called`). `logcat -b crash`: bizden 0 satır (yalnız sistemin `ethernet` uyarıları). FATAL/ANR yok. Çalma kesilmedi. |
| Sayfa açık, podcast **duraklatılmış** | 2 × (1.3 ↔ 1.0, 6 sn arayla) | Aynı süreç, çökme yok. |
| Çalarken **hızlı geçiş** | 4 × (1.3 → 0,7 sn → 1.0 → 0,7 sn) | Aynı süreç, çökme yok. `Choreographer: Skipped 48–94 frames` (yeniden kurulum sırasında). |
| Sızıntı | 6 yeniden kurulumdan sonra SIGUSR1 ile GC | `Activities: 1`, `ViewRootImpl: 1`, `AppContexts: 6`, PSS 131 → 105 MB. Sızıntı yok. |

Yan gözlemler (çökme değil):
- `performCreate` her yeniden kurulumda **967–1263 ms** (debug emülatörde). Servis aynı ana thread'i paylaştığı için bu sürede tick/bildirim de gecikir. Release'te ölçülmeli. Asıl maliyet büyük olasılıkla metin biçimleme (`setupSyncedTranscript`, ~16 bin karakterlik metin) ve iki RecyclerView.
- `E TextView: Saved cursor position 16595/16595 out of range for text`: metin TextView'ı durumunu geri yüklerken metin henüz boş. Zararsız, ama `transcriptText` için `setSaveEnabled(false)` ile susturulabilir (seçim zaten controller'ın Bundle'ıyla yönetiliyor).
- `W System: A resource failed to call release.` (CloseGuard; kaynak belirsiz, tek sefer).

### Kök neden ve güven düzeyi
**Ortam: emülatör sürecinin çöküşü. Güven: yüksek** (kayıt "adb devices'tan düştü" diyor). 2 GB RAM + debuggable APK + yeniden kurulumda ~1 sn'lik ana thread yükü emülatörü zorlayabilir, ama uygulama emülatörü düşüremez. Kodda yapılandırma değişimine bağlı çökme/sızıntı bulunmadı ve 9 geçişte tekrar etmedi. **Önerilen tek iş:** telefonda (release) font değişiminin bir kez denenmesi. Bu zaten V7-06'nın açık maddesi.

---

## Ek bulgu (kapsam dışı ama tekrarlanabilir) — `open_autoplay` onNewIntent yolunda çalmıyor
`am start … --ez open_player true --es open_show_id easy --es open_episode_id efd92514-… --ez open_autoplay true` iki kez denendi (16:28 ve 16:31). İkisinde de MainActivity zaten üstteydi ("intent delivered to top-most instance", `onNewIntent`) ve servis boştaydı (STOP'tan sonra). **Çalma başlamadı.** `RadioService` logu yok, sayfa "Son dinlenen" + ▶ gösteriyor. İlk denemede sayfa daraltılmış da kaldı (açılmadı). Soğuk açılışta aynı komut çalışıyordu (sabahki test). Bu, uygulama ön plandayken bölüm "Devam et" bildirimine (`RadioService.resumeContentIntent`, SINGLE_TOP|CLEAR_TOP) dokunma senaryosuna denk.
- Olası yol: `MainActivity.onNewIntent` :375–381 → `PlayerSheetController.openEpisode` → `PodcastPlayerController.applyEpisode` :381–403. `onNewIntent` sırasında Activity RESUMED olmadığı için zaman aşımı kurulmuyor. `autoplayPending` ise ardından gelen idle yayını işlenirken temizleniyor olabilir: `PlayerSheetController` :984–987 `showIdleEpisode(forceIdle)` → `podcast.markIdle()` (`PodcastPlayerController.java:731–734` `autoplayPending=false`), ya da `first` bayrağı yeni değer gelmeden tüketiliyor. **Doğrulanmadı.** Bir sonraki turda log eklenerek incelenmeli (öncelik: orta, V5-61/V6-10 ailesi).

---

## Temizlik
Font ölçeği `1.0`'a geri alındı (doğrulandı), çalma `keyevent 86` ile durduruldu. Telefona (c3368bbc) dokunulmadı. Uygulama kurulmadı/kaldırılmadı.
