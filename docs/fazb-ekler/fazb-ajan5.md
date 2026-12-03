# Faz B — Ajan 5 (Denetçi) teknik ön raporu: sürüklenebilir oynatıcı

Tarih: 2026-12-03 · Kod değiştirilmedi. Dal `tur3` @ `55d2402` (1.2.0).
Girdi: CLAUDE.md, `docs/adim1-arayuz-arastirma.md` §2.3, `docs/adim1-kararlar.md` §0/§1, `docs/adim1-ekler/adim1-ajan5.md` §2–4, `docs/tur5-kararlar.md` §1–§8.
Ürün sahibi kararları: Spotify tarzı sürüklenebilir sayfa; istasyona/bölüme dokununca oynatıcı açık gelir; PlayerActivity B2 bitene kadar yedek. B1 = sayfa + radyo tam görünümü (Main + EpisodeList), B2 = podcast oynatıcının sayfaya taşınması.

**Material 1.12.0 API'si yerel AAR'dan `javap` ile doğrulandı** (`~/.gradle/caches/.../material-1.12.0.aar`). Önceki raporlarda varsayılan iki şey bu sürümde YOK ya da farklı çalışıyor: A5-72 ve A5-74.

---

## 1. Mevcut yapı ve B1 kurulumu

**A5-70 — Mevcut durum (dosya:satır)**
- `activity_main.xml:5` kök zaten `CoordinatorLayout` (`@+id/mainRoot`). İçinde `mainContent` LinearLayout (`:13-215`) ve `include view_mini_player` var, `layout_gravity="bottom"` (`:218-222`). Henüz Behavior yok.
- `activity_episode_list.xml:2` kök **LinearLayout** (`episodeListRoot`). Mini oynatıcı listenin altında ayrı bir satır (`:140`). B1'de kök CoordinatorLayout olmalı; liste kısmı bir iç LinearLayout'a sarılır.
- `view_mini_player.xml:6-18`: kök `miniPlayer` (`wrap_content`, `elevation 3dp`, `visibility=gone`). İçinde 2dp ilerleme (`:21`), 64dp satır (`:35-43`), gövde `miniPlayerBody` (`:46`), uyku (`:108-125`), ▶ (`:127-135`).
- `MiniPlayerController.java`
  - `:68-90` kurucu `activity.findViewById` ile bağlanır.
  - `:285-290` `setShown` → `VISIBLE/GONE`.
  - `:115-118` `visibleHeight()` = `root.getHeight()`.
  - `:296-305` gövde tıklaması: podcast'te PlayerActivity, radyoda `RadioBodyAction`.
  - `:309-345` uyku diyaloğu.
- `MainActivity.java`
  - `:271-273` mini (hideWhenIdle=false). Gövde radyoda **TOGGLE** yapıyor (`:272`).
  - `:799-812` inset dinleyicisi `mainRoot`'ta ve `CONSUMED` döner. `:814-821` liste alt dolgusu `visibleHeight()`'tan hesaplanır.
  - `:823-827` Snackbar mini'ye çapalanır.
  - `:455-466` `showInitialState()` her onResume'da `miniPlayer.showIdle(last)` çağırır.
- `EpisodeListActivity.java`: `:148-150` mini (hideWhenIdle=true), `:400-420` inset'ler ve alt dolgu, `:381-395` `onState` + kredi Snackbar'ı.
- `PlaybackStateStore`: tekil, `LiveData<PlaybackSnapshot>`, `current()` (`:84`). `PlaybackSnapshot`: radyo görünümü için gereken alanların hepsi var (§7).

**A5-71 — Önerilen kurulum: `PlayerSheetController`, Fragment değil (B1)**
- B1'de Fragment gerekmez. Radyo tam görünümü yalnız snapshot'ı gösteren basit bir View grubudur. Fragment yaşam döngüsü (onDestroyView temizliği, `requireContext`) asıl B2'de PlayerActivity mantığı taşınırken gerekir.
- **B1 önerisi:** yeni ortak layout `view_player_sheet.xml`. Kökü `@+id/playerSheet` (FrameLayout, `match_parent` × `match_parent`, `app:layout_behavior=...PlayerSheetBehavior`), iki çocuğu var:
  - (1) mevcut `view_mini_player` (include; üstte, peek alanı).
  - (2) `@+id/playerFull`. Bu `FrameLayout` bir kap: B1'de içine `view_player_radio.xml` gelir, B2'de podcast içeriği (Fragment ya da view).
- Yeni sınıf `PlayerSheetController` (UI) `MiniPlayerController`'ı **sarar**, onun yerine geçmez. Görevleri:
  - Behavior'ı bağlamak.
  - peek hesabı, `onSlide` geçişi, geri tuşu, a11y, durum kaydı.
  - Radyo tam görünümünü bağlamak (`bind(snapshot)`, `setStreak(int)`).
  - Gövde tıklamasını "genişlet" yapmak.
  
  İki Activity de `new PlayerSheetController(this, savedInstanceState, hideWhenIdle)` çağırır ve `onState` içinde `sheet.bind(snapshot)`'a geçer.
