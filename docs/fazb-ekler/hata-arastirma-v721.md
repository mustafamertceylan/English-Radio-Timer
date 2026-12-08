# V7-21 kök neden araştırması (2026-12-08)

Rol: Backend/Denetçi, yalnız araştırma (kod değişmedi). Kapsam: `docs/fazb-ekler/fazb3-cihaz-dogrulama.md` V7-21, `docs/fazb-kararlar.md` §B3-c D2.

## 0. Sonuç (kısa)
- **Kök neden bulundu ve emülatörde yeniden üretildi (güven: yüksek).** Etken bir megaphone/DAI ya da Media3 hatası değil, **kaydırıcının dokunma geometrisi.** Material `Slider`'ın görünümü, çizilen izin iki yanında boşluk (track side padding) bırakıyor. İzin görünen sağ ucunun sağına (ama görünümün içine) yapılan dokunuş `valueTo` değerine sıkıştırılıyor. `valueTo` bölüm süresi olduğu için servise `seek_to_ms ≥ süre` gidiyor, `seekEpisode` bunu tam süreye kırpıyor (`RadioService.java:2804-2805`). ExoPlayer son kareye atlıyor ve hemen `STATE_ENDED`'e geçiyor.
- Belirtinin imzası birebir aynı: `playing → buffering → playing → completed`, konum **1 310 683 ms**, tamamlanma sayfasında "Bölümün çoğu atlandı; süre eklenmedi".
- **B3-c'de eklenen koruma (D2, `handlePrematureEnd`/`isPrematureEnd`) bu nedeni yakalamıyor.** Hedef = süre olduğundan kalan 0 sn ≤ 10 sn çıkıyor ve ENDED "erken" sayılmıyor. Koruma, kanıtlanmamış bir DAI varsayımına karşı yazılmış.
- Megaphone DAI gerçek ve her atlamada istek yeniden yapılıyor. Ama bugün reklam doldurulmuyor, baytlar her istekte aynı. Ayrıca DAI uyumsuzluğu bu imzayı (15 ms içinde, konum = süre) üretemez (bkz. §3).

## 1. Yeniden üretim (emülatör API 34, debug 1.5.1; telefona dokunulmadı)
Bölüm: Christmas, `show_id=easy`, `episode_id=efd92514-a350-4c5f-a9d0-88bd49b70d05`, `https://traffic.megaphone.fm/APO2317144579.mp3`. Komutlar `adb root` ile `am start-foreground-service … SEEK` ve sayfa açıkken `input tap` ile verildi.

| Deneme | Sonuç (`RadioService: State` günlüğü + `dumpsys media_session`) |
|---|---|
| SEEK `seek_to_ms=1286000` | `playing→buffering` 16:35:58.995 → `playing` 16:36:00.067 (ağ ~1,1 sn), normal çalıyor (1 286 008 ms) |
| SEEK `seek_to_ms=1320000` (≥ süre) | `playing→buffering` 07.054 → `playing` 07.140 → **`completed` 07.201**, konum **1 310 680**, "Bölümün çoğu atlandı" diyaloğu |
| Kaydırıcıya dokunma x=860 (görünen iz ≈185…895 px, 1080 px ekran) | `buffering` → `playing`, konum 1 281 332: normal |
| Kaydırıcıya dokunma **x=910** (iz ucunun 15 px sağı, görünümün içi) | `playing→buffering` 56.142 → `playing` 56.872 → **`completed` 56.978**, konum **1 310 683**: **V7-21** |

Bu imzada ağ gecikmesi yalnız son kare (birkaç yüz bayt) için. Telefondaki "15 ms" büyük olasılıkla son iki geçiş arasındaki süre. "1286 sn / ~1250 sn hedefleri" servis günlüğünden değil, dokunma koordinatından tahmin edilmiş olmalı: servis SEEK hedefini günlüğe yazmıyor. Testteki "~%95" dokunuşu, görünüm genişliğinin %95'i olarak alınınca izin dışına düşüyor.

