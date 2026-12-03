# Tur 5 doğrulama raporu (Ajan 5, Denetçi)

- **Tarih:** 2026-12-03
- **Kod:** `f472450..d50a417`. Kodda değişiklik yapmadım.
- **Cihaz:** Redmi `c3368bbc` (23021RAAEG, API 35, HyperOS).
- **Release APK:** `./gradlew assembleRelease` ile 18:18'de üretildi. Boyutu 3,1 MB (debug 10 MB). R8 mapping 27 MB. Release ve debug APK aynı debug sertifikasıyla imzalı (SHA-256 `559bb7c5…`).
- **Ekran görüntüleri:** `scratchpad/t5/`. `NN-*.png` tam boy, `s-NN-*.jpg` küçültülmüş kopya.

## 1. Sonuç tablosu

| # | Kontrol | Sonuç | Kanıt |
|---|---|---|---|
| 1 | `dumpsys media_session`, canlı yayın | ✅ `actions=691`: STOP, PAUSE, SKIP_PREV, SKIP_NEXT, PLAY_PAUSE (+SET_RATING). SEEK, FF ve REW yok. | 18:15 |
| 2 | `dumpsys media_session`, podcast bölümü | ✅ `actions=4195275`: SEEK_TO, FF, REW, PLAY_PAUSE, STOP, SET_PLAYBACK_SPEED. SKIP yok. | 18:22 |
| 3 | `rt.*` özel eylemleri | ❌ **`custom actions=[]`**, iki modda da (V5-50) | 18:15, 18:22, 18:29 |
| 4 | Medya tuşları, canlı | ✅ 85 duraklat/devam, 127 duraklat, 126 oynat, 87/88 sonraki/önceki istasyon. 3× hızlı basış birleştirildi, tek geçiş oldu. 79 tek basış = ⏯, çift basış = sonraki istasyon. `dispatch play/pause` çalıştı. | logcat 18:19–18:21 |
| 5 | Medya tuşları, podcast | ✅ 87/88 = ⟳10/⟲10, 90/89 = ⟳10/⟲10, 85 = ⏯. Medya kartındaki seek çubuğuyla 4:10 → 1:02 atlandı. | 18:23 |
| 6 | Tamamlanmış bölümde 85, ardından 86 | ✅ 85: bölüm `completed → buffering → playing`, konum 0. 86: servis kapandı, session kalktı. | 19:07 |
| 7 | Kilit ekranı | ✅ Başlık istasyon adı, alt satır "Bugün X / Y" ya da "♪ şu an çalan". Kapak: palet renginde iki harfli rozet. Düğmeler ⏮ ⏯ ⏭. Kapat, Uyku ve Hız düğmesi **yok**. | `03-lock-live.png` |
| 8 | HyperOS medya kartı, canlı (KEXP) | ✅ Başlık "KEXP 90.3" olarak kaldı, ICY başlığı ("♪ M83 – We Own the Sky") alt satırda. ❌ Kapat, Uyku, Hız yok. Canlıda 00:00 seek çubuğu görünüyor (V5-55). | `02-shade-live.png` |
| 9 | HyperOS medya kartı, podcast | ⚠ Başlık bölüm adı, alt satır "Simple English News Daily · 1×", konum çubuğu var. ❌ Yalnız ⏯ var; ⟲10/⟳10, Hız ve Kapat yok (V5-50). | `s-07-shade-episode.jpg` |
| 10 | Bildirim içeriği | ✅ MediaStyle. 4 eylem: Önceki istasyon, Duraklat, Sonraki istasyon, Kapat. Hepsi FGS PendingIntent'i (30 sn NMS izin listesinde). Bayraklar FOREGROUND_SERVICE ve NO_DISMISS. Alt metin "Bugün 53 dk / 1 sa · Hedefe 7 dk kaldı", büyük ikon 132 px. HyperOS bu bildirimi gizleyip yalnız medya kartını gösteriyor, bu yüzden daraltılmış/genişletilmiş görünüm bu cihazda görülemedi. | `dumpsys notification` |
| 11 | B2, çalarken uçak modu | ✅ ExoPlayer'ın kendi denemeleri yaklaşık 14 sn sürdü, sonra "Yeniden bağlanma: ağ bekleniyor". Bildirim, kart ve mini oynatıcı "İnternet yok · bağlantı gelince devam edecek" gösterdi, satırda "Bağlanıyor…". | `s-09-b2-airplane-main.jpg` |
| 12 | B2, uçak modunu kapatma | ✅ Uçak modu kapatıldıktan 2,5 sn sonra deneme yapıldı ve 4,4 sn sonra `playing` oldu. | 18:25:49 → 18:25:53 |
| 13 | B2, Wi-Fi kapat/aç | ✅ Kesinti olmadı; durum hiç değişmedi, hücresel bağlantıya geçti. | 18:26–18:27 |
| 14 | B2, beklerken ⏯ (85) | ✅ `connecting → paused`. Ağ gelince kendiliğinden çalmadı. ▶ ile devam etti. ⚠ Session bu sırada `ERROR(7)` gösterdi (V5-52). | 18:28 |
| 15 | T7, 10 dk sonra ön plandan çıkma | ✅ Tam 10 dk sonra (18:39:28) "Ön plandan çıkılıyor". `isForeground` yok, bildirim bayrakları `ONLY_ALERT_ONCE\|NO_CLEAR`. | 18:40 |
| 16 | T7, sonrası | ❌ **60 sn sonra sistem servisi durdurdu** ("Stopping service due to app idle", 18:40:28). Session kapandı, HyperOS kartı ve bildirim görünmez oldu (V5-51). `am kill` + bildirimdeki ▶ testi bu yüzden yapılamadı. | `s-11-detached-shade.jpg` |
| 17 | D2, uyku 15 dk + ekran kapalı + `force-idle` (çalarken) | ✅ "Uyku zamanlayıcı bitti (handler), gecikme 2 ms". Alarm `alarm_cancelled`, servis ve bildirim kapandı. ⚠ Yedek alarmın penceresi 11 dk 15 sn (V5-53). Duraklatılmış durumda D2 denenmedi. | 18:41 → 18:56 |
| 18 | Release APK `install -r` | ✅ İlk deneme `INSTALL_FAILED_USER_RESTRICTED` verdi (MIUI), ikinci deneme başarılı. Geçmiş korundu ("Bugün 1 sa 17 dk"). `pkgFlags` içinde DEBUGGABLE yok. | 18:57 |
| 19 | Release, 17 istasyon × 15 sn (BT ⏭ ile sırayla) | ✅ **17/17 PLAYING**, oynatma hatası (W) kaydı yok. Sıra: BBC WS, Radio 4, Scotland, LBC, NPR, WNYC, C-SPAN, KCRW, CBC, KEXP, RTÉ, Newstalk, ABC News, ABC RN, RNZ, SAfm, CNA938. | 18:58–19:03 |
| 20 | Release, podcast, senkron metin, 1,25× | ✅ Vurgu çalışıyor, metin otomatik takip ediliyor. Bölüm `completed` oldu, kredi eklendi (1 sa 22 dk → 1 sa 28 dk; +6 dk 22 sn, yavaşlatılmamış süre). | `s-16`, `s-21` |
| 21 | Release, Ayarlar ve palet | ✅ Zümrüt'e geçiş ve Okyanus'a dönüş anında uygulandı. Çalma kesilmedi. Çökme yok. | `s-18-19.jpg` |
| 22 | Gerileme | ✅ Mini oynatıcı, uyku diyaloğu (15/30/45/60), bölüm listesi (Tamamlandı ✓, kaldığın yer), hedef kutlama bildirimi, seri metni. Crash buffer'da kayıt yok, ANR yok. | logcat |
| 23 | Bildirim izni kapalıyken | — denenmedi (isteğe bağlıydı) | |
| 24 | Geri alma | ✅ Uçak modu kapalı, Wi-Fi açık, palet okyanus, mod -1 (Sistem), font 1.0, podcast hızı 1.0 (testte 1,25 olmuştu, geri alındı), çalma durduruldu, `deviceidle unforce`, `battery reset`, `stayon false`. Debug APK yeniden kuruldu (19:08:56, DEBUGGABLE). | |

