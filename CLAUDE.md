# Radio_Timer — Proje Hatırlatıcısı

## Amaç
İngilizce öğrenmek için İngilizce radyo istasyonlarını ve metinli öğrenci podcast'lerini (BBC 6 Minute English, The English We Speak) dinleten ve kullanıcının belirlediği **günlük dinleme hedefini** (varsayılan 4 saat, 1 dk – 24 sa arası; isteğe bağlı ayrı hafta sonu hedefi) takip eden Android uygulaması. Canlı radyoda sayaç yalnızca ses gerçekten çalarken (`STATE_PLAYING`) ilerler; bağlantı koparsa durur. Podcast'te sayaç ilerlemez: bölüm **tamamlanınca** (kapsam ≥%90 + son 30 sn/ENDED) yavaşlatılmamış içerik süresi tek seferde eklenir (aynı bölüm günde en çok 2 kez). Geliştirmeye açık bir proje. Kullanıcı Türkçe iletişim kurar; arayüz Türkçe.

## Teknoloji
- Java 11, Android (compileSdk/targetSdk 35, minSdk 24), AGP 8.10.1, Gradle Kotlin DSL, tüm sürümler `gradle/libs.versions.toml`'da
- Media3 ExoPlayer 1.2.1 + `media3-exoplayer-hls` (CBC HLS için), Room 2.6.1 (annotationProcessor), RecyclerView, CardView, Material
- Takvim kütüphanesi yok (Tur 2'de material-calendarview, jitpack, Jetifier, ThreeTen kaldırıldı); ızgara kendi kodumuz. `java.time` KULLANILMAZ (minSdk 24) → `GregorianCalendar`.
- Room şeması `app/schemas/com.example.radio_timer.AppDatabase/1.json`'a dışa aktarılır (`exportSchema=true`).
- Paket: `com.example.radio_timer`

## Dosya haritası (`app/src/main/java/com/example/radio_timer/`)
| Dosya | Rol | Sahip |
|---|---|---|
| `MainActivity` | Ana ekran: üst kart (`nowPlayingCard`: istasyon, durum metni, süre, progress, yüzde, hedef, uyku ikonu + kalan süre), istasyon listesi, tarih+seri kartı, bildirimler kapalıysa uyarı satırı. Bildirim izni yalnız bir kez sorulur. onResume'da `ACTION_REQUEST_STATE` ister; eski `date_key`'li yayınları yok sayar; gece yarısı Handler ile tarih kartını yeniler. | UI |
| `SettingsActivity` | Hedef girişi (virgül/nokta) + ChipGroup kısayolları (chip anında kaydeder; programatik işaretleme kaydetmez). Kayıtta `StatsHelper.recomputeGoalFlag` çağırır. | UI |
| `CalendarActivity` | Kendi ay ızgarası (RecyclerView, `GridLayoutManager(7)`), Türkçe ay/gün adları, Pazartesi başlangıç. Yeşil = hedef tuttu, kırmızı = kayıtlı geçmiş gün tutmadı, bugün halka, gelecek soluk. Ok tuşlarıyla ay değişimi (seçim sıfırlanır), güne dokununca detay; ay/seçim döndürmede korunur. | UI |
| `MonthGridAdapter` | Takvim hücreleri (`item_calendar_day.xml`); null hücre boş/tıklanamaz; kayıtsız geçmiş gün nötr. | UI |
| `WeekBarsView` | Haftalık kartın özel View'u (onDraw): 7 çubuk, gün hedefi çentiği, sütun dokunma. | UI |
| `PodcastShowAdapter` | Podcast sekmesindeki 2 dizi kartı (Metinli etiketi, seviye/uzunluk, "Yeni: … ▶" kısayolu). | UI |
| `EpisodeListActivity` / `EpisodeAdapter` | Bölüm listesi: "Yalnız metinli"/"İndirilenler" filtreleri, Tamamlandı ✓, kaldığın yer çubuğu, indirme durumu (Wi-Fi diyaloğu), mini oynatıcı; satıra dokunma oynatıcıyı açar ve çalar. | UI |
| `PlayerActivity` | Tam ekran oynatıcı + seçilebilir metin (varsayılan görünür, gizle/göster, A−/A+), ⟲10/⟳10, hız 0,75/0,9/1/1,25×, kredi Snackbar'ı ve tamamlanma sayfası (yalnız COMPLETED'e geçişte). Ortak `playEpisode`/`stateLabel` yardımcıları burada. | UI |
| `TranscriptFormatter` / `TranscriptSelectionCallback` | Metin span'leri (konuşmacı kalın/renkli, başlık); seçim menüsü (Kopyala, sistem Çevir; "Kelime kartına ekle" gizli, Tur 6). | UI |
| `StationAdapter` | İstasyon satırları: aksan etiketi, çalma ikonu, bağlanıyor/hata göstergesi (`interrupted` = çalıyor gibi). | UI |
| `RadioService` | Foreground service, **canlı + bölüm modu** (tek player; `PLAY_EPISODE`/`SEEK`/`SET_SPEED`, kapsam takibi, kredi, `STATE_COMPLETED`, konum kaydı, ⟲10 bildirim eylemi), durum makinesi (`PlaybackDecisions` ile), ExoPlayer (`ensurePlayer()` ile lazy), audio focus/noisy/wake, saniyelik Handler tick (`tickRunning` bayrağıyla, yalnız aktif durumlarda), 15 sn'de bir + `onTaskRemoved`/`onDestroy`'da kayıt, gün değişimi, uyku zamanlayıcı (son 30 sn ses kısma, bitince `handleStop`), bildirimler (oynatma ID 1, kutlama ID 2). | Backend |
| `GoalRules` | Saf: `goalFor(dateKey, weekday, weekend, enabled)` (Cmt/Paz hafta sonu). | Backend |
| `ReminderMath` | Saf: `nextTriggerMillis` (DST güvenli), `shouldNotify`, `isSameDay`. | Backend |
| `ReminderScheduler` | `sync(ctx)`: birincil `setWindow` (10 dk, rc 100) + yedek `setAndAllowWhileIdle` (+20 dk, rc 101); `EXTRA_AUTO_PLAY`, `EXTRA_TRIGGER_AT`. | Backend |
| `ReminderReceiver` | Alarm hedefi (exported=false): goAsync + diskIO, koşullar sağlanırsa hatırlatma bildirimi (ID 3, `NOTIFICATION_ID`), her durumda `sync`. Servis başlatmaz. | Backend |
| `SystemEventsReceiver` | BOOT_COMPLETED / MY_PACKAGE_REPLACED / TIME_SET / TIMEZONE_CHANGED ⇒ `ReminderScheduler.sync`. | Backend |
| `NotificationChannels` | `ensure(ctx)`: `radio_playback`, `goal_events`, `daily_reminder` kanalları (servis, receiver, MainActivity çağırır). | Backend |
| `EpisodeProgressMath` | Saf: kapsam aralıkları, tick kabulü (hızdan bağımsız), tamamlanma eşiği, kredi, günlük 2 sınırı, kaldığın yer. | Backend |
| `PodcastCatalog` / `PodcastShow` / `Episode` / `Transcript` / `EpisodeState` | Sabit 2 dizi (6me, tews) ve veri modelleri (guid birincil anahtar). | Backend |
| `PodcastRepository` | Feed/metin/durum yükleme (önce önbellek, 6 sa'ten eskiyse ağ); callback'ler ana thread'de. | Backend |
| `PodcastStore` | `filesDir/podcasts/` JSON (feeds, transcripts, state.json); atomik yazma, yalnız diskIO. | Backend |
| `PodcastDownloads` | Android DownloadManager sarmalayıcısı (`getExternalFilesDir("podcasts")`, Wi-Fi-only, durum eşleme). | Backend |
| `HttpFetcher` / `RssParser` / `TranscriptParser` / `BbcAudioUrl` | Yalnız-https indirme (boyut sınırları); string tabanlı RSS; BBC sayfasından metin çıkarma; vpid → HTTPS mediaselector ses URL'si (feed'deki http enclosure KULLANILMAZ). | Backend |
| `PlaybackDecisions` | Saf: `resolveState` (8 öncelikli durum kuralı), `decideToggle` (PAUSE/RESUME/REPREPARE, `STALE_PAUSE_MS`=30 sn), `counterShouldRun`, `isSuppressed`. | Backend |
| `CalendarMath` | Saf: `monthCells` (Pazartesi başlangıçlı, 7'nin katı), `daysInMonth`, `addMonths`, `currentYearMonth`. | Backend |
| `StationRepository` | Sabit 6 istasyon listesi (tek kaynak), `getDefault()`, `findByUrl()`. | Backend |
| `Station` | Değişmez model: ad, URL, aksan (`ACCENT_*`). | Backend |
| `AppDatabase` / `ListeningDao` / `ListeningLog` | Room v1, `listening_logs(date PK "yyyy-MM-dd", durationMillis, isGoalReached)`. DAO: `getLogByDate`, `getLogsForMonth`, `getTotalTimeForMonth` (COALESCE), `getReachedDates`, `markGoalReachedIfAtLeast`. | Backend |
| `PreferenceHelper` | `getGoalFor(dateKey)` (tek giriş noktası; `daily_goal` = hafta içi), hafta sonu hedefi/anahtarı, hatırlatma (açık/dakika/son tarih), son istasyon, son kutlama tarihi, bildirim izni soruldu mu. `getDailyGoal` YOK. | Backend |
| `StatsHelper` | Yüzde (0–100), seri hesabı, `recomputeGoalFlag` (günün kendi hedefiyle), `WeekSummary`/`weekSummary` (son 7 gün + önceki 7 gün), `loadWeekSummary` (diskIO). | Backend |
| `TimeFormatter` / `DateKeys` | "sa/dk/sn" biçimleri, geri sayımlar için `roundUpToMinute`; Locale.US tarih anahtarları, `addDays`/`dayOfWeekIso`/`isWeekend` (UTC aritmetik). | Backend |
| `AppExecutors` | Tek thread'li `diskIO()` (tüm DB/dosya işleri, sıra korunur) + 2 thread'li `networkIO()`. | Backend |

Testler: `app/src/test/.../DateKeysTest`, `StatsHelperTest`, `TimeFormatterTest`, `PlaybackDecisionsTest`, `CalendarMathTest`, `GoalRulesTest`, `ReminderMathTest`, `EpisodeProgressMathTest`, `TranscriptParserTest`, `RssParserTest`, `BbcAudioUrlTest` (136 test; fixture'lar `app/src/test/resources/podcast/`).
Kaynaklar: tüm metinler `res/values/strings.xml`'de; renkler token olarak `values/colors.xml` + `values-night/colors.xml`.

## Servis ⇄ Activity sözleşmesi (ayrıntı: `docs/tur1-kararlar.md` §2, `docs/tur2-kararlar.md` §3, `docs/tur3-kararlar.md` §3, §9, `docs/tur4-kararlar.md` §2–3, §7)
- Servis → UI broadcast: `RadioService.ACTION_STATE_UPDATE` (`setPackage` ile; UI `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)`). Extra'lar: `millis_played, daily_goal, goal_reached, date_key, is_playing, player_state, error_code, error_message, station_url, station_name, sleep_remaining_ms` — her zaman `RadioService.EXTRA_*` sabitleriyle kullan.
- `player_state`: `idle | connecting | buffering | playing | paused | interrupted | error`; `error_code`: `network | source | unknown`. `interrupted` = playWhenReady açık ama oynatma bastırılmış (kısa focus kaybı); sayaç ilerlemez.
- `is_playing` kesin olarak playWhenReady demek (connecting/buffering/playing/interrupted ⇒ true).
- `daily_goal` = `getGoalFor(currentDayKey)`; `goal_reached` = bugünün DB bayrağı **veya** `played >= goal`. Gece yarısında eski günün kaydı eski günün hedefiyle yazılır.
- Hatırlatma bildiriminin "Dinlemeye başla" eylemi `MainActivity`'yi `ReminderScheduler.EXTRA_AUTO_PLAY` ile açar; Activity son istasyonu çalar (zaten çalıyorsa dokunmaz). Receiver'lar servisi asla başlatmaz.
- Podcast: `ACTION_PLAY_EPISODE` (show_id, episode_id; startForegroundService), `ACTION_SEEK` (`seek_delta_ms` | `seek_to_ms`), `ACTION_SET_SPEED` (`speed`). Ek extra'lar: `media_type` (live|episode), `show_id`, `episode_id`, `episode_title`, `position_ms`, `duration_ms`, `speed`, `pending_credit_ms`, `credit_blocked` (""|limit), `last_credit_id`/`last_credit_ms` (her yayında; UI aynı id'yi bir kez gösterir). Yeni durum `completed` (TOGGLE baştan başlatır). Radyo ve podcast birbirini dışlar.
- `date_key` sözlük sırasıyla karşılaştırılır; UI son gösterdiğinden küçük anahtarlı yayını yok sayar.
- UI → Servis: `ACTION_PLAY_STATION` (url+name), `ACTION_TOGGLE` (startForegroundService), `ACTION_STOP`, `ACTION_SLEEP_TIMER` (`sleep_minutes` int, 0 = iptal; yalnız `startService` ve yalnız idle değilken), `ACTION_REQUEST_STATE` (yalnız `startService`, try/catch; servis boşsa startForeground çağırmadan kapanır).
- URL'siz `ACTION_PLAY_STATION`: önce startForeground, sonra oturum yoksa durur, varsa yok sayılır.
- `START_NOT_STICKY`; duraklatınca servis foreground'da kalır, "Kapat" veya uyku zamanlayıcının bitişi ile tamamen durur.

## Build / test
- Proje kökünden (Git Bash): `export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" && ./gradlew assembleDebug testDebugUnitTest lintDebug`
- Uçak modu testi: `adb shell cmd connectivity airplane-mode enable|disable` (test sonunda MUTLAKA kapat).
- Gerçek cihaz: Redmi `23021RAAEG` (API 35, MIUI), USB hata ayıklama. Kilitliyse ekran görüntüsü siyah gelir → kullanıcıdan açmasını iste; test sırasında `adb shell svc power stayon usb`, sonunda `false`.
- Emülatör: AVD `research` (API 34). `adb` komutlarında Git Bash için `MSYS_NO_PATHCONV=1` gerekir. Emülatör açılışta "System UI isn't responding" verebilir → "Wait".
- Media3'ün `@UnstableApi` sınıflarını kullanan metotlara `@OptIn(markerClass = UnstableApi.class)` ekle, yoksa lint hata verir.

## Ekip çalışma modeli (alt ajanlar)
1. **Proje Yöneticisi** — raporları birleştirir, KABUL/BACKLOG kararı, dosya sahipliği ve arayüz sözleşmesini sabitler.
2. **Arayüz Sorumlusu** — 4 Activity/adapter + tüm `res/`.
3. **Backend Sorumlusu** — servis, Room, yardımcılar, gradle, manifest, `app/src/test`.
4. **Kullanışlılık Önericisi** — öneri sunar; kabul edilenlerin uygulanışını doğrular.
5. **Denetçi** — hata/eksik bulur, uygulama sonrası doğrular.
Akış: (4,5 rapor) → 1 karar → (2,3 paralel uygulama) → derleme → (4,5 doğrulama) → gerekirse kısa düzeltme turu → CLAUDE.md güncelle.

## Bilinen sorunlar / Backlog (yol haritası: `docs/ogrenme-onerileri.md`, `docs/tur4-kararlar.md` §7)
1. **Tur 5 (MediaSession + bağımlılık):** MediaSessionService (kilit ekranı/Bluetooth; podcast seek/hız standart komutlar), Media3 1.2.1 → en fazla 1.9.4 (1.11 compileSdk 36 ister), release'de R8, foreground yaşam döngüsü (T6), otomatik yeniden bağlanma (B2), uyku zamanlayıcının derin uykuda kesinliği (D2), MIUI daraltılmış bildirim (C6).
2. **Tur 6 (Aktif öğrenme, Room v2):** kelime yakala + kelime kartları/aralıklı tekrar (metin seçim menüsü hazır: `TranscriptSelectionCallback.WORD_CARDS_ENABLED`), öz-değerlendirme, favoriler, podcast verisinin JSON'dan Room'a taşınması; gerçek `Migration(1,2)`/`@AutoMigration` + room-testing; `fallbackToDestructiveMigration` aynı turda kaldırılmalı (aksi halde tüm geçmiş silinir!).
3. Podcast backlog'u: büyük yazı ölçeğinde metin alanı (Q11), süreç ölümünde kredi tekilliği (P5), ana thread takılmasında kapsam kaybı (P9), ek kaynaklar (VOA 2025'ten beri donmuş), geçmiş günlerde podcast dökümü.
4. Hatırlatma: birincil alarm bildirim göndermese de yedek o gün için kayboluyor; "Her akşam hatırlatayım mı?" teklifi. MIUI otomatik başlatma kapalıyken `MY_PACKAGE_REPLACED`/`BOOT_COMPLETED` engelleniyor (her açılışta `sync` telafi ediyor).
5. Tur 3 UX backlog'u: U5 Toast'lar, U8 geçmiş gün çentiği, U10 `labelFor`/ana kart kontrastı, U11 başlık biçimi/`settings_note`; haftalık çubuklarda `ExploreByTouchHelper`; gün değişimi mantığının saf yardımcıya çıkarılması (V7).
6. U11 tam tema cilası (TimePicker başlığı, ana kart accent kontrastı); U12 kapsamlı erişilebilirlik testi.
7. Lint uyarıları (hata yok): bağımlılık sürümleri, `NotifyDataSetChanged`, `PluralsCandidate`, `MonochromeLauncherIcon`, mini oynatıcı Overdraw, kullanılmayan `ic_launcher_foreground`, gereksiz label.
8. Cihazda canlı denenmeyenler: uyku zamanlayıcının bitişi, `interrupted`, hatırlatmadaki "Dinlemeye başla", hafta sonu gününde etiket, Wi-Fi bekleyen indirme diyaloğu (ölçülü ağda), "Tekrar dinle" ile ikinci kredi. Android 7.x'te hiç denenmedi.
9. BBC içerik koşulları: metin ve ses yalnız cihazda önbelleğe alınır, yeniden dağıtılmaz (kişisel, ticari olmayan kullanım; risk orta).
10. Avustralya/Yeni Zelanda istasyonu yok.

