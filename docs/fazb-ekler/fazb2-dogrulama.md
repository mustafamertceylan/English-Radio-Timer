# Faz B2 doğrulaması (Ajan 5 — Denetçi + Ajan 4 — Kullanışlılık)

Tarih: 2026-12-06 · Dal `tur3` @ `7d47e43` (WIP). Ortam: emülatör `emulator-5554` (AVD `research`, API 34, 1080×2400, hareketle gezinme, açık sistem modu). Kurulu APK: debug, `versionName 1.3.0` (sürüm henüz artırılmadı). Kod değiştirilmedi.
Ekran görüntüleri: `docs/fazb-ekler/fazb2-ekran/` (01–15).

**Ölçüm yöntemi**
- Sayfa durumu `dumpsys activity top` ile okundu (`playerSheet` üst kenarı: 0 = EXPANDED, 2164/2169 = COLLAPSED, 2400 = HIDDEN).
- Düğümler `uiautomator dump --compressed` + yeniden deneme ile okundu. Dump bazen 2–3 sn sürüyor. 4 sn'lik Geri al Snackbar'ı birkaç kez bu yüzden kaçtı. Geri al zamanlaması dump'sız yeniden denendi (V6-07).
- Servis durumu için `dumpsys media_session` ve `logcat -s RadioService` kullanıldı. Kredi `todayCard`/`doneToday` toplamından izlendi.
- **Kaydırarak kapatma:** `input swipe` ile kısa ve hızlı (≤150 ms) fırlatma sayfayı gizlemedi. 300 ms ve üstü kaydırma ile adım adım `input motionevent` sürüklemesi her seferinde gizledi (V6-06).

## Test tablosu