## 2. Bulgular

### V5-50 — YÜKSEK: Özel komutlar (`rt.STOP`, `rt.SLEEP`, `rt.SPEED`, `rt.REWIND`, `rt.FORWARD`) platform session'a ulaşmıyor
**Etkisi:**
- T6 (C6) gerçekleşmedi: HyperOS medya kartında ve kilit ekranında **Kapat yok**.
- T3/T13 kısmen gerçekleşmedi: Uyku ve Hız düğmeleri yok, podcast kartında ⟲10/⟳10 yok (kartta yalnız ⏯ var).
- Kartta yalnız standart SKIP eylemleri görünüyor. Bu yüzden canlıda ⏮/⏭ var, podcastte hiçbir yardımcı düğme yok.

**Kanıt:** Her durumda `dumpsys media_session` → `custom actions=[]`.

**Kök neden** (Media3 1.9.4 `javap` ile doğrulandı):
- `MediaSessionLegacyStub` platform özel eylemlerini `CommandButton.copyWithUnavailableButtonsDisabled(mediaButtonPreferences, availableSessionCommands, …)` ile üretiyor.
- `availableSessionCommands` alanı yalnız `MediaSessionImpl.onConnectOnHandler` içinde güncelleniyor. Bu da yalnız `isMediaNotificationController(controller)` true olduğunda oluyor.
- Bu denetim şunu arıyor: aynı paket ve `connectionHints` içinde `"androidx.media3.session.MediaNotificationManager" = true`.
- Bu denetleyiciyi normalde `MediaSessionService` bağlıyor. Biz T2 gereği servis kullanmadığımız için hiç bağlanmıyor. Sonuç: varsayılan session komutlarında `rt.*` yok ve düğmeler devre dışı kalıp listeden düşüyor.