- **peekHeight:** `mini satır (64dp) + ilerleme (2dp; görünürse) + nav bar inset`.
  - Değer Activity'nin kök inset dinleyicisinde `behavior.setPeekHeight(miniMeasuredHeight + bars.bottom)` ile verilir.
  - Kök dinleyici `CONSUMED` döndüğü için Behavior'ın kendi inset mantığı hiçbir şey görmez. Bu yüzden belirlilik için `setGestureInsetBottomIgnored(true)` çağrılmalı.
  - `MiniPlayerController.setSystemInsets` (`:101`) mini köküne alt dolgu ekliyor. Sayfada bu dolgu **mini satıra değil sayfa köküne** verilmeli. Aksi halde tam açıkken nav bar payı mini'nin içinde kalır.
  - Tam görünüm üstte `bars.top` dolgusu alır: sayfa tam açıkken status bar'ın altına uzanır (`fitToContents=true`, expandedOffset 0).
- **Ayarlar:**
  - `fitToContents=true`: yarı açık durum yok. Spotify da iki durumlu.
  - `skipCollapsed=false`.
  - `saveFlags` varsayılan; hideable kodda verilir (A5-78).
  - `setHalfExpandedRatio` kullanılmaz.
- **onSlide(offset):**
  - Önce `offset` `[0,1]` aralığına sıkıştırılır. Gizli aralıkta değer negatif gelir.
  - `mini.alpha = 1 - min(1, offset*3)`, `full.alpha = max(0, (offset-0.2)/0.8)`.
  - `onStateChanged`'te:
    - EXPANDED → mini `INVISIBLE` + `importantForAccessibility=noHideDescendants`, tam görünüm `VISIBLE`.
    - COLLAPSED → tersi.
    - DRAGGING/SETTLING → ikisi de VISIBLE.
  
  Tıklama sızmasını önlemek için görünmez taraf `setClickable(false)` yapılmaz; görünürlüğü `INVISIBLE` olur.
- **STATE_HIDDEN:**
  - EpisodeList'te boşta (`hideWhenIdle`) `setShown(false)` yerine `behavior.setState(STATE_HIDDEN)` kullanılır.
  - Main'de mini her zaman görünür (A10 kararı; boşta son istasyon). Bu yüzden B1'de Main'de hideable=false.
  - **`setShown`'un `GONE` yapması sayfayı bozar.** Behavior `child.isShown()` false iken dokunmaları yok sayar ve yerleşimi bozulur. Sayfa kökü asla GONE olmaz; yalnız state değişir.

**A5-72 — Gerileme riski: liste alt dolgusu** (`MainActivity.java:814-821`, `MiniPlayerController.java:115-118`)
`visibleHeight()` = `root.getHeight()`. Sayfa `match_parent` olunca bu değer **ekran yüksekliği** olur ve liste bir ekran boyu boş dolgu alır. B1'de dolgu `behavior.getPeekHeight()` (gizliyse `navBarInset`) üzerinden hesaplanmalı. Snackbar çapası (`:826`) da aynı nedenle değişir:
- COLLAPSED'da sayfa çapa olamaz (yüksekliği tam ekran). Ya mini satır (`miniPlayerRow`) çapa olur ya da `Snackbar.setAnchorView(null)` + alt kenar boşluğu = peek kullanılır.
- EXPANDED'da Snackbar sayfanın kontrollerini örter. Ya çapa tam görünümün alt kontrol satırı olur ya da Snackbar ertelenir.

## 2. İç içe kaydırma (B2 temeli şimdiden)

**A5-73 — `behavior_draggableOnNestedScroll` Material 1.12.0'da YOK**
- 1.12.0 `res/values/values.xml` içindeki `behavior_*` öznitelikleri: autoHide, autoShrink, draggable, expandedOffset, fitToContents, halfExpandedRatio, hideable, overlapTop, peekHeight, saveFlags, significantVelocityThreshold, skipCollapsed.
- `setDraggableOnNestedScroll` metodu da yok. Araştırma raporu §2.3'teki 2. çözüm bu sürümde **uygulanamaz**; yükseltme (1.13) gerekir, o da ayrı bir karar konusu.

**A5-74 — `setDraggable(false)` tutamacı da kilitler**
- Bytecode'a göre `onInterceptTouchEvent` ilk iş `draggable` alanına bakıyor; false ise tüm olayları yok sayıyor. `onNestedPreScroll` de `draggable`'a bakıyor.
- Yani "tam açıkken setDraggable(false) + tutamaçtan sürükle" iki ayrı ayar olarak **çalışmaz**: tutamaçtan da sürüklenemez. `BottomSheetDragHandleView` yalnız bir ImageView'dur, sürüklemeyi Behavior yapar.
- **Önerilen doğru temel (B1'de kurulsun; radyo görünümü yatay ekranda zaten kaydırma isteyecek):**
  ```java
  final class PlayerSheetBehavior<V extends View> extends BottomSheetBehavior<V> {
      @Nullable View dragRegion;          // tutamaç + başlık şeridi (≈ üst 72dp)
      @Override public boolean onInterceptTouchEvent(CoordinatorLayout p, V child, MotionEvent e) {
          if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
              boolean expanded = getState() == STATE_EXPANDED;
              setDraggable(!expanded || (dragRegion != null
                      && p.isPointInChildBounds(dragRegion, (int) e.getX(), (int) e.getY())));
          }
          return super.onInterceptTouchEvent(p, child, e);
      }
      @Override public boolean isHideableWhenDragging() { return false; } // A5-78'e kadar
  }
  ```
  - Collapsed'da sayfanın her yeri sürüklenir (mini'yi yukarı çekmek).
  - Expanded'da yalnız `dragRegion`'dan başlayan hareket sürükler. Metin, Slider ve hız şeridi hareketleri sayfaya kaçmaz.
  - `isPointInChildBounds` yalnız CoordinatorLayout'un doğrudan çocuklarıyla doğru çalışır. Torun view için `getDescendantRect` kullanılmalı ya da sayfa koordinatına çevrilmeli.
  - Not: `onTouchEvent` de `draggable`'a bakar; hareket ortasında değer değişmediği sürece sorun yok.
