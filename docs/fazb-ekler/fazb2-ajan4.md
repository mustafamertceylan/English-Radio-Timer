# Faz B2 — Ajan 4 (Kullanışlılık Önericisi) ön raporu: podcast sayfada, ⋮ menüsü, kaydırarak kapatma

Tarih: 2026-12-06 · Kod değiştirilmedi. Kimlikler A4-90'dan başlar. Hedef sürüm v1.4.0.
Okunanlar: CLAUDE.md; `docs/fazb-kararlar.md` (S1–S12, §4); `fazb-ajan4.md` (A4-70…84); `fazb-ajan5.md` A5-81; `fazb1-dogrulama.md` (V5-70…80).
Kod: `PlayerActivity` (onCreate, autoplay, `showMoreMenu`, `showDoneSheet`, `applyCompactLayout`), `activity_player.xml`, `PlayerSheetController`, `PlayerSheetBehavior`, `MiniPlayerController`, `view_player_full_radio.xml`, `view_player_sheet.xml`, `EpisodeListActivity`, `MainActivity`, `RadioService` (`contentIntentForMode`, `resumeContentIntent`, `onEpisodeResolved`, `saveEpisodeProgress`, `newSession`), `EpisodeProgressMath.resumePosition`.

Öncelik: **Yüksek** = B2'de mutlaka · **Orta** = B2'de olmalı · **Düşük** = sonraki tura kalabilir.

## Özet tablo

| Kimlik | Öncelik | Konu |
|---|---|---|
| A4-90 | Yüksek | Podcast tam görünümü: dikey yerleşim, sürükleme yalnız üst şeritten |
| A4-91 | Yüksek | Üst şerit: ⌄ + tutamaç + bölüm başlığı + "Bugün X / Y" + 👁 + ⋮ |
| A4-92 | Orta | Kontrol paneli: hız tek düğme + menü; podcast'e Uyku düğmesi |
| A4-93 | Yüksek | Metin alanının tüm davranışları aynen taşınır (kontrol listesi) |
| A4-94 | Orta | Tamamlanma: alt alta iki sayfa yerine sayfa içi panel; "Sonraki bölüm" yerinde çalar |
| A4-95 | Orta | Kredi ve diğer Snackbar'ların çapası; kredi uygulamada tek kez gösterilir |
| A4-96 | Yüksek | Yatay düzen: metin solda, kontroller sağda, üst şerit tek satır (V5-12 de kapanır) |
| A4-97 | Yüksek | Giriş noktaları: bölüme dokunma, podcast mini'si, "Devam et", bildirim → sayfa |
| A4-98 | Yüksek | Bölüm listesinde de sayfa açılabilir (radyo + podcast) → V5-80 çözülür |
| A4-99 | Orta | Sayfa açıkken mod geçişi ve mini ⇄ tam animasyonu (podcast) |
| A4-100 | Yüksek | ⋮ menüsü: radyo ve podcast maddeleri; V5-77 erişilebilir olur |
| A4-101 | Orta | Metin boyutu: iki menü maddesi yerine satır içi A− / A+ çubuğu |
| A4-102 | Düşük | "Bölüm bilgisi ve kaynak" diyaloğu ("Web'de aç" buraya taşınır) |
| A4-103 | Orta | ⋮ → İndir / İndirmeyi iptal et / İndirileni sil (ortak diyalog) |
| A4-104 | Yüksek | Kaydırarak kapatma: yalnız mini'den, eşikli, yalnız etkin oturumda |
| A4-105 | Yüksek | Ana ekranda "mini her zaman görünür" çelişkisinin çözümü |
| A4-106 | Orta | Boştaki mini son dinleneni gösterir: istasyon **ya da bölüm** (kaldığın yer) |
| A4-107 | Yüksek | Geri al: çalan/duraklatılmış oturum, uyku, podcast kapsamı |
| A4-108 | Yüksek | Tek kapatma dili + erişilebilirlik karşılığı (WCAG 2.5.7) |
| A4-109 | Düşük | V5-72: duruma göre değişmeyen, nötr başlık |
| A4-110 | Düşük | V5-73: yatayda tek satır üst şerit, sütunlar üstten başlar |
| A4-111 | Düşük | V5-74: kontroller alta sabitlenir, ♪ satırı yalnız boşluğu değiştirir |
| A4-112 | Düşük | V5-79: teşhis kaydı + elle deneme |
| A4-113 | Orta | PlayerActivity yedek: tek yönlendirici + geri dönüş bayrağı |
| A4-114 | Düşük | Süreç ölümünden sonra açık sayfanın podcast boşta görünümü |
| A4-115 | Orta | TalkBack (V5-78) B2 doğrulamasında zorunlu madde |

---

## 1. Podcast tam görünümü sayfada