**Önerilen düzeltme:**
- `RadioService.createSession()` (RadioService.java:636–660) içinde, session kurulunca süreç içi bir denetleyici bağlanmalı:
  `new MediaController.Builder(this, mediaSession.getToken()).setConnectionHints(<Bundle: "androidx.media3.session.MediaNotificationManager"=true>).buildAsync()`
- `SessionCallback.onConnect` (RadioService.java:896) zaten `rt.*` komutlarını ve `mediaButtonPreferences`'ı döndürüyor; değişmesi gerekmiyor.
- Denetleyici `releaseSession()` içinde session'dan önce serbest bırakılmalı.
- Doğrulama: `custom actions=[rt.SLEEP…, rt.STOP…]` görünmeli; ayrıca HyperOS kartının ekran görüntüsü alınmalı.
- Alternatif (daha büyük iş): `MediaSessionService`'e geçmek. T2'ye ters düştüğü için önerilmez.

### V5-51 — YÜKSEK: T7'de ön plandan çıkıldıktan 60 sn sonra servis sistem tarafından durduruluyor
**Ne oluyor:**
- Android 8+'da ön plan dışındaki başlatılmış servis, uygulama boşta kalınca yaklaşık 1 dk içinde durduruluyor. Logcat: `ActivityManager: Stopping service due to app idle … RadioService` (18:40:28.952, çıkıştan 60 sn sonra).
- `onDestroy` session'ı ve player'ı kapatıyor. Ardından HyperOS ölü token'lı MediaStyle bildirimini gizliyor.
- **Kullanıcı hiçbir kontrol ya da bildirim görmüyor.** Arka planda `NO_CLEAR` bayraklı yetim bir bildirim kaydı kalıyor.
- Sonuç olarak "bildirim kalır, kaydırılabilir, ▶ ile devam" sözleşmesi bu cihazda sağlanmıyor. `am kill` + bildirimdeki ▶ testi bu yüzden yapılamadı.
- Ek sorun: `onDestroy` `idle` yayını göndermiyor. Açık bir ekran olsaydı bayat "duraklatıldı" durumunu gösterecekti; bir sonraki `REQUEST_STATE` bunu düzeltir.

