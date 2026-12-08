# Radio_Timer — Tur 5 Karar Dokümanı: "MediaSession, kilit ekranı ve kararlılık"

Tarih: 2026-12-03 · Hazırlayan: Ajan 1 (Proje Yöneticisi)
Girdi: Ajan 5 teknik ön raporu (A5-50…65), Ajan 4 kullanıcı deneyimi ön raporu (A4-50…69). Ürün sahibi yokken kararlar PM tarafından verildi (yetki devri, 2026-12-03); ürün sahibinin dönüşte gözden geçirmesi için "ÜS onayına açık" işaretli olanlar §5'te.

## 0. Kapsam
CLAUDE.md Backlog madde 1: Media3 yükseltmesi, MediaSession (kilit ekranı, Bluetooth/kulaklık, Android 13+ medya kartı), R8, ön plan yaşam döngüsü (T6), otomatik yeniden bağlanma (B2), uyku zamanlayıcı kesinliği (D2), MIUI daraltılmış bildirim (C6) + Faz B'nin ön koşulu ortak oynatma durumu deposu.

## 1. Kararlar

| # | Kaynak | Karar | Sahibi |
|---|---|---|---|
| T1 | A5-50, A5-51 | **Media3 1.2.1 → 1.9.4** (compileSdk 35 / minSdk 23 ile uyumlu en yeni; 1.10+ compileSdk 36 ister). `media3-session` eklenir. UA metni `RadioTimer/1.0 (Linux; Android) ExoPlayerLib/1.2.1` **değişmez** (17 istasyon bu UA ile doğrulandı). Kotlin stdlib kopya sınıf çakışması kontrol edilir. | Backend-A |
| T2 | A5-52 | **Mimari (a):** `RadioService` kalır; içinde Media3 `MediaSession` kurulur (MediaSessionService YOK). Session'ın player'ı `AppForwardingPlayer` (ForwardingPlayer): dışarıdan gelen `play/pause/stop/seek*/setPlaybackSpeed/seekToNext/Previous` komutları ExoPlayer'a değil mevcut servis yollarına gider (`toggle`, `handleStop`, `seekEpisode`, `handleSetSpeed`, istasyon değiştirme). `prepare()` boş; `stop()` ana thread'de ertelenerek çalışır. Bildirim ve ön plan yönetimi `RadioService`'te kalır; bildirim `MediaStyleNotificationHelper.MediaStyle(session)` ile session'a bağlanır. Broadcast sözleşmesi aynen kalır ve ekranların tek kaynağıdır; session yalnız dış dünyaya açılır. `setSessionActivity`: podcast'te PlayerActivity, radyoda MainActivity. | Backend-A |
| T3 | A4-51, A4-52, A4-53, A5-55 | **Komut kümeleri.** Canlı radyo: oynat/duraklat, durdur, **önceki/sonraki istasyon**; seek komutları KAPALI (sistem seek çubuğu çıkmaz). Bölüm: oynat/duraklat, durdur, seek, ⟲10/⟳10 (seekBack/Forward 10 sn), hız. Özel komutlar (medya kartı taşma yuvaları): radyoda `rt.SLEEP` (uyku döngüsü 15→30→45→60→kapalı) ve `rt.STOP` (Kapat, ICON_STOP); podcastte `rt.SPEED` (0,75→0,9→1→1,25 döngüsü) ve `rt.STOP`. | Backend-A |
| T4 | A4-57 | **Önceki/sonraki istasyon:** sıra = kayıtlı bölge filtresine göre (`StationRepository.byFilter(prefs.getStationRegion())`, "" ise tümü), döngüsel. Art arda basışlar 600 ms birleştirilir (son hedef çalınır). Saf yardımcı `StationCycle.next/previous(List<Station>, String currentUrl)` + testler. Podcast'te Bluetooth önceki/sonraki = ⟲10/⟳10. Önceki/sonraki **bölüm** yok (kredi bölüm bazlı). | Backend-B (saf) + Backend-A (bağlama) |
| T5 | A4-54, A4-55, A4-56 | **Metadata.** Radyo: başlık istasyon adı; alt başlık "♪ şu an çalan" (ICY), yoksa "Bugün X / Y". Podcast: başlık bölüm adı, alt başlık "Dizi adı · hız". Bildirimin alt metni: "Bugün X / Y · Hedefe Z kaldı" ("Kalan süre" ifadesi kalkar; uyku varsa "Uyku: N dk" eklenir), dakikada bir güncellenir. Kapak: etkin paletin `primaryContainer` renginde kare üzerinde iki harfli rozet bitmap'i (paleti `ThemeHelper.styleFor(prefs.getPalette())` + `ContextThemeWrapper` ile çözer); podcast'te de dizi rozeti (feed kapağı indirme yok). | Backend-A |
| T6 | A4-63, A5-56 | **C6 (MIUI'de Kapat):** Android 13+/HyperOS medya kartı `rt.STOP` özel komutunu gösterir; Android 7–12 için bildirim kompakt görünüm eylemleri (oynat/duraklat, ⟳/sonraki, ✕ Kapat) ve bildirim kaydırılınca servisi durduran `deleteIntent` (`ACTION_STOP`). | Backend-A |
| T7 | A5-60, A4-63 | **Ön plan yaşam döngüsü (T6) — sözleşme değişikliği, ÜS onayına açık:** Duraklatma, hata ya da tamamlanmadan **10 dk** sonra servis ön plandan çıkar (`STOP_FOREGROUND_DETACH`), bildirim kalır ve kaydırılabilir olur; kaydırma = Kapat. Ön planda değilken de bildirim güncellenir (bayrak). Ön plandan çıkmışken ▶ (bildirim/session) yeniden `startForeground` yapar. Süreç ölürse bildirimdeki ▶ canlıda son istasyonu, bölümde bölümü kaldığı yerden başlatır. CLAUDE.md'deki "duraklatınca servis foreground'da kalır" kuralı "10 dk'ya kadar" olarak güncellenir. | Backend-A |
| T8 | A5-59, A4-59, A4-60 | **Otomatik yeniden bağlanma (B2):** (1) ExoPlayer yükleme yeniden denemesi `DefaultLoadErrorHandlingPolicy(6)`. (2) Uygulama düzeyi saf `ReconnectPolicy`: en çok **5 deneme**, bekleme 2→4→8→15→30 sn; ağ yoksa deneme harcanmaz, `ConnectivityManager.NetworkCallback` ile ağ gelince hemen denenir. Yalnız ağ/kaynak hatalarında (error_code network/source) ve kullanıcı oynatmak istiyorken (playWhenReady). **Sözleşme:** `player_state` = `connecting` kalır (sayaç ilerlemez); yeni extra'lar `retry_attempt` (int, 0 = yok), `retry_max` (int), `retry_in_ms` (long), `waiting_network` (boolean). Denemeler bitince `error` (mevcut). Manifeste `ACCESS_NETWORK_STATE` (normal izin) eklenir. UI metinleri: "Bağlantı koptu · yeniden bağlanıyor (2/5)", "İnternet yok · bağlantı gelince devam edecek", denemeler bitince mevcut hata ipucu. | Backend-A (servis), Backend-B (saf politika + test), UI (metin) |
| T9 | A5-61 | **Uyku zamanlayıcı (D2):** Çalarken ExoPlayer wake lock'u yeterli. Yedek: `AlarmManager.setAndAllowWhileIdle` ile `ACTION_SLEEP_EXPIRE` (bitiş anında, `handleStop`'a gider; tekrar tetiklenmeye karşı idempotent). `SCHEDULE_EXACT_ALARM` alınmaz. | Backend-A |
| T10 | A5-53 | **R8:** release'de `isMinifyEnabled = true`, `isShrinkResources = true`, `proguard-android-optimize.txt` + `proguard-rules.pro` (satır numarası kuralı, gerekirse Media3/Room ek kuralları). Release, **debug keystore ile imzalanır** (`signingConfig = signingConfigs.getByName("debug")`) ki `install -r` dinleme geçmişini korusun. Başka anahtarla kurulum geçmişi siler — yapılmaz. | Backend-A |
| T11 | A5-58 | **PlaybackStateStore:** saf `PlaybackSnapshot` (değişmez; tüm broadcast extra'ları + türetilmiş alanlar) ve `PlaybackSnapshot.fromIntent(Intent)`; `PlaybackStateStore` (uygulama düzeyi tekil, `LiveData<PlaybackSnapshot>`), tek bir alıcıyı ilk gözlemci gelince kaydeder, son gözlemci gidince çıkarır; eski `date_key` filtresi ve "kredi bir kez" kuralı burada (`consumeCredit(id)`). **Kaynağı broadcast** (adim1 §1'deki "MediaController" ifadesinden bilinçli sapma: MediaController asenkron ve uygulamaya özgü alanları taşımıyor). | Backend-B (sınıf + test), UI (Activity'lerin ve `MiniPlayerController`'ın store'a geçişi) |
| T12 | A4-66 | Bildirim küçük ikonu uygulamaya özgü tek renkli vektör `ic_stat_radio` (sistem `ic_media_play` yerine). | UI (drawable) + Backend-A (kullanım) |
| T13 | A4-55 | Bildirimde/medya kartında hız düğmesi: evet (T3 `rt.SPEED`). | Backend-A |

## 2. Backlog'a giden
- Uygulama kapalıyken Bluetooth ▶ ile devam etme (MediaButtonReceiver/MediaSessionService gerektirir), Android Auto, Cast (A5, A4-69).
- Uyku bitişinde uygulama içi bilgi satırı ve "+15 dk", "bölüm bitince dur" (A4-61, A4-62).
- Mini oynatıcıyı aşağı kaydırarak kapatma + "Geri al" (A4-64) → Faz B (sheet ile birlikte).
- Feed kapak görselleri.

## 3. Dosya sahipliği
- **Backend-A (Ajan 3):** `RadioService.java`, yeni `AppForwardingPlayer.java`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `AndroidManifest.xml`, `NotificationChannels.java`, `PreferenceHelper.java` (gerekirse).
- **Backend-B (Ajan 3b):** yeni saf sınıflar `PlaybackSnapshot.java`, `PlaybackStateStore.java`, `ReconnectPolicy.java`, `StationCycle.java` + `app/src/test/**` testleri.
- **UI (Ajan 2):** `MainActivity`, `EpisodeListActivity`, `PlayerActivity`, `MiniPlayerController`, `StationAdapter` (gerekirse) store'a geçiş + yeniden bağlanma metinleri; `res/values/strings.xml`, `res/drawable/ic_stat_radio.xml`.
- Sıra: Backend-B sınıf imzalarını ilk iş olarak ekler (UI ona dayanır); Backend-A `RadioService.EXTRA_RETRY_*` sabitlerini ilk iş olarak ekler.

## 4. Sözleşme özeti (bağlayıcı)
- Yeni extra sabitleri: `RadioService.EXTRA_RETRY_ATTEMPT = "retry_attempt"`, `EXTRA_RETRY_MAX = "retry_max"`, `EXTRA_RETRY_IN_MS = "retry_in_ms"`, `EXTRA_WAITING_NETWORK = "waiting_network"`. Yeni eylem: `ACTION_SLEEP_EXPIRE` (yalnız alarm), `ACTION_NEXT_STATION` / `ACTION_PREV_STATION` (bildirim eylemleri ve session yönlendirmesi için).
- `PlaybackSnapshot` alanları: tüm mevcut extra'lar (CLAUDE.md sözleşmesi) + retry alanları; yardımcılar `isEpisode()`, `isActive()`, `isRetrying()`.
- `PlaybackStateStore.get(Context).state()` → `LiveData<PlaybackSnapshot>`; `requestRefresh(Context)` (ACTION_REQUEST_STATE gönderir); `boolean consumeCredit(String creditId)`.
- `ReconnectPolicy`: `ReconnectPolicy(int maxAttempts, long[] delaysMs)`, `long nextDelayMs()` (-1 = bitti), `int attempt()`, `void reset()`, `boolean exhausted()`; ağ yokken `onNetworkLost/onNetworkAvailable` deneme harcamaz.
- `StationCycle.next(List<Station>, String currentUrl)` / `previous(...)`: liste boşsa null, URL listede yoksa ilk/son.

## 5. Ürün sahibinin onayına açık kararlar (dönüşte gözden geçirilecek)
1. T7: duraklatınca 10 dk sonra ön plandan çıkma ve bildirimin kaydırılabilir olması (sözleşme değişikliği).
2. T4: Bluetooth "sonraki" radyoda istasyon değiştirir (bölge filtresine göre sıra).
3. T5: medya kartı alt başlığında "şu an çalan" yoksa günlük hedef.
4. T11: store kaynağı broadcast (adim1 §1'den sapma).
5. T8: `ACCESS_NETWORK_STATE` izni eklenmesi.

## 6. Doğrulama planı
- Telefon (Redmi API 35): `adb shell input keyevent 85/126/127/86/79/87/88` (oynat-duraklat, oynat, duraklat, durdur, kulaklık, sonraki, önceki), `cmd media_session dispatch`, `dumpsys media_session` (canlı/bölüm komut kümeleri), kilit ekranı ve HyperOS medya kartı ekran görüntüleri, `dumpsys notification`, `dumpsys activity services` (T7: 10 dk sonra ön plan; süreyi test için geçici değiştirmeden `adb shell cmd` ile beklenir ya da test sırasında süre 10 dk beklenir), `am kill` + bildirim ▶, uçak modu / Wi-Fi kapatma ile B2 (**uçak modu sonunda mutlaka kapatılır**), `dumpsys deviceidle force-idle` ile D2, release APK (debug imzalı) ile 17 istasyon + podcast.
- Emülatör (API 34): aynı medya tuşu senaryoları.
- Gerileme: CLAUDE.md sözleşmesinin bütün maddeleri (Ajan 5 raporundaki 17 madde), Faz A ekranları, kredi/tamamlanma, hatırlatma, uyku.

## 7. Doğrulama sonrası düzeltme turu (Tur 5-b)
Redmi (API 35, HyperOS) doğrulaması: `docs/tur5-ekler/tur5-dogrulama.md`. Geçenler: canlı/bölüm komut kümeleri, medya tuşları (85/126/127/86/87/88/79), kilit ekranı/kart başlık + kapak (KEXP'te başlık istasyon adı), B2 uçak modu (4,4 sn'de dönüş) ve Wi-Fi, T7 10 dk'da ön plandan çıkma, D2 (2 ms gecikme), release APK `install -r` (geçmiş korundu) + 17/17 istasyon + podcast/kredi + palet. FATAL/ANR yok.

| # | Kaynak | Karar | Sahibi |
|---|---|---|---|
| R1 | V5-50 (Yüksek) | **KABUL.** Özel komutlar platforma yalnız "bildirim denetleyicisi" bağlıyken aktarılıyor. `createSession()` içinde süreç içi `MediaController` bağlanır (connection hint `androidx.media3.session.MediaNotificationManager` = true); `releaseSession()`'da session'dan önce bırakılır. Hedef: HyperOS kartında Kapat/Uyku (canlı) ve ⟲10/⟳10/Hız/Kapat (bölüm). | Backend-A |
| R2 | V5-51 (Yüksek) | **KABUL — T7 değişir.** Ön plandan çıkarken (10 dk sonra) kontrollü kapanış: konum/süre kaydı, session + player bırakılır, MediaStyle olmayan kaydırılabilir "Devam et" bildirimi (▶ = mevcut devam intent'i: canlıda son istasyon, bölümde `PLAY_EPISODE`), sonra `stopSelf()`. `onDestroy`'da da yetim `NO_CLEAR` bildirim kalmaz. CLAUDE.md sözleşmesi: "duraklatınca 10 dk ön planda kalır, sonra servis kapanır ve kaydırılabilir 'Devam et' bildirimi bırakır". | Backend-A |
| R3 | V5-52 (Orta) | **KABUL.** `AppForwardingPlayer.getPlayerError()` yalnız servis gerçekten `error` durumundayken hata döndürür (deneme sırasında duraklatma ERROR göstermez). | Backend-A |
| R4 | V5-55, V5-56 (Düşük) | **KABUL (ucuzsa).** Canlıda platform süresi bilinmiyor (`C.TIME_UNSET`) olarak verilir ki HyperOS 00:00 çubuğu göstermesin; podcast kapağında dalga simgesi yerine dizi rozeti. | Backend-A |
| R5 | V5-53 | **Metin düzeltmesi.** Yedek uyku alarmının penceresi cihazda ~11 dk; kod yorumu ve T9 metni "en çok ~10–15 dk gecikebilir; çalarken wake lock sayesinde kesin" olarak düzeltilir. | Backend-A |
| R6 | Ürün sahibi isteği (2026-12-03) | **Sürümleme:** her doğrulanmış tur küçük sürümü artırır; Faz A = 1.1.0 (geriye dönük etiket), **Tur 5 = 1.2.0** (`versionCode 3`, `versionName "1.2.0"`), push'ta `v1.2.0` etiketi. Hakkında alt bilgisi sabit "1.0" yerine `versionName`'den okunur. CLAUDE.md günlüğüne sürüm yazılır. | Backend-A (gradle), PM (etiket, Hakkında) |
| — | V5-54, V5-57, V5-58 | **BACKLOG / bilgi.** Duraklatılmışken 3 sn'de bir durum gönderimi; MIUI ilk kurulum reddi; kulaklık çift basış = sonraki istasyon (T4'e uygun, ürün sahibine bildirilecek). | — |

## 8. Tur 5-b doğrulaması ve kapanış (2026-12-03, sürüm 1.2.0)
Redmi (API 35, HyperOS), `docs/tur5-ekler/tur5-dogrulama2.md`: R1 (özel düğmeler: canlı Uyku/Kapat, bölüm ⟲10/⟳10/Hız/Kapat; döngüler ve Kapat çalışıyor), R2 (10 dk'da oturum kapanıyor, kaydırılabilir "Devam et" bildirimi; dokununca uygulama açılıyor; bölümde konum korunuyor), R3 (yeniden bağlanırken ERROR yok), R4 kısmen (podcast küçük ikonu kulaklık), R5, R6 (Hakkında "1.2.0") GEÇTİ. Medya tuşlarında gerileme yok; release APK `install -r` + istasyon + bölüm + palet sorunsuz. FATAL/ANR yok. Kilit ekranı bu turda denenmedi (PIN kilidi); kart bildirim panelinden doğrulandı.

**Backlog (Tur 5'ten kalan):**
- V5-61 (Orta): HyperOS "Devam et" bildirimini daraltılmış gösteriyor; ▶/✕ yalnız elle genişletince görünür. Öneri: bildirime dokunma MainActivity'yi `EXTRA_AUTO_PLAY` ile açsın (hatırlatmadaki yol).
- V5-62: yeniden bağlanırken duraklatınca platform durumu NONE (READY/PAUSED olmalı).
- V5-63: HyperOS canlı kartında 00:00 çubuğu (Media3 1.9.4 DURATION=-1 yazıyor).
- V5-64: "Devam et" bildirimi uygulama simgesine rozet ekliyor (`setShowBadge(false)`).
- Kilit ekranı görünümü cihazda ayrıca görülecek.