## Değişiklik Günlüğü
- **2026-11-25 — İlk analiz.** Bu dosya oluşturuldu. Tespit: NPR URL'si 404, CBC URL'si geçersiz ve HLS desteklenmiyordu (son commit "new radio station added but not working"un nedeni).
- **2026-11-25 — Tur 1 (ekip).** 34 madde kabul edildi (karar dokümanı: `docs/tur1-kararlar.md`). Öne çıkanlar:
  - Çökmeler: startForeground gecikmesi (FGS crash), API 24-25'te NotificationChannel/registerReceiver çökmeleri giderildi.
  - Veri: gece yarısı sayaç sıfırlama, yükleme yarışı ve sırasız kayıtlar düzeltildi; tek thread'li `AppExecutors`.
  - Oynatma: durum makinesi (bağlanıyor/arabellek/hata), `onPlayerError`, HLS desteği, audio focus, kulaklık çıkınca durma, wake lock.
  - Güvenlik: paket önekli, dışa kapalı broadcast; `usesCleartextTraffic` kaldırıldı.
  - İstasyonlar (curl ile doğrulandı): BBC World Service, LBC News (UK), NPR News, WNYC, KEXP (US), CBC Radio One (CA, HLS).
  - Özellikler: hedef kısayol chip'leri, hedefe ulaşınca kutlama bildirimi, seri (streak), son istasyonu hatırlama, takvimde gün detayı ve ay değişimi, bildirimde Kapat/uygulamayı açma.
  - Arayüz: sabit metinler `strings.xml`'e, renkler token'lara + karanlık mod; "sa/dk/sn" biçimi; Ayarlar ekranında edge-to-edge insets.
  - Build: tek dependencies bloğu, version catalog, `media3-ui` kaldırıldı.