Bugünkü yeniden denemeler neden geçti: dokunuşlar izin içine (1278 sn ≈ %97,5) düştü.

## 2. Kod yolu (dosya:satır)
- `res/layout/view_player_podcast.xml:343-353`: `Slider` `layout_width=0dp, weight=1`. İz, görünümün iki yanında `trackSidePadding` kadar içeride (≈ hale yarıçapı) çiziliyor. Bu bölgedeki dokunuş uç değere sıkıştırılıyor (Material'in standart davranışı).
- `PodcastPlayerController.java:787-805`: `onStopTrackingTouch` → `seekTo(slider.getValue()*1000)`. Değer `valueTo` (= süre) olabiliyor, kırpma yok. `:765-770` mutlak `SEEK seek_to_ms` gönderiyor.
- `RadioService.java:2802-2806`: `target = min(target, durationMs())` ⇒ hedef tam süre. `exoPlayer.seekTo(dur)` → `ProgressiveMediaPeriod`/`ConstantBitrateSeekMap.getSeekPoints` son kareyi (`dataSize - frameSize`) veriyor → bir iki örnek → ENDED.
- `RadioService.java:1557-1561` + `:2903-2925` + `EpisodeProgressMath.java:144-150`: `isPrematureEnd(target=dur, …)` → `remaining = 0 ≤ PREMATURE_MIN_REMAINING_MS` → `false` ⇒ COMPLETED. Koruma bu durumda doğru biçimde susuyor: kullanıcı sona atladı.
- `AppForwardingPlayer.java:232-238`: medya kartından gelen `seekTo` da aynı yoldan geçiyor. HyperOS kartında çubuğu sona çekmek de aynı sonucu verir.

## 3. Megaphone DAI incelemesi (curl, 2026-12-08 ~16:30 UTC; dosyalar `…/scratchpad/arastirma-v721/dl/`)
- `traffic.megaphone.fm` → 302 → `dcs-cached.megaphone.fm/…?key&request_event_id&session_id&timetoken`. Her istekte yeni `request_event_id` geliyor.
  - Servisin UA'sıyla `session_id` sabit (`f7c4edcb…`; IP+UA'dan türüyor gibi). Tarayıcı, curl, Spotify ve AppleCoreMedia UA'larında `session_id = request_event_id`, yani her istek ayrı oturum.
  - `timetoken` ≈ şimdi + 1 sa 51 dk: yönlendirilen URL'nin süresi doluyor.
- 206 yanıtında `x-megaphone-payload-2`: ön (bayt 22 769), orta (3 287 030; 2 yuva) ve son (20 977 570; 5 yuva) reklam noktaları. Bugün hiçbiri doldurulmamış (`###`). Feed'deki 11 megaphone bölümünün hepsinde aynı yapı var, hiçbirinde reklam yok.
- Tutarlılık:
  - Servis UA'sı ve tarayıcı UA'sı ile indirilen iki tam dosya aynı (SHA-1 `50b02297…`, 20 993 453 bayt).
  - `-r 20000000-` isteği, tam dosyanın kuyruğuyla bayt bayt aynı.
  - 0-0 istekleri her UA'da `Content-Range …/20993453` döndürdü.
  - Yanıtlarda **ETag yok**, `Cache-Control: no-store`.