### A4-90 (Yüksek): Dikey yerleşim
PlayerActivity'nin dikey düzeni korunur; yalnız toolbar sayfanın üst şeridine dönüşür. Kullanıcı aynı oynatıcıyı görür, öğrenme maliyeti yok. Faz A'da ölçülen metin alanı (%58,8) düşmemeli. A4-92 ile ~48dp kazanılır.
```
┌──────────────────────────────────────────┐
│ (status bar)                             │
│                  ───                     │ ← tutamaç ┐
│ [⌄]  Why we procrastinate        [👁] [⋮] │ ← 56dp    │ SÜRÜKLEME BÖLGESİ
│      Bugün 1 sa 20 dk / 4 sa             │           ┘ (playerTopBar)
├──────────────────────────────────────────┤
│ ⓘ Paragrafa dokun: oradan dinle     [✕]  │ ← transcriptInfoBar (kaydırmaz)
│ ┌──────────────────────────────────────┐ │
│ │ Neil: Hello, this is 6 Minute ...    │ │ ← NestedScrollView: sayfayı
│ │▌Sam: And I'm Sam. Today we ...       │ │   ASLA sürüklemez; seçim,
│ │ Neil: ...                            │ │   dokun-atla, takip
│ │                         [Takip et ↓] │ │
│ └──────────────────────────────────────┘ │
├──────────────────────────────────────────┤
│ %60 dinlendi · bitince +6 dk             │ ← ilerleme satırı (≥10 dk bölüm)
│ 3:12 ━━━━━━━━●─────────────────── 6:20   │ ← kaydırıcı
│ [0,9× ▾]   ⟲10    ( ❚❚ )    ⟳10   [☾]    │ ← A4-92
└──────────────────────────────────────────┘ (nav bar payı)
```
- Sürükleme bölgesi yalnız tutamaç + üst satır. B1 kapısı (`PlayerSheetBehavior.isInDragRegion`) olduğu gibi kullanılır. Kaydırıcı, metin ve kontroller açıkken sayfayı hiç sürüklemez. Kaydırıcının yatay sürüklemesi dikey harekete kayarsa sayfa kapanmamalı; doğrulamada denenmeli.
- Teknik not (Ajan 2/5): `BottomSheetBehavior` iç içe kaydırmada ilk görünür kaydırılabilir çocuğu bulur. Radyo `playerScroll` ve podcast `transcriptScroll` aynı sayfada dururken etkin olmayan görünüm **GONE** olmalı. Aksi halde yanlış çocuk izlenir. Kural yalnız iç görünümler için; sayfa kökü yine GONE olmaz.
- Metin gizliyken (👁) metin alanının yerine dizi rozeti (88dp) + bölüm başlığı + dizi adı gelir. Kontroller panelin altında kalır (radyo görünümüyle aynı dil).

### A4-91 (Yüksek): Üst şerit
- Solda ⌄ Küçült (48dp). Ortada bölüm başlığı (titleMedium, 1 satır + "…") ve altında "Bugün X / Y" (bodySmall). Bugünkü `episodeTitleBar` + `todayText` buraya taşınır.
- Sağda 👁 (metni gizle/göster, mevcut `btnTranscriptToggle`) ve ⋮ (A4-100). Simge düğmelerinde `insetLeft/Right=0` gerekir (CLAUDE.md).
- Dizi adı üst şeritte yer almaz; mini oynatıcıda ve ⋮ → Bölüm bilgisi'nde görünür. Üç satır metin alanından yer çalardı.
- Erişilebilirlik başlığı bölüm başlığıdır; sayfa açılınca odak oraya gider (S8 ile aynı).

### A4-92 (Orta): Kontrol paneli sıkıştırma + podcast'te Uyku
- **Hız:** 4 düğmeli toggle satırı (~56dp) yerine tek tonal düğme "0,9× ▾". Dokununca tek seçimli menü açılır: 0,75 / 0,9 / 1 / 1,25×, seçili olan işaretli. TalkBack okunuşu "Hız 0,9 kat, değiştir". Hız seçimi kalıcı (`podcast_speed`).
- **Uyku:** PlayerActivity'de podcast için Uyku düğmesi YOK. Servis bölüm modunda uykuyu destekliyor (`sleep_set_toast_episode`), mini'den kaldırılan ☾ ise yalnız radyo sayfasına taşındı. Yani B1'den beri podcast'te uyku kurulamıyor. Sağa ☾ simge düğmesi eklenir; uyku etkinken "☾ 14 dk" olur ve aynı diyaloğu açar (`MiniPlayerController.showSleepTimerDialog`).
- **Kapat** görünür düğme olmaz: ⋮ → "Oynatmayı kapat" ve mini'yi kaydırmak yeterli (A4-108). Radyo görünümündeki ✕ Kapat kalır; orada yer var.
- Kompakt yükseklikte (`COMPACT_HEIGHT_DP`) mevcut G2 kuralı aynen geçerli.

