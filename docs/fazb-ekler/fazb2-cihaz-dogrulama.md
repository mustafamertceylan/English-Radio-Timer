# Faz B2 — gerçek cihaz doğrulaması (Ajan 4 + Ajan 5)

Tarih: 2026-12-06 · Dal `tur3` @ `5ae402a` (B2-b WIP). Cihaz: Redmi `23021RAAEG` (`c3368bbc`), API 35, HyperOS, 1080×2400, **3 düğmeli gezinme**, sistem koyu modu. Kurulu APK: release (R8, debug imzalı), `versionName 1.3.0`. Kod değiştirilmedi.
Ekran görüntüleri: `docs/fazb-ekler/fazb2-cihaz/` (kişisel bildirim içeren görüntüler kaydedilmedi).

**Yöntem:** gerçek dokunmatik olaylar `input swipe/tap`; sayfa durumu `dumpsys activity top` (`playerSheet` üst kenarı: 0 = EXPANDED, 2088/2094 = COLLAPSED, 2400 = HIDDEN); düğümler `uiautomator dump --compressed`; servis `logcat -s RadioService` + `dumpsys media_session`.

## Test tablosu

| # | Test | Sonuç | Kanıt |
|---|---|---|---|
| 1a | Podcast sayfada (SEND, senkron metin): metinde yavaş/hızlı aşağı-yukarı kaydırma ve fırlatma (600/120/80 ms) sayfayı kapatmaz; "Takip et" çıkar | GEÇTİ | 5 hareketin hepsinde üst 0; `podFollow` görünür |
| 1b | Başlık alanından (podHeader) aşağı sürükleme kapatmaz | GEÇTİ | üst 0 |
| 1c | Slider yatay ve çapraz sürükleme: konum değişir, sayfa sabit | GEÇTİ | 0:02 → 7:39 → 2:30, üst 0 |
| 1d | Üst şeritten (tutamaç) aşağı sürükleme küçültür; mini'ye dokunma açar | GEÇTİ | 0 → 2088 → 0 |
| 1e | Hız "1× ▾" menüsü (4 seçenek) → 1,25× | GEÇTİ | media_session `speed=1.25`, düğme "1,25× ▾" |
| 1f | Dokun-atla + paragraf vurgusu | GEÇTİ | 3:00 → 0:49; 01_dokun_atla_vurgu.png (bkz. V6-24) |
| 1g | Uzun basma seçimi: araç çubuğunda **Çevir (Google Translate)**, Tümünü seç, Kopyala, ⋮ (Sesli oku); 1. geri seçimi kapatır, sayfa açık; 2. geri küçültür | GEÇTİ | 02_secim_cevir.png; üst 0 → 2088. Çevir'e basılmadı (başka uygulama açmamak için) |
| 2a | **V6-06:** daraltılmış mini'de kısa hızlı fırlatma (`swipe … 250 px 80 ms`) | GEÇTİ | Cihazda gizledi (üst 2400) + Snackbar "Oynatma kapatıldı · Geri al". Emülatördeki sorun cihazda yok |
| 2b | Hızlı fırlatma + 1,2 sn'de Geri al (radyo) | GEÇTİ | log `playing → paused → playing` (0,9 sn) |
| 2c | Yavaş kaydırma (700 ms) ile kapatma, Geri al'sız bekleme (podcast) | GEÇTİ | 5 sn sonra "Ertelenmiş STOP süresi doldu"; media_session 0, bildirim 0, mini COLLAPSED; 03_kapat_sonrasi_bos_mini.png |
| 2d | Kapatma sonrası boş mini'de ▶ | **KALDI** | Mini podcast bölümünü gösteriyor ama ▶ **BBC World Service** çaldı (iki kez yeniden üretildi). V6-20 |
| 3a | Uygulama arka plandayken (HOME) HyperOS medya kartı: ⟲10 / ⏯ / ⟳10 | GEÇTİ | ⟳10×2: 381,1 sn → 402,6 sn (beklenen 403,0 = +20 sn + 1,25× akış); ⏯: PAUSED ⇄ PLAYING; ⟲10 de konumu geri aldı |
| 3b | Medya kartına dokunma → Main + açık sayfa + doğru bölüm (sayfa önceden açık ve küçültülmüşken ayrı ayrı) | GEÇTİ | `topResumed=MainActivity`, üst 0, başlık "Podcast", `podEpisodeTitle` = çalan bölüm |
| 4a | Bölüm listesinde podcast mini'si → sayfa listede açılır; geri küçültür | GEÇTİ | `topResumed=EpisodeListActivity`, üst 0 → 2088 |
| 4b | Bölüm listesinde radyo (LBC) mini'si → "Canlı radyo" sayfası listede; 1. geri küçültür, 2. geri listeden çıkar | GEÇTİ | 04_bolum_listesi_radyo_sayfa.png |
| 5 | ⋮ (7 madde) → Ayarlar → Okyanus → Zümrüt → geri: sayfa podcast'te açık, çalma kesilmedi (V5-77); sonra Okyanus'a geri alındı | GEÇTİ | 05_palet_sonrasi_sayfa_acik.png; Okyanus `checked=true`, mod Sistem |
| 6a | Döndürme (podcast açık): sayfa açık kalır, yatay iki sütun, tutamaç üst satırda; yatayda metinde/kontrolde aşağı sürükleme kapatmaz | GEÇTİ | 06_yatay_podcast.png; üst 0 (3 sürükleme) |
| 6b | Yatayda hız düğmesi | **KALDI** (düşük) | Font 1.0'da "▾", font 1.3'te "× ▾" kesik ("1,25"); 07_yatay_font13_hiz_kesik.png. V6-22 |
| 6c | Font 1.3 dikey: kontroller kesilmiyor, metin alanı 1089 px | GEÇTİ | 08_dikey_font13.png |
| 7a | Uyku 15 dk podcast'te (Quiet English, 1,25×), sayfa açık (V6-04): oturum kapanır, sayfa **podcast boşta** görünümünde kalır, bildirim/session kalmaz | GEÇTİ | log "Uyku zamanlayıcı bitti (handler), gecikme 13 ms" → paused → idle; media_session 0, bildirim 0; 09_uyku_bitti_podcast_bosta.png. 1 dk seçeneği release'te yok (15/30/45/60) |
| 7b | Uyku sonrası açık podcast sayfasında ▶ (V6-04 düzeltmesinin "kaldığı yerden başlatır" vaadi) | **KALDI** | ▶ **LBC News** (son istasyon) çaldı, sayfa "Canlı radyo"ya döndü; 10_uyku_sonrasi_oynat_radyo_caldi.png. V6-20 |
| 8 | Oturum kapanınca Bugün kartında "Bitince +X eklenecek" kalmaz (V6-05) | GEÇTİ | kapatma sonrası kart "Hedefe 16 dk kaldı"; 03_kapat_sonrasi_bos_mini.png |
| 9 | TalkBack: sayfa odağı, "Oynatmayı kapat" eylemi | DENENMEDİ | TalkBack açılınca "TalkBack'e hoş geldiniz" eğitim ekranı çıktı; talimat gereği hemen kapatıldı (`enabled_accessibility_services` null, `accessibility_enabled 0`) |
| 10 | Sağlamlık: `logcat -b crash` boş, FATAL/ANR yok | TEMİZ | crash tamponu 0 satır, `FATAL EXCEPTION`/`ANR in` 0 |
| — | Ek: `interrupted` durumu cihazda ilk kez canlı gözlendi (TalkBack konuşması odak aldı: playing → interrupted → playing, 18:08:52–18:09:10), çalma kendiliğinden sürdü | Bilgi | logcat (Backlog #8 kalemi) |
| — | Ek gözlem: SEND bölümü ~%90 kapsamla bitince kredi verildi (Bugün 45 → 56 dk, +8:30) | Bilgi | logcat `playing → completed` 18:00:44 (o sırada başka ekrandaydık) |

**Toplam:** 22 satır: 18 GEÇTİ (+TEMİZ), 3 KALDI (#2d, #7b aynı kök V6-20; #6b düşük), 1 DENENMEDİ (#9 TalkBack).

## Bulgular

| ID | Şiddet | Bulgu | Yeniden üretim | Olası neden (dosya:satır) | Öneri |
|---|---|---|---|---|---|
| V6-20 | **Yüksek** | Podcast oturumu kapandıktan sonra (kaydırarak kapatma ya da uyku bitişi) ekranda **bölüm** gösterilirken ▶ **son radyo istasyonunu** çalıyor. İki yerde: (a) Main'deki boş mini ("Friday 4th… · Dinlemeye başlamak için dokun · 1,25×") → BBC World Service; (b) uyku sonrası açık kalan podcast sayfası (V6-04 düzeltmesi) → LBC News, sayfa "Canlı radyo"ya geçiyor. V6-01 ile aynı kök; V6-01 düzeltmesi yalnız autoplay/OPEN yollarını kapsadı. Bölümün kapsamı korunuyor ama kullanıcı yanlış içerik duyuyor. | (a) Podcast çal → mini'yi aşağı kaydır → 5 sn bekle → mini'de ▶. (b) Podcast'te ☾ 15 dk, sayfa açık → bitince ▶. | Servis oturumsuzken `episodeMode=false`; `RadioService.toggle()` (`RadioService.java:1268-1289`) canlı yola düşüp `currentStationUrl` hazırlıyor. UI iki yerde kimliksiz TOGGLE gönderiyor: `MiniPlayerController.java:79` (`toggle.setOnClickListener(v -> PlaybackCommands.toggle(activity))`) ve `PodcastPlayerController.java:725-727` (`onPlayClicked`: `isCurrent` ise TOGGLE; idle anlık görüntüde de aynı bölüm olduğu için `isCurrent=true`, `:622`). | Idle (ve completed değil) + bölüm modunda ▶ kimlikli `PlaybackCommands.playEpisode(activity, showId, episodeId)` göndermeli (her iki yerde). Ek emniyet: servis TOGGLE'ı oturumsuzken son ortam bölümse radyoya düşürmemeli. Birim test: `SheetStateRules`/yeni saf karar "idle+episode ⇒ PLAY_EPISODE". Telefonda #2d ve #7b yeniden denenmeli. |
| V6-21 | Düşük (a11y) | Boş podcast mini'sinin TalkBack etiketi "Şimdi çalıyor: <bölüm>, Dinlemeye başlamak için dokun · 1,25×" — çalmıyorken "Şimdi çalıyor" diyor. | Podcast kapat → mini `content-desc`. | `MiniPlayerController.java:277-279`: `cd_mini_player_idle` yalnız `!episodeMode` iken seçiliyor. | Bölüm modunda da idle ise "Son dinlenen: …" etiketi. |
| V6-22 | Düşük | Yatayda hız düğmesi dar (127 px): font 1.0'da "▾", font 1.3'te "× ▾" kesiliyor ("1,25"); düğme ⟲10 ile bitişik (0 px boşluk). | Podcast sayfası açık → yatay → 1,25× (+font 1.3). | `view_player_podcast.xml:374-393`: ağırlıklı `FrameLayout` içinde `wrap_content` düğme, autosize min 10sp; yatay sütun dar. | Yatayda hız düğmesine `minWidth` (~72dp) ya da metni "1,25×" ile sınırla (▾ ikon olarak `iconGravity=end`); yan düğmelerle 4–8dp boşluk. |
| V6-23 | Bilgi | V6-06 cihazda yok: 80 ms / 250 px gerçek fırlatma mini'yi gizledi; 700 ms yavaş kaydırma da gizledi. Geri al 0,9–1,2 sn'de çalıştı; 5 sn sonra servis duruyor, bildirim ve session kalmıyor. | — | — | V6-06 kapatılabilir. |
| V6-24 | Bilgi (Ajan 4) | Dokun-atla sonrası vurgulu paragrafın ilk satırı metin alanının üst kenarının altında kalabiliyor (kısmen kesik), takip sonraki tick'te düzeliyor. Ayrıca font değişiminden sonra takip bırakılmış ("Takip et" görünür) geliyor — V6-08 cihazda da gözlendi. | 01_dokun_atla_vurgu.png, 07_yatay_font13_hiz_kesik.png | Takip kaydırma hedefi paragraf başı yerine satır konumuna göre olabilir (`PodcastPlayerController` `updateHighlight`). | Düşük öncelik; B3 cilası. |
| V6-25 | Bilgi | Yatayda kontrol sütunu dikeyde ortalı görünüyor (üstte ~160 px boşluk); V5-74 "kontroller üstten" emülatörde geçmişti. | 06_yatay_podcast.png | `playerColumns`/podcast sağ sütun gravity. | Gözlem; gerekirse `gravity=top`. |

## Ajan 4 — kullanışlılık notları
- Gerçek parmak benzeri hareketlerde sayfa mekaniği güven veriyor: metin kaydırma, Slider ve başlık asla sayfayı kapatmıyor; yalnız üst şerit küçültüyor. Kaydırarak kapatma + Geri al hızlı ve öngörülebilir.
- HyperOS medya kartı podcast'te Hız/⟲10/⏯/⟳10/Kapat ile tam; karta dokununca doğru bölüm sayfası açılıyor.
- Seçim araç çubuğunda Google Çeviri kısayolu ilk sırada çıkıyor — öğrenme akışı için ideal.
- En önemli sorun V6-20: kullanıcı podcast'i görüp ▶'e basınca radyo duyuyor; V6-01'in kardeşi ve kabulü engeller.

## Sonuç
Cihazda Faz B2 sayfa mekaniği, giriş noktaları (medya kartı, bölüm listesi), V5-77, V6-05 ve V6-04'ün görünüm kısmı doğrulandı; V6-06 cihazda sorun değil. Çökme/ANR yok. **Kabul için V6-20 (Yüksek) düzeltilmeli:** oturumsuz bölüm görünümündeki ▶ (boş mini ve podcast sayfası) kimlikli `PLAY_EPISODE` göndermeli. V6-21/22 aynı kısa turda kapatılabilir. TalkBack (T25) eğitim ekranı nedeniyle cihazda denenemedi; emülatörde ya da kullanıcı eşliğinde denenmeli.

Test sonu durumu: palet Okyanus, mod Sistem, font 1.0, oynatma hızı 1×, TalkBack kapalı (`enabled_accessibility_services` null, `accessibility_enabled 0`), uçak modu hiç açılmadı (0), otomatik döndürme açık (1), oynatma durduruldu (session 0, bildirim 0), `svc power stayon false`, ekran kilitlendi (`mWakefulness=Dozing`).
