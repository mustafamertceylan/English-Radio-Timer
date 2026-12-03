# Radio_Timer — Adım 1 Karar Dokümanı: "Yeni arayüz" (kodlama hazırlığı)

Tarih: 2026-12-03 · Hazırlayan: Ajan 1 (Proje Yöneticisi)
Girdi: `docs/adim1-arayuz-arastirma.md` (araştırma raporu) + ürün sahibinin S1–S4 yanıtları.

## 0. Ürün sahibinin bağlayıcı kararları (2026-12-03)
| # | Soru | Karar |
|---|---|---|
| S1 | Palet | **Birden çok palet, kullanıcı seçer.** Ayarlar'daki "Tema" bölümünde hem mod (Sistem / Açık / Koyu) hem renk paleti seçimi olur; insanlar renkleri kendileri özelleştirebilir. |
| S2 | Oynatıcı | **Sürüklenebilir bottom sheet (Spotify'ın aynısı):** mini oynatıcı parmakla çekilir, ekran parmağı takip eder. |
| S3 | Sıra | **Faz A (renk, buton, üst çubuk, MMC) → Tur 5 (MediaSession) → Faz B (oynatıcı).** |
| S4 | Ekler | Tema modu seçimi **evet** · açılış ekranında MMC **evet** · istasyona/bölüme dokununca oynatıcı açılsın **evet**. |

PM yorumu (S1): "Özelleştirme" = hazır, kontrastı doğrulanmış paletler arasından seçim. Serbest renk seçici (her rengi elle seçme) kontrast güvencesini bozduğu için bu adımda yok. Ürün sahibi isterse Faz A sonrası "vurgu rengi seçici + otomatik kontrast denetimi" olarak eklenebilir.

## 1. Yol haritası
1. **Faz A — Görsel temel** (bu dokümanın kapsamı; 2,5–3,5 gün).
2. **Tur 5 — MediaSession** (kendi karar dokümanı): MediaSessionService, kilit ekranı/Bluetooth, Media3 yükseltmesi (≤1.9.4), `PlaybackStateStore` (ortak oynatma durumu; eski B0) burada kurulur ve kaynağı `MediaController` olur.
3. **Faz B — Sürüklenebilir oynatıcı** (Tur 5'in üstüne): `CoordinatorLayout` + `BottomSheetBehavior`, oynatıcı içeriği Fragment'a taşınır, radyo "canlı" düzeni, podcast "metin önce" düzeni. Önlemler: araştırma raporu §2.3. Ayrıntılı karar dokümanı Tur 5 bitince yazılır.

## 2. Faz A kararları

| # | Karar | Sahibi |
|---|---|---|
| A1 | **Paletler (2026-12-03 güncellemesi):** ürün sahibi 4 ile sınırlı kalmamayı istedi. Aday 11 palet: Zümrüt (varsayılan), Lacivert + Mercan, Mürdüm + Amber, Okyanus, Lavanta, Gül, Orman, Kum, Bordo, Turuncu, Grafit. Bordo paletinde hata/"hedef tutmadı" renkleri vurgudan ayrı bir tona çekilir. Kesin hex değerleri `docs/adim1-ekler/palet-onizleme.html` içindeki `P` dizisinde (yayınlanmış önizleme: https://claude.ai/artifact/Q9eELMVNkD5YzrvdoUgexX); hepsi iki modda ≥4,5:1 doğrulandı. Aşağıdaki ilk 4'lü liste yerine bu liste geçerlidir; A2'deki tema stilleri buna göre çoğalır. Önceki metin: 4 hazır palet, her biri açık + koyu, tüm M3 renk rolleriyle (surface, surfaceContainer Lowest…Highest, onSurface/Variant, primary/onPrimary/primaryContainer, secondaryContainer, tertiaryContainer, outline/outlineVariant, error). Paletler: **Zümrüt** (varsayılan), **Lacivert + Mercan**, **Mürdüm + Amber**, **Okyanus** (mavi vurgu; Theme Builder ile üretilecek). Değerler: araştırma raporu §2.2 ve `docs/adim1-ekler/adim1-ajan2.md`. Her renk çifti ≥4,5:1 (büyük metin ≥3:1). | UI |
| A2 | **Uygulama yöntemi:** Her palet bir tema stili: `Theme.RadioTimer.Zumrut`, `…Mercan`, `…Amber`, `…Okyanus` (`values/themes.xml` + `values-night/themes.xml`). Her Activity `setContentView`'dan önce `ThemeHelper.apply(activity)` çağırır. Palet değişince açık Activity'ler `recreate()` edilir. | UI |
| A3 | **Renk referansları tema özniteliğine taşınır.** `@color/accent` gibi sabit referanslar palet değişiminde değişmez. Layout'larda ve drawable'larda renkler `?attr/colorPrimary`, `?attr/colorSurfaceContainer` vb. olur. Java tarafında (`WeekBarsView`, `TranscriptFormatter`, `MonthGridAdapter`, kart/rozet renkleri) `MaterialColors.getColor(view, attr)` kullanılır. Anlamsal özel renkler (hedef tuttu/tutmadı, uyarı, rozetler, senkron vurgu) uygulamaya ait öznitelikler (`attrs.xml`: `rtColorSuccess`, `rtColorGoalMissed`, `rtColorWarningBg`…) olarak her temada tanımlanır. | UI |
| A4 | **Mod seçimi:** Ayarlar'da "Tema" bölümü: Mod = Sistem / Açık / Koyu (`AppCompatDelegate.setDefaultNightMode`), Renk = 4 palet (renk örneği gösteren seçim chip'leri). Seçim anında uygulanır. | UI |
| A5 | **Tercih sözleşmesi:** `PreferenceHelper.getThemeMode()/setThemeMode(int)` (`MODE_NIGHT_FOLLOW_SYSTEM` varsayılan), `getPalette()/setPalette(String)` ("zumrut" varsayılan; bilinmeyen değer → "zumrut"). `ThemeHelper` (saf eşleme palet → stil kimliği + uygulama). Mod, uygulama açılışında bir kez uygulanır (`Application` yok; MainActivity + diğer giriş noktaları `ThemeHelper.apply`). | Backend (tercih) + UI (ThemeHelper) |
| A6 | **Kontrast testi:** `ColorContrastTest` (birim testi): 4 palet × 2 mod için tema renk değerlerini (renk kaynakları `values*/colors_palettes.xml`) okuyup ana çiftlerin ≥4,5:1 olduğunu doğrular. | Backend |
| A7 | **Material yükseltmesi:** `material` 1.10.0 → 1.12.0 (uygulama turunda sürüm notları ve derleme ile doğrulanır; sorun çıkarsa 1.10.0'da kalınır). | Backend |
| A8 | **Edge-to-edge:** tüm Activity'lerde `EdgeToEdge.enable` (androidx.activity) + inset'ler kökten dağıtılır; API 24–34 ve 35 aynı görünür. | UI |
| A9 | **Üst çubuk:** `MaterialToolbar` her ekranda. Ana ekranda sağda 📅 Takvim (`calendar_month`) + ⚙ Ayarlar (`settings`), nötr renk, 48dp. Geri ikonu `arrow_back` (autoMirrored). İkonlar Material Symbols Rounded vektör XML'i. | UI |
| A10 | **"Bugün" kartı:** dev yeşil `nowPlayingCard` yerine ~88–100dp nötr kart: hedef halkası (`CircularProgressIndicator`, primary), "Bugün X / Y", "Hedefe Z kaldı" / "Hedef tuttu ✓", "🔥 N gün seri"; dokununca takvim. Tarih/seri kartı (`dateCard`) kalkar. Faz B'ye kadar çalma bilgisi ve ▶/❚❚ + uyku için ana ekranın altında **geçici mini oynatıcı şeridi** (bölüm listesindeki mini oynatıcıyla aynı görünüm) kullanılır; dokununca radyoda mevcut kontroller, podcast'te PlayerActivity. Ayrıntı UI tasarım turunda. | UI |
| A11 | **Buton dili:** ekranda tek Filled; büyük oynat = daire FAB / `IconButton.Filled`; ⟲10/⟳10 tonal icon button (`replay_10`/`forward_10`); hız = segmented; chip'ler `Chip.Filter`; ikincil eylemler Outlined/Tonal/Text. Köşe: kart 16dp, düğme hap, chip 8dp. Ortak stiller `values/styles.xml` (`Widget.RadioTimer.*`). İstasyon satırındaki ▶ kalkar; çalan satırda primary "çalıyor" göstergesi. | UI |
| A12 | **MMC imzası:** (a) Ayarlar sonunda "Hakkında" kartı: sürüm, "Yapımcı: MMC", içerik kaynakları ve telif notu; altında soluk alt bilgi "Radyo Zamanlayıcı 1.0 · MMC". (b) Açılış ekranı: `androidx.core:core-splashscreen` ile uygulama ikonu + Android 12+'da `windowSplashScreenBrandingImage` olarak "MMC" logotipi (vektör). Android 7–11'de splash yalnız ikon gösterir. | UI + Backend (bağımlılık) |
| A13 | **Dokununca oynatıcı:** Faz A'da istasyona dokununca çalma başlar (mevcut). "Oynatıcı açılsın" davranışı Faz B'de gerçek sheet ile gelir; Faz A'da geçici mini şerit görünür hâle gelir. | UI |

## 3. Dosya sahipliği (Faz A)
- **UI (Ajan 2):** tüm `res/` (themes, colors, attrs, styles, layout, drawable, values-night), Activity/adapter'lar, `WeekBarsView`, `TranscriptFormatter`, `MonthGridAdapter`, yeni `ThemeHelper`.
- **Backend (Ajan 3):** `gradle/libs.versions.toml`, `app/build.gradle.kts`, `AndroidManifest.xml` (splash teması), `PreferenceHelper` (tema/palet), `ColorContrastTest` ve diğer testler.

## 4. Kabul kriterleri ve doğrulama
- `assembleDebug` + tüm testler + lint 0 hata; `ColorContrastTest` 8 kombinasyonda geçer.
- Redmi (API 35) + emülatör (API 34): 4 palet × açık/koyu ekran görüntüsü (ana, podcast, bölüm listesi, oynatıcı, ayarlar, takvim); `font_scale 1.3`; palet/mod değişince bütün açık ekranlar doğru renge döner, çalma kesilmez.
- Gerileme: bildirimden oynatıcıya geçiş, hatırlatmanın "Dinlemeye başla" eylemi, tamamlanma sayfası, bölüm listesi mini oynatıcısı ve kredi Snackbar'ı, seri metni, uyku zamanlayıcı, senkron metin + TalkBack eylemleri, döndürme.
- Sabit renk kalmadı: `grep` ile layout/drawable'da `@color/accent` ve Java'da `ContextCompat.getColor(..., R.color.accent…)` kalmaması (anlamsal öznitelikler hariç).

## 5. Açık riskler
- Activity `recreate()` sırasında oynatıcı durumu (PlayerActivity'nin `onSaveInstanceState` yolu zaten var; doğrulanmalı).
- Açık mod cihazda hiç görülmedi; her palet ilk kez görülecek.
- Material 1.12.0'da Slider/Chip yükseklik farkları.
- MIUI'nin kendi "koyu mod" zorlaması uygulama renklerini değiştirebilir (`forceDarkAllowed=false` gerekebilir).

## 6. Faz A uygulama sözleşmesi (2026-12-03, bağlayıcı)

### 6.1 Renk token stratejisi (en az riskli yol)
- 32 renk token'ı (`bg_screen`, `accent`, `text_primary`…) **adlarını korur** ama `values/colors.xml` ve `values-night/colors.xml`'den çıkıp `res/color/<token>.xml` **ColorStateList** dosyalarına taşınır: `<selector><item android:color="?attr/…"/></selector>`. minSdk 24'te CSL içinde tema özniteliği desteklenir. Böylece layout ve drawable'lardaki `@color/<token>` referansları değişmeden palete göre çözülür.
- Java'da renkler yalnız **Activity/View context'iyle** okunur (`ContextCompat.getColor(activity, …)` ya da `MaterialColors.getColor(view, attr)`). Application context'iyle okunan yerler (bildirim) varsayılan temayı (Zümrüt) kullanır; bu kabul edilir.
- Token → öznitelik eşlemesi:

| Token | Öznitelik |
|---|---|
| bg_screen | ?attr/colorSurface |
| bg_card, panel_bg | ?attr/colorSurfaceContainer |
| text_primary | ?attr/colorOnSurface |
| text_secondary, transcript_heading | ?attr/colorOnSurfaceVariant |
| text_tertiary | ?attr/rtTextTertiary |
| accent, accent_strong, accent_strong_text, transcript_speaker | ?attr/colorPrimary |
| on_accent, on_accent_secondary | ?attr/colorOnPrimary |
| accent_tint | ?attr/colorSecondaryContainer |
| progress_track, input_bg | ?attr/colorSurfaceContainerHighest |
| divider | ?attr/colorOutlineVariant |
| input_stroke | ?attr/colorOutline |
| goal_reached | ?attr/rtSuccess |
| goal_missed, week_bar_missed | ?attr/rtGoalMissed |
| error | ?attr/colorError |
| warning_bg / warning_text | ?attr/rtWarningBg / ?attr/rtWarningText |
| week_bar_today, week_goal_notch | ?attr/colorPrimary / ?attr/colorOnSurface |
| badge_transcript_bg / _text, badge_new_bg / _text | ?attr/colorTertiaryContainer / ?attr/colorOnTertiaryContainer, ?attr/colorPrimaryContainer / ?attr/colorOnPrimaryContainer |
| transcript_selection, transcript_highlight | ?attr/rtTranscriptSelection, ?attr/rtTranscriptHighlight |

- Uygulamaya özel öznitelikler `values/attrs.xml`'de: `rtTextTertiary, rtSuccess, rtGoalMissed, rtWarningBg, rtWarningText, rtTranscriptSelection, rtTranscriptHighlight` (format color).
- Eşleme yeni tasarımda değişebilir (ör. `on_accent` artık nötr kartta kullanılacaksa layout'ta `text_primary`'ye çevrilir). Kural: yeni layout'lar doğrudan `?attr/…` kullanır.

### 6.2 Palet temaları
- Tek kaynak `tools/palettes.json`: 11 palet × {dark, light}, her biri önizleme sayfasındaki 10 rol (s, c, ch, p, op, os, osv, sc, osc, ol) + ek roller (success, goalMissed, error, warningBg/Text, tertiaryContainer…). Türetilen M3 rolleri (surfaceContainerLowest/Low/High/Highest, primaryContainer, outlineVariant, inverse…) karıştırma kuralıyla üretilir.
- Üretici `tools/gen_palettes.py` (standart kütüphane, `python3 -I`) → `res/values/themes_palettes.xml` (açık) + `res/values-night/themes_palettes.xml` (koyu). Üretilen dosyaların başında "ÜRETİLDİ, elle düzenleme" notu.
- Stil adları: `Theme.Radio_Timer.<Id>` (Id: Zumrut, Mercan, Amber, Okyanus, Lavanta, Gul, Orman, Kum, Bordo, Turuncu, Grafit), parent `Base.Theme.Radio_Timer` (`Theme.Material3.DayNight.NoActionBar` + ortak bileşen stilleri). `Theme.Radio_Timer` = Zümrüt (manifest varsayılanı).
- Bordo'da `rtGoalMissed`/`colorError` vurgudan ayrışacak tona çekilir.

### 6.3 Java sözleşmesi
- `PreferenceHelper` (Backend): `getThemeMode()` / `setThemeMode(int)` (AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM / NO / YES; bilinmeyen → FOLLOW_SYSTEM), `getPalette()` / `setPalette(String)` (id küçük harf: zumrut, mercan, amber, okyanus, lavanta, gul, orman, kum, bordo, turuncu, grafit; bilinmeyen → "zumrut").
- `ThemeHelper` (UI): `static final String[] PALETTES`, `static int styleFor(String paletteId)`, `static void apply(Activity a)` (`a.setTheme(styleFor(...))`, `super.onCreate`'ten ÖNCE çağrılır), `static void applyNightMode(Context)` (MainActivity ve diğer giriş noktalarında bir kez), `static void recreateAll()` yerine: SettingsActivity palet değişince kendini `recreate()` eder, diğer Activity'ler `onResume`'da kayıtlı paletin `appliedPalette`'ten farklı olduğunu görünce `recreate()` eder.
- Splash: `androidx.core:core-splashscreen`; manifestte giriş Activity'si `Theme.Radio_Timer.Starting` (parent `Theme.SplashScreen`, `postSplashScreenTheme` = `Theme.Radio_Timer`), `MainActivity` `SplashScreen.installSplashScreen(this)` çağırır (ThemeHelper.apply'dan önce). Android 12+ `windowSplashScreenBrandingImage` = `@drawable/brand_mmc` (vektör "MMC" logotipi).

### 6.4 Dosya sahipliği (Faz A)
- **Ajan 3 — Backend:** `gradle/libs.versions.toml`, `app/build.gradle.kts` (material 1.12.0, core-splashscreen 1.0.1, gerekirse appcompat 1.7.0), `AndroidManifest.xml` (splash teması, `enableOnBackInvokedCallback`), `PreferenceHelper`, `app/src/test/**` (`ColorContrastTest`: üretilen `themes_palettes.xml` iki dosyasını okuyup her tema için §4 çiftlerini ≥4,5:1 doğrular; `ThemeHelper`'ın saf eşleme kısmı için test).
- **Ajan 2a — Tema:** `tools/palettes.json`, `tools/gen_palettes.py`, `res/values*/themes*.xml`, `res/values/attrs.xml`, `res/color/**`, `values*/colors.xml`, `ThemeHelper.java`, `SettingsActivity.java` + `activity_settings.xml` (Tema bölümü: mod segmented + palet renk örnekli chip'ler; Hakkında kartı + "Radyo Zamanlayıcı 1.0 · MMC" alt bilgisi), `res/drawable/brand_mmc.xml`, `res/values/strings_theme.xml` (bu ajanın tüm yeni metinleri).
- **Ajan 2b — Ekranlar:** diğer tüm Activity/adapter/View sınıfları, diğer layout'lar, `res/values/styles.xml` (`Widget.RadioTimer.*` ortak stiller), `res/drawable/**` (brand_mmc hariç; yeni Material Symbols vektörleri: calendar_month, settings, arrow_back, replay_10, forward_10, play/pause yenilemesi), `res/values/strings.xml`. Kapsam: A8 edge-to-edge (Settings hariç tüm Activity'ler), A9 MaterialToolbar, A10 Bugün kartı + ana ekranın altında geçici mini oynatıcı (`view_mini_player.xml` yeniden kullanılır), A11 buton dili ve istasyon satırı, her Activity'nin `onCreate` başında `ThemeHelper.apply(this)`.

## 7. Faz A doğrulaması ve düzeltme turu (Faz A-b)
Durum: derleme + 210/210 test + lint 0 hata. Redmi (API 35): çökme/ANR yok; 11 palet, mod seçimi, açılış ekranında MMC, Hakkında, palet/mod değişiminde çalmanın kesilmemesi, podcast/senkron metin/tamamlanma (+7:15), bildirimden oynatıcıya geçiş, takvim, döndürme, font 1.3 GEÇTİ. Bulgular: Ajan 5 (V5-x, cihaz + kod), Ajan 4 (V4-x, ekran görüntüleri).

| # | Kaynak | Karar | Sahibi |
|---|---|---|---|
| B1 | V5-1 | **KABUL.** `Widget.RadioTimer.IconButton.Filled`, `.Tonal`, `PlayButton.Large` stillerine `android:insetLeft/insetRight=0dp`; mini oynatıcı ▶ gerçek daire, sağ kenarda nefes payı. | 2b |
| B2 | V5-2 | **KABUL.** core-splashscreen sistem çubuklarını açılış temasından yeniden uygulayıp edge-to-edge'i eziyor → MainActivity'de `EdgeToEdge.enable` `setContentView`'dan sonra (ve gerekirse `onPostCreate`'te) yeniden çağrılır; `installSplashScreen` her zaman çağrılır (sözleşme gereği) ama çubuklar sonra düzeltilir. | 2b |
| B3 | V5-6 | **KABUL.** `ThemeHelper.apply` gece modunu da uygular (kayıtlı mod `AppCompatDelegate.getDefaultNightMode()`'dan farklıysa); böylece süreç ölümünden sonra doğrudan geri yüklenen her ekran doğru modda açılır. | 2a |
| B4 | V5-5, V4-8 | **KABUL.** Boştaki mini oynatıcı: alt satır "Son dinlenen · çalmak için dokun", uyku ikonu boştayken gizli, TalkBack metni "Son dinlenen: X. Çalmak için dokun". İstasyon satırında boştayken sonda nötr (`colorOnSurfaceVariant`) küçük ▶ ikonu; çalanda ekolayzır. | 2b |
| B5 | V4-1 | **KABUL.** `miniPlayerSubtitle` `maxLines=1` + ellipsize end. | 2b |
| B6 | V4-2 | **KABUL.** "Bugün" takvimde tamamlanma rengiyle karışmaz: `week_bar_today` → `?attr/colorOutline` (CSL, 2a); bugün hücresi dolgusuz, yalnız `colorPrimary` halka (2b `bg_day_today`). | 2a + 2b |
| B7 | V4-3 | **KABUL.** Oynatıcı üst bölgesi sıkılaşır: başlık TitleMedium (en çok 2 satır), "Bugün X / Y" araç çubuğu alt başlığına, ipucu + otomatik not tek şeritte kalır (mevcut kurallar). Hedef: metin alanı ekranın en az %55'i (dikey, font 1.0). | 2b |
| B8 | V4-4 | **KABUL.** Tamamlanma sayfasında sonraki bölüm varsa dolgu düğme "Sonraki bölüm", "Tekrar dinle" Outlined; yoksa "Tekrar dinle" dolgu. | 2b |
| B9 | V4-5 | **KABUL.** Podcast kartlarında "Metinli" rozeti kalkar (bütün diziler metinli); "Senkron metin" tertiaryContainer kalır; "Yeni" dolgusuz, `colorPrimary` metinli çerçeveli rozet. "Devam et" satırındaki ▶ nötr (`colorOnSurfaceVariant`). | 2b |
| B10 | V4-6 | **KABUL.** Koyu Bordo, Turuncu ve Gül'de `secondaryContainer` daha az doygun (öneri Bordo #4A3132, Turuncu #4A3526, Gül benzeri); `gen_palettes.py` kontrast kontrolü yeniden geçmeli. | 2a |
| B11 | V4-7 | **KABUL.** Çalan istasyon satırı tüm paletlerde `colorSecondaryContainer` zeminle de ayrışır (2b). Grafit koyuda `transcriptHighlight` nötr koyu gri (#333333 civarı), vurgu sol çubuğu kalır (2a). | 2a + 2b |
| B12 | V4-9 | **KABUL.** Bugün kartında süre dakika hassasiyetinde ("0 dk / 1 sa", 1 dk altı "1 dk'dan az"); saniye yalnız oynatıcıda. | 2b |
| B13 | V4-10 | **KABUL.** `settings_note` sen diliyle ve İngilizce kelimesiz yeniden yazılır (2b metin); haftalık yüzde "+%283" biçimi (2b); "Tümünü sil" indirilen bölüm yokken devre dışı (2a). | 2a + 2b |
| B14 | V4-11 | **KABUL.** Seçili palet chip'inde renk örneği kalır, seçim ayrıca çerçeve/✓ rozetiyle gösterilir. | 2a |
| B15 | V4-12 | **KABUL.** Takvimde "Aylık toplam" başlığı diğer kart başlıklarıyla aynı boyut; gün kısaltmaları her yerde 3 harf (Pzt, Sal…) (2b). Ayarlar kenar boşluğu 16dp; Hakkında'da "MMC" bir kez logotip + bir kez alt bilgi, "Yapımcı: MMC" nötr renk (2a). | 2a + 2b |
| B16 | V5-3 | **KABUL.** Tamamlanma sayfası (BottomSheetDialog) koyu modda gezinme çubuğu yüzey rengine uyar (edge-to-edge sheet ya da `navigationBarColor`). | 2b |
| — | V5-4, V5-8 | **BACKLOG.** Yatayda liste/metin alanı (Q11 ile birlikte); Material 1.12 slider/ilerleme durma noktası görünümü şimdilik kalır. | — |

## 8. Faz A-c ve kapanış (2026-12-03)
Ürün sahibi yokken kararlar PM tarafından verildi (yetki devri).

| # | Kaynak | Karar |
|---|---|---|
| C1 | V5-9 | Açılış ekranı yalnız `savedInstanceState == null` iken kurulur; pencere zemini etkin paletin yüzeyi; `onWindowFocusChanged`'te edge-to-edge yeniden uygulanır. Cihazda: palet değişimi sonrası durum çubuğu içerikle aynı renk. |
| C2 | V5-12 | Palet değişiminde ana ekran `recreate()` yerine animasyonsuz yeni örnekle değiştirilir (`finish` + `startActivity`, `FLAG_ACTIVITY_NO_ANIMATION`): `recreate` yolu pencereyi edge-to-edge'e döndürmüyordu, soğuk açılış yolu döndürüyor. Cihazda: Grafit'e geçişte mini oynatıcı gezinme çubuğunun altına uzanıyor; geri yığınında tek MainActivity; çalma serviste olduğu için etkilenmez. Bedeli: ana ekranın sekme/kaydırma konumu palet değişiminde sıfırlanır (kabul). |
| C3 | V5-10 | Oynatıcıda ipucu + otomatik not tek şerit (48dp, ⓘ ile tam not), alt panel sıkılaştı. Ölçüm (dikey, font 1.0): SEND %53,3 tüm ekran / %58,8 kullanılabilir alan; Easy English %60,7 / %66,9. **Ölçüt kullanılabilir alan (sistem çubukları hariç) olarak belirlendi → GEÇTİ.** |
| — | K3 sırası | `tipBanner` kapatılınca `syncHint` çıkması tasarım gereği (tek seferde tek ipucu) korunur. |

**Faz A sonucu:** derleme + 210/210 test + lint 0 hata; Redmi (API 35) üzerinde §4 kabul kriterleri ve B1–B16 doğrulandı (yeşil takvim günü verisi yoktu; TalkBack ve hatırlatma eylemi bu turda denenmedi). Sıradaki: Tur 5 (MediaSession).