- Dosya taraması (`…/scratchpad/v721scripts/walk.py`): ID3 22 769 bayt, 50 174 kare, hepsi 128 kbps / 44,1 kHz / joint stereo. Boşluk ya da çöp yok, kuyrukta fazla bayt yok. Süre 1 310,67 sn.
- Sınır dışı Range: `-r 21000000-` ve `-r 20993453-` → **416, `Content-Range` başlığı yok, gövde 0**. `DefaultHttpDataSource` (1.9.4 `open()`) bunu `InvalidResponseCodeException(416, READ_POSITION_OUT_OF_RANGE)` olarak fırlatıyor; `DefaultLoadErrorHandlingPolicy` yeniden denemiyor ⇒ **hata** durumu. ENDED olmaz.
- Feed `length=21197497` ile sunulan 20 993 453 arasındaki fark (204 044 bayt) bütün bölümlerde benzer (+150…250 KB). Feed, yüklenen ana dosyanın boyutunu veriyor; megaphone yeniden etiketleyip sunuyor. Uygulama feed uzunluğunu kullanmadığı için etkisi yok.
- **DAI neden V7-21'i açıklamaz:** reklam doldurulsa bile, ilk istek (A) ile atlama isteği (B) farklı birleştirilmiş dosya döndürürse şunlar olur:
  - B uzunsa: içerik kayar (yanlış yer çalınır, metin senkronu kayar), oynatma ~60 sn sürer.
  - B, hedef ofsetten kısaysa: 416 → hata.
  - B'nin sonu hedefe yakınsa: birkaç kare çalar, sonra ExoPlayer **konum süreye ulaşana kadar** (gerçek zamanla, sessizce) bekler. `ExoPlayerImplInternal.doSomeWork`: `finishedRendering` için `playingPeriodDurationUs <= positionUs` şartı var.

  Hiçbiri "15 ms içinde, konum = 1310,7" vermez. DAI uyumsuzluğu ayrı bir risk olarak kalıyor (K15).

