# Hata araştırması (Arayüz / Kullanışlılık): V7-05 ve oynatma sırasında "idle olmama"

Tarih: 2026-12-08 · Sürüm: kod `tur3` dalı (v1.5.1); emülatörde kurulu olan 1.5.0 (ilgili kod aynı) · Rol: araştırma ajanı. Kod değiştirilmedi.

Kapsam: `PodcastPlayerController.java` (PPC), `PlayerSheetController.java` (PSC), `MiniPlayerController.java` (MPC), `MainActivity.java`, `RadioService.java` (yalnız SEEK ve yayın kısmı).

> **Not (ölçüm ortamı):** Emülatör (emulator-5554) bu sırada başka bir ajan tarafından da kullanılıyordu. Ölçüm penceresinin ortasında yazı boyutu/yapılandırma değişti (Activity relaunch), oynatma duraklatıldı ve sonra oturum kapandı. Bu yüzden emülatör ölçümü yalnız **ilk, temiz bir 8–10 sn'lik pencereyle** sınırlı kaldı. V7-05 emülatörde yeniden üretilmeye çalışılmadı. Bulgular kod okumasına dayanıyor, güven düzeyleri buna göre verildi. Telefona (c3368bbc) dokunulmadı. Uygulama kurulmadı/kaldırılmadı. Sonda uygulamanın media session'ı yoktu (çalma durmuştu, keyevent 86 gerekmedi), `svc power stayon false` yapıldı.

---

## GÖREV A — V7-05: dokun-atla sonrası vurgulu paragrafın ilk satırı ~2 sn kesik

### A.1 Akış (kod yolu)

Dokunuş: `transcriptText` için `GestureDetector.onSingleTapConfirmed`. Bu olay ACTION_UP'tan **~300 ms sonra** gelir (çift dokunma zaman aşımı). Sonra `onTranscriptTap` (PPC:1304) çalışır:

1. `playFromParagraph(index, false)` (PPC:1328)
   - `applyHighlight(index)`: `highlightedIndex = yeni`, span taşınır (PPC:1391).
   - `setFollowing(true)` (PPC:1334).
   - `isSessionAlive()` true ve durum **PLAYING**. `CONNECTING` dalı (PPC:1338) atlanır, yani **`setHighlightTarget(startMs)` çağrılmaz**. `seekAndPlay(startMs)` → `startForegroundService(SEEK, play=true)` (PPC:779).
   - Hedef (`highlightTargetMs`) yalnız CONNECTING'de ya da oturum yokken kurulur (PPC:1339, 1347).
2. `paragraphTopHidden(index)` (PPC:1319). Doğruysa `scrollToParagraph(index)` (PPC:1444) **post edilir**. Runnable `autoScrollTarget` kurar, 800 ms sonra temizler (PPC:1467–1470) ve `smoothScrollTo` başlatır (250 ms animasyon).
3. Servis (aynı süreç, ana thread): `onStartCommand(SEEK)`, ardından `handleSeek` → `seekEpisode`. Bu yol `exoPlayer.seekTo`, `episodePosMs = target` ve `deriveState()` (genelde BUFFERING) çalıştırır, sonra **hemen** `broadcastState()` (RadioService:2802–2826) gönderir. Bu yayında `position_ms = target` olur, çünkü `livePositionMs()` maskelenmiş `getCurrentPosition()` döner.
4. Servis ayrıca saniyelik `onTick()` → `broadcastState()` yayınlar (RadioService:1841–1854).

### A.2 Yarış 1 (kesin var; V7-05'in olası nedenlerinden biri): bayat yayın vurguyu ve kaydırmayı eski paragrafa geri çekiyor