| # | Test | Sonuç | Kanıt |
|---|---|---|---|
| 1 | SEND bölüm listesinde satıra dokunma: çalar, EpisodeList'in sayfası açık gelir, PlayerActivity açılmaz (T1) | GEÇTİ | 01_podcast_acik.png; `topResumed=EpisodeListActivity`, sayfa üstü 0 |
| 2 | Metinde yavaş/hızlı aşağı ve yukarı kaydırma: sayfa kapanmaz, "Takip et" görünür (T3) | GEÇTİ | 4 kaydırmada da sayfa üstü 0; `podFollow` göründü |
| 3 | Başlık alanından (podHeader) aşağı sürükleme sayfayı kapatmaz | GEÇTİ | sayfa üstü 0 |
| 4 | Slider'da yatay ve çapraz sürükleme: konum değişir, sayfa sabit kalır (T5) | GEÇTİ | konum 104 sn → 291 sn → 26 sn |
| 5 | Hız "1× ▾" menüsü (4 seçenek) → 1,25× (T6) | GEÇTİ | media_session `speed=1.25`, düğme "1,25× ▾" |
| 6 | Dokun-atla + vurgu, "Takip et" (T7) | GEÇTİ | 68 sn → 86 sn, paragraf vurgusu (jump.png) |
| 7 | Uzun basma seçimi (Copy/Share/Select all/⋮), 1. geri seçimi kapatır, 2. geri küçültür (T8/T9) | GEÇTİ | sel.png; geri tuşundan sonra üst 0, ikinci geride 2164 |
| 8 | ⌄ ile küçültme, üst şeritten sürükleme, mini'ye dokunma ve mini'yi yukarı sürükleme ile açma (T4) | GEÇTİ | 2164 ⇄ 0 |
| 9 | ⟲10 / ⟳10, oynat/duraklat (T10) | GEÇTİ | 174→188→178→168 sn; "Duraklatıldı" |
| 10 | ☾ Uyku diyaloğu → 15 dk; düğmede "15 dk", mini'de "☾ 15 dk" | GEÇTİ | 02_mini_uyku.png |
| 11 | ⋮ podcast maddeleri: A+/A− (metin yüksekliği 10725→13070→10725 px), Metni gizle/göster (gizliyken A± menüden kalkıyor), Web'de aç (Chrome), Diziye git, Ayarlar, Oynatmayı kapat | GEÇTİ | 03_menu_podcast.png |
| 12 | ⋮ radyo maddeleri: Takvim, Ayarlar, Oynatmayı kapat | GEÇTİ | dump |
| 13 | ⋮ → Ayarlar → palet Okyanus → geri: Main yeniden açılır, sayfa açık ve podcast görünümünde (V5-77, T23) | GEÇTİ | 07_palet_sonrasi.png. Palet sonra Zümrüt'e döndürüldü, mod Sistem kaldı. |
| 14 | Tamamlanma, kredisiz (Slider sona yakın): sayfa bir kez açılır, "süre eklenmedi"; geri önce dialog'u kapatır (T11) | GEÇTİ | doneTitle "…süre eklenmedi. Baştan dinlersen +7 dk 46 sn eklenir" |
| 15 | Tamamlanma, kredili (TEWS 1,25×, sonuna kadar): kredi Snackbar'ı bir kez, tamamlanma başlığında "+X eklendi" (T12) | **KALDI** | Kredi verildi (6:34 → 8:49), ama başlık yalnız "Bölüm tamamlandı" (05_kredi.png). Snackbar bölüm bitmeden ~8 sn önce çıktı. V6-02 |
| 16 | Tekrar dinle → ikinci kredi (günde 2) (T13) | **KALDI** (metin) | Kredi verildi (8:49 → 11:04), ama durum satırı ve tamamlanma sayfası "Bu bölüm bugün 2 kez sayıldı; tekrar dinleme süreye eklenmez" diyor (06_ikinci_kredi_yanlis_metin.png). V6-03 |
| 17 | "Sonraki bölüm" sayfada kalır, yeni bölüm çalar, eski metin görünmez (T14) | GEÇTİ | next1.png (Wednesday 2nd, metin baştan) |
| 18 | Uyku zamanlayıcının bitişi (sayfa açıkken, podcast): oturum kapanır, bildirim kalmaz | GEÇTİ (ayrıca V6-04) | 08_uyku_bitti_acik_sayfa.png. Backlog #8 kalemi ilk kez denendi. |
| 19 | Kaydırarak kapatma (radyo, Main): Snackbar "Oynatma kapatıldı · Geri al"; Geri al → çalmaya devam eder, uyku (30 dk) korunur (T19) | GEÇTİ | log: playing→paused→playing; tam görünümde "30 dk" |
| 20 | Duraklatılmış oturumda kapat + Geri al → duraklatılmış kalır | GEÇTİ | mini "Duraklatıldı · …" |
| 21 | Geri al'sız bekleme (Main): boş "Son dinlenen" mini, COLLAPSED; session ve bildirim yok, Devam et bildirimi yok | GEÇTİ | 09_kapat_sonrasi_bos_mini.png; log "Ertelenmiş STOP süresi doldu"; media_session/notification sayısı 0 |
| 22 | Boştaki mini kaydırılamaz (T20) | GEÇTİ | sürüklemeden sonra üst 2169 |
| 23 | Açık sayfadan tam boy sürükleme ve hızlı fırlatma yalnız küçültür, asla gizlemez | GEÇTİ | üst 2169, Snackbar yok |
| 24 | ✕ Kapat ve ⋮ → Oynatmayı kapat, kaydırmayla aynı yolu izler (Snackbar + Geri al) | GEÇTİ | 10_kapat_dugmesi_snackbar.png; Geri al 0,8/1,0/1,5 sn'de çalıştı |
| 25 | Podcast'te kapat + Geri al: konum ve kapsam korunur (%5 → %5, konum sürüyor) | GEÇTİ | podProgressText aynı |
| 26 | Podcast'te kapat, Geri al'sız bekle, yeniden çal: kapsam korunur (T22) | GEÇTİ (ayrıca V6-05) | %15 → %15; 11_podcast_kapat_sonrasi_mini.png |
| 27 | EpisodeList'te radyo çalarken mini'ye dokunma: sayfa listede açılır (V5-80); 1. geri küçültür, 2. geri listeden çıkar | GEÇTİ | topResumed EpisodeList, playerFullRadio görünür |
| 28 | EpisodeList'te kaydırarak kapatma: Geri al ile geri gelir; Geri al'sız gizli kalır, Main'e dönünce boş mini (T21) | GEÇTİ | üst 2400; Main'de "Son dinlenen" |
| 29 | Uygulama arka plandayken podcast medya kartına dokunma → Main + açık sayfa + doğru bölüm (T17) | GEÇTİ | podEpisodeTitle "Friday 4th…" |
| 30 | Bölüm "Devam et" bildirimi (gerçek 10 dk bekleme): bölüm kaldığı yerden çalmalı (T18) | **KALDI** | Bildirim doğru (11:39:06, "Duraklatıldı · … Devam et", rc 14). Dokununca **BBC World Service (son istasyon) çaldı**, sayfa "Canlı radyo" açıldı. 15_devam_et_bolum_radyo_caliyor.png. V6-01 |
| 31 | Radyo ⇄ podcast geçişi: görünüm değişir, ikisi aynı anda görünmez (T24) | GEÇTİ | playerFullRadio GONE ⇄ podScroll GONE |
| 32 | Döndürme (podcast açık, duraklatılmış): sayfa açık, paragraf konumu korunur; "Takip et" seçiliyken döndürmede takip korunur (T15) | GEÇTİ (ayrıca V6-08) | 12_yatay_podcast.png, rot1 |
| 33 | Yatay düzen: tutamaç üst satırda, iki sütun, kontroller üstten; yatayda metin ve kontrol sütununda aşağı sürükleme sayfayı kapatmaz (V5-73/74) | GEÇTİ | 12_yatay_podcast.png |
| 34 | Font 1.3, dikey ve yatay: kontroller kesilmiyor, metin alanı 1170 / 561 px | GEÇTİ | 13_font13_dikey.png, 14_font13_yatay.png |
| 35 | `am kill` (oturum kapalı) → son uygulamalardan dönüş: çökme yok, boş mini COLLAPSED (T16) | GEÇTİ | Podcast sayfası açıkken süreç ölümü denenmedi; ön plan servisi süreci canlı tutuyor. |
| 36 | TalkBack: sayfa açılınca odak, "Oynatmayı kapat" eylemi (T25) | DENENMEDİ (kısmi) | TalkBack açıldı. İpucu şeridi TalkBack'e özgü metne geçti ("Eylemler menüsünden paragraftan dinleyebilirsin."). Odak düğümü adb'den okunamadı; "Oynatmayı kapat" eylemi yalnız kodla doğrulandı (`PlayerSheetController` `relabelDismissAction`/`updateMiniDismissAction`). TalkBack kapatıldı. |
| 37 | İndirilmiş bölüm uçak modunda (T27), V5-79 tekrarı (T28) | DENENMEDİ | Zaman önceliği. Uçak modu hiç açılmadı. |
| 38 | Sağlamlık: `logcat -b crash` boş, FATAL/ANR yok | TEMİZ | Açılışta sistemin "System UI isn't responding" uyarısı çıktı ("Wait" seçildi). Uygulamayla ilgisi yok. |