- `isNestedScrollingCheckEnabled()` (public, ezilebilir) false yapılmamalı. Nested child referansı kalkınca, tam açıkken içerik üzerinde aşağı sürükleme `tryCaptureView`'den geçip sayfayı yakalar. Yukarıdaki `draggable` kapısı bunu zaten önler.
- **Dokunma hedefi:** `BottomSheetDragHandleView` 48dp. 1.12'de tıklama yalnız erişilebilirlik hizmeti açıkken genişlet/daralt yapıyor (`onAccessibilityStateChanged`). Görenler için ayrıca "⌄ Küçült" düğmesi şart (A5-77).

## 3. Predictive back

**A5-75 — `OnBackPressedCallback` + Behavior'ın MaterialBackHandler'ı (1.12'de var)**
- `BottomSheetBehavior implements MaterialBackHandler`: `startBackProgress`, `updateBackProgress`, `handleBackInvoked`, `cancelBackProgress` mevcut. Standart (modal olmayan) sayfa geri çağrısını **kendisi kaydetmez**.
- Activity'de `getOnBackPressedDispatcher().addCallback(this, cb)` çağrılır. `cb.setEnabled(state == EXPANDED)` `onStateChanged`'te güncellenir; ilk değer restore sonrası `behavior.getState()`'ten alınır.
- `handleOnBackStarted/Progressed/Cancelled` doğrudan Behavior'a iletilir.
- **Tuzak (bytecode):** `handleBackInvoked()` **`hideable` true ise sayfayı GİZLER** (`setState(hideable ? HIDDEN : COLLAPSED)`; API 34+'te `finishBackProgressNotPersistent` → HIDDEN). EpisodeList'te hideable=true olacağı için geri hareketi oynatıcıyı yok eder (ve A5-78 yapılırsa durdurur). Çözüm:
  ```java
  boolean h = behavior.isHideable(); behavior.setHideable(false);
  behavior.handleBackInvoked();      // persistent yol → COLLAPSED
  behavior.setHideable(h);
  ```
  ya da `cancelBackProgress()` + `setState(COLLAPSED)`.
- Kayıt sırası: Main'de başka geri çağrısı yok. Settings'in kendi çağrısı (`SettingsActivity.java:191`) ayrı Activity'de. Sayfa çağrısı onCreate'te eklenir. B2'de tamamlanma `BottomSheetDialog`'u kendi penceresinde, çakışmaz.
- API 24-33: `handleOnBackPressed` → aynı sarmalayıcı (backEvent null ⇒ eşzamanlı setState).

## 4. TalkBack ve WCAG 2.5.7

**A5-76 — Erişilebilirlik kurulumu**
- `behavior.setUpdateImportantForAccessibilityOnSiblings(true)`. Bytecode'a göre CoordinatorLayout'un **doğrudan çocuklarını** gezer: Main'de `mainContent`, EpisodeList'te yeni iç kap. Tam açıkken bunlar `noHideDescendants` olur, kapanınca eski değerleri geri yüklenir.
  - Sonradan eklenen Snackbar bundan etkilenmez, okunur kalır.
  - EpisodeList'teki `stateContainer` gibi view'lar iç kapta kalmalı. Kök çocuk sayısı 2 olsun (içerik + sayfa).
- Sayfa içi: COLLAPSED'da `playerFull` `noHideDescendants`, EXPANDED'da `miniPlayer` `noHideDescendants` (A5-71).
- **Durum açıklaması:** `ViewCompat.setStateDescription(sheetRoot, "Oynatıcı açık" | "Oynatıcı küçültülmüş")`. `announceForAccessibility` kullanılmaz (API 36'da kullanımdan kalkıyor). Behavior sayfaya genişlet/daralt eylemlerini zaten ekler (`updateAccessibilityActions`). Main'de hideable=false olduğu için "Kapat" eylemi görünmez; bu istenen davranış.
- **Odak:**
  - EXPANDED'a geçişte (yalnız kullanıcı eylemiyle) tam görünümün başlığına `performAccessibilityAction(ACTION_ACCESSIBILITY_FOCUS)` gönderilir. Başlık ("⌄ Küçült" düğmesi ya da istasyon adı) `setAccessibilityHeading(true)` alır.
  - COLLAPSED'a geçişte odak `miniPlayerBody`'ye döner.
  - Döndürme/restore sırasında odak taşınmaz.
- **Live region:** `miniPlayerSubtitle` `polite` (`view_mini_player.xml:98`). Tam görünüm de aynı metni gösterecekse yalnız görünür olanın live region'ı açık kalmalı, yoksa TalkBack iki kez okur. Tam görünümde saniyelik sayaç live region OLMAMALI (dakika hassasiyetli metin yeterli; B12 ilkesi).
- **WCAG 2.5.7 (her sürüklemenin tek dokunuş karşılığı):**

  | Sürükleme | Tek dokunuş karşılığı |
  |---|---|
  | yukarı aç | mini gövdeye dokun |
  | aşağı kapat | "⌄ Küçült" düğmesi + geri tuşu + tutamaç (TalkBack) |
  | aşağı kaydırıp durdur (A5-78) | tam görünümde "✕ Kapat" düğmesi |

- **Davranış değişikliği:** Main'de radyo mini gövdesi bugün TOGGLE (`MainActivity.java:272`). B1'de gövde = **genişlet** olmalı (EpisodeList ve Spotify ile tutarlı; oynat/duraklat zaten ▶ düğmesinde). `updateDescription` (`MiniPlayerController.java:279-282`) etiketi "Oynatıcıyı aç" olur. Bu değişiklik CLAUDE.md'ye yazılmalı.
- B2 için korunacaklar: paragraf a11y eylemleri, `autoNote` `replaceAccessibilityAction`, kompakt düzen (`PlayerActivity` `applyCompactLayout`/`isTouchExplorationOn`). Fragment'ta eylem kimlikleri `onDestroyView`'da kaldırılmalı.

## 5. Durum koruma

**A5-77 — Döndürme, süreç ölümü ve palet yeniden başlatma**
- **Döndürme:** CoordinatorLayout SavedState Behavior durumunu kaydeder (sayfa kökünün `id`'si gerekir). DRAGGING/SETTLING durumu COLLAPSED olarak geri gelir. Döndürme işi otomatik çözülür; geri çağrısının `enabled` değeri restore sonrası `getState()`'ten yeniden kurulmalı.
- **Süreç ölümü:**
  - Sayfa EXPANDED geri gelir ama servis yoktur. Store `EMPTY` verir, Main `showInitialState` ile son istasyonu boşta gösterir.
  - Öneri: EXPANDED geri yüklenir; radyo tam görünümü boşta "son istasyon + ▶ Dinlemeye başla" düzenini göstermeli. Bunun için tam görünümün de bir `showIdle(Station)` karşılığı olmalı.
  - Süreç ölümünde tam görünümün boş kalmaması kabul kriteri olmalı.
  - EpisodeList'te boşta kural HIDDEN'dır. Restore EXPANDED gelip snapshot idle ise HIDDEN'a geçilir; tek sefer, animasyonsuz.
- **Palet değişimi (Faz A C2):**
  - Main `finish()+startActivity` ile yeniden açılıyor (`MainActivity.java:400-409`); SavedState **tamamen kaybolur**.
  - Uygulamalı senaryo: Ayarlar'a sayfa kapalıyken gidilir (üst çubuk tam açık sayfanın arkasında). Dönüşte sayfa COLLAPSED gelir, bu kabul edilebilir.
  - Sayfanın ⋮ menüsünden Ayarlar'a gidiş eklenirse restart intent'ine `EXTRA_OPEN_PLAYER` (A5-79) konmalı. Maliyeti tek satır; tutarlılık için **koruyun**.
  - EpisodeList `recreate()` kullanıyor (`:160-163`), SavedState korunur.
- **onResume sıfırlaması:**
  - `showInitialState()` (`MainActivity.java:455-466`) her onResume'da mini'yi boşta gösterir ve `hasServiceState=false` yapar. Tam açık sayfada bu, her Ayarlar/Takvim dönüşünde "Bağlanıyor"/boşta titremesi demektir.
  - Öneri: `PlaybackStateStore.current().hasServiceState()` ise boşta görünümü atlayıp doğrudan son snapshot bağlansın. Main'in ilerleme mantığına dokunmadan, yalnız sayfa için.
- `autoplayPending` kuralı (`PlayerActivity.java:327`, `:611-620`) B2'de Fragment'a aynen taşınır. B1'de dokunulmaz.

## 6. Giriş noktaları

**A5-78/79 — `EXTRA_OPEN_PLAYER` tasarımı**
- `MainActivity.EXTRA_OPEN_PLAYER = "com.example.radio_timer.extra.OPEN_PLAYER"` (boolean).
  - `onCreate` (savedInstanceState==null) ve `onNewIntent` içinde okunup **intent'ten silinir** (`consumeAutoPlay` deseni, `:368-375`). Son uygulamalardan açılışta (`FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`) yok sayılır.
  - Sayfa `setState(EXPANDED)` alır. Layout'tan önceyse Behavior bunu onLayout'ta uygular; `post` gerekmez.
- **PendingIntent kimliği — kritik:** `RadioService.java:2152-2154` `mainContentIntent` = `getActivity(rc 0, MainActivity, SINGLE_TOP|CLEAR_TOP, FLAG_IMMUTABLE)`. Kutlama bildirimi (`:2315-2318`) **aynı rc 0 + aynı bileşen + aynı bayraklarla** PendingIntent üretiyor. Extra'lar `filterEquals`'a girmez ve `FLAG_UPDATE_CURRENT` yok; sistem önce yaratılan PI'yı paylaştırır. Content intent'e `EXTRA_OPEN_PLAYER` eklenirse kutlama bildirimi de oynatıcıyı açar, ya da sıraya göre içerik dokunuşu açmaz.
  - **Ayrı request code** (`REQUEST_CODE_OPEN_MAIN_PLAYER = 11`; getActivity ad alanında 0/10/11 Reminder'da kullanılıyor, bu yüzden 12+ önerilir) ya da ayrı `setAction` şart.
- **Hedefler:**

  | Giriş | B1 hedefi | B2 hedefi |
  |---|---|---|
  | Çalma bildirimi içeriği, radyo (`contentIntentForMode` `:2137`) | Main + OPEN_PLAYER | aynı |
  | Çalma bildirimi içeriği, bölüm | PlayerActivity (TaskStack, rc 4) **değişmez** | Main + OPEN_PLAYER + show/episode |
  | `setSessionActivity` (`:656-661`, `:736-740`; aynı PI'yı kullanır) | kilit ekranı/kart → radyoda açık sayfa | aynı |
  | Kutlama bildirimi | Main, OPEN_PLAYER **yok** (rc 0 kalır) | aynı |
  | Hatırlatma "Dinlemeye başla" (`ReminderReceiver:111,135`) | AUTO_PLAY + **OPEN_PLAYER** (öneri; ÜS kararı "dokununca açık gelir" ile tutarlı) | aynı |
  | Hatırlatma içerik (rc 10) | yalnız Main | aynı |
  | "Devam et" bildirimi içeriği (`:2024`, V5-61) | radyo: Main + AUTO_PLAY + OPEN_PLAYER, **ayrı rc**; bölüm: PlayerActivity + `EXTRA_AUTOPLAY=true` | Main + OPEN_PLAYER + bölüm extra'ları + autoplay |

- **V5-61 tuzakları:**
  - (1) Devam et içeriği bugün `contentIntentForMode()` ile çalma bildirimiyle **aynı PI**. AUTO_PLAY oraya eklenirse duraklatılmış çalma bildirimine dokunmak da çalmayı başlatır. Ayrı PI şart.
  - (2) `handleAutoPlay` (`MainActivity.java:378-395`) yalnız **son istasyonu** çalar. Bölüm modundaki Devam et için yanlış hedef olur. Bölümde PlayerActivity autoplay yolu kullanılmalı (servis `PLAY_EPISODE`'u kaldığı yerden sürdürür).
  - Bu değişiklikler `RadioService`'te → Backend.
- EpisodeList'teki radyo mini gövdesi bugün Main'i CLEAR_TOP ile açıyor (`MiniPlayerController.java:301-303`). B1'de kendi sayfasını genişletir; Main'e gitmez.

## 7. Radyo tam görünümü: veri kaynakları

**A5-80**
- **Snapshot (değişiklik gerekmez):** `getStationName/Url`, `getPlayerState`, `isPlaying`/`isPlayingIntent`, `getNowPlaying` (ICY), `getMillisPlayed`, `getDailyGoal`, `isGoalReached`, `remainingToGoalMs()`, `getSleepRemainingMs`, `isRetrying`/`getRetryAttempt/Max`/`isWaitingNetwork` (`PlayerActivity.retryLabel` yeniden kullanılır), `getErrorCode`.
- **Station:** `getBadge`, `getRegion` → `StationAdapter.regionLabel(String)` (`StationAdapter.java:93`, static), `getGenreRes`, `getLevel`, `isMusicHeavy`. "Tür · ~Seviye" metni StationAdapter'da hazır (`:186` civarı). Ortak bir static yardımcıya çıkarılmalı, kopyalanmamalı.
- **Hedef halkası/metin:** Main'in `showProgress` mantığı (`MainActivity.java:724-…`). Aynı hesap `StatsHelper.progressPercent` + `TimeFormatter.formatGoal` ile yapılır; "1 dk'dan az" kuralı (B12) korunur.
- **Seri:** DB'ye ikinci kez gitmeyin. Main `loadStreak()` (`:769-776`) sonucu `lastStreak`'i `sheet.setStreak(n)` ile iletir. EpisodeList'te seri satırı gizli, ya da aynı `StatsHelper.loadStreak` tek sefer diskIO'da çağrılır.
- **Önceki/sonraki istasyon:** `RadioService.ACTION_NEXT_STATION` / `ACTION_PREV_STATION` **zaten var** (`RadioService.java:192-193`, işleme `:468-473`).
  - Yalnız `startForegroundService` ile gönderilmeli (`startForegroundCompat` ister). UI'dan `PlayerActivity.startForegroundCompat(c, intent)` kullanılır.
  - Sıra bölge filtresine göre (`StationCycle`, T4). 600 ms birleştirme serviste.
  - Bölümde bu eylemler ⟲10/⟳10 yapar; radyo görünümü yalnız canlı modda gösterilir.
  - **Backend değişikliği gerekmez.**
- **Uyku:** `MiniPlayerController.showSleepTimerDialog` (`:309`) private. Tam görünüm de kullanacağı için paket içi yapılmalı.
- **Kapat:** UI'dan bugüne kadar hiç `ACTION_STOP` gönderilmedi (grep: yalnız RadioService). `startService` + try/catch yeterli (servis yoksa zaten idle). Sözleşmeye "UI → Servis: ACTION_STOP (startService)" satırı eklenmeli.
- **İstasyona dokununca açılma:** `handlePlayStation` aynı URL'de **toggle** yapıyor (`RadioService.java:1203-1206`). Çalan istasyona dokunmak hem durduruyor hem oynatıcıyı açıyorsa kullanıcı "açtım ama durdu" der.
  - Kural: dokunulan istasyon `current().getStationUrl()` ile aynı ve `isPlayingIntent()` ise **yalnız genişlet**, PLAY_STATION gönderme. Değilse gönder + genişlet.
  - Sayfa, servis yayını gelmeden iyimser olarak istasyon adı/rozet + "Bağlanıyor…" göstermeli.
  - Main'deki `playStation` (`:354-365`) içine konur. Backend değişikliği gerekmez.

## 8. Aşağı kaydırıp kapatma + "Geri al" (A4-64)

**A5-81**
- **Mekanizma:**
  - `isHideableWhenDragging()` ezilmesi (A5-74) ile sürükleyerek gizleme açılıp kapatılabilir; programatik HIDDEN'ı etkilemez.
  - A4-64 açılınca: COLLAPSED'tan aşağı fırlatma → HIDDEN → `onStateChanged(HIDDEN)` içinde, **yalnız kullanıcı sürüklemesinden geldiyse** (önceki durum DRAGGING/SETTLING ve programatik bayrak yok) `ACTION_STOP` (startService) + Snackbar "Durduruldu · Geri al".
- **Riskler:**
  1. **Main'de çelişki:** mini her zaman görünür (A10). Durdurunca sayfa HIDDEN mı kalır, yoksa boşta son istasyonla COLLAPSED'a mı döner? Öneri: Snackbar süresince HIDDEN, sonra COLLAPSED + boşta görünüm. EpisodeList'te HIDDEN kalır. **ÜS/PM kararı gerekir.**
  2. **Yanlışlıkla durdurma:** liste kaydırırken mini'ye denk gelen aşağı fırlatma. `significantVelocityThreshold` yükseltilmeli; yalnız COLLAPSED'tan ve dikey mesafe > peek/2 ise.
  3. **Geri al içeriği:** radyo → `PLAY_STATION(lastUrl, lastName)`; bölüm → `playEpisode(show, ep)` (servis kaldığı yerden sürdürür).
     - Kayıplar: **uyku zamanlayıcı** (`handleStop` iptal eder), yeniden bağlanma sayacı, ICY başlığı. Kabul edilmeli ya da Geri al'da uyku dakikası yeniden gönderilmeli (kalan süre snapshot'tan).
     - Önceden **duraklatılmış** bir oturum durdurulduysa Geri al çalmamalı. Ama "duraklatılmış oturumu geri getir" yolu yok; PLAY_STATION çalmaya başlar. Öneri: Geri al yalnız durdurma anında `isPlayingIntent()` true ise gösterilir. Duraklatılmışsa yalnız "Durduruldu".
  4. **Kredi:** bölüm durdurulurken kapsam/konum kaydı `handleStop`'ta yapılır, kredi yalnız tamamlanınca; çift kredi riski yok. Durdurma, eşik içindeyse "son 30 sn" penceresini kaçırabilir: COMPLETED olmadan durdurulan bölüm kredi almaz. Mevcut davranışla aynı.
  5. **Snackbar çapası:** sayfa gizlenince çapa view'ı yok. `setAnchorView(null)` + alt boşluk navBarInset.
  6. **Store sırası:** STOP sonrası gelen `idle` yayını `bind` → hideWhenIdle HIDDEN ile çakışmaz. Main'de COLLAPSED'a dönüş Snackbar `onDismissed`'a bağlanmalı, yayına değil; yoksa sayfa hemen geri fırlar.
  7. **TalkBack:** gizleme eylemi Behavior'ın "Kapat" a11y eylemi olarak da görünür (hideable=true iken). Etiketi "Durdur ve kapat" olmalı (`replaceAccessibilityAction`).
- **Öneri:** A4-64 B1'in **son adımı** olsun (B1-b). Sayfa temeli cihazda doğrulanmadan açılmasın; bayrakla kapalı başlasın.

## 9. Riskler, gerileme listesi, cihaz doğrulama planı

**A5-82 — Risk tablosu**

| # | Risk | Etki | Önlem |
|---|---|---|---|
| R1 | Liste dolgusu/Snackbar çapası tam ekran yükseklikten hesaplanır (A5-72) | Yüksek, kesin | peek'ten hesapla |
| R2 | `setShown(GONE)` sayfayı bozar | Yüksek | yalnız state |
| R3 | Geri hareketi hideable sayfayı gizler (A5-75) | Yüksek | sarmalayıcı |
| R4 | `setDraggable(false)` tutamacı kilitler; `draggableOnNestedScroll` yok (A5-73/74) | Yüksek (B2) | PlayerSheetBehavior |
| R5 | rc 0 PI paylaşımı: kutlama bildirimi oynatıcıyı açar (A5-79) | Orta | ayrı rc |
| R6 | Çalan istasyona dokununca duraklama (A5-80) | Orta | yalnız genişlet |
| R7 | onResume `showIdle` titremesi açık sayfada | Orta | store.current() |
| R8 | Inset tüketimi: Behavior jest inset'ini görmez; peek nav bar'ın altında/üstünde kalır | Orta | elle peek + `setGestureInsetBottomIgnored(true)` |
| R9 | Yatay ekran: radyo tam görünümü sığmaz | Orta | `NestedScrollView` (R4 kapısı ile) ya da `layout-land` |
| R10 | Live region çift okuma | Düşük | tek görünür live region |
| R11 | API 24-25: `setStateDescription` ViewCompat ile no-op; geri hareketi animasyonsuz | Düşük | kabul |
| R12 | EpisodeList kökünün CoordinatorLayout'a dönüşmesi: `stateContainer` ortalaması, `showInfo`/chip yerleşimi | Orta | iç LinearLayout'a sar, ekran görüntüsü karşılaştırması |

**Gerileme listesi (B1):**
- mini ▶/❚❚, uyku diyaloğu ve kalan süre
- hata/yeniden bağlanma metinleri (T8)
- "♪ şu an çalan"
- Bugün kartı ve seri
- eski `date_key` filtresi
- kredi Snackbar'ının bir kez gösterilmesi (store `consumeCredit`)
- bölge chip'leri
- "Son çalınan"
- podcast sekmesinde "Devam et" kısayolu → PlayerActivity (B1'de değişmez)
- bildirim içerik dokunuşu (radyo/bölüm)
- hatırlatma AUTO_PLAY (aynı istasyon çalıyorsa yeniden bağlanmama)
- palet değişimi edge-to-edge (V5-9/V5-12)
- EpisodeList filtreleri, indirme diyaloğu ve oturum yokken gizli mini
- predictive back ile ana ekrandan çıkış (sayfa kapalıyken geri çağrısı **devre dışı** olmalı)
- medya tuşları (dokunulmaz)
- R8 release

**B1 cihaz doğrulama planı (Redmi API 35 + emülatör API 34; Git Bash'te `MSYS_NO_PATHCONV=1`):**
1. **Sayfa durumu:** `adb shell uiautomator dump /sdcard/ui.xml && adb pull`. `playerSheet` sınırları (`bounds`) ve `playerFull`'ün `visible-to-user` değeri, COLLAPSED/EXPANDED için ayrı dump. Ek olarak `adb shell dumpsys activity top | grep -A3 playerSheet`.
2. **Sürükleme:**
   - mini'den yukarı: `adb shell input swipe 540 2250 540 400 300` → EXPANDED.
   - tutamaçtan aşağı: `input swipe 540 120 540 2000 300` → COLLAPSED.
   - tam açıkken içerik ortasından aşağı: `input swipe 540 1200 540 2000 300` → **açık kalmalı** (R4).
   - yarıda bırakma: `input swipe 540 2250 540 1500 800` → en yakın duruma oturmalı.
   - `input draganddrop` yerine swipe süresiyle yavaş sürükleme.
3. **Dokunma:** mini gövde → açılır; "⌄" → kapanır; istasyon satırı → çalar + açılır; çalan istasyon satırı → **duraklamadan** açılır.
4. **Geri:** `input keyevent 4` açıkken → küçülür, sonra → uygulama arka plana gider. API 35'te jestli geri ile önizleme animasyonu (elle, ekran kaydı `screenrecord`). EpisodeList'te geri → sayfa **gizlenmemeli** (R3).
5. **Döndürme:** `adb shell settings put system accelerometer_rotation 0; settings put system user_rotation 1` → açık durum korunur, sonra `user_rotation 0`. Yatayda içerik kaydırılabilir.
6. **Süreç ölümü:** sayfa açıkken Home, `adb shell am kill com.example.radio_timer` (servis çalışmıyorken), sonra son uygulamalardan dönüş → EXPANDED + boşta son istasyon.
7. **Palet değişimi:** Ayarlar'da palet seçimi → Main yeniden açılır, sayfa COLLAPSED (ya da A5-77 uygulandıysa korunur), edge-to-edge bozulmaz.
8. **Giriş noktaları:**
   - çalma bildirimi içeriği (radyo) → açık sayfa.
   - kutlama bildirimi → **kapalı** sayfa (R5; hedefi düşürüp tetikle).
   - hatırlatma "Dinlemeye başla" → çalar + açık.
   - Devam et (T7 için 10 dk bekle ya da geçici süre) → radyo çalar + açık; bölümde PlayerActivity autoplay.
   - `dumpsys media_session` sessionActivity.
9. **TalkBack:** `adb shell settings put secure enabled_accessibility_services com.google.android.marvin.talkback/com.google.android.marvin.talkback.TalkBackService` (cihazda TalkBack yüklüyse; HyperOS'ta elle aç).
   - açıkken arka liste odaklanamaz (dump'ta `importantForAccessibility`); tutamaç çift dokunuşu → küçültür.
   - durum açıklaması okunur; odak başlığa gider, kapanınca mini'ye döner.
   - Test sonunda kapat.
10. **Sağlamlık:** `adb logcat -b crash` boş, `dumpsys activity processes` ANR yok. Uçak modunda yeniden bağlanma metni sayfada (**sonunda uçak modunu kapat**).
11. `svc power stayon usb` başta, `false` sonda.

**B2 cihaz doğrulama planı (B1'e ek):**
1. Senkron metin kaydırma (yukarı/aşağı, fırlatma) sayfayı **kapatmaz**. Tutamaç/başlık şeridinden sürükleme kapatır.
2. Dokun-atla, uzun basma seçimi + sistem Çevir menüsü sayfa içinde çalışır (ActionMode penceresi sayfanın üstünde).
3. Slider yatay sürükleme → sayfa kaymaz.
4. Hız şeridi (yatay kaydırma) çakışmaz.
5. ⟲10/⟳10, hız, kredi Snackbar'ı **tek kez** (sayfa + PlayerActivity yedeği aynı anda açıkken de).
6. Tamamlanma sayfası (`BottomSheetDialog`) yalnız COMPLETED geçişinde ve sayfanın üstünde. Geri hareketi önce dialog'u kapatır, sonra sayfayı küçültür.
7. "Tekrar dinle" ile ikinci kredi.
8. Döndürmede paragraf konumu ve takip modu korunur (V5-11 kuralı).
9. `autoplayPending` 5 sn kuralı.
10. Bildirim (bölüm) → Main + açık sayfa + doğru bölüm. Başka bölüm çalarken listeden yeni bölüme dokunma.
11. TalkBack: paragraf eylemleri, kompakt düzen.
12. İndirilmiş bölüm uçak modunda (sonunda kapat).
13. PlayerActivity'nin kaldırılması/kabuk olması ancak bu plan geçtikten sonra yapılır.

## 10. Dosya sahipliği önerisi

**A5-83**
- **UI (Ajan 2), B1:**
  - yeni `PlayerSheetController.java`, `PlayerSheetBehavior.java` (ya da Backend-B saf parça yoksa UI'da kalır)
  - `MiniPlayerController.java` (uyku diyaloğu paket içi, `setShown` → state, gövde = genişlet, `visibleHeight` → peek)
  - `MainActivity.java` (sayfa kurulumu, inset/peek, Snackbar çapası, `EXTRA_OPEN_PLAYER` okuma, çalan istasyona dokunma kuralı, palet restart intent'i)
  - `EpisodeListActivity.java`
  - `StationAdapter.java` (meta metni yardımcısı)
  - `res/layout/activity_main.xml`, `activity_episode_list.xml`, yeni `view_player_sheet.xml`, `view_player_radio.xml` (+ `layout-land` gerekirse)
  - `view_mini_player.xml`, `strings.xml`, ikonlar (`ic_expand_more`, `ic_skip_next/previous`, `ic_close`)
- **Backend (Ajan 3), B1 — küçük:**
  - `RadioService.java`: `contentIntentForMode()` radyo dalında `EXTRA_OPEN_PLAYER` + **yeni rc**; kutlama bildirimi rc 0 olarak kalır. "Devam et" içeriği için ayrı PI (radyo: Main + AUTO_PLAY + OPEN_PLAYER; bölüm: PlayerActivity autoplay; V5-61).
  - `ReminderReceiver.java`: LISTEN intent'ine OPEN_PLAYER.
  - `MainActivity.EXTRA_OPEN_PLAYER` sabitinin yeri UI ile sözleşmede sabitlenir. Öneri: `ReminderScheduler.EXTRA_AUTO_PLAY` deseninde `MainActivity`'de public sabit; Backend ona referans verir.
  - Servis eylemi eklenmez (NEXT/PREV/STOP mevcut).
- **Backend-B (isteğe bağlı):** saf `SheetStateRules` (ör. `targetStateFor(snapshot, hideWhenIdle, userDismissed)`, `shouldOfferUndo(wasPlayingIntent)`, `isProcessDeathRestore`) + birim testleri. `PlayerSheetBehavior` Android'e bağlı olduğu için test dışı.
- **B2:** UI ağırlıklı. `PlayerActivity` → `PlayerFragment` (ya da `PodcastPlayerView` + controller), `TranscriptFormatter`/`TranscriptSelectionCallback` dokunulmadan yeniden kullanılır. Backend: `contentIntentForMode()` bölüm dalı → Main + OPEN_PLAYER + show/episode; session activity aynı. `PlayerActivity` yedek olarak manifestte kalır.

---

## Net B1 mimari önerisi
1. Her iki host'ta kök `CoordinatorLayout`'un iki doğrudan çocuğu olur: içerik kabı + `@id/playerSheet`.
   - Sayfa `match_parent` olur. İçinde `view_mini_player` (peek) ve `playerFull` kabı (B1: radyo görünümü) bulunur.
   - Behavior: `PlayerSheetBehavior extends BottomSheetBehavior`. DOWN anında `setDraggable(!expanded || tutamaç/başlık bölgesi)`; `isHideableWhenDragging()=false` (A4-64'e kadar).
   - Ayarlar: `fitToContents=true`, `setGestureInsetBottomIgnored(true)`, `setUpdateImportantForAccessibilityOnSiblings(true)`.
2. `PlayerSheetController` (Fragment değil) `MiniPlayerController`'ı sarar. Sorumlulukları:
   - peek (mini + nav inset) ve `onSlide` çapraz geçişi.
   - OnBackPressedCallback (hideable'ı geçici kapatan sarmalayıcıyla).
   - stateDescription ve odak.
   - Radyo tam görünümünün snapshot'tan bağlanması.
   - Main'de hideable=false (her zaman mini), EpisodeList'te boşta HIDDEN.
3. Liste dolgusu ve Snackbar çapası peek'ten hesaplanır. Gövde dokunuşu = genişlet. Çalan istasyona dokunma = yalnız genişlet.
4. `EXTRA_OPEN_PLAYER` (Main, tüketilen extra). Bildirim/session için **ayrı request code** gerekir (kutlama bildirimi rc 0 ile çakışma). Bölüm hedefi B2'ye kadar PlayerActivity.
5. A4-64 kaydır-kapat + Geri al B1-b'de, bayrakla. Servis eylemi eklenmez (NEXT/PREV/STOP mevcut). Backend işi: PendingIntent'ler + Reminder (+ V5-61).
