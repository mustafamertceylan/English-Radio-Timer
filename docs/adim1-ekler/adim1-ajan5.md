# Adım 1 — Ajan 5 (Denetçi) teknik fizibilite ve risk raporu

Kapsam: (1) takvim üst çubuğa, ayarların yanına, (2) renk teması + 60-30-10, (3) Spotify tarzı genişleyen oynatıcı, (4) buton görünümleri, (5) "MMC" imzası.
Bu tur kod değiştirilmedi. Taban: `tur3` dalı, `2ce1411`.

---

## 1. Mevcut tema ve bağımlılıklar

### Bulgular
- `gradle/libs.versions.toml:7`: `material = "1.10.0"`, `appcompat = "1.6.1"`, `activity = "1.10.1"`. Fragment bağımlılığı açıkça yok, appcompat üzerinden eski bir fragment geliyor.
- `app/src/main/res/values/themes.xml:3`: parent zaten **`Theme.Material3.DayNight.NoActionBar`**. MaterialComponents'ten M3'e geçiş **gerekmiyor**, M3 widget'ları zaten kullanılıyor:
  - `Widget.Material3.Chip.Filter` (×18), `Button.OutlinedButton`, `TextButton`, `TonalButton`
  - `MaterialSwitch`, `Slider`, `MaterialButtonToggleGroup`, `TabLayout`, `FloatingActionButton`
- **Gizli tutarsızlık (önemli):** temada yalnız 3 renk rolü veriliyor (`themes.xml:4-6`: `colorPrimary`, `colorOnPrimary`, `colorSecondaryContainer`).
  - Diğer bütün M3 rolleri **M3 baseline mor paletinden** geliyor: `colorSurface*`, `colorSurfaceContainer*`, `colorOutline`, `colorPrimaryContainer`, `colorSecondary`, `colorTertiary`, `colorSurfaceVariant`, `colorOnSurfaceVariant`, `colorError`.
  - Etkilenenler: chip kenarlığı ve seçimsiz zemin, outlined buton kenarı, switch izi (`colorSurfaceContainerHighest` / `colorOutline`), slider pasif izi, BottomSheetDialog zemini (`sheet_episode_done.xml`), MaterialAlertDialog zemini (Wi-Fi diyaloğu).
  - Bu yüzden renk değişimi yalnız `colors.xml` değerleriyle **tamamlanmaz**: temada rollerin tam eşlemesi gerekir.
- `values-night/themes.xml`, `Base.Theme.Radio_Timer`'ı birebir tekrar ediyor. Gereksiz ama zararsız. Yeni rol eşlemesi iki dosyada da yapılmazsa gece modunda kayar. **Öneri:** temayı yalnız `values/` içinde tutun, gece farkını renk token'larıyla (`values-night/colors.xml`) verin.
- Butonların stilleri layout'larda tek tek veriliyor (`activity_player.xml:100,109,153,229,273,374,397,428-455`, `activity_main.xml:214`, `activity_settings.xml:445`, `sheet_episode_done.xml:40`). Temada `materialButtonStyle` / `materialButtonOutlinedStyle` yok. Bir yerde düz `<Button>` var.
  - "Buton görünümleri değişsin" isteği için en az riskli yol: `styles.xml`'e uygulama stilleri eklemek (`Widget.RadioTimer.Button.Filled/Tonal/Outlined/Text`; `shapeAppearance`, `cornerRadius`, `textAppearance`, `minHeight 48dp`), sonra layout'lardaki `style=` referanslarını bunlara çevirmek.
  - Tema düzeyinde `shapeAppearanceSmallComponent` / `shapeAppearanceCornerMedium` gibi şekil token'larıyla chip ve butonlar tek yerden değişir.
- Ayarlar ikonu sistem drawable'ı: `activity_main.xml:36` `@android:drawable/ic_menu_manage`. OEM'e göre farklı görünür (MIUI). Takvim butonu eklenirken ikisi de uygulama içi vektör ikon olmalı (`res/drawable/ic_settings.xml`, `ic_calendar.xml`).
- Launcher ikonu Android şablonu (`ic_launcher_background.xml:8` `#3DDC84`). "MMC" imzası/marka için bir fırsat, ama ayrı iş.