### A4-93 (Yüksek): Metin alanı aynen taşınır (kontrol listesi)
Taşınacakların tamamı, davranış değişmeden:
1. Senkron vurgu (`ParagraphHighlightSpan`), otomatik takip ve "Takip et". Programatik olmayan her kaydırmada takip bırakılır. Döndürmede korunur (K5, `restoreGuard`).
2. Tek dokunuşla paragrafa atlama. Duraklatılmış/tamamlanmış/etkin olmayan bölümde tek komut (K8); bağlanırken "Bölüm yükleniyor…".
3. Uzun basma seçimi + Kopyala + sistem Çevir (`TranscriptSelectionCallback`). **Geri sırası:** seçim açıkken ilk geri basışı seçimi kapatmalı, sayfayı küçültmemeli. ActionMode'un geri tuşunu `OnBackPressedCallback`'ten önce yakaladığı cihazda doğrulanmalı. Yakalamıyorsa sayfanın geri çağrısı ActionMode açıkken devre dışı kalmalı.
4. İpucu şeridi (`tipBanner` → `syncHint` → `autoNote`; tek seferde tek ipucu).
5. İlerleme satırı (K11, `covered_ms`); ⟲10/⟳10 bağlanırken soluk.
6. TalkBack: 3 erişilebilirlik eylemi. TalkBack açıkken tek dokunuşla atlama kapalı. Metin okunurken sayfa kapanmaz.
7. Durum metinleri: kredi satırı, "süre eklenmedi", sınır doldu (`creditLine`).
8. Metin yükleniyor / hata / "Web'de aç" durumu (`transcriptState`).
Öneri (Ajan 2/5'e): metin + kontrol mantığı PlayerActivity'den ortak bir denetleyici sınıfa çıkarılsın; sayfa ve (yedek) Activity aynı kodu kullansın. Böylece iki kopya birbirinden uzaklaşmaz (A4-113).

### A4-94 (Orta): Tamamlanma paneli sayfanın içinde
Bugün `BottomSheetDialog` açılıyor. Sayfanın üstünde ikinci bir alt sayfa olursa iki sürükleme ve iki geri katmanı oluşur. Öneri: COMPLETED'e geçişte (yalnız geçişte; 4b kuralı) kontrol paneli yerinde bu panele dönüşür, metin üstte görünür kalır (gözden geçirmeye uygun):
```
│ ✓ Tamamlandı · +6 dk eklendi        [✕]  │
│ Bugün 1 sa 26 dk / 4 sa                  │
│ [ Sonraki bölüm ▸ ]   ( Tekrar dinle )   │
```
- "Sonraki bölüm" sayfadan çıkmadan sonraki bölümü çalar (`playEpisode`); bugünkü `startActivity + finish` gider. "Tekrar dinle" mevcut K7 yolunu kullanır.
- ✕ kontrolleri geri getirir; tamamlanmış durumda ▶ baştan başlatır (TOGGLE kuralı). Kredi yoksa/sınır doluysa başlık metinleri bugünküyle aynı.
- Sayfa küçükken tamamlanırsa panel gösterilmez. Mini "Tamamlandı · +6 dk" yazar; kredi Snackbar'ı ekranda bir kez çıkar (A4-95). Sayfa sonra açılırsa panel o an görünür (oturum COMPLETED olduğu sürece).

### A4-95 (Orta): Snackbar çapası
- Sayfa açıkken çapa kontrol panelinin üstüdür (radyoda `buttonsRow` ile aynı mantık). Küçükken mini, gizliyse alt nav payı (A5-81 risk 5).
- Kredi Snackbar'ı uygulama genelinde bir kez (`takeNewCredit`). Ekranı açık olan (Main/EpisodeList) ile sayfa aynı kimliği iki kez göstermemeli; tek sahibi sayfa denetleyicisi olsun.

### A4-96 (Yüksek): Yatay düzen
```
┌───────────────────────────────────────────────────────────────────────┐
│ ─── [⌄] Why we procrastinate · Bugün 1 sa 20 dk / 4 sa       [👁] [⋮]  │ ← tek satır 48dp
├─────────────────────────────────────────┬─────────────────────────────┤
│ ⓘ Otomatik metin · ayrıntı (tek satır)  │ %60 dinlendi · bitince +6 dk│
│ Neil: Hello, this is ...                │ 3:12 ━━━━━●────────── 6:20  │
│▌Sam: And I'm Sam ...                     │   ⟲10    ( ❚❚ )    ⟳10      │
│ ...                       [Takip et ↓]  │   [0,9× ▾]      [☾]         │
└─────────────────────────────────────────┴─────────────────────────────┘
```
- Metin solda (~%60), kontroller sağda dikey sütunda. Backlog'daki V5-12 (yatayda metin alanı ~68dp) bununla kapanır: metin ekran yüksekliğinin tamamını kullanır.
- Tutamaç üst satırın içinde, solda kısa çizgi olarak durur; ayrı satır yok (A4-110 ile aynı). Sürükleme bölgesi yine bu satır.
- Tamamlanma paneli (A4-94) sağ sütunun yerine geçer.

### A4-97 (Yüksek): Giriş noktaları (B2 sonrası)
| Giriş | Bugün | B2 |
|---|---|---|
| Bölüm satırına dokunma (EpisodeList) | PlayerActivity autoplay | Çalar + sayfa açık gelir (aynı ekranda) |
| Aynı bölüme dokunma (çalıyor) | yalnız açar | yalnız sayfayı açar, komut yok |
| Aynı bölüm duraklatılmış | devam ettirir (`resolveAutoplay`) | aynı: devam + açık (radyodaki aynı-istasyon kuralıyla tutarlı) |
| Podcast sekmesi "Devam et"/"Yeni" kısayolu (Main) | PlayerActivity | Main'de çalar + sayfa açık |
| Podcast mini'si (Main ve EpisodeList) | PlayerActivity | sayfayı açar; ▶/❚❚ yalnız oynat/duraklat |
| Bölüm modunda bildirim/medya kartı/kilit ekranı | TaskStack → PlayerActivity | Main + `EXTRA_OPEN_PLAYER` (radyodaki rc 12 kuralı; tek kural). Açık soru S2 |
| "Devam et" bildirimi (bölüm, rc 14) | PlayerActivity autoplay | Main + AUTO_PLAY + OPEN; Main son bölümü sürdürür (A4-106'daki "son ortam") |
| Tamamlanma → Sonraki bölüm | yeni PlayerActivity | sayfada çalar (A4-94) |
- Podcast'te sayfa artık kilitli değil: `bind` içindeki `setLocked(... || episodeMode)` ve `collapse()` kalkar.
- Radyo çalarken bölüme dokunulursa "Radyo durduruldu" Snackbar'ı sayfa açıldıktan sonra çıkar (V5-71'in tersi; aynı çözüm).

### A4-98 (Yüksek): Bölüm listesinde de tam sayfa (V5-80 çözümü)
EpisodeList'teki sayfa B2'de `expandable=true` olsun; hem podcast hem radyo tam görünümü burada açılsın. Böylece radyo mini'sine dokunmak artık MainActivity'yi `CLEAR_TOP` ile açmaz, sayfa yerinde açılır. Geri tuşu önce sayfayı küçültür, sonra listeden çıkar. V5-80 tasarım gereği ortadan kalkar. Boşta sayfa yine HIDDEN (Host gerekmez); ⏮/⏭ ve Uyku aynen çalışır. `MiniPlayerController.onBodyClick` içindeki "Main'e git" dalı yalnız yedek olarak kalır.

### A4-99 (Orta): Geçişler
- Mini ⇄ tam (podcast): mini'nin 2dp ilerleme çizgisi solar, kaydırıcıya "uçmaz" (B1 tablosu). Başlık mini'den üst şeride solup belirir. Azaltılmış harekette anında.
- Sayfa açıkken mod değişirse (ör. podcast çalarken ⋮ → Diziye git yerine listeden istasyon seçildi, ya da medya tuşu) sayfa **açık kalır**. İçerik ~150 ms çapraz solmayla değişir, odak yeni başlığa gider. Kilitleme/küçültme yok.

## 2. ⋮ menüsü

### A4-100 (Yüksek): Maddeler
Yuva: üst şeridin sağı (B1'de boş bırakılan 48dp). PopupMenu, gruplar ayraçla ayrılır. Yalnız anlamlı maddeler görünür; etkin olmayanlar gizlenir, soluk bırakılmaz.

| Madde | Radyo | Podcast | Not |
|---|---|---|---|
| Metin boyutu | — | ✓ | A4-101; yalnız metin görünürken |
| Bölüm bilgisi ve kaynak | — | ✓ | A4-102 ("Web'de aç" burada) |
| İndir / İndirmeyi iptal et / İndirileni sil | — | ✓ | A4-103; duruma göre tek madde |
| Diziye git | — | ✓ | Main'de EpisodeList(show) açılır; aynı dizinin listesindeyse yalnız küçültür; başka dizideyse o liste açılır |
| Takvim ve haftalık özet | ✓ | ✓ | Ana ekrandaki Bugün kartına dokunmayla aynı hedef |
| Ayarlar | ✓ | ✓ | Tema/palet/hedef. Dönüşte palet değiştiyse Main restart intent'ine OPEN eklenir (S9), EpisodeList `recreate` ile sayfa durumunu korur. **V5-77 bununla test edilebilir hâle gelir** |
| Oynatmayı kapat | ✓ | ✓ | A4-108; radyoda görünür ✕ ile aynı yol (tek dokunuş alternatifi) |

- Radyoda en az 3 madde olur, menü boş kalmaz. "İstasyonu değiştir" ve "Hata ayrıntısı" B1 gerekçesiyle yine YOK.
- "Uyku" ve "Hız" menüde YOK; ikisi de görünür düğme (çift giriş kafa karıştırır).
- TalkBack: ⋮ etiketi "Diğer seçenekler" (mevcut `cd_more`).

### A4-101 (Orta): Metin boyutu
Bugünkü "Metni büyüt"/"Metni küçült" maddeleri menüyü her basışta kapatıyor; 3 adım için 3 kez menü açmak gerekiyor. Öneri: ⋮ → "Metin boyutu" bilgi şeridinin yerinde bir satır açar: `A−  18 sp  A+   [Tamam]`. Önizleme anlıdır; sınırlarda düğme devre dışı kalır. Satır 5 sn dokunulmazsa ya da Tamam'la kapanır. Takip konumu korunur (vurgulu paragraf ekranda kalır).

### A4-102 (Düşük): Bölüm bilgisi ve kaynak
Diyalogda dizi adı, yayın tarihi, süre, kısa açıklama, metin türü ("Senkron metin · otomatik oluşturulmuş olabilir" / "BBC metni" / "NPR metni"), kaynak satırı ("BBC Learning English", "NPR") ve [Web'de aç] düğmesi yer alır. BBC/NPR kaynak gösterimi içerik koşulları açısından da iyi (backlog 9). Bugünkü ayrı "Web'de aç" maddesi buraya taşınır.

### A4-103 (Orta): İndir
EpisodeList'teki Wi-Fi diyaloğu ([Wi-Fi'yi bekle][Şimdi indir][İptal]) ve iptal/silme onayı ortak yardımcıya taşınır; sayfa Main'de açıkken de çalışır. Madde metni durumla değişir: "İndir (Wi-Fi'de)", "İndiriliyor… · iptal et", "İndirileni sil". Çalan bölümün dosyası silinirse oynatma akıştan sürer; bilgi Snackbar'ı gösterilir.