- Dokunuştan **önce** gönderilmiş, ama UI'ya dokunuştan **sonra** ulaşan bir yayın olabilir: saniyelik tick ya da `startForegroundService` SEEK'i işlenmeden önce kuyruğa girmiş bir yayın. Servis komutu da yayın da system_server üzerinden asenkron gelir, yani sıra garanti değildir. Bu yayın hâlâ `position_ms ≈ 4:31` taşır.
- `bind()` (PPC:604) bu yayını işlerken `updateHighlightTarget()` (PPC:1358) çağırır, ama hedef zaten -1'dir. Ardından `updateHighlight(false)` (PPC:1376) gelir: `indexAt(4:31) ≠ highlightedIndex`. Sonuç: `applyHighlight(eski)` ve `following` artık true olduğu için **`scrollToParagraph(eski)`**. Bir sonraki yayında (0:17) vurgu ve kaydırma yeniden yeni paragrafa döner.
- Aynı pencerede bir de K9 telafisi var (PPC:632–636): CONNECTING'e düşen bir yayında `position_ms=0` gelirse ve `previousState != null` ise `positionMs` eski değerde (4:31) tutulur. PLAYING'den başlayan dokunuşta hedef kurulmadığı için bu da vurguyu eski paragrafa çeker. Bu durum hatadan ya da boştan `prepareEpisodeAt` yoluyla oluşur.
- Vurgu kısa süre eski paragrafa zıplıyor ve `smoothScrollTo` zinciri (yeni → eski → yeni) 250 ms'lik `ANIMATED_SCROLL_GAP` içinde birbirini kesiyor. Gözlemciye bu, "titreme" ya da yanlış yerde duran bir kaydırma olarak görünür.
- **Güven:** Yarışın varlığı **yüksek**: kod açık, PLAYING'de hedef kurulmuyor ve `updateHighlightTarget` hedefi konumdan bağımsız temizliyor. V7-05'in tek nedeni olması **orta-düşük**: son `scrollToParagraph(yeni)` çağrısı normalde tam hedefe iner, bu yüzden "kesik kalma"yı tek başına tam açıklamıyor.

### A.3 Yarış 2 (V7-05'in "yalnız ilk denemede" olmasını açıklayan aday): `smoothScrollTo` animasyonunun yarıda kesilmesi

- `NestedScrollView.smoothScrollBy`, son kaydırmadan bu yana 250 ms geçmediyse yeni animasyon başlatmaz. Çalışan animasyonu `abortAnimatedScroll()` ile **bulunduğu ara konumda durdurur** ve yalnız istenen göreli `dy` kadar `scrollBy` yapar.
- Kesin hedefli çağrılar sorun değil: `scrollToParagraph` her seferinde mutlak hedef hesaplar. Ama **göreli** bir istek kendi animasyonumuzu yarıda bırakır.
- `transcriptText` `textIsSelectable="true"` (view_player_podcast.xml:217). **İlk dokunuşta** odağı alır (`focusableInTouchMode`) ve ACTION_UP'ta imleç/seçim dokunulan ofsete konur. Bu, `onPreDraw` → `bringPointIntoView` → `requestRectangleOnScreen` → `NestedScrollView.scrollToChildRect(…, immediate=false)` → `smoothScrollBy(0, delta)` zincirini tetikler. Dokunulan satır (kesik ilk satır) kısmen görünmüyorsa `delta ≠ 0` olur.
- Normalde bu, `onSingleTapConfirmed`'dan ~300 ms önce biter. Ama emülatörde kare süreleri çok uzundu (ilk ölçümde 50. yüzdelik 850 ms, 90. yüzdelik 2,7 sn). Bu durumda ön-çizim (pre-draw), bizim `scrollToParagraph` runnable'ımızdan **sonra** ve 250 ms içinde çalışabilir. O zaman bizim animasyonumuz başlangıç noktasında durdurulur: paragraf "satır ancak görünür" konumunda, **ilk satır üst kenarda** kalır.
- `autoScrollTarget` bir daha tutmaz, 800 ms sonra temizlenir. Sonraki düzeltme ancak bir sonraki paragraf değişiminde `updateHighlight` → `scrollToParagraph` ile gelir. Bu, gözlemdeki "~2 sn sonra otomatik takip düzeltti" ile uyumlu.
- Odak yalnız ilk dokunuşta alınır. Sonraki dokunuşlarda odak zaten var ve satır çoğunlukla görünürdür. Bu da "sonraki denemeler doğruydu" ile uyumlu.
- **Güven:** Orta-düşük. Emülatörde doğrulanamadı (emülator paylaşımlıydı). Telefonda gözlem gerekiyor.