## 4. Media3 1.9.4 davranışı (kaynak: androidx/media `1.9.4` etiketi, `…/scratchpad/arastirma-v721/src/`)
- `Mp3Extractor.computeSeeker` (484-506): Xing/VBRI/MLLT yoksa bayraktan bağımsız olarak `ConstantBitrateSeeker` (ilk karenin bit hızı + ilk yanıtın `Content-Length`'i) kullanılıyor. `FLAG_ENABLE_CONSTANT_BITRATE_SEEKING` yalnız bulunan seeker atlanamıyorsa devreye giriyor. Bu dosyada etkisiz.
  - `FLAG_ENABLE_INDEX_SEEKING` yalnız seeker atlanamıyorsa uygulanıyor, burada etkisiz. Zorlansa bile atlamada dosyayı baştan okumayı gerektirir.
  - Sonuç: K15'teki bayrak önerisi V7-21'i çözmez.
- Süre = `(Content-Length − ilk kare konumu) × 8 / bitrate` (`ConstantBitrateSeekMap:116-117`). Bugünkü dosyada tam doğru (1 310,67 sn).
- `ProgressiveMediaPeriod.ExtractingLoadable.load` (1145-1205): her atlama yeni bir loadable açıyor, `buildDataSpec` **orijinal URI** ile kuruluyor (1240). `DefaultHttpDataSource.makeConnection` yönlendirmeyi her açılışta yeniden izliyor. Yani her atlama yeni bir megaphone kararı (yeni `request_event_id`). `If-Range`/ETag yalnız aynı loadable içinde kullanılıyor, megaphone ETag göndermediği için zaten etkisiz.
- `Mp3Extractor.synchronize` (389-461): atlamadan sonra 128 KB içinde 4 geçerli kare bulunamazsa `maybeUpdateCbrDurationToLastSample()` + EOF. Örnek okunduysa süre o noktaya kısalır ve anında ENDED olur. Bu, bozuk veya farklı birleştirilmiş bir dosyada teorik olarak mümkün; bugünkü dosyada çöp yok. Böyle bir durumda `durationMs()` kısalan player süresini döndüreceği için D2 koruması **da** tetiklenmez (aşağıda Z3).

## 5. D2 korumasının (`handlePrematureEnd`) değerlendirmesi
| # | Bulgu | Etki |
|---|---|---|
| Z1 | Gerçek nedeni (hedef = süre) yakalamıyor, yakalamamalı da. | V7-21 açık kalıyor. |
| Z2 | "Atlamadan beri geçen süre" **duvar saati** (`SystemClock.elapsedRealtime`). Duraklatılmışken atlanır, beklenir, sonra ▶ basılırsa beklenen süre de çalınmış sayılır ve koruma devre dışı kalır. | Kaçırma (yanlış negatif). |
| Z3 | `durationMs()` player süresini kullanıyor. Süre ENDED anında kısalırsa (§4 son madde) `remaining` küçülür ve koruma çalışmaz. | Kaçırma. |
| Z4 | `prematureRetried` yalnız `seekEpisode`'da sıfırlanıyor (`RadioService.java:2816`). Yeni bölüm, `PLAY_EPISODE` ya da RESTART'ta sıfırlanmıyor. Önceki bölümde bir kez tetiklendiyse yeni bölümde yeniden denemeden doğrudan "hedefte duraklat"a gider. | Küçük. |
| Z5 | Yanlış pozitif riski: gerçek dosyası tahmini süreden kısa olan bölümler (Xing'siz VBR, sonunda büyük etiket/kapak olan dosyalar). Kullanıcı "sona" yakın atlarsa gerçek bitiş erken sayılır: bir kez yeniden hazırlanır, sonra hedefte duraklatılır. Kullanıcı bölümü atlamayla bitiremez (her ▶ aynı döngü değil, Z2 yüzünden sonunda biter). Bugünkü katalogda ölçülmedi. | Düşük–orta. |
| Z6 | Sonsuz döngü yok: `prematureFixPending` yeniden girişi kesiyor, ikinci seferde duraklatıyor. Duraklatma yolunda `prepareEpisodeAt` önce `playWhenReady=true` yapıp sonra kapatıyor: kısa "bağlanıyor" titremesi ve gereksiz ses odağı isteği. Hız (`speed`) hesaba katılıyor, doğru. | Kozmetik. |
| Z7 | `handler.post` beklerken `playerState` eski değerde (`playing`) kalıyor, Exo ise ENDED'de. Tick araya girerse `onEpisodeTick` ENDED konumuyla (süre) kapsam ekleyebilir. Tracker atlamayı büyük olasılıkla reddeder, ama ölçülmedi. | Düşük. |

## 6. Düzeltme seçenekleri (sıralı; mimari korunur)
1. **F1 — Kaydırıcıdan gelen hedefi sondan pay bırakarak kırp (UI, önerilen).**
   - Yer: `PodcastPlayerController` `onStopTrackingTouch` ve klavye yolu (`onChange` + `!userSeeking`).
   - Kural: `ms = min(ms, dur − SLIDER_END_MARGIN_MS)`, öneri 5 sn; yalnız `dur > 2×pay` ise.
   - Kural saf yardımcıya alınabilir: `EpisodeProgressMath.clampSeekForSlider(ms, dur)`, birim testli.
   - Risk: düşük. Kullanıcı kaydırıcıyla tam sona gidemez; son 5 sn'yi dinler, bölüm normal biter (kredi kuralları değişmez).
2. **F2 — Aynı payı serviste de uygula (savunma).**
   - Yer: `seekEpisode`, `RadioService.java:2804-2805`. Kural: mutlak hedef `≥ dur − pay` ise `dur − pay`'e indir. Medya kartı (`AppForwardingPlayer.seekTo`) ve olası başka istemcileri de kapsar.
   - ⟳10 sona yakınken ENDED yerine son 5 sn'yi çalar. Bu kabul edilebilir, istenmezse yalnız `seek_to_ms` (mutlak) için uygulanır.
   - Risk: düşük. "Tekrar dinle"/`seek_to_ms=0` etkilenmez.
3. **F3 — Görsel ipucu (isteğe bağlı).** Kaydırıcıda `trackSidePadding`'i küçültmek ya da yanlardaki zaman metinlerine dokunmayı yönlendirmek. Material davranışıyla oynamak gerekir, F1 yeterli. Risk: düzen/erişilebilirlik regresyonu.
4. **F4 — D2 korumasını sadeleştir ya da düzelt.**
   - Önerim: koru ama düzelt.
     - "Geçen süre" yerine "atlamadan beri ilerleyen oynatma" kullanılsın (tick'lerde `STATE_PLAYING` süresi toplanır; duraklatma sayılmaz) (Z2).
     - Süre olarak `max(prepare anındaki player süresi, feed süresi)` kullanılsın (Z3).
     - `prematureRetried` `prepareEpisodeAt`/yeni bölümde de sıfırlansın, ama koruma kendi yeniden hazırlamasında sıfırlanmasın (Z4).
     - Duraklatma yolu `playWhenReady=false` ile hazırlansın (Z6).
   - Alternatif: V7-21'in gerçek nedeni F1/F2 ile kapandığı için korumayı tamamen kaldırmak (karmaşıklık ve Z5 riski gider). Bu karar PM'nin.
   - Risk: orta (durum makinesine dokunuyor). Mevcut testler güncellenmeli.
5. **F5 — DAI tutarlılığı (K15, ayrı kalem, V7-21 için gerekli değil).** Atlamalarda farklı birleştirilmiş dosya riskine karşı iki yol var:
   - (a) `ResolvingDataSource` ile ilk yönlendirmenin son URL'si (`dcs-cached…`) oturum boyunca sabitlenir. 403/404/416 (ör. `timetoken` ~2 sa'te doluyor) gelirse orijinal URL'ye bir kez dönülür.
   - (b) Atlama yanıtının `x-megaphone-payload-2`/`Content-Range` toplamı ilk yanıtla karşılaştırılır; fark varsa yeniden hazırlanır.

   Risk: (a) orta. Süresi dolan token, CDN değişimi ve indirilmiş dosyalar için ayrı yol gerekir. Megaphone'un dinlenme ölçümü (reklam gösterimi) etkilenebilir. Bugün reklam doldurulmadığı için kazanç teorik.
6. **Mp3 bayrakları (`FLAG_ENABLE_INDEX_SEEKING` / `CONSTANT_BITRATE_SEEKING_ALWAYS`): önerilmez.** Bu dosyada etkisiz (§4). `INDEX_SEEKING` zorlansa ileri atlamalarda dosyanın tamamını indirmeyi gerektirir.

**Öneri:** F1 + F2 (küçük, saf kural + birim testi), ardından cihazda kaydırıcının sağ ucuna (izin dışına) dokunma testi. F4 PM kararına, F5 K15 backlog'una.

## 7. Teşhis için önerilen günlük (düzeltmeden bağımsız)
`seekEpisode` girişinde ham hedef / kırpılmış hedef / `getDuration()` ve ENDED anında `getCurrentPosition()` / `getDuration()` / `getBufferedPosition()` tek satır `Log.d`. Böylece cihaz raporlarında "hedef" tahmin değil ölçüm olur.

## 8. Yan etkiler / iz
- Emülatördeki uygulamada Christmas bölümünün durumu değişti: birkaç SEEK, iki kredisiz tamamlanma, sonunda `ACTION_STOP`. Kurulum/kaldırma yapılmadı, telefona dokunulmadı.
- İndirilen dosyalar ve Media3 kaynakları: `C:\Users\MMC\AppData\Local\Temp\claude\d46c594b6dc102c2\e5128f35-0b6b-430b-940e-882c8fba6a7f\scratchpad\arastirma-v721\` (`dl/`, `src/`). Betik: `…\scratchpad\v721scripts\walk.py`. Ekran görüntüleri: `…\scratchpad\v721scripts\s1.png` (V7-21 diyaloğu), `s2.png` (kaydırıcı geometrisi).