## 3. Kaydırarak kapatma + Geri al (S11, A4-64/78)

### A4-104 (Yüksek): Hareket kuralları
1. Gizleme yalnız sayfa **COLLAPSED'a yerleşmişken** başlayan aşağı harekette olur. `isHideableWhenDragging()` sürükleme başlangıcındaki duruma göre döner. EXPANDED'dan hızlı fırlatma yalnız mini'ye indirir, asla kapatmaz (A4-78 Güvence 1).
2. Yalnız **etkin oturumda** çalışır (idle/completed hariç tüm durumlar). Boştaki "Son dinlenen" mini'si kaydırılamaz.
3. Yanlışlıkla kapatmaya karşı: dikey mesafe > peek'in yarısı **veya** belirgin hız. Hız eşiği varsayılandan yüksek tutulur (A5-81 risk 2). Mini'deki ▶/❚❚ düğmesinden başlayan dokunuş da sürüklemeyi başlatabilir; bu kabul edilebilir, eşik yeterli.
4. Gizleme yalnız kullanıcı sürüklemesinden geldiyse STOP gönderilir. Programatik HIDDEN (EpisodeList'te boşta) STOP göndermez (A5-81 mekanizması).
5. Sürükleme sırasında mini'nin alfası mesafeyle azalır (geri dönüşü olan hareket hissi).

### A4-105 (Yüksek): Ana ekrandaki çelişki — öneri
"Mini her zaman görünür" kuralı bir kısayol içindi; kapatma hareketi ise "gitti" geri bildirimi ister. İkisini **zamanla** ayırıyorum:
1. Kaydırınca sayfa HIDDEN olur, STOP gönderilir, Snackbar çıkar: **"Oynatma kapatıldı [Geri al]"**.
2. Snackbar süresince mini gizli kalır. Liste alt dolgusu **değişmez** (peek kadar kalır); liste zıplamaz, Snackbar o boşlukta durur.
3. Snackbar Geri al dışında bir nedenle kapanınca (`onDismissed`, yayına bağlı değil; A5-81 risk 6) sayfa COLLAPSED'a kayarak geri gelir. Bu kez **boşta** görünümdedir: "Son dinlenen · çalmak için dokun" (A4-106).
4. Geri al'a basılırsa sayfa COLLAPSED olur (açılmaz), oturum geri gelir (A4-107).
5. **Bölüm listesinde** sayfa HIDDEN kalır (bugünkü `hideWhenIdle` kuralı). Geri al aynı şekilde çalışır.
Gerekçe: 6 sn'lik boşluk hareketin sonucunu açıkça gösterir. Ardından gelen boş mini "oynatma bitti, ama kısayol burada" der. Hemen boş mini'ye dönmek kaydırmayı etkisiz gösterirdi.

### A4-106 (Orta): Boştaki mini son ortamı gösterir
Bugün `showIdle(Station)` yalnız son istasyonu gösteriyor. Podcast kapatıldıktan sonra ana ekranda "Son dinlenen: KCRW" görmek yanlış olur. Öneri: son ortam istasyon ya da bölüm olabilir.
- Bölümse: rozet = dizi rozeti, başlık = bölüm, alt satır "4:22'den devam · çalmak için dokun". Dokununca kaldığı yerden çalar + sayfa açılır.
- Kaynak: `EpisodeState.lastPlayedAt` ile son istasyon zamanı karşılaştırılır (ya da tek bir "son ortam" tercihi tutulur). Sahibi Backend.
- "Devam et" bildirimi (bölüm) ve hatırlatmanın "Dinlemeye başla" eylemi de bu kuralla hizalanabilir. Hatırlatmayı değiştirmek için bkz. açık soru S6.

### A4-107 (Yüksek): Geri al içeriği
| Kapatılan durum | Snackbar | Geri al ne yapar |
|---|---|---|
| Radyo çalıyor/bağlanıyor/yeniden bağlanıyor | "Oynatma kapatıldı [Geri al]" | `PLAY_STATION(url, ad)`; canlı yayın baştan bağlanır |
| Podcast çalıyor | aynı | `PLAY_EPISODE(show, ep)`; servis kayıtlı konumdan sürer |
| Duraklatılmış (radyo) | "Oynatma kapatıldı" (Geri al yok) | — (geri getirilecek bir şey yok; çalmaya başlatmak beklenmedik olur) |
| Duraklatılmış (podcast) | "Kaldığın yer kaydedildi · 4:22" (Geri al yok) | — (boştaki mini zaten "4:22'den devam" gösterir) |
| Hata durumu | "Oynatma kapatıldı" | — |
- **Uyku zamanlayıcı:** `handleStop` uykuyu iptal eder. Geri al'da uyku etkinse kalan süre (snapshot `sleep_remaining_ms`, dakikaya yukarı yuvarlanır) `ACTION_SLEEP_TIMER` ile yeniden gönderilir. Kalan süre 1 dk'nın altındaysa gönderilmez. Kullanıcı, geri aldığı oturumun uykusunun kaybolmasını hata sayar.
- **Podcast kapsamı (kod incelemesiyle doğrulandı):** STOP'ta `saveEpisodeProgress` konumu, `sessionStart`'ı ve kapsam aralıklarını `state.json`'a yazar. `PLAY_EPISODE` aynı tek thread'li diskIO'dan okur (sıra korunur). `onEpisodeResolved`, `savedSession > 0 && resume > 0` ise kapsamı geri yükler. Yani **Geri al ≥%90 ilerlemesini kaybettirmez** ve çift kredi riski yoktur (kredi yalnız tamamlanınca).
  - Kenar durum: konum son 30 sn'deyse (`resumePosition` → 0) yeni oturum açılır ve kapsam sıfırlanır. Bu, tamamlanma eşiği tutmamış (<%90) bir bölümün son 30 sn'sinde kapatıldığında olur. Öneri (Backend, Düşük): Geri al `seek_to_ms` ile kayıtlı konumu göndersin ve servis bekleyen seek varken kayıtlı oturumu korusun. Bu düzeltme "Devam et" bildirimine de yarar.
- Geri al gelmeden servis 10 dk kuralıyla değil doğrudan durur. Geri al startForegroundService ile yeni oturum açar; arka plan kısıtı yok (Activity ön planda).

### A4-108 (Yüksek): Tek kapatma dili + erişilebilirlik
- Üç yol aynı sonucu ve aynı Snackbar'ı verir: radyo tam görünümündeki ✕ Kapat (B1'de Geri al'sız; B2'de A4-107 tablosu uygulanır), ⋮ → Oynatmayı kapat, mini'yi kaydırmak.
- **WCAG 2.5.7 (sürükleme hareketine tek dokunuş alternatifi):** ⋮ → "Oynatmayı kapat" (tek dokunuş zinciri) ve mini gövdesinde özel erişilebilirlik eylemi "Oynatmayı kapat" (`ViewCompat.addAccessibilityAction`). TalkBack'te kaydırma keşfedilemez; eylem menüsünde görünür.
- Snackbar süresi 6 sn. TalkBack açıkken `getRecommendedTimeoutMillis(6000, FLAG_CONTENT_TEXT | FLAG_CONTENT_CONTROLS)`. Snackbar odak çalmaz, duyurulur.
- Bildirimdeki/medya kartındaki "Kapat" (`rt.STOP`) Snackbar göstermez (uygulama dışında). Bugünkü davranış sürer.