### A.4 Önerilen düzeltmeler (mimari korunur: aynı controller, Fragment yok, LiveData akışı aynı)

| # | Yer | Öneri | Öncelik |
|---|---|---|---|
| A-F1 | PPC:1337–1349 `playFromParagraph` | `setHighlightTarget(startMs)` **her durumda** çağrılsın (PLAYING dahil). Snackbar yalnız CONNECTING'de kalsın. | Orta |
| A-F2 | PPC:1358–1369 `updateHighlightTarget` | Hedef, ilk "connecting değil" yayınında değil, servis konumu hedefe **yetiştiğinde** temizlensin: `isCurrent && !connecting && !idle && Math.abs(positionMs - highlightTargetMs) <= 1500`. Ek olarak bir zaman sınırı olsun: `highlightTargetSetAt` (SystemClock) + ~4 sn geçince temizle. Böylece bayat yayın (A.2) ve K9 telafisindeki eski `positionMs` vurguyu geri çekemez. `targetSeenCurrent` kuralı (bölüm değişti) aynen kalır. | Orta |
| A-F3 | PPC:1444–1471 `scrollToParagraph` + PPC:167 `clearAutoScroll` | **Yerleşme denetimi:** `clearAutoScroll` (800 ms) çalıştığında `following && highlightedIndex == hedefIndex && scrollY != autoScrollTarget` ise hedefi yeniden hesaplayıp bir kez daha `scrollTo` (anında) yapılsın. Hangi göreli istek araya girerse girsin (A.3, odak, `bringPointIntoView`, düzen değişimi) son konum doğrulanmış olur. Bunun için runnable'a index taşıyan küçük bir `settleScroll` alanı yeter. | Orta |
| A-F4 | PPC:1304–1316 `onTranscriptTap` | Kaydırmayı, dokunuşun ürettiği ön-çizimden sonraya bırak: `transcriptText.postOnAnimation(...)` ya da `scrollToParagraph`'ta `smoothScrollTo`'dan önce `transcriptScroll.stopNestedScroll`/`abort` yerine A-F3'e güven. A-F3 varsa A-F4 isteğe bağlı. | Düşük |

Test önerisi (telefonda): çalarken uzak bir paragrafa (≥4 dk geri) üst kenarda kesik ilk satırdan dokunma. Sayfa yeni açılmışken (odak yok) 3 kez, sonra 3 kez daha. Her dokunuştan 0,5 / 1 / 2 sn sonra ekran görüntüsü alınmalı. `adb logcat -s RadioService` ile "State: playing -> buffering" sırası da kaydedilmeli.

---

## GÖREV B — Oynatmada `uiautomator dump` "could not get idle state"

### B.1 Ölçüm (emülatör, API 34, SwiftShader; podcast sayfası tam açık, Easy English çalıyor, 1,25×)

- `dumpsys gfxinfo` (10 sn): **15 kare** (~1,5 kare/sn). Sürekli animasyon ya da invalidate döngüsü **yok**.
- `framestats` (8 sn): her saniye bir çift kare görülüyor.
  - 1. kare: **tam düzen geçişi** (traversal→draw 5–20 ms), çizim kaydı 3–15 ms, GPU 20–35 ms.
  - 2. kare: ~16 ms sonra, düzensiz yalnız çizim (GPU 55–70 ms).
  - Paragraf değişiminde 7–8 karelik kısa bir patlama var (250 ms `smoothScrollTo`). Bu beklenen davranış.