**Önerilen düzeltme:** `detachFromForeground()` (RadioService.java:1957) içinde, servisin öleceğini varsayan kontrollü bir kapanış:
- konum ve süre kaydedilir;
- session ve player serbest bırakılır;
- MediaStyle **olmayan**, kaydırılabilir düz bir "Devam et" bildirimi gönderilir: başlık istasyon ya da bölüm adı, ▶ = mevcut `playIntent()` (`getForegroundService`), ✕ = `notificationManager.cancel`;
- ardından `stopSelf()`.

Ayrıca `onDestroy`'da, servis ön plandan çıkmışken durduruluyorsa aynı düz bildirim yeniden kurulmalı ya da bildirim iptal edilmeli. Sözleşme metni (karar §T7) "10 dk sonra oturum kapanır, ▶ ile devam bildirimi kalır" olarak güncellenmeli.

### V5-52 — ORTA: Yeniden bağlanma sırasında duraklatılınca platform durumu ERROR
- **Ne oluyor:** Uygulamada durum `paused`, ama platform session'ında `state=ERROR(7) error=Source error`. ExoPlayer IDLE kaldığı ve hata nesnesini tuttuğu için `AppForwardingPlayer.getPlayerError()` (AppForwardingPlayer.java:178–180) yeniden bağlanma bitince o hatayı yeniden açığa çıkarıyor.
- **Etkisi:** HyperOS kartında ▶ yine çalıştı. Ancak kilit ekranı, Bluetooth ve diğer denetleyiciler "hata" gösterebilir.
- **Düzeltme:** `Commands`'a `isInError()` eklenmeli. Hata yalnız servis durumu `error` iken döndürülmeli, diğer durumlarda `null`.

### V5-53 — DÜŞÜK: Uyku yedek alarmının penceresi geniş
- `dumpsys alarm`: `window=+11m14s998ms`, `maxWhenElapsed=+26m12s`. `setAndAllowWhileIdle` cihazda yaklaşık 11 dk'ya kadar gecikebiliyor. Koddaki "birkaç dk" yorumu (RadioService.java:1319–1321) ve T9 metni buna göre düzeltilmeli.
- Çalarken ana yol (Handler) derin uykuda bile 2 ms sapmayla bitti. Bu yüzden yedek alarm yalnız duraklatılmış durumda önemli.
- Duraklatılmışken uyku zamanlayıcının bitişi cihazda ölçülmedi.