### Material sürüm yükseltmesi (isteğe bağlı, Faz A'da önerilir)
- **1.11.0:** varsayılan bileşen stilleri yükselti katmanından (elevation overlay) **tonal surface container** rollerine geçti.
  - Kaynak: [1.11.0 sürümü](https://github.com/material-components/material-components-android/releases/tag/1.11.0), [docs commit 2114a11](https://redirect.github.com/material-components/material-components-android/commit/2114a11378fd801b32cd7431bb8a2c94de4f462c).
  - Sonuç: 1.10 → 1.11+ geçişinde diyalog, sheet, chip ve menü zeminleri görsel olarak değişir. Rol eşlemesi aynı turda yapılırsa tek seferde ele alınır.
- **1.13.0:** compileSdk 35, minSdk 21, appcompat 1.7.0 ister ([1.13.0 sürümü](https://github.com/material-components/material-components-android/releases/tag/1.13.0)). Projeyle uyumlu (compileSdk 35, AGP 8.10.1, minSdk 24).
  - Kazançlar: Slider'ın kaydırma kabı içindeki davranışı düzeltildi, Slider state description eklendi, BottomSheet sürükleme tutamacı (drag handle) düzeltmeleri.
  - M3 Expressive 1.13'te **yok** (1.14 alpha'ya kaldı). Kullanmayın.
- **Tavsiye:** `material 1.10.0 → 1.13.0`, `appcompat 1.6.1 → 1.7.0`. Faz B için `androidx.fragment:fragment 1.8.x` açıkça eklenmeli.
  - Risk: lint'in "yeni sürüm var" uyarıları azalır, görsel fark tam rol eşlemesiyle birlikte ele alınır.
  - Dinamik renk (`DynamicColors.applyToActivitiesIfAvailable`) **eklenmemeli** (karar gereği). minSdk 24'te sorun yok.

---

## 2. Genişleyen oynatıcı mimarisi

### Mevcut durum
- Tam ekran oynatıcı yalnız **podcast** için var: `PlayerActivity.java` **1364 satır**. Brief'teki 982 değil; senkron metin, takip, a11y eylemleri ve tamamlanma sayfası burada.
  - `onCreate` `:292`; intent extra'ları `:302-308`; kaydedilen durum `:309-312`, `:405`.
  - a11y eylemleri `:1204-1235`; tamamlanma sayfası `:567`, `:1274-1314` (`finish()` `:1314`).
  - Ortak statik yardımcılar `:214-290` (`intent`, `stateLabel`, `takeNewCredit`, `playEpisode`, `toggle`); `EpisodeListActivity` ve `MainActivity` bunları kullanıyor.
- **Radyonun tam ekran oynatıcısı yok.** Satıra dokunmak doğrudan çalıyor (`StationAdapter.java:178`). Üst kart TOGGLE yapıyor (`MainActivity.java:291-295`).
  - "Radyoya tıklayınca açılır" isteği, radyo için **yeni bir tam ekran düzen** demek: istasyon, ♪ şu an çalan, sayaç, uyku, hedef.
- Mini oynatıcı yalnız `EpisodeListActivity`'de (`view_mini_player.xml`; `EpisodeListActivity.java:151-156`, `:386-396`, `:424-429`).
- Üç Activity de `ACTION_STATE_UPDATE` yayınını ayrı ayrı dinleyip yorumluyor:
  - `MainActivity.java:367`, `EpisodeListActivity.java:165`, `PlayerActivity.java:382`
  - Durum yorumu üç kez tekrar ediyor.

### Seçenekler

| | Yaklaşım | Artı | Eksi / risk | Efor |
|---|---|---|---|---|
| (a) | Her host Activity'de (Main, EpisodeList) `CoordinatorLayout` + standart `BottomSheetBehavior`. İçinde ortak `PlayerFragment` (PlayerActivity'den çıkarılır) + mini başlık. `PlayerActivity` bildirim/derin bağlantı için bu fragment'ı tam ekran barındıran ince bir kabuk olur. | Gerçek "sürükle-genişlet" (Spotify hissi), mantık tek yerde | 1364 satırın Fragment yaşam döngüsüne taşınması (`onDestroyView`'da Handler/runnable temizliği, receiver kaydı, `requireContext`), iç içe kaydırma, geri tuşu, TalkBack | **L** (≈4-6 gün + cihaz) |
| (b) | Tek Activity'e geçiş (Settings/Calendar da fragment) | En temiz uzun vade | Settings 620 + Calendar 340 + Main 917 satır yeniden yapılanır; bildirim, hatırlatma ve geri yığını baştan kurulur. Bu istekle orantısız | **XL** |
| (c) | Activity'ler kalır. Mini oynatıcı Main'e de eklenir; dokunma veya yukarı kaydırma `PlayerActivity`'yi aşağıdan kayan geçişle açar (API 34+ `overrideActivityTransition`, altında `overridePendingTransition`). Radyo için PlayerActivity'ye "canlı mod" düzeni eklenir. | En düşük risk. Bildirim PendingIntent'i, tamamlanma sayfası ve `onSaveInstanceState` olduğu gibi kalır | Parmakla sürükleyerek yarı açma yok; "aç/kapat" animasyonu var. Predictive back ile aşağı kaydırma hissi kısmen gelir | **M** (≈2-3 gün) |