- Duraklatınca kare üretimi duruyor ve `dump` çalışıyor (doğrulama raporuyla uyumlu).
- `uiautomator events` çıktısında saniyelik `TYPE_WINDOW_CONTENT_CHANGED` görülüyor: SUBTREE/TEXT/CONTENT_DESCRIPTION/STATE_DESCRIPTION, SeekBar(Slider) STATE_DESCRIPTION, ViewGroup ENABLED. Ölçüm başka ajanın müdahalesiyle kesildiği için sayım eksik.

**Yorum:** `uiautomator dump`, `UiAutomation.waitForIdle` ile belirli bir süre boyunca erişilebilirlik olayı gelmemesini bekler. Uygulama saniyede en az bir içerik değişimi olayı ürettiği sürece bu sessizlik penceresi hiç oluşmaz. Konum metni ve kaydırıcının her saniye değişmesi bu yüzden **kaçınılmazdır**: "idle olmama" tek başına sıcak bir döngü kanıtı değildir.

Asıl gereksiz maliyet şu: her saniye, değişmeyen değerlerin yeniden atanması yüzünden **tüm pencere hiyerarşisinin düzen geçişi** yapılıyor (ana ekran istasyon listesi + Bugün kartı + sayfa) ve fazladan bir kare çiziliyor. Ayrıca her saniye birkaç erişilebilirlik eylemi silinip ekleniyor (TalkBack olay gürültüsü).

**Güven:** Ölçülen kare deseni için yüksek. Olay kaynaklarının dağılımı için orta.

**Test aracı önerisi:** Oynatma sırasında hiyerarşi için `adb shell dumpsys activity top` kullanılabilir (idle beklemez). Ya da dump'tan önce duraklatılabilir.

### B.2 Her tick'te (saniyelik yayın → `onState` → `sheet.bind` → `mini.bind` + `podcast.bind`) koşulsuz yapılanlar

"requestLayout" olanlar tüm pencereyi yeniden ölçtürür. "a11y" olanlar erişilebilirlik olayı üretir.

| Yer | Ne | Etki | Korunuyor mu |
|---|---|---|---|
| PPC:897 `btnPlay.setIconResource(...)` | Her çağrıda yeni Drawable örneği; `MaterialButton.setIcon` aynı nesne değil diye `updateIcon` → `setCompoundDrawablesRelative` | **requestLayout + invalidate** | Hayır |
| PPC:887 `durationText.setText(...)` | Değer sabit. `wrap_content` TextView'da her `setText` `checkForRelayout` → requestLayout | **requestLayout** + a11y (SUBTREE) | Hayır |
| PPC:884 `positionText.setText(...)` | Saniyede bir değişmesi doğal. Ama `wrap_content` (layout:334–338) olduğu için her değişim requestLayout | **requestLayout** | Değişince (kaçınılmaz). Genişlik sabitlenirse yalnız invalidate olur |
| PPC:880–882 `seekSlider.setValueTo(to)` | Değer sabit. BaseSlider `setValueTo` koşulsuz `dirtyConfig` + `postInvalidate` (büyük olasılıkla 2. karenin kaynağı) | Fazladan kare | Hayır |
| PPC:889 `ViewCompat.setStateDescription(seekSlider, …)` | Her saniye değişir | a11y STATE_DESCRIPTION | View eşitliği denetler. Değer her saniye farklı |
| MPC:212–213 `badge.setText`, `title.setText` | Değer sabit | requestLayout (wrap_content ise) + a11y | Hayır |
| MPC:278–281 `setSubtitle` → `subtitle.setText` + `setTextColor` | Değer çoğunlukla sabit. **Sayfa daraltılmışken `subtitle` canlı bölge (polite)**: aynı metinle `setText` bile canlı bölge olayı gönderir | a11y (canlı bölge), requestLayout | Hayır |
| MPC:285 `toggle.setIconResource` | `btnPlay` ile aynı sorun | **requestLayout** | Hayır |
| MPC:325–328 `updateDescription` → `replaceAccessibilityAction(body, …)` | Her tick'te eylem silinip ekleniyor | a11y ×2 | Hayır (contentDescription View içinde korunuyor) |
| PSC:892–916 `updateHideable()` → `sheet.post(relabelDismissAction)` → `replaceAccessibilityAction(sheet, ACTION_DISMISS, …)` (PSC:757) | Her tick'te | a11y ×2 + post | Hayır |
| PSC:1153 `goalRingText.setText(...)` (`showProgress`) | Değer sabit | requestLayout/a11y | Hayır (diğer alanlar `setIfChanged` ile korunuyor) |
| MainActivity:845–867 `showProgress` | `totalDailyTime`, `goalRingText`, `goalRemainingText`, `goalLabelText` koşulsuz `setText` | requestLayout + a11y (görünmese de sayfanın altında düzen/çizim) | Hayır |
| MainActivity:803 `showEpisodeCredit` | Bölüm modunda `showProgress`'in az önce yazdığı `goalRemainingText`'i ("Hedefe X kaldı") hemen "Bitince +X eklenecek" ile **ezer**. Her tick'te metin gerçekten **iki kez değişir** | 2× requestLayout + a11y | Hayır |
| MainActivity:884–887 `updateTodayDescription` → `replaceAccessibilityAction(todayCard, …)` | Her tick'te (iki kez: `showProgress` ve `showEpisodeCredit`) | a11y ×4 | Hayır |
| PSC radyo yolu (PSC:1035, 1070–1073, 1097, 1126–1129) | `badge`/`status`/`sleepButton` `setText`, `playButton.setIconResource` | requestLayout + a11y (radyo modunda) | Hayır |