**Toplam:** 38 satır: 32 GEÇTİ (+ TEMİZ), 3 KALDI (#15, #16, #30), 2 DENENMEDİ (#36 kısmi, #37).

## Bulgular

| ID | Şiddet | Bulgu | Yeniden üretim | Olası neden (dosya:satır) | Öneri |
|---|---|---|---|---|---|
| V6-01 | **Yüksek** | Bölüm "Devam et" bildirimine dokununca bölüm yerine **son radyo istasyonu** çalıyor. Sayfa "Canlı radyo" açılıyor. S17'nin temel kabul ölçütü ("son istasyon çalmaz") karşılanmıyor. | Podcast çal → duraklat → uygulamayı arka plana al → 10 dk bekle ("Oturum kapatılıyor… Devam et bildirimi bırakılıyor") → bildirime dokun. | PendingIntent doğru (rc 14 kayıtlı, rc 13 yok; `RadioService.java:2287-2299`). Sorun UI tarafında: `PlaybackStateStore` alıcısı yalnız etkin gözlemci varken kayıtlı (`PlaybackStateStore.java:139-151`). Main arka plandayken servisin son "idle" yayını kaçıyor. Main öne gelince LiveData bayat "paused/bu bölüm" anlık görüntüsünü veriyor. `PodcastPlayerController.resolveAutoplay` (`isCurrent && paused` ⇒ `PlaybackCommands.toggle`) TOGGLE gönderiyor. Yeni başlayan, oturumu olmayan servis TOGGLE'ı son istasyonla yeniden hazırlıyor. | (a) Autoplay yolunda TOGGLE yerine her zaman kimlikli `PLAY_EPISODE` (servis aynı bölüm duraklatılmışsa devam ettirir) ya da kimlikli bir resume komutu gönderilmeli. (b) Store, onActive'de bayat anlık görüntüyü "taze değil" diye işaretlemeli; autoplay ilk **taze** yayını beklemeli. (c) İsteğe bağlı: servis, oturumsuz ve bölüm bağlamlı TOGGLE'da radyoya düşmemeli. Telefonda yeniden denenmeli. |
| V6-02 | Orta | Kredili tamamlanmada tamamlanma sayfasının başlığı "+X eklendi" yerine yalnız "Bölüm tamamlandı" (A5-97). | TEWS (2,5 dk) 1,25× ile sonuna kadar dinle → sayfa başlığı. | Servis krediyi ENDED'dan önce veriyor: kapsam ≥%90 ve son 30 sn (`RadioService.evaluateCompletion` `:2874`, `ended=false`). Bu yüzden yeni `last_credit_id` durum hâlâ PLAYING iken geliyor. `PodcastPlayerController.java:653-655` COMPLETED dışındaki her yayında `creditIdAtStart = creditId` atıyor, yani yeni kimlik "başlangıç" sayılıyor. Tamamlanınca `sessionCreditMs` 0 kalıyor. | `creditIdAtStart` yalnız oturum başında (setEpisode/ilk yayın/yeni sessionStart) alınmalı ya da kimlik `episodeId@` ile başlayıp başlangıçtakinden farklıysa durumdan bağımsız `sessionCreditMs` yazılmalı. Birim testi eklenmeli. |
| V6-03 | Orta | Günün **ikinci** kredisi verildiği anda durum satırı ve tamamlanma sayfası "Bu bölüm bugün 2 kez sayıldı; tekrar dinleme süreye eklenmez" diyor. Toplam gerçekte arttı (8:49 → 11:04). Kullanıcıya yanlış bilgi veriliyor. | TEWS'i bugün bir kez tamamla → Tekrar dinle → sonuna kadar dinle. | `RadioService.creditBlocked()` (`:3005-3008`) yalnız `creditsToday()`'e bakıyor. Kredi bu oturumda verildiyse de (sessionEvaluated) "limit" yayınlıyor. UI `creditLine`/`showDoneSheet` creditBlocked'u öncelikli gösteriyor (`PodcastPlayerController.java:921-922`, `:1395`). Muhtemelen Tur 4'ten beri var, B2'de görünür oldu. | `creditBlocked()`: `sessionEvaluated` ise (oturum zaten değerlendirildiyse) NONE dönmeli. UI'da `sessionCreditMs > 0` her zaman önce gelmeli (V6-02 ile birlikte). |
| V6-04 | Düşük (A4-106 ile ilişkili) | Uyku zamanlayıcı podcast'i bitirince sayfa EXPANDED kalıyor ve içerik **radyo boşta** görünümüne geçiyor ("Son dinlenen · LBC News"). Kullanıcı az önce podcast dinliyordu. Ayrıca önceki bölümde kurulan uyku, "Sonraki bölüm" ve yeni bölümlere taşınıyor. | Podcast'te ☾ 15 dk → bekle (sayfa açık). | `PlayerSheetController.bind` `:888-897`: bölüm idle olunca radyo dalı. S22 backlog'u ("son ortam") ile aynı kök. | Backlog'da kalabilir. Uyku bitince sayfanın küçültülmesi değerlendirilmeli. |
| V6-05 | Düşük | Bugün kartı, oturum kapandıktan sonra da "Bitince +21 dk 50 sn eklenecek" yazıyor (kapatma/uyku sonrası; boşta). Main'deki boş mini podcast'i gösteriyor ("Dinlemeye başlamak için dokun · 1,25×"). Bu, S19'daki "Son dinlenen" metninden farklı ama kullanışlı (dokununca bölüm kaldığı yerden çalıyor, kapsam korunuyor). | Podcast çal → kaydırarak kapat → bekle. | `MainActivity.showEpisodeCredit` `:785-803`: idle yayında da `pending_credit_ms > 0` ise satır yazılıyor. | Kredi satırı yalnız etkin oturumda gösterilmeli. Boş mini davranışı S19 metnine işlenmeli (PM kararı). |
| V6-06 | Düşük (emülatörde doğrulanamadı) | Daraltılmış mini'de **kısa ve hızlı fırlatma** (`input swipe`, 60–150 ms, 165–210 px) sayfayı gizlemiyor. Yavaş kaydırma (≥300 ms) ve sürükleme gizliyor. Gerçek parmakla hızlı aşağı fırlatma kapatmayabilir. Açık sayfada 80 ms'lik fırlatma da küçültmedi. | Çalarken mini'de `input swipe 540 2190 540 2399 60`. | BottomSheetBehavior gizleme kararı konum + hız×0,1 eşiğine bakıyor. Mini ekranın altında olduğu için kısa yolda dokunma eşiği (slop) sonrası yer değiştirme az kalıyor olabilir. Kesin değil. | Telefonda gerçek fırlatmayla denenmeli. Gerekirse `setHideFriction` artırılmalı ya da `onStopNestedScroll`/hız eşiği özelleştirilmeli. |
| V6-07 | Bilgi | Geri al Snackbar'ı 4 sn ve çapasız. Dokunuş 0,8–1,5 sn içinde her seferinde çalıştı. Dump gecikmesiyle (>4 sn) kaçırılan denemeler test aracı kaynaklı. Servis süresi 5 sn olduğu için sınır güvenli. | — | `PlayerSheetController.java:788-801` | TalkBack açıkken Material'ın önerilen zaman aşımı uygulanıyor mu, telefonda kontrol edilmeli (A4-115). |
| V6-08 | Bilgi | Bildirimden açılışta ve font/yön geri dönüşünde metin kimi zaman en üste kayıyor, takip bırakılmış ("Takip et" görünür) geliyor. Seçili takip, tek döndürmede korunuyor. | Bildirimden sayfayı aç (duraklatılmış) → "Takip et" görünüyor. Font 1.3 → 1.0 + döndürme sonrası metin başta. | Yapılandırma değişiminde `restoreGuard`/SavedState sırası (font değişimi etkinliği yeniden oluşturuyor). Kesin neden belirlenmedi. | Telefonda gözlenmeli. Düşük öncelik. |
| V6-09 | Bilgi (Ajan 4) | Açık sayfanın üstünde tutamaç satırı (126 px) ile başlık satırı (126 px) ayrı. Dikeyde metin alanına ~1050 px kalıyor (ekranın ~%44'ü). | 01_podcast_acik.png | `view_player_full*.xml` üst şerit | B3/cila: tutamaç başlık satırına bindirilerek ~120 px kazanılabilir. |

## Ajan 4 — kullanışlılık notları
- Hız tek düğme (1× ▾) ve ☾ kontrol satırında iyi oturuyor. Metin alanı belirgin biçimde büyüdü. Yazı boyutu ⋮'de iki madde olarak anlaşılır. Metin gizliyken A± maddelerinin kalkması doğru.
- Kaydırarak kapatma + Geri al akıcı: uyku, duraklatılmış durum ve kapsam geri geliyor. Kapatma sonrası Main'deki boş mini'nin podcast'i göstermesi, "Son dinlenen" radyodan daha yararlı (V6-05).
- En önemli kullanıcı sorunları: V6-01 (Devam et yanlış içerik çalıyor) ve kredi metinleri (V6-02/03). Özellikle V6-03, "süreye eklenmez" diyerek motivasyonu düşürüyor.

## Sonuç
Faz B2'nin sayfa mekaniği emülatörde sağlam: sürükleme kapısı, metin ve Slider ile çakışmama, seçim + geri, ⋮ menüleri, V5-77, V5-80, kaydırarak kapatma + Geri al (Main ve EpisodeList, çalan ve duraklatılmış), döndürme, yatay düzen ve font 1.3 beklendiği gibi çalışıyor. Çökme ve ANR yok. Kabul için **V6-01 (Yüksek)** düzeltilmeli. Bölüm Devam et bildirimi bugün son istasyonu çalıyor; kök neden bayat LiveData anlık görüntüsü üzerine gönderilen TOGGLE. V6-02 ve V6-03 (kredi metinleri, Orta) aynı kısa düzeltme turunda kapatılabilir ve birim testlenebilir. V6-04…06 backlog'a ya da telefon testine bırakılabilir. Öneri: kısa düzeltme turu (V6-01…03) → T18 ve T12/T13 yeniden denemesi → `v1.4.0`. TalkBack (T25), uçak modu (T27) ve V5-79 telefon turunda denenmeli.

Test sonu durumu: font 1.0, TalkBack kapalı, uçak modu hiç açılmadı (kapalı), otomatik döndürme açık, palet Zümrüt / mod Sistem, oynatma durduruldu (media_session ve bildirim yok), `svc power stayon false`.

## B2-b yeniden doğrulama

Tarih: 2026-12-06 · Dal `tur3` @ `5ae402a` (V6-01…05 düzeltmeleri), debug APK `emulator-5554`'e kurulu. Kod değiştirilmedi.
Test sırasında kullanıcının telefonu (Redmi) USB'ye bağlandı. Bundan sonraki bütün adb komutları `-s emulator-5554` ile emülatöre sabitlendi; telefona komut gönderilmedi. (Not: başka bir oturum ortak `scratchpad/h.sh`'yi telefon için yeniden yazmıştı. O sırada yalnız salt okunur bir `dumpsys`/dump telefona gitti; dokunma ya da durum değiştiren bir komut gitmedi. Sonraki adımlarda ayrı bir yardımcı, `scratchpad/v6emu/e.sh`, kullanıldı.)
Yeni ekran görüntüleri: 16–21.

| # | Test | Sonuç | Kanıt |
|---|---|---|---|
| R1 | **V6-01** Bölüm "Devam et" bildirimi (gerçek 10 dk bekleme, Main arka planda) → doğru bölüm kaldığı yerden çalar | **GEÇTİ** | 15:04 duraklatıldı (2:50) → "Oturum kapatılıyor… Devam et bildirimi" → dokunuş (`START flg=0x24000000 … (has extras)`) → Main + açık sayfa "Podcast", Friday 4th, idle→connecting→playing, konum 2:54. Son istasyon çalmadı. 21_b2b_devam_et_bolum.png. (İlk denemede dokunuş, aynı anda gelen "Tebrikler!" kutlama bildirimine gitti: başlatıcı intent'i açıldı, iki bildirim de kalktı. Test yeniden yapıldı.) |
| R2 | **V6-02** Kredili tamamlanma (SEND Friday 27th Nov, 1,25×, baştan sona, ≥%90): başlık "+X eklendi", kredi Snackbar'ı tek kez | **GEÇTİ** | 15:00:50 Snackbar "Bölüm tamamlandı! +7 dk 17 sn günlük toplamına eklendi ✓" (tek kez görüldü). 15:01:15 doneTitle aynı metin, doneToday "34 dk 57 sn". 16_b2b_kredi_baslik.png |
| R3 | **V6-03** Günün 2. kredisi (SEND Thursday 3rd, bugün 2. kez tamamlandı): "2 kez sayıldı" yazmamalı | **GEÇTİ** | Kredi anında durum satırı yalnız "Çalıyor". Tamamlanma başlığı "Bölüm tamamlandı! +6 dk 34 sn günlük toplamına eklendi ✓", toplam 41:32. 17_b2b_ikinci_kredi.png. 3. dinlemede "2 kez sayıldı" metninin görünmesi zaman yüzünden **denenmedi**. |
| R4 | **V6-04** Podcast çalarken uyku biter, sayfa açık: (a) podcast görünümü korunur, (b) ▶ kaldığı yerden başlatır | **(a) GEÇTİ / (b) KALDI** | (a) Uyku 15 dk (UI'da 1 dk seçeneği yok), Easy English 0,75×. Uyku bitince (`Uyku zamanlayıcı bitti`, paused→idle) sayfa "Podcast", bölüm başlığı, %85, konum 19:49, ▶ "Oynat" (18_b2b_uyku_bitti_podcast.png). (b) ▶'ye dokununca **NPR News (son istasyon) çaldı**, sayfa "Canlı radyo" oldu (19_b2b_uyku_sonrasi_oynat_radyo.png). V6-10 |
| R5 | **V6-05** Oturum kapanınca Bugün kartında "Bitince +X eklenecek" kalmaz | **GEÇTİ** | ⋮ → Oynatmayı kapat, 7 sn sonra todayCard "Bugün 44 dk / 30 dk. Hedefe ulaşıldı!. 1 gün seri". 20_b2b_bugun_karti_kapat_sonrasi.png. Bkz. V6-11 (noktalama). |
| R6 | Regresyon: listeden bölüme dokun → çalar + sayfa açık. Aynı çalan bölüme tekrar dokun → duraklamaz | GEÇTİ | topResumed EpisodeList, üst 0. İkinci dokunuşta PLAYING ve sayfa açık kaldı. |
| R7 | Regresyon: kaydırarak kapat + Geri al (podcast) | GEÇTİ | üst 2400 → Geri al → 2164. Log playing→paused→playing, mini "Çalıyor · 0,75×" |
| R8 | Regresyon: logcat crash / FATAL / ANR | TEMİZ | crash tamponu 0 satır, FATAL/ANR 0 |

**Yeni bulgular**

| ID | Şiddet | Bulgu | Yeniden üretim | Olası neden (dosya:satır) | Öneri |
|---|---|---|---|---|---|
| V6-10 | **Yüksek** | Uyku bittikten (ya da oturum başka nedenle idle olduktan) sonra açık podcast sayfasında ▶'ye basınca bölüm yerine **son radyo istasyonu** çalıyor. V6-04 düzeltmesi görünümü koruyor ama düğme yanlış komut gönderiyor. Kök neden V6-01 ile aynı sınıf. | Podcast çal → ☾ 15 dk → sayfa açıkken bekle → ▶. | `PodcastPlayerController.onPlayClicked` (`:725-731`) yalnız `isCurrent`'e bakıyor. idle yayını hâlâ bu bölümün kimliğini taşıdığı için `isCurrent=true` ⇒ `PlaybackCommands.toggle`. Oturumsuz servis TOGGLE'ı son istasyonla çalıyor. | `if (isSessionAlive()) toggle(); else startEpisodeAt(-1L);` (`isSessionAlive` `:719-721` zaten var). Aynı denetim mini'nin ▶'sinde ve bölüm bağlamlı her TOGGLE çağrısında yapılmalı. İsteğe bağlı: servis, oturumsuz TOGGLE'da son ortam bölümse radyoya düşmemeli. |
| V6-11 | Düşük | Bugün kartının erişilebilirlik açıklamasında çift noktalama: "Hedefe ulaşıldı!. 1 gün seri". | Hedef tuttuktan sonra kartın content-desc'i. | `MainActivity.updateTodayDescription` birleştirmesi, metin zaten "!" ile bitiyor. | Birleştirmede son karakter noktalama ise "." eklenmemeli. |
| V6-12 | Bilgi | Kutlama bildirimi (hedefe ulaşma) sesi kısa odak kaybı oluşturdu: podcast durumu bir an "Başka bir uygulama sesi kullanıyor" (`interrupted`) oldu, sonra devam etti. Backlog #8'deki "interrupted canlı denenmedi" kalemi ilk kez gözlendi. | 30 dk hedef bir podcast kredisiyle geçildiğinde. | Beklenen davranış. | — |

**B2-b sonucu:** V6-01, V6-02, V6-03 ve V6-05 kapandı; V6-04'ün görünüm kısmı da kapandı. Kalan: **V6-10 (Yüksek)**. Uyku/idle sonrası podcast sayfasındaki ▶ son istasyonu çalıyor; tek satırlık bir düzeltme (`onPlayClicked` → `isSessionAlive()`). Düzeltildikten sonra R4(b) yeniden denenmeli (15 dk uyku ya da ⋮ → Oynatmayı kapat sonrası açık sayfa yoksa 10 dk Devam et yolu), sonra `v1.4.0`.

Test sonu durumu: oynatma durduruldu (media_session ve bildirim 0), hız 1×'e geri alındı, font 1.0, TalkBack kapalı, uçak modu kapalı, palet Zümrüt / mod Sistem, `svc power stayon false` (yalnız emülatörde).

### V6-10 yeniden (2026-12-06, yeni debug APK, yalnız `-s emulator-5554`)
| # | Test | Sonuç | Kanıt |
|---|---|---|---|
| R4b | Podcast sayfası açıkken (Main önde) oturumu duraklat ve 10 dk bekle. Servis 15:30:00'da kapandı (paused→idle). Podcast görünümü korundu (Friday 4th, 3:51, "Oynat"). ▶'ye basınca aynı bölüm kaldığı yerden çalmalı. | **GEÇTİ** | 22_v610_idle_podcast.png. ▶ → idle→connecting→playing, media_session "Friday 4th…", konum 3:51 → 3:59, sayfa "Podcast" kaldı (23_v610_oynat_bolum.png). İstasyon çalmadı. |
| R4c | Boştaki mini ▶ (⋮ → Oynatmayı kapat sonrası) | GEÇTİ (tutarlı) | Mini boşta "NPR News · Son dinlenen" gösteriyor. ▶ NPR'ı çaldı. Mini radyoyu gösterdiği için radyo çalması tutarlı. |
| R8 | logcat crash / FATAL / ANR | TEMİZ | 0 / 0 |

V6-10 kapandı. Faz B2 emülatör doğrulamasında açık Yüksek bulgu kalmadı. Test sonu: oynatma durduruldu, `stayon false`.

### V6-20 yeniden (2026-12-06, `929c79b` kodlu debug APK, yalnız `-s emulator-5554`)
| # | Test | Sonuç | Kanıt |
|---|---|---|---|
| V20-1 | Podcast (SEND Friday 4th) duraklatıldı, sayfa küçük, Main önde, 10 dk beklendi. Servis 15:49:02'de kapandı (paused→idle). Mini ne gösteriyor? | Bölümü gösteriyor | Başlık "Friday 4th December 2026…", alt yazı "Son dinlenen · çalmak için dokun", ▶ "Oynat". Erişilebilirlik metni "Son dinlenen: Friday 4th…. Çalmak için dokun" ("Şimdi çalıyor" yok → V6-21 GEÇTİ). 24_v620_bos_mini_bolum.png |
| V20-2 | Boştaki bölüm mini'sinde ▶ → aynı bölüm kaldığı yerden çalmalı | **GEÇTİ** | idle→connecting→playing, media_session "Friday 4th…", konum 4:35 (275,8 sn → 275,8 sn). İstasyon çalmadı. |
| V20-3 | Regresyon: radyo (NPR) çal → mini ▶ ile duraklat/devam | GEÇTİ | log idle→connecting→playing→paused→playing |
| V20-4 | Regresyon V6-10: açık sayfada oturum idle (10 dk, 15:59:51) → ▶ aynı bölümü kaldığı yerden çalar | GEÇTİ | 288,4 sn → 288,5 sn, PLAYING, sayfa açık |
| V20-5 | logcat crash / FATAL / ANR | TEMİZ | 0 / 0 |

Not: radyo çalarken `uiautomator dump` "could not get idle state" verip asılı kalabiliyor (V5-76). Bu turda bazı dokunuşlar bilinen koordinatlarla yapıldı. V6-20 ve V6-21 kapandı. Test sonu: oynatma durduruldu (session/bildirim 0), `stayon false`.
