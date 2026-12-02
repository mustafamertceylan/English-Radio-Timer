# Radio_Timer — Tur 4d Karar Dokümanı: "Tur 4c backlog'u"

Tarih: 2026-12-02 · Hazırlayan: Ajan 1 (Proje Yöneticisi)
Girdi: Ajan 4 raporu (A4-20…28) ve Ajan 5 raporu (A5-20…36). Raporların tam metni ekip çalışma alanındaydı; bağlayıcı olan bu dokümandır.

## 0. Koşullar
- Ürün sahibi Tur 4c backlog'unu (`docs/tur4c-kararlar.md` §8.3–8.4) seçti.
- Bu turda gerçek cihaz yok, doğrulama **yalnız emülatörde** (AVD `research`, API 34). Emülatörde doğrulanamayan her madde §5'te "cihazda denenecek" olarak işaretlenir.
- Şema, bağımlılık ve izin değişmez. Media3 1.2.1'de kalır (Tur 5).

## 1. Kararlar

| # | Kaynak | Karar | Sahibi |
|---|---|---|---|
| K1 | A4-20, A5-20, A5-21 | **KABUL.** `syncHint` ve `autoNote`, `transcriptScroll` dışına çıkar: `tipBanner` ile metin arasında, kaydırmayla hareket etmeyen `transcriptInfoBar` (dikey LinearLayout). Görünürlük tek bir `renderSyncNotes()` yardımcısında toplanır ve `renderTranscriptArea`'nın her dalından çağrılır. Metin gizliyken, yüklenirken, hata verdiğinde ya da metin yokken şerit gizlenir. "Anladım"a basılınca alan büyür ve takip açıksa çalan paragrafa yeniden kaydırılır. | UI |
| K2 | A4-20 | **KABUL.** `autoNote` tek satırdır: `transcript_auto_short` = "Otomatik metin · küçük hatalar olabilir ⓘ". Dokununca tam metin (`transcript_auto_note`) açılır ya da kapanır. `syncHint` en çok 2 satırdır. | UI |
| K3 | A4-27 | **KABUL.** Aynı anda yalnız bir kapatılabilir ipucu görünür: önce `tipBanner`, o kapatıldıktan sonra `syncHint`. `autoNote` her zaman görünür (kapatılamaz, kısa). | UI |
| K4 | A5-21 | **KABUL (belge düzeltmesi).** Takip kaydırması paragrafı görünür alanın üstten 1/6'sına getirir. Cihazda iyi sonuç verdiği için kod değişmez; kod yorumu "1/6" diye düzeltilir. | UI |
| K5 | A5-24 | **KABUL.** `onSaveInstanceState`: `following` korunur. Bekleyen atlama K8 ile servise taşındığı için UI'da tutulmaz. | UI |
| K6 | A5-31 | **KABUL.** Otomatik takip, programatik olmayan **her** kaydırmada bırakılır (TalkBack, klavye, fare). Yöntem: `setOnScrollChangeListener` + programatik kaydırma bayrağı/hedefi. Programatik `smoothScrollTo` sürerken gelen olaylar sayılmaz. | UI |
| K7 | A4-24, A5-27, A5-28 | **KABUL.** Duraklatılmışken paragrafa dokunmak "atla + çal" yapar (kalıcı karar). Servis sözleşmesi: `ACTION_SEEK` yeni `EXTRA_PLAY` ("play", boolean) alır; true ise seek'ten sonra `playWhenReady = true` yapılır. `completed` durumunda `seek_to_ms` + `play=true` gelirse bölüm o konumdan yeniden oynatılır (tamamlanma kaydı ve kredi kuralları mevcut "Tekrar dinle" yoluyla aynı: yeni oturum). UI dokun-atla ve "Tekrar dinle"de artık SEEK+TOGGLE göndermez, tek bir `SEEK(play=true)` gönderir. | Backend + UI |
| K8 | A4-26, A5-25, A5-26, A5-29 | **KABUL.** (a) `ACTION_PLAY_EPISODE` isteğe bağlı `seek_to_ms` alır; varsa kaldığın yer yerine o konumdan başlar. (b) Bölüm çözülürken (`requestedEpisodeId` eşleşiyor, `currentEpisode == null`) gelen `ACTION_SEEK` atılmaz; servis `pendingSeekMs`'e yazar (son gelen kazanır) ve hazırlanınca uygular. (c) Hata, durdurma ya da başka bölüm/istasyon başlatma bekleyen seek'i temizler. (d) UI, etkin olmayan bölümde paragrafa dokunulunca `PLAY_EPISODE(seek_to_ms)` gönderir. Bağlanırken dokunuşta bir kez Snackbar gösterir: `seek_pending` = "Bölüm yükleniyor; hazır olunca bu paragraftan başlayacak." Vurgu hedef paragrafta kalır. | Backend + UI |
| K9 | A5-36 | **KABUL.** Yeni bölüm bağlanırken servis `position_ms` olarak 0 değil, başlayacağı konumu (bekleyen seek > kaldığın yer > 0) yayınlar. | Backend |
| K10 | A4-28 | **KABUL.** ⟲10/⟳10, slider ile aynı koşulla etkin olur: `duration > 0` ve durum connecting değil. | UI |
| K11 | A4-22 (A4-14) | **KABUL.** Servis yeni `EXTRA_COVERED_MS` ("covered_ms", long) yayınlar: bölümde dinlenmiş benzersiz içerik süresi (kapsam aralıklarının toplamı). Oynatıcıda, süresi 10 dk'dan uzun bölümlerde, ayrı bir satırda (`episodeProgressText`, live region yok) şu metinler gösterilir: `episode_progress` = "%%%1$d dinlendi · bitince +%2$s". Yüzde, %5'lik adımlarla aşağı yuvarlanır. `%2$s` = kredi süresi (`formatShort`). Kredi engelliyse (`credit_blocked=limit`) ya da bölüm tamamlandıysa yalnız `episode_progress_only` = "%%%1$d dinlendi". Kalan içerik dinlense bile kapsam %90'a ulaşamayacaksa (`covered + (duration − position) < 0,9 × duration`) `episode_progress_gap` = "%%%1$d dinlendi · süre eklenmesi için atladığın yerleri de dinle". Hesap saf yardımcıda yapılır: `EpisodeProgressMath.progressPercentStep5`, `canStillComplete` + testler. Bölüm listesi Tur 6'ya kalır. | Backend + UI |
| K12 | A4-23, A5-30, A5-32 | **KABUL (sadeleştirilmiş).** Senkron metinde, metin TextView'ına `ViewCompat.addAccessibilityAction` ile üç eylem eklenir: `a11y_play_current` = "Çalan paragrafı baştan dinle", `a11y_play_prev` = "Önceki paragraftan dinle", `a11y_play_next` = "Sonraki paragraftan dinle". Referans paragraf, çalan paragraftır (`indexAt`). İmleç konumuna dayanılmaz. Dokunuş ve eylemler aynı `playFromParagraph(int)` yardımcısını kullanır (K7/K8 yolları). Paragraf başına ClickableSpan ve ExploreByTouchHelper **REDDEDİLDİ**. TalkBack açıkken ipucu metni `sync_hint_a11y` = "Eylemler menüsünden paragraftan dinleyebilirsin." olur. | UI |
| K13 | A4-21, A5-34, A5-35 | **KABUL.** İstasyonların kendi bölgesi (`af`, `as`) değişmez: satır ve başlıklar aynı kalır. Filtrelemeye `Station.FILTER_AFRICA_ASIA = "afas"` eklenir. `StationRepository.filterGroups()` (chip sırası: uk, na, ie, oc, afas) ve `byFilter(String)` (afas ⇒ af ∪ as, bölge sırasıyla) gelir. Göç: `PreferenceHelper.getStationRegion`, kayıtlı "af"/"as" değerini okuyunca "afas" döndürür ve yazar. Bilinmeyen değer "" olur. Chip etiketi `region_afas` = "Afrika ve Asya" (StationAdapter'daki etiket eşlemesi de eklenir, yoksa "Tümü" görünür). Testler `StationRepositoryTest`'te. | Backend + UI |
| K14 | A4-25 (A4-17) | **KABUL.** Grup başlıkları: "Kolay (~A2–B1)", "Orta (~B1–B2)", "İleri (~B2–C1)". Kullanıcının seviyesine denk gelen grupta `level_group_yours` = "%1$s · senin seviyen" kullanılır. Kural: içerik seviyesi `~` ile, kullanıcı seviyesi `~` olmadan yazılır. Grup başlığının contentDescription'ı `cd_level_group` = "%1$s, yaklaşık seviye %2$s" olur, çünkü TalkBack `~`'i "tilde" diye okuyor. | UI |
| K15 | A5-10, A5-33 | **BACKLOG.** Dinamik reklam tespit sezgiseli yanlış pozitif riski taşıyor (jenerik müzik de "fazla süre" yaratır). `FLAG_ENABLE_INDEX_SEEKING` ise uzun bölümlerde ileri atlamayı yavaşlatabilir. İkisi de cihazda gözlemden sonra değerlendirilecek. | — |

## 2. Sözleşme özeti (bağlayıcı)
- `RadioService.EXTRA_PLAY = "play"` (boolean; `ACTION_SEEK`'te). `ACTION_PLAY_EPISODE` + `EXTRA_SEEK_TO_MS` (long, isteğe bağlı).
- `RadioService.EXTRA_COVERED_MS = "covered_ms"` (long; bölüm modunda her yayında, canlı modda 0).
- `Station.FILTER_AFRICA_ASIA = "afas"`, `StationRepository.filterGroups()`, `StationRepository.byFilter(String)`.
- `EpisodeProgressMath.progressPercentStep5(long covered, long duration) → int` (0–100), `EpisodeProgressMath.canStillComplete(long covered, long duration, long position) → boolean` (uygulamadaki sıra).
- Mevcut extra'ların anlamı değişmez.

## 3. Dosya sahipliği
- **Backend (Ajan 3):** `RadioService`, `Station`, `StationRepository`, `PreferenceHelper`, `EpisodeProgressMath`, `res/values/strings_content.xml`, `app/src/test/**`.
- **UI (Ajan 2):** `PlayerActivity`, `MainActivity`, `StationAdapter`, `PodcastShowAdapter`, `EpisodeListActivity`, `TranscriptFormatter`, `res/layout/**`, `res/values/strings.xml`, `colors.xml`.
- UI, Backend'in sözleşmedeki sabitlerini kullanır. Derlemenin ara aşamada kırılmaması için Backend önce sabitleri ve imzaları ekler.

## 4. Emülatör doğrulama planı (Ajan 5 T-1…T-14'ten seçilen)
1. İpucu şeridi (`uiautomator dump`): SEND bölümünde şerit metnin üstünde sabit; kaydırınca yeri değişmiyor; metni gizleyince şerit de gizleniyor; `font_scale 1.3` ile metin alanı kullanılabilir kalıyor. Test sonunda ölçek 1.0'a döner.
2. Bağlanırken dokunma: `adb emu network delay gprs` ile ağı yavaşlat, yeni bölüm aç, paragrafa dokun ⇒ Snackbar; hazır olunca o konumdan başlıyor. Ağ eski haline döner.
3. Duraklatılmışken ve tamamlanmışken dokunma ⇒ o paragraftan çalıyor (duraklatılmış kalmıyor).
4. Etkin olmayan bölümde dokunma ⇒ doğrudan o konumdan başlıyor (önce kaldığın yer çalmıyor).
5. Uzun bölümde (NPR/Planet Money) ilerleme satırı ve ileri atlayınca "atladığın yerleri" metni.
6. TalkBack: kuruluysa eylemler menüsü; değilse `uiautomator dump` / `dumpsys accessibility` ile eylemlerin varlığı. Gerçek TalkBack kullanımı cihaz listesine gider.
7. Takip: `adb shell input swipe` ve `input keyevent` (DPAD/PAGE_DOWN) ile kaydırınca "Takip et" çıkıyor.
8. Döndürme: takip durumu korunuyor.
9. Bölge chip'i "Afrika ve Asya"; tercihe "af" yazılıyken (`run-as` ile) açılış ⇒ "afas" seçili.
10. Grup başlıkları ve "· senin seviyen".
11. Radyo: Radio Scotland + 3 StreamTheWorld istasyonu + bir HLS istasyonu 20 sn çalıyor.

## 5. Cihazda denenecekler (bu tur emülatörde doğrulanamayan)
Gerçek TalkBack akışı, MIUI arka plan davranışı, gerçek ağ geçişleri (Wi-Fi ↔ mobil), dinamik reklam kayması (K15), uzun bölümde pil ve derin uyku.

## 6. Doğrulama sonrası düzeltme turu (Tur 4d-b)
Durum: derleme + 199/199 test + lint (0 hata). Emülatörde §4'ün 10/11 maddesi geçti (TalkBack eylemler menüsü kısmi); 6/6 radyo (Radio Scotland dahil) çaldı. Ajan 4 (V4-x) ve Ajan 5 (V5-x) bulguları:

| # | Kaynak | Karar | Sahibi |
|---|---|---|---|
| G1 | V5-1 (Yüksek, çökme) | **KABUL.** `ACTION_SEEK` `startForegroundService` ile gelebildiği için servis bu dalda her zaman önce `startForegroundCompat()` çağırır; çalınacak oturum yoksa (idle) bölüm bilgisi varsa onu verilen konumdan başlatır, yoksa `stopSelf`. UI'da `relistenFromStart`, `sessionAlive` değilse `PLAY_EPISODE(seek_to_ms=0)` gönderir. | Backend + UI |
| G2 | V5-2 (Orta) | **KABUL.** Yatay ekranda (ya da metin alanı için yer kalmadığında) `tipBanner` ve `syncHint` gösterilmez; `autoNote` tek satır kalır. Metin alanı en az ~96dp kalmalı; alt kontroller kesilmemeli. | UI |
| G3 | V4-1 (Orta) | **KABUL.** Bağlanırken (`connecting`) ilerleme satırı gizlenir; mevcut "Bitince +X" metni görünür. | UI |
| G4 | V5-3 | **KABUL.** TalkBack (touch exploration) açıkken tek dokunuşla atlama devre dışı; erişim yolu K12 eylemleri. | UI |
| G5 | V5-4 | **KABUL.** `AccessibilityManager` touch-exploration dinleyicisi ile ipucu metni ve G4 anında güncellenir (onResume/onPause'da kayıt). | UI |
| G6 | V4-2 | **KABUL.** "ⓘ" metinden çıkar; `autoNote` sonunda bilgi ikonu (vektör, `drawableEnd`, token renk). | UI |
| G7 | V4-5, V4-7, V4-8 | **KABUL.** `a11y_play_current` = "Vurgulu paragrafı baştan dinle"; `seek_pending` sonundaki nokta kalkar; "sürenin eklenmesi için". | UI |
| G8 | V5-7 | **KABUL.** Seçili bölge chip'i açılışta görünür alana kaydırılır. | UI |
| G9 | V5-9 | **KABUL.** Devre dışı ⟲10/⟳10 görsel olarak ayrışır (alpha 0.38). | UI |
| G10 | V4-9 | **KABUL.** Podcast seviye başlıkları ve istasyon bölge başlıkları `ViewCompat.setAccessibilityHeading(true)`. | UI |
| G11 | V5-8 | **KABUL.** Etkin olmayan bölümde slider ve konum metni kayıtlı konumu gösterir (vurguyla tutarlı). | UI |
| G12 | V5-6 | **KABUL.** Bekleyen seek yalnız player'ın gerçek süresi biliniyorsa ona kırpılır; feed süresine kırpılmaz. | Backend |
| — | V4-3, V4-4, V4-6, V5-5, V5-10 | **BACKLOG.** Ekran okuyucu metinlerinde "~" ve "·" okunuşu; ipucu sırası; K9'un servis tarafı (UI telafi ediyor); TalkBack eylemler menüsü cihazda denenecek. | — |
| G13 | V5-11 (Orta) | **KABUL (PM düzeltti).** Döndürmede NestedScrollView'in eski konumu geri yüklemesi elle kaydırma sayılıp takibi kapatıyordu → `restoreGuard`: yeniden kurulumda takip açıksa ilk programatik kaydırmaya (en geç 5 sn) kadar kaydırma olayları yok sayılır. | UI (PM) |
| — | V5-12, V5-13 | **BACKLOG.** Yatayda metin alanı ~68dp (hedef ~96dp); servis yokken düz SEEK'te bildirim bir an görünüyor (UI bu yolu kullanmıyor). | — |

### 6.1 Doğrulama (2026-12-03, yalnız emülatör)
- `assembleDebug` + **199/199 test** + lint (0 hata).
- Emülatör (API 34): G1 çökme senaryosu ve 4 varyantı (servis yok, süreç öldürülmüş, bayat SEEK) çökmesiz; G3–G6, G8, G9, G11 geçti; G2 kısmi (V5-12); G10 yalnız kodla; V5-11 iki yönde döndürmede geçti. Gerileme: SEND dokun-atla, takip, SAfm. FATAL/ANR yok.
- Cihazda tekrar denenecekler: §5 + TalkBack eylemler menüsü, G1, döndürme.