### Tavsiye
- **(c) ile başlayın.** İstenen hissin büyük kısmını (mini ⇄ tam ekran, radyoya dokununca açılma) en düşük gerileme riskiyle verir.
- Ürün sahibi gerçek sürükleme hareketinde ısrar ederse (a)'ya ikinci adımda geçilebilir. (c)'deki ortak bileşenler (mini oynatıcı view'ı, radyo düzeni, durum deposu) (a)'da yeniden kullanılır.
- (b) önerilmez.

### Ortak durum deposu: evet, öneriyorum
- `PlaybackStateStore` (uygulama düzeyinde tekil):
  - `MutableLiveData<PlaybackSnapshot>` tutar. Değişmez snapshot: tüm `EXTRA_*` alanları + `date_key` filtresi + kredi tekilliği (`takeNewCredit`).
  - Yayın alıcısı tek yerde kayıtlı olur. Ya her Activity'nin `onStart/onStop`'unda referans sayımlı, ya da `ProcessLifecycleOwner` ile.
  - Activity ve fragment'lar `observe(this, …)` ile okur.
- Kazanımlar:
  - Üç kopya yorum mantığı birleşir; "eski `date_key` yok say" kuralı tek yerde uygulanır.
  - Kredi Snackbar'ının iki ekranda iki kez gösterilmesi riski ortadan kalkar.
  - Tur 5'te veri kaynağı yayından `MediaController`'a, UI'ya dokunmadan değiştirilebilir.
- Bağımlılık: `androidx.lifecycle:lifecycle-livedata` (appcompat zaten geçişli olarak getiriyor; sürümü açıkça sabitleyin). Saf bir `PlaybackSnapshot.from(Intent)` dönüştürücüsü birim testlenebilir.

### Yayın ⇄ Tur 5 MediaController ilişkisi
- Tur 5'te `MediaSessionService` + `MediaController` gelince oynatma durumu, konum, hız ve başlık doğrudan controller'dan okunabilir: `Player.Listener`, `getCurrentPosition`, `getPlaybackParameters`, `getMediaMetadata`.
- Uygulamaya özgü alanlar için yine bir kanal gerekir: `millis_played`, `daily_goal`, `goal_reached`, `pending_credit_ms`, `credit_blocked`, `last_credit_*`, `sleep_remaining_ms`, `error_code`.
  - Bunlar session `setSessionExtras` / custom command ile ya da mevcut yayınla taşınır.
  - Yani yayın Tur 5'te **tamamen kalkmaz**, ince bir "uygulama istatistikleri" kanalına iner.
- Tur 5, bildirimi ve kilit ekranı dokunuşunu `MediaSession.setSessionActivity(PendingIntent)` üzerinden yeniden tanımlar. Bu, Adım 1'in "bildirime dokununca genişleyen oynatıcı açılsın" hedefiyle **aynı noktayı** değiştirir.
- Yeni oynatıcının kontrolleri Tur 5'te `startForegroundService(ACTION_TOGGLE/SEEK/SET_SPEED)` yerine `controller.play()/seekTo()/setPlaybackSpeed()` olur. Faz B Tur 5'ten önce yapılırsa butonların arkası iki kez yazılır.
- Media3 1.2.1 → 1.9.x yükseltmesi oynatıcı davranışını etkileyebilir. Yeni oynatıcının ekran görüntüsü referansları yükseltmeden sonra alınırsa iki kez alınmaz.

### Net sıralama tavsiyesi
1. **Faz A** (tema rolleri, butonlar, üst çubukta takvim, imza): Tur 5'ten bağımsız, **hemen** yapılabilir.
2. **Faz B0** (küçük): `PlaybackStateStore` + `PlaybackSnapshot` testleri. Davranış değişmez, üç Activity depoya bağlanır. Tur 5'ten önce de sonra da işe yarar.
3. **Tur 5 çekirdeği:** `MediaSessionService`, `setSessionActivity`, Media3 yükseltmesi. Store'un kaynağı controller + extras olur.
4. **Faz B** (genişleyen oynatıcı, önce (c), gerekirse (a)): kontroller doğrudan `MediaController`'a, bildirim hedefi tek seferde son haline.

Ürün sahibi genişleyen oynatıcıyı Tur 5'ten önce istiyorsa B0 + (c) yapılabilir. Bu durumda Tur 5'te kontrollerin arka yüzü ve bildirim hedefi yeniden ele alınır; ek iş ≈ 0,5-1 gün.

---

## 3. targetSdk 35 edge-to-edge, predictive back, iç içe kaydırma

### Edge-to-edge
- targetSdk 35 ile Android 15+ cihazlarda edge-to-edge **zorunlu** (Redmi API 35). `EdgeToEdge.enable` hiçbir Activity'de çağrılmıyor (grep: yok). Bu yüzden API 24-34'te (emülatör API 34 dahil) sistem çubukları opak, API 35'te şeffaf: iki ayrı görünüm.
- Inset'ler kökte padding olarak veriliyor: `MainActivity.java:278-282` (`android.R.id.content`), `PlayerActivity.java:295`, `EpisodeListActivity.java:110`, `CalendarActivity.java:93`, `SettingsActivity.java:111`.
- **Öneri:** her Activity'de `EdgeToEdge.enable(this)` (activity 1.10.1'de mevcut).
  - Mini oynatıcı / sheet tabanı nav bar'ın **arkasına** uzanmalı, içerik `paddingBottom = systemBars.bottom` almalı.
  - Sheet peek yüksekliği `peek + navBarInset` olarak inset dinleyicisinde hesaplanmalı, ya da sheet'te `app:paddingBottomSystemWindowInsets="true"` kullanılmalı ([BottomSheet.md](https://github.com/material-components/material-components-android/blob/master/docs/components/BottomSheet.md)).
  - Kök padding'i kaldırıp alt bileşenlere dağıtmak gerekir; aksi halde sheet nav bar'ın üstünde "yüzer".

