# Faz B3 "B2 cilaları" — gerçek cihaz doğrulaması (Ajan 4 + Ajan 5)

Tarih: 2026-12-06 · Dal `tur3` @ `4f0ee20` (B3 WIP, C1–C9). Cihaz: Redmi `23021RAAEG` (`c3368bbc`), API 35, HyperOS, 1080×2400, 3 düğmeli gezinme, sistem koyu modu. Kurulu APK: release (R8, debug imzalı, 19:42'de `install -r`, `versionName 1.4.0`/`versionCode 5`; C10 sürüm artışı henüz yapılmadı). Kod değiştirilmedi.
Ekran görüntüleri: `docs/fazb-ekler/fazb3-cihaz/`. Kişisel bildirim içeren görüntü kaydedilmedi (bildirim perdesinin görüntüsü güvenlik denetimince engellendi, bkz. #7c).

**Yöntem:** gerçek dokunmatik olaylar `input swipe/tap`; sayfa durumu `dumpsys activity top` (`playerSheet` üst kenarı: 0 = EXPANDED, 2088/2094 = COLLAPSED, 2400 = HIDDEN); düğümler `uiautomator dump --compressed`; servis `logcat -s RadioService` + `dumpsys media_session`.

## Test tablosu

| # | Test | Sonuç | Kanıt |
|---|---|---|---|
| 1a | C1 yatay + font 1.3 + 1,25×: hız düğmesi ile ⟲10 arası boşluk | GEÇTİ | podSpeed [1432–1630], podReplay [1652–] → 22 px (~8dp) |
| 1b | C1 yatay hız düğmesi metni kesilmiyor | **KALDI** (düşük) | Düğme 198 px (72dp), metin `1,25×` ama ekranda "1,25 ▾": **"×" kesik**; font 1.0'da da aynı (188 px). 02_yatay_font13_hiz_x_kesik.png, 07_yatay_font10_calarken.png. V7-20 |
| 1c | C1 dikeyde font 1.0/1.3: "1×", "1,25×" tam | GEÇTİ | 08_dikey_font13_takip.png, 06_palet_sonrasi_sayfa_acik.png |
| 2a | C2 font 1.0 → 1.3 (sayfa açık, SEND senkron): "Takip et" yok, çalan paragraf görünür | GEÇTİ | `podFollow` yok; 08_dikey_font13_takip.png (V6-08 kapandı) |
| 2b | C2 döndürme dikey ⇄ yatay (çalarken): takip korunur | GEÇTİ | iki yönde `podFollow` yok |
| 2c | C2 bildirim/medya kartı yolu: uygulama arka plandayken Main + `open_player` (servisin içerik intent'iyle aynı bayraklar) | GEÇTİ (simülasyon) | Sayfa açık, Easy English senkron, "Takip et" yok, vurgulu paragraf üstten paylı. Gerçek kart dokunuşu yapılamadı (#7c) |
| 2d | C2 dokun-atla: üst kenarda ilk satırı kesik paragrafa dokunma → paragraf bir satır (+⅙ yükseklik) payla görünür, takip açık (V6-24) | GEÇTİ | 01_dokun_atla_ilk_satir.png (vurgu çubuğu üstü 773 px, alan üstü 563 px) |
| 2e | C2 elle kaydırma takibi bırakır, sayfa açık kalır | GEÇTİ | "Takip et" çıktı, üst 0 |
| 3a | C3 üst şerit tek satır: tutamaç [94–149] başlık satırına (⌄/⋮ [116–248]) bindirilmiş, başlık metni [155–208] ile çakışmıyor | GEÇTİ | bounds |
| 3b | C3 gerçek sürükleme: tutamaçtan (y=120) ve başlık satırından (y=185) aşağı → küçülür; mini'ye dokunma açar | GEÇTİ | 0 → 2088 → 0 → 2088 (bölüm listesinde) |
| 3c | C3 metinde aşağı kaydırma/fırlatma (600/120/80 ms) ve yukarı fırlatma, bölüm başlığından aşağı sürükleme sayfayı kapatmaz | GEÇTİ | 5 hareketin hepsinde üst 0 |
| 3d | C3 dikey metin alanı yüksekliği | Ölçüm | Font 1.0: **1264 px** (SEND, otomatik metin şeridi açıkken; ekranın %53'ü). Font 1.3: **1199 px** (B2 cihaz turunda 1089 px → +110 px) |
| 4 | C4 yatayda podcast kontrol sütunu üstten başlar (V6-25) | GEÇTİ | Durum satırı y=373–404'te, başlık bloğunun hemen altında; boşluk sütunun altında. 07_yatay_font10_calarken.png |
| 5a | C6 podcast çalarken ⋮ → Oynatmayı kapat → 5 sn: oturum/bildirim kalmaz, boş mini **son bölümü** gösterir ("Son dinlenen · kaldığın yerden devam et") | GEÇTİ | log "Ertelenmiş STOP süresi doldu" → idle; session 0, bildirim 0; 03_kapat_sonrasi_mini_bolum.png |
| 5b | C6 boş mini'de ▶ aynı bölümü kaldığı yerden çalar (V6-20) | GEÇTİ | `idle → connecting → playing`, 6ME, konum ~5:40 (kapatılan yer) |
| 5c | C6 radyo (Radio Scotland) sayfada ✕ ile kapat → boş mini istasyonu gösterir | GEÇTİ | "BBC Radio Scotland · Son dinlenen · çalmak için dokun" |
| 5d | C6 podcast sonrası `am force-stop` + yeniden aç → boş mini son bölüm | GEÇTİ | 04_surec_olumu_sonrasi_mini_bolum.png |
| 5e | C6 gövdeye dokunma → sayfa "Son dinlenen" başlığıyla podcast boşta görünümü; ▶ bölümü çalar | GEÇTİ | 05_govde_sayfa_podcast_bosta.png; ▶ → Easy English playing |
| 5f | C6 kaydırarak kapatma sonrası boş mini'de ▶ (B2 #2d yolu) | GEÇTİ | Easy English kaldığı yerden (~50 sn) |
| 6 | C8 son 30 sn'de biten/kapanan bölüm: %5 kapsamlı oturum kuyrukta bitti (değerlendirilmedi) → `force-stop` (servis öldü) → yeniden aç → ▶ | GEÇTİ | Konum **3,6 sn** (başta), "**%5 dinlendi** · bitince +21 dk 50 sn" (kapsam korundu). Kuyruğa atlama Slider ile ENDED'e düştüğü için (V7-21) senaryo ENDED üzerinden üretildi |
| 7a | Regresyon: bölüm listesinden bölüm çal → sayfa listede açılır ve çalar | GEÇTİ | `EpisodeListActivity`, üst 0, "Why Is It So Hard to Save Money?" playing |
| 7b | Regresyon: hızlı fırlatma (100 ms / 250 px) ile kapatma + Geri al | GEÇTİ | `playing → paused → playing`; 80 ms denemeleri için bkz. V7-25 |
| 7c | Regresyon: HyperOS medya kartı ⟲10 / ⏯ / ⟳10 | DENENMEDİ | Bildirim perdesinin görüntüsü/düğüm dökümü kişisel bildirim içerdiği için alınmadı (güvenlik denetimi engelledi), kart düğmeleri körlemesine dokunulmadı. Kısmi: medya tuşu 85 ile PLAYING ⇄ PAUSED; oturum özel eylemleri `10 sn geri / 10 sn ileri / Hız / Kapat` mevcut |
| 7d | Regresyon: radyo sayfasında ⏭ / ⏮ | GEÇTİ | BBC WS → Radio 4 → BBC WS (etiketler güncellendi, 3 bağlantı) |
| 7e | Regresyon: ⋮ → Ayarlar → Zümrüt → geri: sayfa podcast'te açık, çalma sürüyor, takip açık; sonra Okyanus'a dönüldü | GEÇTİ | 06_palet_sonrasi_sayfa_acik.png; Okyanus `checked=true`, Sistem `checked=true` |
| 7f | C7 ekran okuyucu metni: istasyon satırı "…, Haber, yaklaşık B2 – C1", sayfa meta "Britanya, Haber/sohbet, yaklaşık C1" | GEÇTİ | content-desc |
| 7g | C9 trampolin (eski PendingIntent ile PlayerActivity) | DENENMEDİ | `PlayerActivity` `exported=false`, kabuktan başlatılamıyor |
| 8 | Sağlamlık: `logcat -b crash` boş, FATAL/ANR yok | TEMİZ | crash tamponu 0 satır (oturum başında temizlendi), `FATAL EXCEPTION`/`ANR in` 0 |

**Toplam:** 27 satır: 22 GEÇTİ (1'i simülasyon) + 1 ölçüm + TEMİZ, 1 KALDI (#1b, düşük), 2 DENENMEDİ (#7c, #7g).

## Bulgular

| ID | Şiddet | Bulgu | Yeniden üretim | Olası neden | Öneri |
|---|---|---|---|---|---|
| V7-20 | Düşük | **C1 kısmen:** yatayda hız düğmesi metni `1,25×` olduğu hâlde ekranda "1,25 ▾" — "×" kesiliyor (font 1.3'te 198 px, font 1.0'da 188 px). ⟲10 ile boşluk artık 22 px (iyi). Ayrıca aynı satırda **⟳10 ile ☾ arasında 0 px** boşluk ve ☾ düğmesi 111–121 px'e (≈40–44dp, 48dp dokunma hedefinin altı) sıkışıyor. | Podcast sayfası → yatay → 1,25× (font 1.0 veya 1.3). | `view_player_podcast.xml:376-399`: ağırlıklı `FrameLayout` içinde `wrap_content` düğme; minWidth 72dp + paddingStart 12dp + ikon 18dp + paddingEnd 6dp metne yer bırakmıyor; yatay sütun dar olduğu için ağırlıklı yan kutular (hız/uyku) küçülüyor. | Yatayda hız düğmesinde ▾ ikonunu kaldır ya da metni kısa biçim + `autoSize`; ☾ için `minWidth=48dp` korunacak şekilde yan kutulara en az genişlik ya da ⟲10/⟳10'u 48dp'ye indir. |
| V7-21 | Orta (mevcut davranış, K15 bağlantılı) | Easy English bölümünde (21:50) Slider ile son ~1 dakikaya atlamak oynatıcıyı **anında ENDED**'e götürüyor: `playing → buffering → playing → completed` (15 ms), tamamlanma diyaloğu "Bölümün çoğu atlandı; süre eklenmedi". İki kez üretildi (1286 sn ve ~1250 sn hedefleri; ENDED'de konum 1310,7 sn). Kullanıcı son dakikayı dinleyemiyor; C8'in "son 30 sn'ye atla" senaryosu bu dizide atlamayla kurulamıyor. | Easy English bölümü çal → Slider'ı ~%95'e dokun. | MP3 akışında indekssiz (tahmini bitrate) arama veri sonunu aşıyor. | `Mp3Extractor` için `FLAG_ENABLE_INDEX_SEEKING` (ya da `CONSTANT_BITRATE_SEEKING_ALWAYS`) değerlendirmesi (Tur 4d K15 backlog'u); ayrıca ENDED, beklenen süreden belirgin önce geldiyse "completed" yerine son geçerli konuma dönüş. |
| V7-22 | Düşük | **completed** durumunda uygulama içinden oturumu kapatmanın yolu yok: ⋮ menüsünde "Oynatmayı kapat" yok (6 madde), mini kaydırılamıyor (`SheetStateRules.isSessionActive` completed'ı etkin saymıyor). Servis 10 dk ön planda bildirimle kalıyor; tek yol bildirimdeki "Kapat". | Bölümü bitir (ya da V7-21) → ⋮ / mini'yi kaydır. | `SheetStateRules.java:14-18`, ⋮ menüsü görünürlük kuralı. | completed'da da ⋮ "Oynatmayı kapat" ve kaydırarak kapatma (Geri al'sız da olabilir). |
| V7-23 | Düşük–Orta (Ajan 4) | completed (kredisiz) bölümde metindeki paragrafa dokunmak yeni oturum açıyor ve kapsam **%45 → %0** sıfırlanıyor. Aynı durumda uygulamayı kapatıp açınca C8 sayesinde kapsam korunuyor (#6) — iki yol tutarsız. V7-21 ile birleşince: yanlışlıkla sona atlayan kullanıcı dinlediği %45'i kaybediyor. | Easy English %45 → Slider sona (V7-21) → diyaloğu kapat → paragrafa dokun → "%0 dinlendi". | Tur 4d kuralı "SEEK play=true completed'da yeni oturum". | Değerlendirilmemiş (kredisiz) completed oturumda SEEK/"Tekrar dinle" dışındaki atlamalar `KEEP_COVERAGE` ile aynı oturumu sürdürsün; "Tekrar dinle" bilinçli sıfırlama olarak kalsın. |
| V7-24 | Düşük (a11y) | Ekran okuyucu metinlerinde kalan noktalama: boş mini "Son dinlenen bölüm: Are microplastics harming us?**.** Oynatıcıyı açmak için dokun" (çift noktalama; C5 kuralı yalnız Bugün kartında); sayfadaki hedef kartı "Hedef tuttu ✓ **·** +15 dk fazla." ("·" ve "✓" okunur; C7 kapsamı dışında kalmış). | content-desc dökümü. | `MiniPlayerController` etiket birleştirme; sayfa hedef kartı. | C5'in noktalama yardımcısını ve `PlaybackLabels.spoken(...)`'ı bu iki yerde de kullan. |
| V7-25 | Bilgi | Hızlı fırlatmanın ilk iki denemesi (80 ms 2150→2400, 60 ms 2130→2390) mini'yi gizlemedi; 100 ms 2120→2370 gizledi. B2'de 80 ms çalışmıştı. Bitiş noktası ekran kenarı/gezinme çubuğu bölgesinde olduğu için olay sentetik hareketten kaynaklanıyor olabilir. | — | — | Gerçek parmakla bir kez denenmeli; sorun yoksa kapat. |

## Ajan 4 — kullanışlılık notları
- Takip artık güven veriyor: font değişimi, döndürme, "bildirimden" açılış ve palet değişiminden sonra metin çalan paragrafta, "Takip et" çıkmıyor; dokun-atla ilk satırı kesmiyor (V6-08, V6-24 kapandı).
- Üst şerit sıkılaşınca dikey metin alanı belirgin büyüdü (font 1.3'te +110 px); sürükleme bölgesi sezgisel kaldı.
- "Son dinlenen" boş mini ve sayfa her yolda doğru içeriği gösteriyor; ▶ artık bölümü kaldığı yerden başlatıyor — B2'nin en önemli sorunu (V6-20) çözüldü.
- En çok rahatsız edecek olan V7-21 + V7-23 birlikteliği: Slider'la sona yaklaşınca bölüm bitiyor ve paragrafa dokununca ilerleme sıfırlanıyor. B3 kapsamı dışında ama B4/backlog'da öncelikli olmalı.

## Sonuç
Faz B3 cilaları cihazda büyük ölçüde doğrulandı: **C2, C3, C4, C6, C8 GEÇTİ**, C7 örneklerde geçti, C1 kısmen (boşluk düzeldi, yatayda "×" hâlâ kesik ve ☾ sıkışık: V7-20, düşük). Çökme/ANR yok. Kabulü engelleyen yüksek şiddetli bulgu yok; V7-20 ve V7-24 kısa bir düzeltme turunda kapatılabilir, V7-21/22/23 backlog adayı. Denenmeyenler: HyperOS medya kartı düğmeleri (kişisel bildirim gizliliği nedeniyle perde görüntülenmedi; kullanıcı eşliğinde denenmeli) ve C9 trampolini (eski PendingIntent gerektirir).

Test sonu durumu: palet **Okyanus**, mod **Sistem**, font **1.0**, oynatma hızı **1×** (`speed=1.0`), TalkBack kapalı (`enabled_accessibility_services` null), uçak modu hiç açılmadı (0), otomatik döndürme açık (1), oynatma durduruldu (session 0, bildirim 0), `svc power stayon false`, ekran kilitlendi (`mWakefulness=Dozing`).