- **2026-11-25 — Tur 1b (doğrulama sonrası düzeltmeler).** Hedef değişince bugünkü `isGoalReached` yeniden hesaplanıyor (bayrak düşürülmez); sahte PAUSED yayını ve duraklatılmışken saniyelik uyanma kaldırıldı; player lazy kuruluyor; hata ipucu ve satırda "Hata"; "seri risk altında" metni; chip anında kaydediyor; 26 birim testi eklendi.
- **Doğrulama:** `assembleDebug` + 26/26 test + lint (0 hata) temiz. Emülatörde (API 34) denendi: açılış, CBC (HLS) ve LBC çalma, istasyon değiştirme, duraklatma, bildirim, takvim ekranı, hedef chip'i, uygulama kapatılıp açılınca durum geri yükleme — çökme yok. Commit `1dee609`.
- **2026-11-25/26 — Tur 2 (kararlılık + sadeleştirme + uyku zamanlayıcı).** 13 kalem kabul (`docs/tur2-kararlar.md`):
  - Uyku zamanlayıcı (15/30/45/60 dk, son 30 sn ses kısma, bildirimde alt metin).
  - Kendi takvim ızgarası (Türkçe, Pazartesi başlangıç); material-calendarview, jitpack, Jetifier, ThreeTen ve `RadioTimerApp` kaldırıldı.
  - `PlaybackDecisions` + yeni `interrupted` durumu: kısa focus kaybında gereksiz yeniden bağlanma (eski Y2) ve yanlış "duraklatıldı" görünümü giderildi.
  - Veri: kayıt aralığı 15 sn, uygulama kaydırılıp kapatılınca da kayıt; tick yeniden kurulumu bayrağa bağlandı; eski `date_key` yayınları yok sayılıyor.
  - Hedef düşürülünce de kutlama; URL'siz `PLAY_STATION` kuralı; chip'in döndürmede tekrar kaydetmesi engellendi.
  - Bildirim izni yalnız bir kez soruluyor, kapalıysa ana ekranda uyarı satırı; istasyon listesi sıkılaştırıldı.
  - Room `exportSchema=true` + `1.json` (şema v1, değişmedi).
  - Doğrulama düzeltmeleri (2026-11-26): ay değişince önceki ayın gün detayı ekranda kalıyordu → seçim sıfırlanıyor; kartta uyku süresi aşağı yuvarlanıp bildirimle çelişiyordu ("14 dk"/"15 dk") → ortak `TimeFormatter.roundUpToMinute`.
