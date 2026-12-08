# Radio_Timer — Adım 1 Araştırma Raporu: "Yeni arayüz"

Tarih: 2026-12-03 · Hazırlayan: Ajan 1 (Proje Yöneticisi)
Girdi: Ajan 2 (arayüz tasarımı), Ajan 4 (kullanışlılık ve rakip uygulamalar), Ajan 5 (teknik fizibilite ve risk). Ajanlar web araştırması yaptı (Material Design 3, Android geliştirici dokümanları; Spotify, YouTube Music, Pocket Casts, Apple Podcasts, TuneIn örüntüleri). Mevcut ekranların görüntüleri Redmi'den (API 35, koyu mod) alındı. **Bu turda kod değişmedi.**

## 0. Ürün sahibinin istekleri
1. Takvim üstte, ayarların yanına alınacak.
2. Renk temaları değişecek; 60-30-10 kuralı uygulanacak.
3. Çalma Spotify'daki gibi olacak: radyoya dokununca oynatıcı ekranı gelir; aşağı-yukarı genişleyebilen bir ekran.
4. Butonların görünümü değişecek.
5. Yapımcı olarak "MMC" imzası olacak.

## 1. Mevcut durumun teşhisi (ekran görüntüleri + kod)

| # | Bulgu | Kaynak |
|---|---|---|
| T1 | **Kontrast yetersiz.** Ana karttaki beyaz metin `#00B894` zemin üstünde ~2,5:1 (WCAG normal metin için ≥4,5:1 ister). Ayarlar'daki "Kaydet" de aynı. Açık modda accent renkli metin zeminde 2,4:1. | Ajan 2, 4, 5 (ayrı ayrı hesapladı) |
| T2 | **Temada yalnız 3 renk rolü tanımlı.** Tema zaten `Theme.Material3.DayNight.NoActionBar`. Ancak yüzey, çerçeve ve container rolleri M3'ün varsayılan mor paletinden geliyor. Seçili chip'in "garip" zemini bundan. Renk değişimi yalnız `colors.xml` ile bitmez; temada bütün roller eşlenmeli. | Ajan 2, 5 (`values/themes.xml:3`) |
| T3 | **Accent her yerde.** Dev yeşil kart, bütün satır ▶'ları, indirme okları ve üst çubuklar aynı yeşil. Hiçbir şey öne çıkmıyor; 60-30-10'un tam tersi. | Ajan 4 |
| T4 | **Üst kart ekranın ~%40'ı.** Aynı bilgi 3–4 kez tekrarlanıyor (süre, yüzde, kalan, hedef). Liste yalnız 3,5 satır görünüyor. | Ajan 4 |
| T5 | **Oynatma üç yere bölünmüş:** ana kart, yalnız bölüm listesinde olan mini şerit, ayrı PlayerActivity. Ana ekranda mini oynatıcı yok; radyonun tam ekran oynatıcısı hiç yok. | Ajan 4, 5 |
| T6 | **İkon ve buton dili tutarsız.** Ayarlar ikonu dişli değil İngiliz anahtarı (sistem drawable'ı, cihaza göre değişir); geri ikonu "↩"; ekranlarda 5 farklı buton stili var. | Ajan 2, 4 |
| T7 | **Edge-to-edge yok.** Hiçbir Activity'de `EdgeToEdge.enable` yok; API 35 ile 24–34 farklı görünüyor. Predictive back bayrağı yok. | Ajan 5 |
| T8 | `PlayerActivity` 1364 satır (senkron metin, takip, TalkBack eylemleri, tamamlanma sayfası, döndürme). Taşıma riski yüksek. Üç Activity aynı servis yayınını ayrı ayrı yorumluyor. | Ajan 5 |

## 2. Madde madde araştırma bulguları

### 2.1 Takvim üst çubuğa (İstek 1)
- **Nasıl yapılıyor:** M3 "top app bar" (`MaterialToolbar`) sağında en çok 2–3 eylem ikonu. Bizde: 📅 Takvim (Material Symbols `calendar_month`) + ⚙ Ayarlar (`settings`, dişli). 48dp dokunma alanı, accent değil nötr renk (`colorOnSurfaceVariant`).
- Alttaki "Takvimi Görüntüle" tarih/seri kartı kalkar. Seri bilgisi yeni "Bugün" kartına taşınır (§2.3).
- Gece yarısı tarih yenileme Handler'ı yeni karta yönlendirilmeli.
- **Efor:** S.

### 2.2 Renkler ve 60-30-10 (İstek 2)
**Kuralın Material 3'e eşlenmesi (üç ajan uzlaştı):**
- **%60 baskın:** `colorSurface` / pencere zemini; metin `colorOnSurface`, ikincil metin `colorOnSurfaceVariant`.
- **%30 ikincil:** `colorSurfaceContainer*` (kartlar, satırlar, mini oynatıcı, alt sayfa) + `colorSecondaryContainer` (seçili chip, seçili hız, tonal butonlar).
- **%10 vurgu:** `colorPrimary` yalnız **eylem ve ilerleme** için: oynat düğmesi, hedef halkası/çubuğu, senkron vurgu, seçili sekme, çalan satır göstergesi. **Büyük yüzeyler accent ile boyanmaz;** yeşil kart ve yeşil üst çubuklar kalkar.
- Durum renkleri (hedef tuttu/tutmadı, hata) bu oranın dışında, anlamsal kalır.

**Üç palet önerisi (Ajan 2; tüm çiftler WCAG formülüyle hesaplandı, hepsi ≥4,5:1):**

| Palet | Mod | surface (60) | container (30) | primary (10) | onPrimary | onSurface |
|---|---|---|---|---|---|---|
| **A. Gece Lacivert + Mercan** | Koyu | #0E1320 | #1A2133 | #FF8A65 | #3A0B00 | #E6E8EF |
| | Açık | #F7F8FC | #E8EBF4 | #B33A16 | #FFFFFF | #161B29 |
| **B. Zümrüt** (ekip önerisi) | Koyu | #0F1513 | #1A2421 | #4FD8B8 | #00382D | #DEE4E1 |
| | Açık | #F6FAF8 | #E3EDE9 | #006B57 | #FFFFFF | #171D1B |
| **C. Mürdüm + Amber** | Koyu | #141218 | #211F26 | #FFB74D | #452B00 | #E6E1E9 |
| | Açık | #FEF7FF | #F0EAF5 | #8A5100 | #FFFFFF | #1D1B20 |

- **B** bugünkü yeşil kimliği korur, oynat düğmesi metninin kontrastı 2,5'ten 7,4'e çıkar, takvimdeki "yeşil = hedef tuttu" anlamı bozulmaz.
- **A** net bir görsel değişim isteniyorsa ikinci seçenek. **C**'de amber uyarı satırıyla karışabilir.
- **Üretim yöntemi:** Material Theme Builder'a tek "kaynak renk" girilir, "Android Views (XML)" dışa aktarımı açık + koyu şemanın tamamını verir (`colorSurfaceContainer*` dahil).
- **Token stratejisi (Ajan 5, daha az riskli):** Mevcut token adları (`bg_screen`, `accent`…) silinmez, değerleri yeni rollere bağlanır. Böylece layout'lardaki 28+ `@color/accent*` referansı tek seferde döner.
- **Ek seçenek (Ajan 4):** Ayarlar'da Sistem / Açık / Koyu tema seçimi (S) ve birden çok palet arasından seçim. Android 12+ dinamik renk (Material You) **önerilmez**: marka rengi ve 60-30-10 kontrolü kaybolur.
- **Doğrulama:** Lint kontrast hesaplamaz. Ajan 5 önerisi: `colors.xml` + `values-night` çiftlerini denetleyen bir `ColorContrastTest` birim testi + cihazda Accessibility Scanner. Açık mod bugüne kadar cihazda hiç görülmedi.
- **Efor:** M. Java içinde sabit renkler (`WeekBarsView`, `TranscriptFormatter` span'leri) de güncellenmeli.

### 2.3 Spotify tarzı genişleyen oynatıcı (İstek 3, en büyük iş)

**Rakip uygulamalarda nasıl çalışıyor (Ajan 4):**
- Spotify, YouTube Music, Pocket Casts: alt gezinmenin üstünde ~64dp **mini oynatıcı** (kapak, başlık, alt başlık, ▶/❚❚, ince ilerleme çizgisi). Dokununca ya da yukarı kaydırınca tam ekran açılır, aşağı kaydırınca kapanır.
- **Canlı radyo** (TuneIn): zaman çizgisi yok, "CANLI" rozeti var.
- **Spotify Lyrics** bizim senkron metne çok benziyor, ama sözlere ulaşmak iki etkileşim istiyor ve kullanıcılar şikâyetçi. **Apple Podcasts** transkripti doğrudan öne alıyor. Öğrenme uygulaması için metin önce gelmeli.
- Erişilebilirlik: her sürükleme hareketinin dokunma karşılığı olmalı (WCAG 2.5.7): dokun = aç, "⌄ Küçült" düğmesi, tutamaç.

**Android View sisteminde (Java+XML) uygulama yolları:**

| Seçenek | Nasıl | Artı | Eksi | Efor |
|---|---|---|---|---|
| **(a) Sürüklenebilir BottomSheet** | `CoordinatorLayout` + `BottomSheetBehavior`; kapalıyken mini oynatıcı görünür (`peekHeight`), çekince tam ekran; `onSlide(slideOffset)` ile mini çubuk solar, tam içerik belirir. Oynatıcı içeriği bir Fragment'a taşınır, Main ve EpisodeList'te ortak kullanılır. | Gerçek Spotify hissi: parmakla yarıya kadar çekip bırakma | PlayerActivity'nin 1364 satırı Fragment'a taşınır (yüksek risk); senkron metin kaydırmasıyla sheet sürüklemesi çakışır | Radyo M + podcast L ≈ 5–7 gün |
| **(b) Tek Activity** | Tüm ekranlar Fragment | Temiz mimari | En büyük yeniden yazım | **Önerilmez** |
| **(c) Mini oynatıcı + kayarak açılan ekran** | Activity'ler kalır; her ekrana ortak mini oynatıcı; dokununca oynatıcı aşağıdan kayarak açılır (geçiş animasyonu), aşağı kaydırma/geri ile kapanır; radyoya "canlı" düzeni eklenir | Düşük risk; mevcut oynatıcı mantığı yerinde kalır; iç içe kaydırma sorunu yok | Parmakla yarıya kadar sürükleme yok (açılış/kapanış animasyonlu ama tek hamle) | 2–3 gün |
| MotionLayout | Animasyon sahnesi | Esnek animasyon | Bakımı zor, iç içe kaydırma ve TalkBack'te sorunlu | Elendi |

- **Ajan 2 önerisi:** (a), iki aşamada (önce radyo, sonra podcast).
- **Ajan 5 önerisi:** önce (c); sürükleme hareketi şart görülürse ardından (a).
- **PM değerlendirmesi:** Ürün sahibi açıkça "aşağı yukarı genişleyebilir" dedi; bu (a)'yı tarif ediyor. (c) aynı görünümü ve "aç/kapat" hissini verir, ama ekran parmağı takip etmez. Karar ürün sahibinde (§5, S2).

**(a) seçilirse alınacak önlemler:**
- Tam açıkken sheet yalnız tutamaçtan sürüklenir (`setDraggable(false)` / `behavior_draggableOnNestedScroll=false`); metni kaydırırken sheet kapanmaz.
- TalkBack: sheet açıkken arkadaki liste gizlenir (`setUpdateImportantForAccessibilityOnSiblings(true)`), tutamaç `BottomSheetDragHandleView`, açılınca odak başlığa geçer.
- Geri tuşu: manifestte `enableOnBackInvokedCallback="true"`; geri hareketi önce sheet'i küçültür (predictive back desteği Material 1.10'dan beri var).
- Döndürme ve süreç ölümü: sheet durumu korunur; servisten ilk durum gelene kadar mini oynatıcı gizli kalır; `autoplayPending` kuralı (`PlayerActivity.java:308`) korunur.

**Ekranların içeriği (üç ajanın ortak taslağı):**
```
Mini oynatıcı (her ekranın altında, nötr zemin)
┌──────────────────────────────────────────┐
│ ┌──┐ BBC World Service           ( ❚❚ )  │
│ │UK│ ♪ Newshour · ● CANLI                │
│▓▓▓▓▓▓░░░░░░░░░░ (podcast: bölüm ilerlemesi)│
└──────────────────────────────────────────┘

Tam ekran — RADYO                    Tam ekran — PODCAST
┌──────────────────────────────┐     ┌──────────────────────────────┐
│ ⌄       Şu an çalıyor      ⋮ │     │ ⌄ Are microplastics…   ≡  ⋮ │
│        ┌──────────┐          │     │ 6 Minute English · ~B1       │
│        │    UK    │          │     │──────────────────────────────│
│        └──────────┘          │     │  Phil: Hi Becca.             │
│ BBC World Service    ● CANLI │     │ ▌Becca: Hi Phil.  ← vurgu    │
│ Britanya · Haber · ~B2–C1    │     │  Phil: Becca, I've got…      │
│ ♪ Newshour                   │     │                 [Takip et]   │
│   ╭──────╮ Bugün 1 sa 12 dk  │     │──────────────────────────────│
│   │ %30  │ Hedefe 2 sa 48 dk │     │ 0:46 ━━━●──────────── 6:43   │
│   ╰──────╯ 🔥 4 gün seri     │     │ %60 dinlendi · bitince +7 dk │
│                              │     │   [⟲10]   ( ❚❚ )   [⟳10]     │
│ [⏮]      ( ❚❚ )        [⏭]   │     │ [0,75×│0,9×│1×│1,25×]       │
│ ( ☾ Uyku )      ( ✕ Kapat )  │     └──────────────────────────────┘
└──────────────────────────────┘
```

**Ana ekranın yeni düzeni (Ajan 4 + 2):**
- Dev yeşil kart kalkar. Yerine ~88dp **nötr "Bugün" kartı** gelir: 56dp hedef halkası, "Bugün 23 dk / 1 sa", "Hedefe 37 dk kaldı", "🔥 4 gün seri". Karta dokununca takvim açılır.
- Günlük hedef uygulamanın kalbi, kaybolmamalı. Kart kaydırınca kaybolursa üst çubukta ince bir hedef çizgisi kalır.
- Liste 3,5 satırdan 6–7 satıra çıkar.
- İstasyon satırındaki ▶ ikonu kalkar; satırın tamamı dokunulabilir; yalnız çalan satırda accent "çalıyor" göstergesi.
- İstasyona dokununca çalma başlar ve oynatıcı açılır.

**Mimari hazırlık (Ajan 5 + 4, uzlaşı):** Yeni oynatıcı servis yayınına doğrudan bağlanmamalı. Ortak bir `PlaybackStateStore` (LiveData) üç Activity'deki kopyaları birleştirir. Tur 5'te veri kaynağı `MediaController`'a dönerken UI yeniden yazılmaz. Davranış değişmez; ~1 gün.

### 2.4 Butonlar (İstek 4)
- **Material sürümü:** Mevcut `material` 1.10.0, Material 3 için yeterli. Yükseltme önerisi: **1.12.0** (bileşen varsayılanları `surfaceContainer` rollerine geçti, predictive back düzeltmeleri; en az risk) ya da 1.13.0 (compileSdk 35 ile uyumlu, bağlı buton grubu getiriyor). Gradle değişikliği Backend'in alanı; uygulama turunda doğrulanacak.
- **M3 buton hiyerarşisi:** ekranda tek **Filled** (ana eylem) → **Tonal** → **Outlined/Text** → **Icon button**. Köşe ölçeği tek: kart 16dp, düğme hap şekli, chip 8dp.

| Mevcut | Yeni |
|---|---|
| Oynatıcıdaki oynat (yuvarlatılmış kare) | Daire biçimli büyük FAB ya da 72–80dp `IconButton.Filled` (Spotify gibi) |
| ⟲10 / ⟳10 (metin + ikon) | Tonal icon button, Material Symbols `replay_10` / `forward_10` |
| Hız seçici | Segmented button (yapı zaten bu; renkler palete bağlanır) |
| Bölge/hedef/seviye chip'leri | `Widget.Material3.Chip.Filter`, seçili = `secondaryContainer` |
| Ayarlar (anahtar) / geri (↩) | Kendi vektörlerimiz: `settings` (dişli), `arrow_back` |
| İstasyon satırındaki ▶ | Kalkar; satır dokunulabilir, çalan satırda gösterge |
| "Kaydet" | Filled (kontrast düzelir) |
| İkincil eylemler (Yeniden dene, Takip et, Gizle) | Önceliğe göre Outlined / Tonal / Text |

- İkonlar: Material Symbols Rounded (Apache 2.0), Android Studio "Vector Asset" ile vektör XML; bağımlılık eklemez.
- Ortak stiller `values/styles.xml`'e (`Widget.RadioTimer.*`) ve şekil token'larına toplanır.
- **Efor:** M.

### 2.5 "MMC" imzası (İstek 5)
- **Öneri (üç ajan uzlaştı):** Ayarlar'ın sonunda **"Hakkında"** kartı: sürüm, "Yapımcı: MMC", içerik kaynakları ve telif notu. Altında soluk bir alt bilgi satırı: "Radyo Zamanlayıcı 1.0 · MMC".
- **İsteğe bağlı açılış ekranı markası:** SplashScreen API `windowSplashScreenBrandingImage`. Yalnız Android 12+'da görünür, `core-splashscreen` bağımlılığı ister, Google genel kullanımda önermez.
- **Önerilmeyenler:** uygulama ikonuna imza (küçük boyutta okunmaz), her ekrana filigran.
- **Efor:** S.

## 3. Sıralama: Adım 1 ⇄ Tur 5 (MediaSession)
- **Ajan 4:** Önce Adım 1. Ürün sahibinin her gün gördüğü yer uygulama ekranı; bildirim kontrolleri en azını zaten sağlıyor.
- **Ajan 5:** Faz A (tema, butonlar, üst çubuk, imza) Tur 5'ten bağımsız, hemen yapılabilir. Genişleyen oynatıcıyı Tur 5'ten sonra yapmak bildirim/kilit ekranı dokunuş hedefinin iki kez yazılmasını önler. Oynatıcı önce istenirse ek maliyet Tur 5'te ~0,5–1 gün.
- **PM sentezi:** Fark küçük (~0,5–1 gün). Ürün sahibinin önceliği arayüz olduğu için önerilen sıra: **Faz A → B0 → Faz B → Tur 5.** B0 ortak durum deposu sayesinde Tur 5'te UI yeniden yazılmaz.

## 4. Önerilen fazlar (kodlama hazırlığı)

| Faz | İçerik | Sahipler | Efor | Bağımlılık |
|---|---|---|---|---|
| **A — Görsel temel** | Seçilen palet (açık + koyu, tüm M3 rolleri temada), token değerleri, `ColorContrastTest`; Material yükseltmesi (1.12.0); edge-to-edge tüm Activity'lerde; `MaterialToolbar` + 📅/⚙ ikonları; "Bugün" kartı (halka + seri), tarih kartının kaldırılması; ortak buton/chip stilleri ve ikon vektörleri; Hakkında + "MMC" imzası; (isteğe bağlı) Sistem/Açık/Koyu seçimi | UI + Backend (gradle, `PreferenceHelper` tema anahtarı, test) | 2–3 gün | — |
| **B0 — Ortak oynatma durumu** | `PlaybackStateStore` (LiveData) servis yayınını tek yerde yorumlar; Main/EpisodeList/Player buna bağlanır; davranış değişmez | Backend + UI | ~1 gün | A'dan bağımsız |
| **B — Genişleyen oynatıcı** | Her ekranda mini oynatıcı; istasyona/bölüme dokununca açılan tam ekran oynatıcı; radyo "canlı" düzeni (rozet, şu an çalan, hedef halkası, uyku, önceki/sonraki istasyon, Kapat); podcast düzeni (metin önce); erişilebilirlik (dokunma karşılıkları, odak, arka planı gizleme); predictive back | UI (+ Backend: bildirim hedefi, `StationRepository` önceki/sonraki) | (c) 2–3 gün · (a) 5–7 gün | B0 |
| **Tur 5** | MediaSessionService, kilit ekranı/Bluetooth, Media3 yükseltmesi; `PlaybackStateStore` kaynağı `MediaController`'a döner | Backend | — | B0 |

**Her fazda korunacaklar (gerileme listesi, Ajan 5):**
- Bildirimden oynatıcıya geçiş (`RadioService.java:1095-1123`, `:1204`)
- Hatırlatmanın "Dinlemeye başla" eylemi (`ReminderReceiver.java:133-136`, `MainActivity.java:335-342`)
- Tamamlanma sayfası (`PlayerActivity.java:567`, `:1274-1325`)
- Mini oynatıcı ve kredi Snackbar'ı (`EpisodeListActivity.java:386-429`)
- Seri metni, uyku zamanlayıcı, senkron metin + TalkBack eylemleri, döndürme

**Doğrulama planı:**
- Her fazda aynı ekranların görüntüsü: açık/koyu mod × Redmi (API 35) + emülatör (API 34); `cmd uimode night yes|no`, `font_scale 1.3`.
- `uiautomator dump` ile `content-desc`, 48dp dokunma hedefleri, sheet açıkken arka planın gizlenmesi.
- Gerileme senaryoları: bildirimden açma, hatırlatma, tamamlanma, döndürme, "Etkinlikleri tutma" + `am kill`, uçak modu, TalkBack, Accessibility Scanner.

## 5. Ürün sahibinin kararı gereken sorular
- **S1 — Palet:** A (Lacivert + Mercan) · **B (Zümrüt, ekip önerisi)** · C (Mürdüm + Amber) · ya da kullanıcının seçebileceği birden çok palet.
- **S2 — Oynatıcı türü:** (a) parmakla sürüklenen gerçek bottom sheet (Spotify'ın aynısı, 5–7 gün, yüksek risk) · (c) mini oynatıcı + kayarak açılan ekran (2–3 gün, düşük risk, sürükleme hissi yok).
- **S3 — Sıra:** **Faz A → B0 → B → Tur 5 (PM önerisi)** · ya da Faz A → Tur 5 → B (Ajan 5'in teknik önerisi).
- **S4 — Küçük seçimler (varsayılanlar PM önerisi):** Tema seçimi (Sistem/Açık/Koyu) Ayarlar'a eklensin mi (öneri: evet). Açılış ekranında MMC markası (öneri: hayır, yalnız Hakkında + alt bilgi). İstasyona dokununca oynatıcı her seferinde açılsın mı (öneri: evet).

Kararlar gelince bu doküman `docs/adim1-kararlar.md` karar dokümanına dönüştürülür (dosya sahipliği, sözleşme, faz kabul kriterleri) ve kodlama Faz A ile başlar.

## Kaynaklar (ajan raporlarından seçme)
- Material 3 renk rolleri ve Theme Builder: https://m3.material.io/styles/color/roles · https://material-foundation.github.io/material-theme-builder/
- BottomSheet (Views): https://github.com/material-components/material-components-android/blob/master/docs/components/BottomSheet.md
- M3 butonlar: https://m3.material.io/components/all-buttons
- Edge-to-edge (Views): https://developer.android.com/develop/ui/views/layout/edge-to-edge
- Predictive back: https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture
- SplashScreen API: https://developer.android.com/develop/ui/views/launch/splash-screen
- WCAG 2.5.7 sürükleme hareketleri: https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements
- Ajanların tam raporları (çalışma kopyası): `docs/adim1-ekler/` (ajan raporları + mevcut ekran görüntüleri).

## 6. Ürün sahibinin yanıtları (2026-12-03)
S1: birden çok palet, kullanıcı seçer (mod + palet) · S2: sürüklenebilir bottom sheet · S3: Faz A → Tur 5 → Faz B · S4: tema modu, açılış ekranında MMC, dokununca oynatıcı — hepsi evet. Bağlayıcı karar dokümanı: `docs/adim1-kararlar.md`.