## 4. B1 kalanları

### A4-109 (Düşük): V5-72 başlık
Başlığı duruma bağlamayın; durum zaten başlığın altındaki durum satırında ("Duraklatıldı", "Bağlanıyor…"). Başlık yalnız ortamı söylesin: radyoda **"Canlı radyo"**, podcast'te bölüm başlığı (A4-91), boşta **"Son dinlenen"**. Her durum değişiminde TalkBack'in başlığı yeniden okuması da böylece önlenir.

### A4-110 (Düşük): V5-73 yatay üst şerit
Yatayda tutamaç ayrı satırda durmasın; ⌄'nin solunda 24dp'lik kısa çizgi olarak üst satırın içine girsin. Üst şerit tek 48dp satır olur (~264 px → ~150 px). Sütunlar `CENTER_VERTICAL` yerine **üstten** başlasın: Uyku/Kapat ilk görünümde ekranda kalır, "● CANLI" kesilmez. Podcast yatay düzeni (A4-96) aynı şeridi kullanır.

### A4-111 (Düşük): V5-74 ♪ satırı kayması
Dikeyde kontrol bloğu (hedef kartı + taşıma + Uyku/Kapat) sayfanın **altına sabitlenir**. Kimlik bloğu üstte kalır, aradaki esnek boşluk büyür ya da küçülür (`fillViewport` + ağırlıklı boşluk; kısa ekranda kaydırma sürer). ♪ satırının gelip gitmesi yalnız boşluğu değiştirir; parmağın altındaki ❚❚ yer değiştirmez. Spotify'daki yerleşimle aynı. Alternatif olarak satıra INVISIBLE ile sabit 1 satır yer ayrılabilir, ama 2 satırlık başlıkta kayma yine olur.