Korunanlar (sorun değil): PPC `renderStatus` (`lastStatusText`), `renderProgress`, `renderSpeed`, `todayText`, `renderHeader` başlığı, `renderSleep` (MaterialButton/View iç eşitlik denetimleri), `updateHighlight(false)` (aynı index'te no-op), PSC `renderTitle`, `setIfChanged` alanları, `StationAdapter.setPlaybackState` (değişmezse `notifyDataSetChanged` yok), `setEnabled`/`setAlpha`/`setVisibility`/`setContentDescription` (View içinde eşitlik denetimi).

Bulunamayanlar: sürekli `postDelayed` döngüsü (PPC'de yalnız tek seferlik `autoplayTimeout`/`clearAutoScroll`/`clearRestoreGuard` var), ProgressIndicator belirsiz animasyonu (`transcriptProgress` GONE kabın içinde), span değişimi (yalnız paragraf değişince). Servis tarafında `onTick` her saniye `updateNotification(false)` çağırıyor (RadioService:1853). Arayüz kapsamı dışında; Backend kısıtlıyor mu kontrol etmeli.

### B.3 Kök neden ve etki

- **Kök neden:** Bağlama (bind) kodu idempotent değil. Saniyelik yayında değişmeyen metinler, simgeler ve erişilebilirlik eylemleri yeniden atanıyor. Bunların ikisi (`setIconResource`, `wrap_content` `setText`) her saniye **tüm pencerenin** düzen geçişine yol açıyor. `setValueTo` fazladan bir kare çizdiriyor. Bölüm modunda `goalRemainingText` her tick'te iki farklı metin arasında gidip geliyor.
- **Pil:** Etki orta-düşük. Sürekli döngü yok, ekran kapalıyken Activity durduğu için LiveData gözlemcisi pasif. Ekran açık ve oynatıcı görünürken saniyede 1 tam düzen + 2 kare gereksiz. Hedef: saniyede 1 kare, yalnız kaydırıcı ve konum metni invalidate'i, düzen geçişi yok.
- **Erişilebilirlik:** Etki orta. Her saniye 4–8 erişilebilirlik eylemi silinip ekleniyor ve aynı metin canlı bölgeye (mini `subtitle`, daraltılmışken) yeniden yazılıyor. TalkBack'in aynı canlı bölge metnini tekrar okuyup okumadığı **cihazda doğrulanmalı** (U12 kapsamı).
- **Test otomasyonu:** `uiautomator dump` oynatmada hiç çalışmaz. Bu düzeltmelerden sonra da tamamen çözülmeyebilir (konum her saniye değişiyor). Yukarıdaki araç önerisi geçerli.

### B.4 Düzeltme önerileri (mimari korunur; yalnız bind/render içinde koruma)

| # | Yer | Öneri | Öncelik |
|---|---|---|---|
| B-F1 | PPC:897, MPC:285, PSC:1097 | Simge durumunu alan olarak tut (`Boolean lastPlayIcon`). Yalnız değişince `setIconResource`. | **Yüksek** (her saniye tam düzeni kaldırır) |
| B-F2 | MainActivity:840–872 + 784–807 | `goalRemainingText` için önce son metni hesapla (bölüm modunda kredi satırı, değilse kalan), sonra **tek** `setIfChanged`. Diğer Bugün kartı metinleri de `setIfChanged` ile yazılsın. `updateTodayDescription` yalnız açıklama değişince çağrılsın; `replaceAccessibilityAction(todayCard)` bir kez (onCreate) eklensin. | **Yüksek** |
| B-F3 | PPC:880–887 | `if (seekSlider.getValueTo() != to) seekSlider.setValueTo(to)`; `durationText` için `setIfChanged`. `positionText` yalnız saniye değişince yazılsın. Layout:334 `podPosition`/`podDuration` için genişlik sabitlensin (`minEms`=`maxEms`, ya da `tnum` + sabit dp), böylece `setText` yalnız invalidate eder. | Orta |
| B-F4 | MPC:212–213, 278–281 | `badge`/`title`/`subtitle` için `setIfChanged` (PSC:1203'teki yardımcının MPC'ye kopyası ya da ortak statik yardımcı). `setTextColor` yalnız `error` değişince. Canlı bölge olayı da yalnız gerçek değişimde gider. | Orta (TalkBack için yüksek) |
| B-F5 | MPC:325–328, PSC:743–762 | `replaceAccessibilityAction`: etiket/eylem değişmedikçe yeniden kurma. Son etiket alanda tutulsun (`lastMiniClickLabel`, `dismissActionLabeled`). `updateHideable` yalnız `hideable` değiştiğinde ya da durum geçişinde `relabelDismissAction` post etsin. | Orta |
| B-F6 | PPC:888–890 | `setStateDescription`'ı saniye yerine yalnız erişilebilirlik açıkken (`accessibilityManager.isEnabled()`) güncelle. Ya da Slider'ın kendi değer okumasına bırak. Kaydırıcı odaktayken TalkBack'in değer okuması korunmalı. | Düşük |
| B-F7 | PSC:1153, PSC:1035/1070/1126 (radyo yolu) | `setIfChanged` ile tutarlı hale getir. | Düşük |

Doğrulama ölçütü (düzeltmeden sonra, emülatörde ya da telefonda, sayfa açık ve çalıyorken):
- `dumpsys gfxinfo` 10 sn'de **≤ 11 kare**.
- `framestats` saniyelik karelerde traversal→draw **< 1 ms** (düzen geçişi yok).
- `uiautomator events` saniyede ≤ 2 olay ve `replaceAccessibilityAction` kaynaklı olay yok.
- TalkBack açık, sayfa daraltılmış: mini durum satırı aynı metni tekrar okumuyor.

---

## Öncelik özeti
1. **B-F1 + B-F2** (Yüksek): Her saniyeki tam pencere düzenini ve Bugün kartındaki çift metin değişimini kaldırır. Küçük, yerel değişiklik; davranış değişmez.
2. **A-F1 + A-F2 + A-F3** (Orta): Dokun-atla vurgusunu bayat yayına karşı korur ve kaydırmanın son konumunu doğrular. V7-05'in iki aday nedenini birlikte kapatır.
3. **B-F3…B-F5** (Orta): Fazladan kare ve TalkBack olay gürültüsü.
4. **B-F6, B-F7, A-F4** (Düşük).
