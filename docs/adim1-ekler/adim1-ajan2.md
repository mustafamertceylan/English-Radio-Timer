# Adım 1 — Ajan 2 (Arayüz Sorumlusu) araştırma raporu

Tarih: 2026-12-03 · Dal: `tur3` (HEAD 2ce1411) · Bu turda kod değişmedi.

## 0. Mevcut durum (kod + ekran görüntüleri)

- Tema: `Theme.Material3.DayNight.NoActionBar` (values ve values-night aynı), yalnız `colorPrimary=@color/accent (#00B894)`, `colorOnPrimary=#FFFFFF`, `colorSecondaryContainer=accent_tint` ayarlı. Diğer M3 rolleri (surface, surfaceContainer*, onSurfaceVariant, outline…) **varsayılan mor M3 paletinden** geliyor. Chip/ToggleGroup'taki yeşilimsi seçili zemin bundan.
- Material Components **1.10.0** (`gradle/libs.versions.toml`). M3 temaları 1.5.0'dan beri var, yani tema için sürüm yeterli.
- Ana ekran (01/02): üstte "Radyo Zamanlayıcı" başlığı + `@android:drawable/ic_menu_manage` (anahtar ikonu, sistem drawable'ı, accent renkli). Altında ekranın ~%30'unu kaplayan **tam accent renkli** `nowPlayingCard`. Sonra sekmeler, bölge chip'leri, liste. En altta `dateCard` ("Perşembe, 3 Aralık 2026 · Seriyi bugün başlat · Takvimi Görüntüle →").
- Oynatıcı (07): accent_strong renkli özel üst çubuk, metin, alt panel (slider, ⟲10/⟳10 TextButton.Icon, FAB oynat, OutlinedButton'lu `MaterialButtonToggleGroup` hız seçimi).
- Mini oynatıcı (`view_mini_player.xml`) yalnız `EpisodeListActivity`'de var (06). Gövdeye dokununca PlayerActivity açılıyor; radyoda tam ekran oynatıcı yok.
- Üst çubuklar her Activity'de elle yapılmış `LinearLayout`'lar, geri ikonu `ic_menu_revert` (sistem). `MaterialToolbar` kullanılmıyor.
- Insets her Activity'de `ViewCompat.setOnApplyWindowInsetsListener` ile elle uygulanıyor. Predictive back için manifest bayrağı yok. Yalnız SettingsActivity'de `OnBackPressedCallback` var.

**Kontrast bulgusu (önemli):** Mevcut `on_accent #FFFFFF` / `accent #00B894` = **2,5:1**. Ana kartın bütün beyaz metinleri ("Duraklatıldı", "Hedefe 1 sa kaldı", "Hedef: 1 sa") ve Ayarlar'daki "Kaydet" butonu WCAG 4,5:1'i karşılamıyor (büyük metin için 3:1'i bile karşılamıyor). Açık modda accent metin/ikon da zemin üstünde 2,4:1. 60-30-10'a geçiş bu sorunu da çözmeli.

---

## Madde 3 — Spotify tarzı genişleyen oynatıcı (en büyük iş)

### Seçenekler

| Yol | Nasıl | Artılar | Eksiler |
|---|---|---|---|
| **A. CoordinatorLayout + BottomSheetBehavior (standart, modal değil)** | Kök `CoordinatorLayout`. İçerik + alt sayfa (`app:layout_behavior=...BottomSheetBehavior`). `peekHeight` = mini oynatıcı (64dp + nav bar inseti), `STATE_EXPANDED` = tam ekran. `BottomSheetCallback.onSlide(slideOffset)` ile mini çubuğun alfası `1-offset*3`, tam içeriğin alfası `offset`, kapak/başlık ölçeği. | Spotify/YouTube Music/Pocket Casts'in View dönemindeki standart yolu. Sürükleme, fırlatma, yarı yol bırakma ve durum kaydı (`saveFlags`) hazır. **1.10.0'dan beri predictive back desteği var** (`startBackProgress/updateBackProgress/handleBackInvoked`). Ek bağımlılık yok. Erişilebilirlikte "genişlet/daralt" eylemleri hazır. | İç içe kaydırma çatışması: senkron metnin `NestedScrollView`'u sayfanın içindeyken aşağı kaydırma sayfayı kapatmaya kalkar (çözüm aşağıda). Sayfa her Activity'de ayrı ayrı barındırılmalı (Main + EpisodeList). |
| **B. MotionLayout** (ConstraintLayout 2.1.4 zaten var) | Mini ⇄ tam iki ConstraintSet, `OnSwipe` ile geçiş. | Kapağın köşeden ortaya "uçması" gibi en akıcı ve en özelleştirilebilir animasyon. | XML MotionScene bakımı zor, Java tarafında hata ayıklaması güç. İç içe kaydırma (RecyclerView/NestedScrollView) ile `OnSwipe` çakışır. Durum kaydı ve predictive back elle yazılır. TalkBack desteği yok. Bu ekipte riskli. |
| **C. Ayrı Activity + paylaşılan öğe geçişi** (bugünkü PlayerActivity + `ActivityOptionsCompat.makeSceneTransitionAnimation`) | Mini çubuk → PlayerActivity, `transitionName` ile kapak/başlık geçişi. Kapatma aşağı kaydırma jestiyle (`SwipeDismiss` veya kendi `ViewDragHelper`'ımız). | En az refaktör. PlayerActivity'nin 1364 satırı yerinde kalır. Notification/deep link'ler aynı kalır. | Parmakla "yarıya kadar çekip bırakma" gerçek değil, yalnız animasyonla açılıyor (Spotify hissi zayıf). İki pencere olduğu için arka plan ekranı canlı görünmez. Paylaşılan öğe geçişi MIUI'de zaman zaman titrer. |

### Öneri: A (BottomSheetBehavior) + oynatıcı içeriğinin Fragment'a taşınması (iki aşamalı)

**Aşama 3a (M):** Radyo için. `MainActivity` kökü `CoordinatorLayout` olur, alt sayfa `view_player_sheet.xml` eklenir:
- Mini katman (peek): istasyon rozeti, ad, "♪ şu an çalan" (kayan tek satır), oynat/duraklat IconButton, altında 2dp hedef ilerleme çizgisi. Spotify'daki ince ilerleme çizgisinin karşılığı günlük hedef ilerlemesi olur.
- Tam katman: büyük rozet/"kapak" kutusu, istasyon adı + bölge + "Tür · ~Seviye", şu an çalan, durum (Bağlanıyor/Arabellek/Hata + Yeniden dene), **büyük günlük hedef halkası** (`CircularProgressIndicator`: "1 sa 12 dk / 4 sa · %30 · Hedefe 2 sa 48 dk kaldı"), büyük oynat FAB'ı, önceki/sonraki istasyon (aynı bölge listesinde), uyku zamanlayıcı chip'i ("Uyku: 14 dk"), Kapat (durdur).
- Bugünkü `nowPlayingCard` **kaldırılır**. Hedef bilgisi üst çubuğun altındaki ince "bugün" şeridine ve sayfaya taşınır (Madde 1). Liste ekranın çoğunu kaplar (60-30-10'a da uyar).
- İstasyona dokununca: `PLAY_STATION` gönder + `behavior.setState(STATE_EXPANDED)` (ürün sahibi "oynatıcı ekranı gelmeli" dedi). Aynı istasyon zaten çalıyorsa yalnız genişlet.
- Hiçbir şey çalmıyorsa ve son istasyon yoksa `STATE_HIDDEN` (`isHideable=true`). Duraklatılmış ama oturum varsa peek.

**Aşama 3b (L):** Podcast. PlayerActivity'nin metin/kontrol mantığı `EpisodePlayerFragment`'a (veya View tabanlı `EpisodePlayerController` sınıfına) taşınır. Aynı alt sayfa `media_type=episode` olduğunda bu içeriği gösterir. Sayfa barındırma ortak bir `PlayerSheetController` (Java sınıfı) ile hem `MainActivity` hem `EpisodeListActivity`'de kullanılır. Böylece EpisodeList'teki eski `view_mini_player` kalkar.
- Geçiş dönemi seçeneği (risk azaltma): 3a'dan sonra podcast için mini çubuğa dokunmak bir süre PlayerActivity'yi (C yolu: aşağıdan kayan pencere animasyonu ile) açmaya devam edebilir. Ana ekranda radyo sayfası, podcast'te Activity olur ve ürün sahibi farkı görmeyebilir.

### İç içe kaydırma (senkron metin) çözümü
- BottomSheetBehavior yalnız **ilk** nested-scroll çocuğunu izler. Metin `NestedScrollView`'u tepedeyken aşağı çekmek sayfayı daraltır. Bu, Spotify'ın şarkı sözü kartındaki davranışın aynısı ve kabul edilebilir. Ama metin ortasında yukarı/aşağı okurken sayfa kıpırdamamalı.
- Öneri: tam modda sürükleme yalnız tutamaç + üst başlık alanından. `onStateChanged(EXPANDED)` → `behavior.setDraggable(false)`. Başlık alanına `OnTouchListener` konur, aşağı sürüklemede `setDraggable(true)`. Alternatif: Material 1.12+'da `behavior_draggableOnNestedScroll=false` (sürümde doğrulanmalı).
- Dokun-atla ve uzun basma seçimi metin içinde kaldığı için etkilenmez. "Takip et" butonu sayfa içi `FrameLayout`'ta aynen kalır.

### Radyo ile podcast'te sayfada ne gösterilir

| Alan | Radyo (canlı) | Podcast |
|---|---|---|
| Mini başlık | İstasyon adı | Bölüm başlığı |
| Mini alt satır | ♪ şu an çalan / durum | Dizi adı · durum |
| Mini ilerleme çizgisi | Günlük hedef % | Bölüm konumu |
| Tam gövde | Rozet kutusu + hedef halkası + şu an çalan | Senkron metin (bugünkü PlayerActivity gövdesi) |
| Kontroller | Önceki/Oynat/Sonraki istasyon, Uyku, Kapat | ⟲10 / Oynat / ⟳10, hız segmenti, Metin göster/gizle, ⋮ |
| Slider | Yok (canlı), "CANLI" rozeti | Var |
| Tamamlanma sayfası | Yok | Bugünkü `sheet_episode_done` (BottomSheetDialog) aynen kalır |

### Geri tuşu / predictive back
- Manifest `<application android:enableOnBackInvokedCallback="true">`. API 33-35'te sistem geri animasyonlarına katılmak için gerekli; targetSdk 36'da varsayılan olur.
- `OnBackPressedCallback(enabled = sheet EXPANDED)`: `handleOnBackStarted → behavior.startBackProgress(e)`, `handleOnBackProgressed → updateBackProgress`, `handleOnBackPressed → handleBackInvoked()` (daraltır), `handleOnBackCancelled → cancelBackProgress`. Daraltılmışken callback kapalı, geri tuşu normal davranır.
- Bildirime dokunma: `PendingIntent` → `MainActivity` + `EXTRA_EXPAND_PLAYER`. `onNewIntent`'te sayfa genişler. PlayerActivity'yi bekleyen intent'ler 3b'de yönlendirilir.

### Sistem çubukları (targetSdk 35, edge-to-edge zorunlu)
- `EdgeToEdge.enable(this)` (activity 1.10.1 var). Peek = `64dp + navigationBars().bottom`, insets dinleyicisinde `behavior.setPeekHeight(...)`. Liste `RecyclerView`'una `paddingBottom = peek` + `clipToPadding=false` (son satır mini çubuğun altında kalmasın).
- Tam modda sayfa içeriği `statusBars().top` kadar üst dolgu alır. Mini → tam geçişte durum çubuğu ikon rengi `WindowInsetsControllerCompat.setAppearanceLightStatusBars` ile değiştirilir (sayfa koyu zeminliyse).
- Sayfa zemini `colorSurfaceContainerHigh`, üst köşeler 28dp (`ShapeAppearance.Material3.Corner.ExtraLarge`), tam modda köşeler 0'a interpolasyon (`MaterialShapeDrawable.setInterpolation`). BottomSheetBehavior bunu `shouldRemoveExpandedCorners` ile kendisi yapıyor (1.10+).

### ASCII taslak

```
Mini (peek, daraltılmış) — ana ekranın altı
┌──────────────────────────────────────────┐
│ ...istasyon listesi...                   │
├──────────────────────────────────────────┤  ← surfaceContainerHigh, 28dp köşe
│ ┌──┐ BBC World Service            ( ▶ ) │
│ │UK│ ♪ Newshour · Çalıyor                │
│ └──┘                                     │
│▓▓▓▓▓▓▓▓░░░░░░░░░░░░░░░░░░░░ (hedef %30)  │  ← 2dp, primary
├──────────────────────────────────────────┤
│        ■        ●        ◀   (nav bar)   │
└──────────────────────────────────────────┘

Tam ekran — RADYO
┌──────────────────────────────────────────┐
│  ⌄            Şu an çalıyor          ⋮   │  ← tutamaç + daralt
│                                          │
│            ┌──────────────┐              │
│            │      UK      │  (rozet/     │
│            │   BBC  WS    │   kapak)     │
│            └──────────────┘              │
│   BBC World Service              ● CANLI │
│   Britanya · Haber · ~B2–C1              │
│   ♪ Newshour                             │
│                                          │
│        ╭───────────╮                     │
│        │  1 sa 12  │   Bugün             │
│        │   / 4 sa  │   Hedefe 2 sa 48 dk │
│        ╰───────────╯   %30               │
│                                          │
│     [⏮]      ( ⏸ büyük )      [⏭]        │
│                                          │
│   ( ☾ Uyku: 14 dk )   ( ✕ Kapat )        │  ← tonal / outlined
└──────────────────────────────────────────┘

Tam ekran — PODCAST
┌──────────────────────────────────────────┐
│  ⌄  Are microplastics harming us?  ≡  ⋮  │
│  6 Minute English · Bugün 12 dk / 1 sa   │
│──────────────────────────────────────────│
│  Phil: Hi Becca.                         │
│ ▌Becca: Hi Phil.      ← çalan paragraf   │
│  Phil: Becca, I've got a question...     │
│                          [ Takip et ]    │
│──────────────────────────────────────────│
│  0:46 ━━━━●──────────────────── 6:43     │
│  Bitince +6 dk 43 sn eklenecek           │
│     [⟲10]      ( ⏸ )      [⟳10]          │
│  [0,75×│0,9×│ 1× │1,25×]  (segmented)    │
└──────────────────────────────────────────┘
```

**Etkilenen dosyalar:** `activity_main.xml` (yeniden yapı), yeni `view_player_sheet.xml`, `MainActivity.java` (kart kodu → sayfa kontrolcüsü), yeni `PlayerSheetController.java`. 3b'de `PlayerActivity.java` → Fragment/Controller, `activity_player.xml` bölünür, `EpisodeListActivity` + `activity_episode_list.xml`, `view_mini_player.xml` (silinir), `strings.xml`, `AndroidManifest.xml` (back bayrağı). Backend: `RadioService` bildirim PendingIntent hedefi (Ajan 3), önceki/sonraki istasyon için `StationRepository` yardımcısı.
**Efor:** 3a **M**, 3b **L**. **Riskler:** iç içe kaydırma, PlayerActivity'nin TalkBack özel eylemleri ve döndürmede durum korumanın Fragment'a taşınması, iki Activity'de sayfa durum senkronu (onResume'da `ACTION_REQUEST_STATE` zaten var), MIUI'de geri jesti. Cihazda mutlaka denenmeli.

---

## Madde 2 — Renk temaları ve 60-30-10

### Eşleme (Material 3 rolleri)
- **%60 baskın:** `colorSurface` / `android:windowBackground` (ekran zemini, liste zemini). Metin `colorOnSurface`, ikincil metin `colorOnSurfaceVariant`.
- **%30 ikincil:** `colorSurfaceContainer` / `…Low` / `…High` (kartlar, istasyon satırları, mini oynatıcı, alt sayfa, chip zemini) + `colorSecondaryContainer` (seçili chip, seçili hız segmenti, tonal butonlar).
- **%10 vurgu:** `colorPrimary` yalnız **eylem ve durum** için: oynat FAB'ı, ilerleme çubuğu/halkası, seçili sekme göstergesi, çalan satır göstergesi, senkron vurgu çubuğu, "Kaydet". **Büyük yüzeyler accent ile boyanmaz.** Bugünkü tam yeşil kart ve yeşil üst çubuklar kalkar, yerlerine surfaceContainer ve primary metin/ikon gelir.
- Durum renkleri (`goal_reached`, `goal_missed`, `error`) %10'un dışında, anlamsal renk olarak kalır. Ama `goal_reached` = primary olmamalı. Takvimde yeşil anlamını korumak için ayrı bir `success` tonu kullanılmalı (palet A/C'de zorunlu, B'de primary ile aynı aileden).

### Material Theme Builder yaklaşımı
1. https://material-foundation.github.io/material-theme-builder/ adresinde tek bir "kaynak renk" (seed) girilir. Builder tonal paletlerden açık + koyu şemayı üretir.
2. **Export → "Android Views (XML)"** `values/colors.xml` + `values/themes.xml` + `values-night/themes.xml` verir (`md_theme_*` renkleri, `colorSurfaceContainer*` dahil).
3. Bizim semantik token'larımız (`bg_screen`, `bg_card`, `accent`…) silinmez. **Takma ad** olarak yeni rollere bağlanır (aşağıdaki tablo), böylece layout'lardaki 28+ `@color/accent*` referansı tek seferde döner. Sonraki turda layout'lar `?attr/colorSurfaceContainer` gibi tema özniteliklerine taşınabilir.
4. Builder'daki "Contrast: Medium" seçeneği bizim 4,5:1 hedefimize yardımcı olur.

### Somut paletler (hepsi hesaplandı: WCAG 2.x göreli parlaklık formülü)

Rol sırası: surface (60) · surfaceContainer (30) · surfaceContainerHigh (30, sayfa/kart) · primary (10) · onPrimary · onSurface · onSurfaceVariant

**Palet A — "Gece Lacivert + Mercan"** (sıcak vurgu, radyo/gece dinleme hissi, mevcut yeşilden net kopuş)
| | surface | cont | contHigh | primary | onPrimary | onSurface | onSurfVar |
|---|---|---|---|---|---|---|---|
| Koyu | #0E1320 | #1A2133 | #242C40 | #FF8A65 | #3A0B00 | #E6E8EF | #A9B0C2 |
| Açık | #F7F8FC | #E8EBF4 | #DDE1EC | #B33A16 | #FFFFFF | #161B29 | #4A5166 |

Kontrast (koyu / açık): onSurface/surface 15,1 / 16,2 · onSurfVar/surface 8,5 / 7,4 · onSurfVar/contHigh 6,4 / 6,0 · primary metin/surface 8,0 / 5,6 · primary/contHigh 6,0 / **4,5** (sınırda) · onPrimary/primary 7,4 / 5,9. Hepsi ≥4,5.

**Palet B — "Zümrüt" (önerilen: marka sürekliliği)** (bugünkü yeşil kimliği korur ama kontrastı düzeltir)
| | surface | cont | contHigh | primary | onPrimary | onSurface | onSurfVar |
|---|---|---|---|---|---|---|---|
| Koyu | #0F1513 | #1A2421 | #24302C | #4FD8B8 | #00382D | #DEE4E1 | #A8B5B0 |
| Açık | #F6FAF8 | #E3EDE9 | #D7E3DE | #006B57 | #FFFFFF | #171D1B | #3F4945 |

Kontrast (koyu / açık): onSurface/surface 14,3 / 16,2 · onSurfVar/surface 8,7 / 8,9 · onSurfVar/contHigh 6,5 / 7,1 · primary/surface 10,4 / 6,2 · primary/contHigh 7,7 / 4,9 · onPrimary/primary 7,4 / 6,5. Hepsi ≥4,5. (Bugün 2,5 olan oynat butonu metni 7,4'e çıkar.)
Ek: secondaryContainer koyu #2E4A42 / açık #C9E9DE, success = primary ailesi, goal_missed koyu #FFB4A9 / açık #BA1A1A.

**Palet C — "Mürdüm + Amber"** (M3 varsayılan nötrlerine yakın, sıcak altın vurgu)
| | surface | cont | contHigh | primary | onPrimary | onSurface | onSurfVar |
|---|---|---|---|---|---|---|---|
| Koyu | #141218 | #211F26 | #2B2930 | #FFB74D | #452B00 | #E6E1E9 | #CAC4D0 |
| Açık | #FEF7FF | #F0EAF5 | #E6E0EB | #8A5100 | #FFFFFF | #1D1B20 | #49454F |

Kontrast (koyu / açık): onSurface/surface 14,4 / 16,2 · onSurfVar/surface 10,9 / 8,9 · onSurfVar/contHigh 8,4 / 7,2 · primary/surface 10,7 / 6,1 · primary/contHigh 8,3 / 5,0 · onPrimary/primary 7,6 / 6,4. Hepsi ≥4,5. Not: amber, uyarı satırı (`warning_bg`) ile karışabilir. Uyarı rengi maviye/nötre çekilmeli.

Karşılaştırma için bugünkü değerler: onPrimary/primary **2,5** (koyu ve açık), açıkta primary metin/zemin **2,4**, açıkta text_secondary/bg 4,9.

**Önerim B.** Kullanıcının alıştığı yeşil kimlik korunur, kontrast sorunları kapanır, takvimdeki "yeşil = tuttu" anlamı bozulmaz. Ürün sahibi "renk temaları değişecek" diye net bir değişim istiyorsa A ikinci seçenek olarak sunulmalı. İsteğe bağlı: Ayarlar'da "Tema: Sistem / Açık / Koyu" seçimi (`AppCompatDelegate.setDefaultNightMode`) S eforlu ek iş. Android 12+ dinamik renk (Material You) önerilmez, çünkü marka rengi ve 60-30-10 kontrolü kaybolur.

### Mevcut token → yeni rol eşlemesi
| Mevcut token | Yeni rol |
|---|---|
| `bg_screen` | `colorSurface` (= windowBackground) |
| `bg_card`, `panel_bg` | `colorSurfaceContainer` (kart), sayfa/mini oynatıcı `colorSurfaceContainerHigh` |
| `text_primary` | `colorOnSurface` |
| `text_secondary`, `text_tertiary`, `transcript_heading` | `colorOnSurfaceVariant` (tertiary ayrı ton olarak kalabilir ama ≥4,5 doğrulanmalı) |
| `accent`, `accent_strong`, `accent_strong_text`, `transcript_speaker` | `colorPrimary` (koyu/açık için ayrı değer zaten tema ile çözülür, `accent_strong*` ikilemi kalkar) |
| `on_accent`, `on_accent_secondary` | `colorOnPrimary` |
| `accent_tint`, `transcript_selection` | `colorSecondaryContainer` / primary %25 alfa |
| `progress_track`, `divider`, `input_stroke` | `colorSurfaceContainerHighest` / `colorOutlineVariant` / `colorOutline` |
| `input_bg` | `colorSurfaceContainerHighest` |
| `goal_reached` / `goal_missed` / `error` | ayrı `success` / `colorErrorContainer`-tonu / `colorError` |
| `badge_*`, `warning_*`, `transcript_highlight` | `colorTertiaryContainer`/`onTertiaryContainer` ailesi (rozetler), uyarı ve vurgu kendi semantik token'ı olarak kalır |

**Etkilenen dosyalar:** `values/colors.xml`, `values-night/colors.xml`, `values/themes.xml`, `values-night/themes.xml`, `drawable/bg_*.xml`, `custom_progress_bar.xml`, `WeekBarsView.java` (renkleri koddan okuyor), `TranscriptFormatter.java` (span renkleri), tüm layout'larda `accent_strong` zeminli üst çubuklar. **Efor:** M. **Risk:** gözden kaçan sabit renkler (Java içindeki `Color.parseColor`/`getColor`), açık modun hiç cihazda görülmemiş olması (ekran görüntülerinin hepsi koyu). Lint `ColorContrast` yok, kontrast elle doğrulanmalı.

---

## Madde 4 — Butonlar (Material 3 buton ailesi)

**Sürüm:** `Theme.Material3` için en az 1.5.0 yeterli, 1.10.0 yeterli. Ancak **1.12.0'a yükseltme önerilir**: 1.11 ile bileşen varsayılanları ton tabanlı `surfaceContainer*` rollerine geçti (bizim 60-30 eşlememizin bileşenlerde otomatik işlemesi için), ayrıca predictive back düzeltmeleri. 1.13.0 compileSdk 35 ile derleniyor, minSdk 21 istiyor (bizde 35/24, uyumlu). `MaterialButtonGroup`, `MaterialSplitButton` ekliyor. "Expressive" (şekil değiştiren) stiller 1.14'te. **Öneri: 1.12.0** (en az risk). Connected button group istenirse 1.13.0. Ajan 3 (gradle sahibi) ile birlikte karar verilmeli. Lint/R8 etkisi küçük.

| Mevcut | Yeni bileşen | Not |
|---|---|---|
| Ayarlar ikonu (`ic_menu_manage` anahtar, sistem drawable) | `MaterialToolbar` menü öğesi, Material Symbols **"settings" (dişli)** vektörü, `colorOnSurfaceVariant` | Sistem drawable'ları cihaza göre değişir, kendi vektörümüz şart |
| Takvim girişi ("Takvimi Görüntüle →" metin linki) | Toolbar menü öğesi, Symbols **"calendar_month"** | Madde 1 |
| Ana karttaki ▶ (32dp ImageView) ve ☾ | Sayfaya taşınır: oynat = **FAB (Large, 96dp)** veya `Widget.Material3.Button.IconButton.Filled` 72dp. Uyku = **Tonal button + ikon** ("☾ Uyku: 14 dk") | ImageView yerine buton: dokunma alanı, ripple ve TalkBack rolü otomatik |
| Mini oynatıcı ▶/⏸ (ImageButton) | `Widget.Material3.Button.IconButton` (standart, 48dp) | |
| Oynatıcı FAB (mevcut, yuvarlatılmış kare) | **FAB (Large)** ya da daire `IconButton.Filled` 80dp, Spotify gibi dairesel. `shapeAppearance` %50 | |
| ⟲10 / ⟳10 (TextButton.Icon) | `IconButton.Filled.Tonal` veya standart IconButton, Symbols **"replay_10" / "forward_10"** (içinde rakam olan ikonlar, metin yerine) + `contentDescription` | Bugünkü "⟲ 10" metin + ikon karışımı daha temiz olur |
| Hız seçici (`MaterialButtonToggleGroup` + OutlinedButton) | **Segmented button**: M3'te tam olarak bu (`MaterialButtonToggleGroup`, `app:singleSelection`, `selectionRequired`). Stil `Widget.Material3.Button.OutlinedButton` kalır, seçili zemin `secondaryContainer`. 1.13'te `MaterialButtonGroup` (connected) | Yapı doğru, yalnız renk ve 40dp yükseklik |
| Bölge chip'leri, hedef chip'leri, seviye chip'leri | **Filter chip** (`Widget.Material3.Chip.Filter`), seçili = `secondaryContainer` + onay işareti. Kenarlık seçilmeyende `outlineVariant` | Bugünkü varsayılan mor-türevi seçili zemin palete bağlanır |
| İstasyon satırındaki ▶ (ImageView, accent) | Satırın tamamı tıklanabilir kalır. Sol rozet **"kapak" kutusu** (40dp, `surfaceContainerHighest`), sağda durum: çalıyorsa animasyonlu ekolayzır/"çalıyor" ikonu primary, değilse ikon yok **veya** standart `IconButton` (more_vert: favori/paylaş ileride) | Spotify/Pocket Casts listelerinde satır başında oynat ikonu yok. Satıra dokunma oynatıcıyı açıyor (Madde 3) |
| "Kaydet" (filled, accent zemin beyaz yazı) | **Filled button** (primary/onPrimary, kontrast düzelir). Ayarlar zaten anında/geri tuşunda kaydediyor, bu yüzden toolbar'da "Kaydet" text button'a dönüşebilir | |
| İkincil eylemler ("Yeniden dene", "Takip et", ipucu "Gizle") | Outlined / Tonal / Text, öncelik sırasına göre (M3: ekranda tek Filled) | |
| Geri ikonları (`ic_menu_revert`) | `MaterialToolbar` `navigationIcon` = Symbols **"arrow_back"** (RTL için `autoMirrored`) | Ekran görüntülerindeki "↩" garip görünüyor |

İkonlar: Material Symbols Rounded (Apache 2.0) vektör XML olarak `res/drawable/ic_*.xml`. Android Studio "Vector Asset → Material Symbols" ile indirilebilir, bağımlılık eklemez.
**Etkilenen dosyalar:** tüm layout'lar, `res/drawable/ic_*` (6-8 yeni vektör), `values/styles.xml` (ortak buton/chip stilleri: `Widget.RadioTimer.Chip.Filter`, `…IconButton`), `libs.versions.toml` (Ajan 3). **Efor:** M. **Risk:** 1.12'ye geçişte görsel farklar (Slider, Chip yükseklikleri), test gerektirir.

---

## Madde 1 — Takvim üst çubuğa

- Her ekranda `MaterialToolbar` (`Widget.Material3.Toolbar`, zemin `colorSurface`, kaydırınca `liftOnScroll` ile `surfaceContainer`). `AppBarLayout` + `CoordinatorLayout` Madde 3 ile zaten geliyor.
- Ana ekran: başlık "Radyo Zamanlayıcı" (M3 "small/center" yerine **medium başlık değil**, tek satır small top app bar. Liste alanını korumak için). Sağda 2 eylem: **takvim** (`calendar_month`) + **ayarlar** (`settings`), `showAsAction="always"`. Her ikisine `contentDescription`/`title` ("Takvim", "Ayarlar"). TalkBack'te uzun basma ipucu otomatik.
- **Tarih/seri kartının akıbeti:** kart kaldırılır. Bilgisi iki yere bölünür:
  1. Başlığın altında ince bir **"bugün" şeridi** (surfaceContainer zemin, tek satır): `🔥 5 gün seri · 1 sa 12 dk / 4 sa ▓▓▓░░` + dokununca takvim. Tarih metni artık gereksiz (sistem çubuğunda var), istenirse alt satırda soluk "Perşembe, 3 Aralık".
  2. Takvim ikonu üzerinde seri risk altındayken küçük **rozet** (`BadgeDrawable`/`BadgeUtils.attachBadgeDrawable`, ExperimentalBadgeUtils. Alternatif: ikon tint'i). Rozet isteğe bağlı, BACKLOG adayı.
  - "Hedefe X kaldı" ve yüzde: şerit + oynatıcı sayfası (çalarken sürekli görünür).
- Bildirimler kapalı uyarı satırı (`notifWarningText`) şeridin altında aynen kalır.

```
┌──────────────────────────────────────────┐
│ Radyo Zamanlayıcı               📅   ⚙   │  ← MaterialToolbar (surface)
│┌────────────────────────────────────────┐│
││ 🔥 5 gün · 1 sa 12 dk / 4 sa  ▓▓▓░░░ › ││  ← bugün şeridi (surfaceContainer)
│└────────────────────────────────────────┘│
│   Radyo        Podcast                   │  ← TabLayout (gösterge primary)
│ (Tümü)(✓Britanya)(Kuzey Amerika)(İrl…    │  ← Filter chips
│ ┌──┐ BBC World Service             ▮▮▮   │  ← çalan satır: primary gösterge
│ │UK│ Haber · ~B2–C1                      │
│ ┌──┐ BBC Radio 4                         │
│ │UK│ Konuşma · ~B2–C1                    │
│ ...                                      │
│ [mini oynatıcı — Madde 3]                │
└──────────────────────────────────────────┘
```

**Etkilenen dosyalar:** `activity_main.xml`, yeni `res/menu/main_toolbar.xml`, `MainActivity.java` (dateCard kodu + `onMenuItemClick`), `strings.xml`. Diğer Activity'lerin elle yapılmış üst çubukları da `MaterialToolbar`'a (tutarlılık, S her biri). **Efor:** S (yalnız ana ekran) / M (tüm ekranlar). **Risk:** düşük. Gece yarısı tarih kartı yenileme Handler'ı şeride yönlendirilmeli.

---

## Madde 5 — "MMC" imzası

Seçenekler:
1. **Ayarlar → "Hakkında" bölümü** (en sonda): uygulama adı, sürüm (`BuildConfig.VERSION_NAME`), **"Yapımcı: MMC"**, içerik kaynakları/telif notu (BBC/NPR kişisel kullanım. Backlog §9 ile uyumlu, faydalı), açık kaynak lisansları. Efor S. Her zaman bulunabilir, mağaza normlarına uygun.
2. **Ayarlar alt bilgisi:** listenin en altında ortalanmış soluk tek satır "Radyo Zamanlayıcı v1.x · MMC tarafından yapıldı". Efor XS. Hakkında bölümüyle birlikte yapılabilir.
3. **Açılış ekranı (SplashScreen API):** Android 12+'da sistem açılış ekranı zaten var (bugün launcher ikonu + düz zemin). `androidx.core:core-splashscreen:1.0.1` + `Theme.SplashScreen`, `postSplashScreenTheme`. **`android:windowSplashScreenBrandingImage`** (yalnız API 31+, `values-v31/themes.xml`, 200×80dp) ile ekranın altında "MMC" logotipi gösterilebilir. API 24-30'da compat kütüphanesi branding görselini göstermez. Google bu öğeyi "önerilmez" diye işaretliyor ve açılış süresi uzatılmamalı. Efor S, yeni bağımlılık (Ajan 3).
4. **Uygulama ikonu:** ikona "MMC" yazmak küçük boyutta okunmaz, ikon kuralına da aykırı. Yeni ikon tasarımı yapılırsa (MonochromeLauncherIcon lint uyarısı da var) imza ikona değil Hakkında'ya konmalı.

**Öneri: 1 + 2** (Ayarlar'da Hakkında kartı + alt bilgi satırı). İsteğe bağlı 3 (API 31+'da alt kısımda küçük "MMC" logotipi), ancak ürün sahibi açılışta görünmesini özellikle isterse. İmza metni `strings.xml`'de `translatable="false"`.

```
Ayarlar (en alt)
┌──────────────────────────────────────────┐
│ Hakkında                                 │
│  Radyo Zamanlayıcı           Sürüm 1.5   │
│  Yapımcı                          MMC    │
│  İçerik kaynakları                    ›  │
│  Açık kaynak lisansları               ›  │
└──────────────────────────────────────────┘
        Radyo Zamanlayıcı · MMC ile yapıldı
```

**Etkilenen dosyalar:** `activity_settings.xml`, `SettingsActivity.java`, `strings.xml`. (Seçenek 3 için `values-v31/themes.xml`, `drawable/brand_mmc.xml`, manifest teması, `MainActivity.onCreate`'te `SplashScreen.installSplashScreen`, gradle.) **Efor:** S. **Risk:** yok denecek kadar az.

---

## Önerilen uygulama sırası
1. Madde 2 (palet B + tema rolleri) ve Madde 4'ün sürüm yükseltmesi (1.12.0), çünkü diğer her şey bunların üstüne kurulur.
2. Madde 1 (MaterialToolbar + bugün şeridi, dateCard ve nowPlayingCard kaldırılır).
3. Madde 3a (radyo için alt sayfa oynatıcı) + Madde 4 buton dönüşümleri.
4. Madde 5 (Hakkında).
5. Madde 3b (podcast oynatıcısının sayfaya taşınması, ayrı tur olabilir: L).

## Kaynaklar
- Material 3 Bottom sheets: https://m3.material.io/components/bottom-sheets/overview
- BottomSheetBehavior API (predictive back metotları): https://developer.android.com/reference/com/google/android/material/bottomsheet/BottomSheetBehavior
- MDC-Android BottomSheet dokümanı: https://github.com/material-components/material-components-android/blob/master/docs/components/BottomSheet.md
- MDC-Android 1.10.0 duyurusu (predictive back: bottom sheet, side sheet, search, drawer): https://material.io/blog/android-stable-release-1-10-0
- MDC-Android 1.11/1.12 duyurusu (surface container rolleri): https://m3.material.io/blog/android-stable-release-1-12-0
- MDC-Android sürümleri (1.13.0: compileSdk 35, minSdk 21, MaterialButtonGroup, SplitButton): https://github.com/material-components/material-components-android/releases
- Ton tabanlı yüzey renkleri: https://material.io/blog/tone-based-surface-color-m3
- M3 renk rolleri: https://m3.material.io/styles/color/roles
- Material Theme Builder: https://material-foundation.github.io/material-theme-builder/
- M3 butonlar / icon button / FAB / segmented button: https://m3.material.io/components/all-buttons , https://m3.material.io/components/segmented-buttons/overview
- MDC-Android Button/ToggleGroup: https://github.com/material-components/material-components-android/blob/master/docs/components/Button.md
- Top app bar: https://m3.material.io/components/top-app-bar/overview
- Predictive back (opt-in, manifest bayrağı): https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture
- Edge-to-edge (targetSdk 35 zorunluluğu): https://developer.android.com/develop/ui/views/layout/edge-to-edge
- SplashScreen API (branding image): https://developer.android.com/develop/ui/views/launch/splash-screen
- WCAG 2.2 kontrast (1.4.3): https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html
- Material Symbols: https://fonts.google.com/icons