### Predictive back
- Manifestte `android:enableOnBackInvokedCallback="true"` yok. targetSdk 35'te sistem geri animasyonları (ana ekrana / Activity'ler arası) bu opt-in ile gelir; targetSdk 36'da varsayılan olur.
  - Faz A'da eklenmesi önerilir. `SettingsActivity.java:191` zaten `OnBackPressedCallback` kullanıyor, uyumlu.
  - Eski `onBackPressed()` override'ı olmadığı grep ile doğrulanmalı.
- (a) seçeneğinde standart sheet için `OnBackPressedCallback`:
  - Sheet `STATE_EXPANDED`'da `setEnabled(true)`, `COLLAPSED/HIDDEN`'da `false`.
  - `handleOnBackStarted/Progressed/Cancelled/Pressed` içinde `behavior.startBackProgress/updateBackProgress/cancelBackProgress/handleBackInvoked` çağrılır.
  - Kaynak: [BottomSheet.md](https://github.com/material-components/material-components-android/blob/master/docs/components/BottomSheet.md). Standart sheet predictive back 1.10.0'dan beri var ([1.10.0 blog](https://material.io/blog/android-stable-release-1-10-0)).
- Tamamlanma sayfası (`BottomSheetDialog`, `PlayerActivity.java:1276`) modal olduğu için predictive back'i kendiliğinden alır.

### İç içe kaydırma çatışması (asıl risk)
- `BottomSheetBehavior` ilk görünür nested-scrolling çocuğu bulup ona bağlanıyor. Senkron metin `NestedScrollView` (`activity_player.xml:196`) en üstteyken aşağı kaydırma **sheet'i daraltır**. Kullanıcı metni yukarı kaydırırken oynatıcı kapanır.
  - Otomatik takip `scrollToParagraph` (`PlayerActivity.java:1245`) programatik kaydırma yaptığı için bunu tetiklemez. Ama dokunma ile atlama (`:1022-1106`) ve uzun basma seçimi hareket sırasında sheet'e kaçabilir.
- Çözümler (tercih sırasıyla):
  1. Tam açıkken `behavior.setDraggable(false)`. Daraltma yalnız üstteki tutamaç/"aşağı ok" butonu ve geri ile yapılır. Spotify da tam ekranda yalnız başlık alanından sürüklenir.
  2. `app:behavior_draggableOnNestedScroll="false"`: iç kaydırma sheet'i hiç sürüklemez.
  3. Senkron metinde `ViewCompat.setNestedScrollingEnabled(transcriptScroll, false)` + sheet'i yalnız tutamaçtan sürüklemek.
- Slider (`activity_player.xml:333`) yatay sürüklemede dikey hareket algılanırsa sheet kayabilir. 1.13.0'ın "kaydırma kabı içinde davranış" düzeltmesi bu yüzden önemli. `MaterialButtonToggleGroup` hız şeridindeki `HorizontalScrollView` (`:411`) yatay olduğu için çatışmaz.
- (c) seçeneğinde bu risklerin **hiçbiri yok**: ayrı Activity, sheet yok.

---

## 4. TalkBack, döndürme, süreç ölümü

### TalkBack
- Standart `BottomSheetBehavior`, sheet view'ına genişlet/daralt/kapat erişilebilirlik eylemleri ekler. `BottomSheetDragHandleView` TalkBack'te dokunmayla genişlet ⇄ daralt yapar; 48dp tutamaç alanı ister ([BottomSheet.md](https://github.com/material-components/material-components-android/blob/master/docs/components/BottomSheet.md)). 1.13.0 "Drag handle double tapped" duyurusunu kaldırdı.
- Sheet tam açıkken arkadaki liste odaklanabilir kalmamalı. Standart sheet bunu kendiliğinden yapmaz: `behavior.setUpdateImportantForAccessibilityOnSiblings(true)` gerekir.
  - Daraltılmışken tam oynatıcı içeriği `importantForAccessibility="noHideDescendants"` / `INVISIBLE` olmalı. Mini satır odaklanır kalmalı.
  - Durum değişiminde `announceForAccessibility` yerine `stateDescription` ("Oynatıcı açık / küçültülmüş") kullanılmalı.
- Mevcut a11y kazanımları korunmalı:
  - Paragraf eylemleri (`PlayerActivity.java:1204-1235`); kimlik 0 dönebilir, bu yüzden fragment'ta `onDestroyView`'da kaldırılmalı.
  - `autoNote` `replaceAccessibilityAction` (`:861`).
  - TalkBack açıkken kompakt düzen (`applyCompactLayout` `:881`, `isTouchExplorationOn` `:906`).
- Mini oynatıcıyı genişletmek için **sürükleme tek yol olmamalı**: dokunma da açmalı (zaten `miniPlayerBody` tıklanabilir).

### Döndürme
- Activity'de yapılandırma değişimi yeniden yaratma ile yönetiliyor (`configChanges` yok, iyi).
- (a)'da `BottomSheetBehavior` durumu `CoordinatorLayout` SavedState ile korunur (view'ın `id`'si olmalı). `DRAGGING/SETTLING` durumları daraltılmış olarak geri gelir.
  - `peekHeight` gibi ayarlar için `behavior_saveFlags` ([BottomSheet.md](https://github.com/material-components/material-components-android/blob/master/docs/components/BottomSheet.md)).
- `following` / `autoNoteExpanded` (`PlayerActivity.java:309-312`) fragment'ın `onSaveInstanceState`'ine taşınmalı. `autoplayPending` ancak `savedInstanceState == null` iken hesaplanmalı (şu anki `:308` kuralı). Yoksa döndürmede bölüm yeniden başlar: **gerileme riski**.

### Süreç ölümü
- Servis `START_NOT_STICKY`; süreç ölünce oturum yok.
- Geri yüklenen ekran "çalıyor" sanmamalı: sheet/mini oynatıcı, store'dan ilk `idle` snapshot'ı gelene kadar gizli kalmalı. `ACTION_REQUEST_STATE` (yalnız `startService`, try/catch) korunur.
- Fragment argümanları (`showId`, `episodeId`) `Bundle`'da olmalı; kurucu parametresi kullanılmamalı.
- Test: "Etkinlikleri tutma" geliştirici seçeneği + `adb shell am kill com.example.radio_timer` (arka plandayken).

---

## 5. 60-30-10 ve kontrast doğrulaması

### Mevcut ihlaller (elle hesap, WCAG göreli parlaklık)
- **Ana kart:** `nowPlayingCard` zemini `@color/accent` #00B894 (`activity_main.xml:61-72`), metin `on_accent` #FFFFFF.
  - Kontrast ≈ **2,5:1**. Normal metin için 4,5, büyük metin için 3 eşiğinin **altında**. Backlog'daki U10 "ana kart kontrastı" maddesi; gece modunda da aynı.
  - 60-30-10 açısından da sorunlu: en büyük renkli yüzey vurgu (10) rengini taşıyor.
- `accent_strong` #00806A + beyaz ≈ 4,9:1 (yorumdaki değer doğru). Mini oynatıcı uygun.
- Hesap: L(#00B894) ≈ 0,364 → (1,05)/(0,414) ≈ 2,53. L(#00806A) ≈ 0,165 → 1,05/0,215 ≈ 4,89.

### Doğrulama yöntemleri
- **Lint metin/zemin kontrastını hesaplamaz.** Ona güvenilemez.
- **Birim testi (önerilen, projenin tarzına uygun):** `ColorContrastTest`.
  - `res/values/colors.xml` ve `values-night/colors.xml`'i JUnit'te XML olarak okur.
  - Sabit bir **çift listesi** için WCAG oranını doğrular (metin ≥4,5; büyük metin/ikon ≥3; alfa'lı renkler zeminle karıştırılarak).
  - Örnek çiftler: `text_primary/bg_card`, `on_accent/accent`, `badge_new_text/badge_new_bg`, `text_primary/transcript_highlight`.
  - Her tema değişikliğinde CI'da yakalanır, cihaz gerekmez.
- **Accessibility Scanner** (Google Play): Redmi'de her ekranda kontrast, dokunma hedefi (48dp) ve etiket taraması.
- İsteğe bağlı: enstrümantasyon testinde `AccessibilityChecks.enable()` (Espresso + ATF). Projede enstrümantasyon testi yok; şimdilik gereksiz.

### Yeniden adlandırma mı, değer değişimi mi
- **Değer değişimi + birkaç yeni rol token'ı** daha az riskli.
  - `@color/accent` ≈ 20+ referans: layout'lar, drawable'lar (`bg_day_today.xml`, `custom_progress_bar.xml`), `EpisodeAdapter.java`.
  - Toplu yeniden adlandırma tüm layout'lara dokunur ve Arayüz/Backend sahipliğini karıştırır.
- Önerilen eşleme (adlar korunur):
  - **60 (nötr yüzey):** `bg_screen`, `bg_card`, `panel_bg` → tema `colorSurface`, `colorSurfaceContainer*`, `android:windowBackground`
  - **30 (ikincil/marka yüzeyi):** yeni `brand_surface` + `on_brand_surface`. Ana kart, mini oynatıcı, üst çubuk, seçili sekme zemini → `colorSecondaryContainer` / `colorPrimaryContainer`
  - **10 (vurgu, CTA):** `accent`, `accent_strong` → `colorPrimary`, FAB, seçili chip, progress, "Devam et"
  - Ana kartın `@color/accent` referansı `brand_surface`'e taşınır. Bu tek bilinçli "kullanım değişikliği"dir.
- Temada **tam rol eşlemesi** (her iki modda token üzerinden):
  - `colorPrimary`, `colorOnPrimary`, `colorPrimaryContainer`, `colorOnPrimaryContainer`
  - `colorSecondary*`, `colorTertiary*`
  - `colorSurface`, `colorOnSurface`, `colorOnSurfaceVariant`, `colorSurfaceContainerLowest…Highest`
  - `colorOutline`, `colorOutlineVariant`, `colorError`
  - Aksi halde baseline mor sızar (§1).
- Durum renkleri (`goal_reached` = accent ile aynı değer, `goal_missed`) anlam taşıdığı için 60-30-10 dışında tutulmalı. Takvim yeşil/kırmızı anlamı korunmalı; renk körlüğü için zaten halka/metin var mı kontrol edilmeli.

---

## 6. Gerileme listesi, efor, fazlama

### Bozulabilecek, daha önce çalışan şeyler
1. **Bildirim → oynatıcı:** `RadioService.java:1095-1097` `TaskStackBuilder` + `PlayerActivity.intent(...)` (podcast), `:1104-1106` / `:1120-1123` / `:1204-1207` MainActivity `SINGLE_TOP|CLEAR_TOP` (radyo + kutlama).
   - (c)'de radyo bildirimi de oynatıcıyı açacaksa `mainContentIntent` hedefi değişir.
   - (a)'da Main'e "sheet'i genişlet" extra'sı + `onNewIntent` işlenmesi gerekir.
2. **Hatırlatma "Dinlemeye başla":** `ReminderReceiver.java:133-136` (`EXTRA_AUTO_PLAY`) → `MainActivity.java:335-342` (extra silme + `FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY` kontrolü).
   - Main'in layout'u CoordinatorLayout'a çevrilirken `onCreate`/`onNewIntent` sırası korunmalı.
   - Otomatik çalmada sheet açılmamalı (sessiz başlangıç beklenir); bu bir karar noktası.
3. **Tamamlanma sayfası:** yalnız COMPLETED geçişinde (`PlayerActivity.java:567`). "Tekrar dinle" yeni oturum açar (`:1325`), "Sonraki" `finish()` yapar (`:1314`).
   - Fragment'ta `finish()` yerine sheet'i daraltma/host'a geri bildirim gerekir.
   - `BottomSheetDialog` sheet içinde açılınca çift sheet görünümü oluşur; görsel karar gerekir.
4. **Mini oynatıcı** (`EpisodeListActivity.java:386-429`): radyo ve podcast metinleri, ⏯ ikonunun `cd_pause/cd_play` açıklaması, kredi Snackbar'ı (`:416`). Store'a taşınırken aynı id'li kredi bir kez gösterilmeli.
5. **Satıra dokununca çal + oynatıcıyı aç** (`EpisodeListActivity.java:313`, `MainActivity.java:267`): `autoplay=true`. Döndürmede yeniden başlamama kuralı (`PlayerActivity.java:308`).
6. **`date_key` filtresi** ve gece yarısı tarih kartı yenilemesi: üst çubuğa takvim eklenirken `dateCard` (`activity_main.xml:286`) kaldırılırsa seri metni (`streakText`) başka yere taşınmalı. Gece yarısı Handler'ı ona bağlı.
7. **Uyku zamanlayıcı ikonu ve kalan süre** (`activity_main.xml:98-121`): ana karttan oynatıcıya taşınırsa `ACTION_SLEEP_TIMER` "yalnız idle değilken" kuralı korunmalı.
8. **Senkron metin:** vurgu, takip, "Takip et", dokun-atla, uzun basma seçimi, A−/A+ (fragment'a taşımada en kırılgan kısım; `:1022-1270`).
9. **Edge-to-edge:** Ayarlar ve Takvim inset'leri (Tur 1'de düzeltilmişti); API 24-25 görünümü.
10. **Gece modu:** yeni token'ların `values-night` karşılığı eksik kalırsa açık renk sızar. `ColorContrastTest` her iki dosyayı da kontrol etmeli.

### Efor ve fazlama

| Faz | İçerik | Dosyalar (sahip) | Efor | Risk |
|---|---|---|---|---|
| **A** | Material 1.13 + appcompat 1.7; tam M3 rol eşlemesi; 60-30-10 token değerleri + `brand_surface`; uygulama buton stilleri + şekil token'ları; üst çubukta takvim + ayarlar vektör ikonları (48dp, `contentDescription`); "MMC" imzası (Ayarlar altı "Yapımcı: MMC" + sürüm, isteğe bağlı açılış/hakkında); `EdgeToEdge.enable` + `enableOnBackInvokedCallback`; `ColorContrastTest` | `res/` (Arayüz), toml/manifest/test (Backend) | 1,5-2,5 gün | Düşük-orta (görsel gerileme, gece modu) |
| **B0** | `PlaybackStateStore` + `PlaybackSnapshot` (+ testler); 3 Activity'nin buna bağlanması, davranış aynı | Backend + Arayüz | 1 gün | Orta (kredi tekilliği, `date_key`) |
| **(Tur 5)** | MediaSessionService, Media3 yükseltmesi, `setSessionActivity` | Backend | ayrı tur | — |
| **B** | (c): Main'e mini oynatıcı, PlayerActivity'ye radyo canlı modu, aşağıdan kayan geçiş, bildirim hedefleri; isteğe bağlı (a) sürükleme | Arayüz + Backend | (c) 2-3 gün; (a) +3-4 gün | (c) orta; (a) yüksek |

"MMC" imzası: kişisel ad değil, kısaltma. İzin/kullanım riski yok. `strings.xml`'de tek kaynak olmalı; çeviri dışı tutmak için `translatable="false"`.

---

## 7. Doğrulama yöntemi (emülatör + cihaz)

- **Yapı:** `./gradlew assembleDebug testDebugUnitTest lintDebug` (+ yeni `ColorContrastTest`).
- **Ekran görüntüsü karşılaştırma (manuel referans seti):**
  - Her faz öncesi ve sonrası aynı ekranlar × {açık, koyu} × {Redmi API 35, emülatör `research` API 34}:
    - Ana/Radyo, Ana/Podcast, Bölüm listesi + mini, Oynatıcı (senkron), Tamamlanma sayfası, Ayarlar (üst/alt), Takvim + gün detayı, Wi-Fi diyaloğu
  - Komutlar:
    - `MSYS_NO_PATHCONV=1 adb exec-out screencap -p > shots/<faz>/<ekran>-<tema>.png`
    - Koyu mod: `adb shell cmd uimode night yes|no`
    - Yazı ölçeği: `adb shell settings put system font_scale 1.3`; sonunda `1.0`'a geri al
  - İsteğe bağlı otomatik fark: ImageMagick `magick compare -metric AE`.
- **uiautomator ile yapısal kontrol:**
  - `adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml`
  - Bakılacaklar: takvim/ayarlar ikonlarının `content-desc`'i, 48dp sınırlar (`bounds`), sheet açıkken arkadaki liste düğümlerinin dökümde **olmaması**, "MMC" metni.
  - Akış: `adb shell input tap/swipe` ile mini → tam ekran → geri (predictive back için `input keyevent KEYCODE_BACK`).
- **Senaryo listesi (gerileme):**
  - Bildirimden oynatıcıya geçiş (podcast + radyo), hatırlatma "Dinlemeye başla" (ReminderReceiver'ı tetiklemek için ayarlardan saati 1 dk sonraya kurmak)
  - Bölüm tamamlanma → sayfa → "Tekrar dinle"
  - Döndürme: oynatıcı açık/kapalı, metin kaydırılmış
  - "Etkinlikleri tutma" + `am kill` ile süreç ölümü
  - Uçak modu açık/kapalı; test sonunda MUTLAKA kapat
  - TalkBack: mini oynatıcı → genişlet → paragraf eylemleri → geri
  - Accessibility Scanner taraması (Redmi)
- **Cihaz notları (CLAUDE.md):** `svc power stayon usb` açık/kapat, MIUI "Yükle" onayı, kilitliyken siyah ekran görüntüsü.

---

## Kaynaklar
- BottomSheet dokümanı (predictive back, drag handle, `behavior_draggableOnNestedScroll`, `saveFlags`, inset'ler): https://github.com/material-components/material-components-android/blob/master/docs/components/BottomSheet.md
- Material 1.13.0 sürüm notları (compileSdk 35, minSdk 21, Expressive yok, Slider/BottomSheet düzeltmeleri): https://github.com/material-components/material-components-android/releases/tag/1.13.0
- Material 1.11.0 (tonal surface container'a geçiş): https://github.com/material-components/material-components-android/releases/tag/1.11.0 · https://redirect.github.com/material-components/material-components-android/commit/2114a11378fd801b32cd7431bb8a2c94de4f462c
- Material 1.10.0 blog (bottom sheet predictive back): https://material.io/blog/android-stable-release-1-10-0
- Material 1.12.0 blog: https://m2.material.io/blog/android-stable-release-1-12-0
- Sürüm listesi: https://github.com/material-components/material-components-android/releases
- Tonal yüzey renkleri (M3): https://material.io/blog/tone-based-surface-color-m3