### A4-112 (Düşük): V5-79
Olası neden Snackbar animasyonu ya da pencere geçişi sırasında gelen dokunuş. Kaydırarak kapatma eklendiğinde boştaki mini'nin sürüklenebilirliği yeniden yazılacak (A4-104 madde 2). Öneri: B2 doğrulamasında elle 10 deneme (Kapat'tan hemen sonra, süreç geri yüklemesinden hemen sonra). Gözlenirse `onInterceptTouchEvent`'te durum/draggable için geçici log eklenir. Tek dokunuş her zaman çalıştığı için kullanıcı etkisi düşük.

### V5-80
A4-98 ile tasarım gereği kapanır.

## 5. PlayerActivity'nin geleceği

### A4-113 (Orta): Yedek kalırken giriş noktaları
Ürün sahibi "yedek kalsın" dedi. Yedeğin anlamı: kod ve manifest kaydı durur, **hiçbir giriş noktası ona gitmez**, ama tek satırla geri dönülebilir.
- Tüm bölüm açılışları tek yönlendiriciden geçsin (ör. `PlayerRouter.openEpisode(ctx, showId, episodeId, autoplay)`). İçinde tek bir sabit (`EPISODES_IN_SHEET = true`) olsun: true ise Main/EpisodeList + sayfa, false ise PlayerActivity. Cihazda ciddi sorun çıkarsa sürüm bayrakla geri alınır.
- Yönlendiriciye bağlanacak noktalar (bugün PlayerActivity'ye gidenler): `EpisodeListActivity.onOpen` (:314), `MainActivity.onOpenEpisode` (:293), `MiniPlayerController.onBodyClick` (:304), `RadioService.contentIntentForMode` bölüm dalı (:2151), `resumeContentIntent` bölüm dalı (:2180), `showDoneSheet` → Sonraki bölüm. Servis tarafı PendingIntent'leri de aynı bayrağı okur (Backend).
- Bayrak true iken PlayerActivity doğrudan açılırsa (eski bir PendingIntent ya da elle `am start`) yedek ekran olarak normal çalışır; trambolin yapılmaz. Bu, yedeği canlı tutar.
- PlayerActivity'deki ortak statik yardımcılar (`toggle`, `playEpisode`, `stateLabel`, `retryLabel`, `takeNewCredit`, `startForegroundCompat`, `startServiceSafe`, `formatEpisodeLength`, `CREDIT_BLOCKED_LIMIT`) B2'de yeni bir yardımcı sınıfa taşınsın. Sayfa, mini ve servis bir Activity sınıfına bağımlı kalmaz; PlayerActivity v1.5'te silinebilir. Tercih: B2 cihazda doğrulandıktan bir tur sonra.

### A4-114 (Düşük): Süreç ölümü / açık sayfa
Sayfa açıkken süreç ölür ve oturum yoksa B1 boşta düzenini gösteriyor. Son ortam bölümse (A4-106) podcast boşta görünümü gösterilir: bölüm başlığı, metin (önbellekten), "4:22'den devam" ve ▶. ▶'a basınca kaldığı yerden çalar. Metni okumak çalmadan da mümkün olmalı.

### A4-115 (Orta): TalkBack doğrulaması
V5-78 B1'de denenmedi; B2'de metin alanının sayfaya girmesiyle risk büyüyor. B2 doğrulamasında zorunlu olsun: emülatörde (TalkBack kurulu, eğitim gerektirmez) ya da kullanıcının eğitimi bir kez tamamladığı cihazda. Denenecekler: açılınca odak başlıkta; kapanınca mini'de; metindeki 3 eylem; mini'de "Oynatmayı kapat" eylemi; Snackbar duyurusu; ⋮ menüsü; açıkken arka plan düğümlerinin gizli olması.

## 6. B2 doğrulama planına eklenecekler (öneri)
1. EpisodeList'te bölüme dokunma → çalar + sayfa açık; aynı bölüm (çalıyor/duraklatılmış).
2. Metinden aşağı sürükleme (yavaş/hızlı fırlatma), kaydırıcıda çapraz sürükleme → sayfa açık kalır; tutamaç/üst satırdan → küçülür.
3. Seçim açıkken geri tuşu → yalnız seçim kapanır; Çevir menüsü.
4. Dokun-atla, takip, döndürmede takip; yatay iki sütun; font 1.3.
5. Tamamlanma paneli (açıkken), mini'de tamamlanma (küçükken), Sonraki bölüm sayfada.
6. ⋮: her madde; Ayarlar'da palet değişimi sayfa açıkken (V5-77) — Main ve EpisodeList'te.
7. Kaydırarak kapatma: çalan radyo/podcast + Geri al (uyku geri geliyor mu, kapsam yüzdesi aynı mı); duraklatılmışta Geri al'sız Snackbar; boştaki mini kaydırılamıyor; Main'de 6 sn sonra boş mini geri geliyor; EpisodeList'te gizli kalıyor.
8. Bildirim (bölüm) → Main + sayfa açık; Devam et (bölüm).
9. TalkBack (A4-115). FATAL/ANR.

## 7. PM'nin karar vermesi gereken açık sorular
1. **S1 — Hız düğmesi (A4-92):** 4 düğmeli satır mı kalsın (tek dokunuş, görünür) yoksa tek "0,9× ▾" düğmesi mi (+~48dp metin alanı)? Önerim: tek düğme.
2. **S2 — Bölüm bildiriminin hedefi (A4-97):** Main + OPEN (tek kural, `CLEAR_TOP` açık bölüm listesini siler) mi, yoksa TaskStack ile Main → EpisodeList(show) + OPEN mı (geri tuşu listeye döner, ama görev her seferinde yeniden kurulur)? Önerim: Main + OPEN.
3. **S3 — Main'de kaydırarak kapatma (A4-105):** Snackbar süresince gizli kalıp sonra boş mini olarak dönmesi mi, yoksa anında boş mini'ye dönmesi mi? Önerim: önce gizli, sonra boş mini.
4. **S4 — Duraklatılmış oturumda Geri al (A4-107):** Geri al'sız mı (önerim), yoksa Geri al "çalmaya başlat" anlamında mı sunulsun?
5. **S5 — Tamamlanma paneli (A4-94):** sayfa içi panel mi (önerim), yoksa bugünkü BottomSheetDialog mu korunsun (sahada denenmiş, daha az iş)?
6. **S6 — Son ortam (A4-106):** boştaki mini, "Devam et" bildirimi ve hatırlatmanın "Dinlemeye başla" eylemi son ortamı (bölüm de olabilir) mı izlesin, yoksa hatırlatma her zaman radyo mu çalsın? Önerim: mini ve Devam et son ortamı izlesin, hatırlatma radyoda kalsın (sayaç canlıda dakika dakika ilerler; podcast kredisi tamamlanmaya bağlı).
7. **S7 — PlayerActivity'nin silinme zamanı (A4-113):** v1.5'te mi, Tur 6 sonunda mı? Bayraklı yönlendirici kabul mü?
8. **S8 — Podcast'te görünür Kapat (A4-92):** yalnız ⋮ + kaydırma mı (önerim), yoksa radyo gibi görünür ✕ düğmesi mi (metin alanından yer alır)?
9. **S9 — Kenar durum düzeltmesi (A4-107):** son 30 sn'de kapatılan bölümde kapsamı korumak için servis değişikliği B2'ye mi, backlog'a mı?
