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