- **Doğrulama (Tur 2):** `assembleDebug` + 56/56 test + lint (0 hata) temiz; bağımlılık ağacında `com.android.support`/threeten/calendarview yok. **İlk gerçek cihaz testi** (Redmi, API 35): açılış, BBC çalma, uyku zamanlayıcı ayarlama/iptal (kart + bildirim + toast), duraklat/devam (sayaç duruyor), takvim (Türkçe ızgara, gün detayı, ay ve yıl geçişi, döndürmede korunma), yeniden kurulumda sürenin korunması — çökme yok.
- **2026-11-26 — Tur 3 (özellik turu, şemasız) + 3b düzeltmeleri.** Karar dokümanı `docs/tur3-kararlar.md` (11 kalem + §9'da 14 düzeltme). Dal: `tur3`.
  - **Hafta sonu hedefi:** `GoalRules` + `PreferenceHelper.getGoalFor`; `getDailyGoal` kaldırıldı. Her gün kendi hedefiyle değerlendiriliyor; Cuma gece yarısı kaydı Cuma'nın hedefiyle yazılıyor. Ayarlarda switch + ikinci chip grubu; ana ekranda "Hedef: X (hafta sonu)".
  - **Haftalık özet kartı** (takvim üstü): son 7 gün çubukları (`WeekBarsView`), gün hedefi çentiği, toplam/ortalama/x-7 gün/önceki 7 güne göre % (aşırıysa "%999+", önceki 0 ise "yeni"), çubuğa dokununca gün detayı. DAO'ya yalnız `getLogsBetween`.
  - **Günlük hatırlatma** (varsayılan kapalı): Ayarlarda switch + TimePicker; birincil + yedek alarm, `ReminderReceiver`, `SystemEventsReceiver`, `daily_reminder` kanalı, `RECEIVE_BOOT_COMPLETED`. Hedef tutulduysa / radyo çalıyorsa / bugün gönderildiyse / gecikip ertesi güne kaydıysa bildirim yok. "Dinlemeye başla" Activity üzerinden son istasyonu çalar; çalmaya başlayınca hatırlatma kapanır.
  - Ana ekranda "Hedefe X kaldı"; uyku etiketi yalnız süre; ayarlarda geri tuşunda otomatik kayıt; izin/kanal kapalı uyarıları.
  - Tur 2 denetim düzeltmeleri: seri metni DB bayrağını dikkate alıyor (D1), süresi geçmiş uyku zamanlayıcı (D2/V1), kapanışta kaydın beklenmesi (D4/V6), saat dilimi değişiminde ekranın donmaması (D5), takvimin gece yarısı yenilenmesi (D7), ölü servis yayını (D8).
- **Doğrulama (Tur 3):** `assembleDebug` + 93/93 test + lint (0 hata). Redmi (API 35): ayarlar (hafta sonu bölümü, hatırlatma switch'i, 24 saat TimePicker), `dumpsys alarm` ile iki alarm (10 dk pencere + yedek), hatırlatmanın gerçekten gelmesi (11:28 → 11:29:56, metin + eylem), uygulama süreci öldürülmüşken alarmın receiver'ı başlatması, haftalık kart, "Hedefe X kaldı". Çökme yok. Cihazda R2 bulundu: tek `setAndAllowWhileIdle` alarmına sistem +1 sa pencere veriyordu → birincil `setWindow` + yedek.
- **2026-11-26 — Öğrenme öneri raporu.** Ekip (Ajan 4 pedagoji, Ajan 5 fizibilite) → `docs/ogrenme-onerileri.md`. Ürün sahibi Tur 4 için metinli podcast'i seçti; kararları: hızdan bağımsız, tamamlanınca eklenen süre; akış + isteğe bağlı indirme; metni uygulamada göstermek temel amaç.
- **2026-11-26 — Tur 4 "Metinli podcast" + 4b düzeltmeleri.** Ekip pozisyon raporları + tartışma turu → `docs/tur4-kararlar.md` (kaynaklar, eşik %90, tam içerik süresi, günde 2, metin varsayılan görünür, 4 hız, Wi-Fi-only, sekme yerleşimi). Şema ve bağımlılık değişmedi; Media3 1.2.1'de kaldı.
  - Ana ekranda "Radyo | Podcast" sekmeleri; 2 BBC dizisi (curl ile doğrulandı; VOA donmuş); bölüm listesi; tam ekran oynatıcı + seçilebilir metin (sistem Çevir), ⟲10/⟳10, 4 hız, kaldığın yer.
  - RadioService bölüm modu, kapsam takibi ve kredi (Room'a doğrudan, tamamlanma kaydıyla aynı diskIO görevinde; çift sayım yok), ⟲10 bildirim eylemi, bildirimden oynatıcıya geçiş.
  - Ses: feed'deki http enclosure yerine vpid'den HTTPS mediaselector; `allowCrossProtocolRedirects(false)` (6 istasyon curl ile kontrol edildi). Metin BBC sayfasından bağımlılıksız ayrıştırılıyor.
  - İndirme: DownloadManager, Wi-Fi-only varsayılan + [Wi-Fi'yi bekle][Şimdi indir][İptal]; metin de önbellekte; Ayarlar'da İndirilenler.
  - 4b: tamamlanma sayfası yalnız COMPLETED'de, "Tekrar dinle" yeni oturum açar; satıra dokununca çalar; atlanan bölüm için "süre eklenmedi" metni; süre/hız biçimi her yerde tek (formatShort, "0,75×"); `accent_strong` kontrast token'ları; metin/hata cilaları.
- **Doğrulama (Tur 4):** `assembleDebug` + 136/136 test + lint (0 hata). Redmi (API 35): sekmeler ve feed'ler, TEWS bölümü 0,75× ile tamamlandı → günlük toplam 5:55 → 8:20 (+2:25, yavaşlatılmamış), tamamlanma sayfası; 6ME bölümü indirildi (6,5 MB) ve **uçak modunda** çaldı + metni göründü; satıra dokununca çalma; bildirim metni tutarlı. Çökme yok.