### V5-54 — DÜŞÜK: Duraklatılmışken platform durumu her 3 sn'de bir yeniden gönderiliyor
- `MediaSessionService: onSessionPlaybackStateChanged … PAUSED` kaydı 3,01 sn aralıkla düzenli geliyor (18:29:46'dan itibaren). Muhtemelen Media3'ün dönemsel konum güncellemesi.
- Etkisi: ön plandan çıkılana kadar 10 dk boyunca gereksiz IPC ve uyanma.
- Öneri: kaynağı araştırılmalı. Canlı yayında `MediaSession.Builder.setPeriodicPositionUpdateEnabled(false)` (varsa) ya da yalnız çalarken etkin olacak şekilde ayarlanabilir.

### V5-55 — DÜŞÜK: HyperOS canlı yayın kartında 00:00–00:00 seek çubuğu
- Platformdaki `position=-1` ve süre yok. Çubuk sürüklenemiyor çünkü SEEK_TO eylemi yok.
- Kozmetik bir sorun; HyperOS'a özgü olabilir. Kabul edilebilir.

### V5-56 — DÜŞÜK: Podcast kapağında canlı yayın simgesi
- Bölüm kapağındaki rozette ("SEND") canlı yayın dalga simgesi "((•))" var. Podcast için yanıltıcı.
- Öneri: bölüm modunda bu simge gösterilmemeli ya da başka bir simge kullanılmalı.

### V5-57 — BİLGİ: MIUI'de kurulum
- `adb install -r` ilk denemede `INSTALL_FAILED_USER_RESTRICTED` döndü, hemen ardından ikinci deneme `Success`. Bu, release ve debug kurulumlarının ikisinde de oldu.
- Aynı imza sayesinde geçmiş iki kurulumda da korundu.

### V5-58 — BİLGİ: Kulaklık tuşuna çift basış istasyon değiştiriyor
- `KEYCODE_HEADSETHOOK` ×2 sonraki istasyona geçiyor. T4'e uygun, ancak ürün sahibinin (ÜS) bilmesi gerekiyor (karar §5/2).

## 3. Kod denetimi (kısa)
- **AppForwardingPlayer yönlendirmesi:** Durum makinesini atlayan bir yol bulmadım.
  - `play`, `pause`, `setPlayWhenReady`, `stop`, `seek*`, `setPlaybackSpeed`/`Parameters` ve `seekToNext/Previous` servise gidiyor.
  - `prepare()` ve `seekToDefaultPosition()` hiçbir şey yapmıyor.
  - Medya tuşu `onMediaButtonEvent` içinde NEXT/PREV/FF/REW'i yakalıyor.
  - Cihazdaki tuş testleri sırasında dışarıdan gelen her komut `toggle`/`stepStation`/`seekEpisode` üzerinden geçti. Logcat'te beklenmeyen bir durum geçişi görmedim.
- **Session yaşam döngüsü:** `releaseSession()` hem `handleStop` (RadioService.java:1228–1240) hem `onDestroy`'da (RadioService.java:517) player'dan önce çağrılıyor. `stop()` `handler.post` ile erteleniyor. 86 ve "Kapat" sonrası `media_session` kaydı silindi.
- **T7, `hasLiveSession`:** Mantık tutarlı: ön plan ya da `notificationDetached`; `updateNotification`, `REQUEST_STATE` ve `SLEEP_TIMER` bunu kullanıyor. Ancak cihazda servis 60 sn içinde ölüyor (V5-51).
- **ReconnectPolicy iptal yolları:** `toggle`, `handlePlayStation`/`handlePlayEpisode`, `handleStop`, `onDestroy`, `play=true` ile seek ve uyku bitişi (`handleStop` üzerinden) denemeyi iptal ediyor. Başarılı olunca READY'de `finishRetry` çalışıyor. NetworkCallback yalnız deneme sırasında kayıtlı. Cihazda doğrulandı (madde 11–14).
- **Uyku alarmı:** İdempotent: `onSleepTimerEnd` `sleepEndElapsed <= 0` ise hiçbir şey yapmıyor. `cancelSleepTimer` alarmı iptal ediyor (cihazda `alarm_cancelled` görüldü). Süreç yokken gelen alarm `!hasLiveSession()` olduğu için `stopSelfResult` ile kapanıyor.
- **PendingIntent'ler:**
  - Hepsi `FLAG_IMMUTABLE`.
  - Eylemler (TOGGLE, STOP, PREV/NEXT, SEEK, PLAY_EPISODE) `getForegroundService` kullanıyor ve her dal önce `startForeground` çağırıyor (STOP için `handleStop(!dismissed)`).
  - Kaydırma (`dismissIntent`) ve uyku alarmı `getService` kullanıyor ve ön plana geçmiyor.
  - İçerik intent'leri `getActivity` ya da `TaskStackBuilder` kullanıyor.
  - Not: ön plandan çıkmış ve servisi durmuş durumda `getService` kaydırması arka plan kısıtına takılabilir. V5-51 düzeltilirse bu konu da kalkar.
- **PlaybackStateStore:** Tek alıcı; `onActive`'de kaydolup `REQUEST_STATE` gönderiyor, `onInactive`'de kaydı siliyor ve değeri EMPTY'ye çekiyor. Tarih filtresi ve TIME/TIMEZONE değişiminde sıfırlama mevcut. Sorun bulmadım.
- **R8:** `AppDatabase_Impl` adı korunmuş. Release APK'da Room, podcast JSON, HLS, ICY, indirme listesi, palet değişimi, kredi ve tamamlanma sorunsuz çalıştı.

## 4. Öncelik
1. **V5-50 ve V5-51 Tur 5 kabulünü engelliyor.** C6 hedefi (HyperOS'ta Kapat) ve T7 sözleşmesi cihazda sağlanmıyor. Önerilen kısa düzeltme turu: süreç içi bildirim denetleyicisi + ön plandan çıkarken kontrollü kapanış ve düz "Devam et" bildirimi.
2. V5-52 aynı turda yapılabilecek küçük bir değişiklik.
3. V5-53…56 backlog'a ya da yorum/metin düzeltmesine gidebilir.
