# Adım 1 — Ajan 4 (Kullanışlılık Önericisi) raporu

Tarih: 2026-12-03 · Kapsam: yalnız araştırma + öneri, kod değişmedi.
Girdi: CLAUDE.md, `scratchpad/ui/01…08` ekran görüntüleri (Redmi, karanlık tema), `res/layout`, `values/colors.xml`.

## 0. Mevcut durumdan gözlemler (ekran görüntüleri)

| # | Gözlem | Etki |
|---|---|---|
| G1 | Ana ekranın üst ~%40'ı (01) tek bir **dolgu accent (#00B894) kart**: istasyon + durum + "0 sn / 1 sa" + çubuk + yüzde + "Hedefe 1 sa kaldı" + "Hedef: 1 sa". Liste ancak 3,5 satır görünüyor. | Asıl iş (istasyon seçmek) ekranın alt yarısına sıkışıyor. |
| G2 | Kartta 3 kez aynı bilgi: "0 sn / 1 sa", "%0 tamamlandı", "Hedefe 1 sa kaldı", "Hedef: 1 sa". | Gürültü. |
| G3 | Beyaz metin #00B894 üstünde ≈2,6:1 kontrast (WCAG AA 4,5:1 altında). Backlog U10 zaten not etmiş. | Okunabilirlik + 60-30-10 ihlali (accent %40 alan kaplıyor). |
| G4 | Ayarlar ikonu **İngiliz anahtarı** (alışılmış dişli değil), yanında takvim yok; takvime erişim en alttaki "Perşembe, 3 Aralık 2026 · Takvimi Görüntüle →" kartından. | Takvim keşfedilmesi zor; tarih zaten durum çubuğunda var. |
| G5 | Accent kullanımı dağınık: üst kart dolgu, sekme alt çizgisi, seçili chip, her satırdaki ▶, indirme okları, "Takvimi Görüntüle", Kaydet, konuşmacı adları. Her şey yeşil → hiçbir şey öne çıkmıyor. | 60-30-10 tam da bunu çözer. |
| G6 | Bölüm listesinde (06/08) zaten bir **mini oynatıcı** var (accent_strong şerit, başlık + durum + ▶/❚❚). Ana ekranda yok; ana ekranda büyük kart onun yerini tutuyor. | Mini oynatıcı deseni projede yarım var — tek bileşene genelleştirilebilir. |
| G7 | Tam ekran oynatıcı (07) iyi: metin + ⟲10/❚❚/⟳10 + hız segmenti + "Bitince +6 dk 43 sn eklenecek". Eksik: kapak/kimlik yok, başlıkta 2 satır kesilen bölüm adı, "Bugün 0 sn / 1 sa" sönük. Radyonun böyle bir ekranı hiç yok. | İstek (3)'ün temeli hazır. |
| G8 | Podcast sekmesinde (08_podcast_tab) üst kart podcast'e dönüşüyor + "Oynatıcı ve metin" düğmesi. Radyo/podcast arasında kart yüksekliği değişiyor (zıplama). | Tutarsızlık. |
| G9 | Ayarlar'da "Seviyem" bilmiyorum chip'i, Kaydet butonu tam genişlikte dolgu accent. Butonlar: chip'ler (outlined, köşeli), Kaydet (pill dolgu), "Oynatıcı ve metin" (outlined pill), satır ▶'ları (çıplak üçgen), oynatıcı ❚❚ (yuvarlatılmış kare dolgu). **5 farklı buton dili.** | İstek (4): tek buton hiyerarşisine indirilmeli. |

## 1. Araştırma özeti: mini ⇄ tam ekran oynatıcı

| Uygulama | Mini oynatıcı | Açma / kapama | Tam ekran içerik | Not |
|---|---|---|---|---|
| **Spotify** | Alt gezinme çubuğunun hemen üstünde; kapak küçük resmi, başlık/sanatçı, cihaz, ❤, ▶/❚❚; altında ince ilerleme çizgisi | Dokun veya yukarı kaydır → tam ekran; aşağı kaydır/⌄ → küçült | Büyük kapak, başlık, ilerleme, kontroller; **aşağı kaydırınca "Lyrics" kartı** (senkron satır vurgusu), karta dokununca tam ekran sözler. 2026'da kapağın altında canlı tek satır söz testi | Sözler 2 etkileşim gerektiriyor (kaydır + dokun) diye kullanıcı şikâyeti var |
| **YouTube Music** | Alt gezinme üstünde | Dokun/yukarı kaydır açar; sola-sağa kaydırma = önceki/sonraki. 2023'te **aşağı kaydırarak kapatma kaldırıldı** (hareket çakışması) | Kapak + kontroller; altta "Sıradaki / Sözler / İlgili" sekmeleri | Hareket çakışmasına dikkat dersi |
| **Pocket Casts** | Alt gezinme üstü, büyük kontroller, sıradaki düğmesi | Dokun veya yukarı kaydır → Now Playing; tam ekranda yukarı kaydır → Up Next | Kapak, kontroller, hız; **Bölümler** ayrı sayfa; **Transkript** alt araç çubuğunda düğme (yalnız varsa) | Transkript "yalnız varsa görünen düğme" — bizim `transcriptType` mantığıyla aynı |
| **Apple Podcasts** | Alt sekme çubuğu üstü | Dokun → tam ekran kart; aşağı sürükle kapatır | Tam ekranda **Transcript** düğmesi; kelime kelime vurgu, **metne dokununca o noktadan çalma**, metin içinde arama | Bizim senkron metin + dokun-atla birebir aynı desen |
| **TuneIn** | Alt mini oynatıcı | Dokun → Now Playing | Büyük istasyon logosu, şu an çalan; canlı yayında **seek çubuğu yok** — Android 10 bildirimindeki işlevsiz seek çubuğunu bile gizlediler; bir kullanıcı sessizlikte ilerleyen çubuktan şikâyet etmiş | Canlı radyoda zaman çizgisi yanıltıcı |

Erişilebilirlik bulguları:
- **WCAG 2.2 SC 2.5.7 (AA)**: Sürükleme ile yapılan her iş, sürüklemesiz tek dokunuşla da yapılabilmeli; alternatif yine bir kaydırma hareketi olamaz (2.5.1). → Mini oynatıcıya **dokununca açılmalı**, tam ekranda görünür **⌄ Küçült** düğmesi olmalı.
- Material `BottomSheetDragHandleView`: erişilebilirlik servisi açıkken tutamak tıklanabilir olur, TalkBack/Voice Access/Switch Access "genişlet/daralt" komutlarını alır; en az 48dp yükseklik ister.
- `BottomSheetBehavior` (View sistemi; projemiz Java + View): `CoordinatorLayout` çocuğu, `behavior_peekHeight` = mini oynatıcı yüksekliği, durumlar COLLAPSED/EXPANDED/HIDDEN. Sheet içi kaydırılabilir metin (NestedScrolling) ile sheet sürüklemesi çakışabilir — senkron metin alanında sürükleme yalnız tutamak/başlıktan başlamalı (`setDraggable` veya içerik kaydırması en üstteyken).
- Eski TalkBack raporlarında odak sheet içinde dolanıp kalabiliyordu → genişleyince odak başlığa taşınmalı, arka plan `importantForAccessibility=noHideDescendants`.

## 2. Öneriler (öncelik: P0 = Adım 1'de mutlaka, P1 = Adım 1'de olmalı, P2 = sonraya kalabilir)

### Ö1 (P0) — Tek "Şimdi çalıyor" sistemi: alttan genişleyen oynatıcı

**Gerekçe:** Şu an 3 ayrı oynatma yüzeyi var (ana ekran büyük kartı, bölüm listesi mini şeridi, PlayerActivity). Spotify/Pocket Casts/Apple deseni: **her ekranda aynı mini oynatıcı + aynı tam ekran oynatıcı**. Kullanıcı istasyona dokununca çalma başlar ve **oynatıcı ilk seferde kendiliğinden genişler** (isteğin "radyoya tıklayınca oynatıcı ekranı gelsin" kısmı); sonraki istasyon değişimlerinde istenirse mini kalabilir (bkz. Ö1-c).

Uygulama önerisi (Arayüz Sorumlusu için çerçeve, karar PM'de):
- Ana ekran kökü `CoordinatorLayout`; oynatıcı `BottomSheetBehavior` ile persistent sheet, `peekHeight` = 64dp mini oynatıcı (+ sistem gezinme inset'i). `hideable=true`: hiçbir oturum yokken (idle, son istasyon da yok) gizli.
- Tam ekran hâli PlayerActivity'nin içeriğini taşır (bir fragment/ortak görünüm). PlayerActivity bildirimden açılış ve derin bağlantı için kalabilir ama aynı görünümü kullanır — iki ayrı oynatıcı bakımı yapılmaz.
- Bölüm listesi (EpisodeListActivity) aynı mini oynatıcıyı kullanır; dokunma aynı tam ekranı açar.

**Ö1-a Mini oynatıcı (64dp, `surface_container` zemin — accent DEĞİL)**

```
┌──────────────────────────────────────────────┐
│▓▓▓▓▓▓▓▓▓▓░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░│ ← 2dp çizgi: PODCAST'te bölüm ilerlemesi;
│ [UK]  BBC World Service            ●CANLI  ❚❚ │   RADYO'da çizgi YOK (canlı)
│       ♪ Newshour                              │
└──────────────────────────────────────────────┘
 ▲ dokun = genişlet    yukarı kaydır = genişlet    ❚❚ 48×48dp
```
- Sol: istasyon rozeti ("UK") veya dizi rozeti (podcast için dizi kısaltması, ör. "6ME"). Kapak resmi yok (telif + ağ); rozet tutarlı ve hafif.
- Satır 1: istasyon/bölüm adı (tek satır, kayan değil, `…`). Satır 2: radyoda "♪ şu an çalan" yoksa durum ("Bağlanıyor…", "Duraklatıldı", "Bağlantı koptu"); podcast'te "Podcast · 0:46 / 6:43 · 0,75×".
- Sağ: tek birincil düğme ▶/❚❚ (48dp). Uyku zamanlayıcı etkinse başlığın yanında küçük ☾ 23 dk.
- Kaydırarak kapatma **yok** (YouTube Music dersi + yanlışlıkla durdurma riski). Durdurma: tam ekrandaki "Kapat" veya bildirim.
- TalkBack etiketi: "Şimdi çalıyor: BBC World Service, canlı, çalıyor. Oynatıcıyı açmak için iki kez dokunun." + özel eylem "Duraklat".

**Ö1-b Tam ekran — RADYO**

```
┌──────────────────────────────────────────────┐
│ ⌄ Küçült              Şimdi çalıyor        ⋮ │ ← ⌄ 48dp; tutamak çubuğu da tıklanabilir
│                    ───                       │
│                                              │
│               ┌──────────┐                   │
│               │    UK    │  ← büyük rozet    │
│               └──────────┘    (bölge rengi   │
│            BBC World Service    nötr kart)   │
│           Britanya · Haber · ~B2–C1          │
│                                              │
│      ● CANLI      ♪ Newshour                 │ ← canlı rozeti; ICY yoksa satır gizli
│                                              │
│   ┌────────────────────────────────────┐     │
│   │ Bugün  23 dk / 1 sa        %38     │     │ ← hedef ilerlemesi (accent çubuk)
│   │ ▓▓▓▓▓▓▓▓▓▓▓▓░░░░░░░░░░░░░░░░░░░░░  │     │
│   │ Hedefe 37 dk kaldı · 🔥 4 gün seri │     │
│   └────────────────────────────────────┘     │
│                                              │
│      ☾ Uyku          ( ❚❚ )          ■ Kapat │ ← ❚❚ 72dp dolgu accent; diğerleri tonal
│                                              │
│   Bağlantı koptu. Yeniden bağlanılıyor…      │ ← yalnız hata/kesintide
└──────────────────────────────────────────────┘
```
- **Zaman çizgisi yok** (TuneIn bulgusu; canlı yayında seek yok). Onun yerine "● CANLI" rozeti; `interrupted`/`buffering`'de rozet soluk + "Bekleniyor".
- **Günlük hedef bloğu tam ekranda da var** — radyo dinlerken asıl ilerleme budur (sayaç yalnız STATE_PLAYING'de akar; bu blok canlı akar).
- Uyku: "☾ Uyku" → mevcut 15/30/45/60 seçimi bottom sheet/menü; etkinken "☾ 23 dk" ve dokununca "İptal et".
- ⋮ menüsü: "İstasyonu değiştir" (sheet'i küçültür, listeye kaydırır), "Hata ayrıntısı".
- (P2) "Aynı bölgeden diğer istasyonlar" yatay şerit — keşif; ilk sürümde gerekmez.

**Ö1-c Tam ekran — PODCAST: "Lyrics" tarzı değil, metin-öncelikli**

Spotify'da sözler ikincil (kapak birincil, sözler aşağıda kart). **Bizde metin birincil** (proje amacı: "metni uygulamada göstermek temel amaç", `docs/tur4-kararlar.md`). Spotify'ın 2 etkileşim şikâyeti de gösteriyor ki metni bir kartın arkasına saklamak yanlış olur. Öneri: Apple Podcasts / mevcut PlayerActivity düzeni — **metin tam alanı kaplar, kontroller altta sabit**; Spotify'dan yalnız iki şey alınır: (1) ilk bakışta başlık + kimlik bölgesi, (2) "Metni gizle" ile kapak/kimlik moduna geçiş.

```
┌──────────────────────────────────────────────┐
│ ⌄ Küçült     6 Minute English · B1         ⋮ │
│ Are microplastics harming us?                │ ← tek satır, kayarsa …; tamamı ⋮ > Bilgi
│ ─────────────────────────────────────────── │
│ Phil: Hi Becca.                              │
│ Becca: Hi Phil.                              │
│▌Phil: Becca, I've got a question for you.   │ ← senkron vurgu (mevcut)
│▌What's the last plastic thing you had…      │
│ Becca: Well, I just did my makeup, so…       │
│                         [ ↓ Takip et ]       │ ← mevcut, yalnız takip kopunca
│ ─────────────────────────────────────────── │
│ 0:46 ●━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━ 6:43  │
│ Bitince +6 dk 43 sn · Bugün 23 dk / 1 sa     │ ← kredi + hedef tek satır
│      ⟲10        ( ❚❚ )        ⟳10      0,75× │ ← hız: tek düğme, dokununca 4'lü seçim
└──────────────────────────────────────────────┘
```
- Hız segmenti (4 kutu) → tek "0,75×" tonal düğme + menü: alt alanı ~56dp kazandırır, metne yer açar.
- Metni olmayan bölümde metin alanının yerine Ö1-b'deki kimlik bloğu (dizi rozeti, seviye, açıklama) gelir.
- Metin alanı sheet içinde kaydırılır; sheet sürüklemesi yalnız üst başlık/tutamaktan (metni kaydırırken sheet'in kapanması en kötü hata olur). Bu yüzden podcast tam ekranında `isDraggable` metin kaydırılmamışken bile başlıkla sınırlı tutulmalı; ⌄ düğmesi her zaman var.
- Tamamlanma sayfası ve kredi Snackbar'ı aynen kalır.

**Ö1-d İlk açılış davranışı**
- Kullanıcı istasyon satırına / bölüm satırına dokununca: çalma başlar + sheet **EXPANDED** (istenen davranış).
- Tam ekran açıkken sistem geri tuşu = küçült (çıkmaz). Küçültülmüşken geri = normal.
- (P1) Ayarlar'da "Çalmaya başlayınca oynatıcıyı aç" anahtarı (varsayılan açık) — sık istasyon değiştiren kullanıcı için.
- Mini oynatıcıdaki ▶ ile devam ettirmek sheet'i açmaz.

### Ö2 (P0) — Ana ekran yeniden düzeni: hedef ilerlemesi kaybolmadan küçülsün

Günlük hedef uygulamanın kalbi; mini oynatıcı geldiğinde **çalma bilgisi alta, hedef bilgisi üste** ayrılır. Büyük dolgu kart kalkar, yerine ~88dp yüksekliğinde nötr bir "Bugün" kartı gelir: **halka + iki satır**.

```
┌──────────────────────────────────────────────┐
│ Radyo Zamanlayıcı                  📅    ⚙   │ ← iki ikon, 48dp, onSurfaceVariant
├──────────────────────────────────────────────┤
│ ┌──────────────────────────────────────────┐ │
│ │  ╭───╮   Bugün 23 dk / 1 sa              │ │
│ │  │38%│   Hedefe 37 dk kaldı              │ │
│ │  ╰───╯   🔥 4 gün seri · Hedef: 1 sa      │ │ ← halka accent; kart nötr
│ └──────────────────────────────────────────┘ │
│                                              │
│   Radyo          Podcast                     │
│   ━━━━━                                      │
│ (Tümü)(Britanya)(Kuzey Amerika)(İrlanda)…    │
│ ┌──────────────────────────────────────────┐ │
│ │ [UK] BBC World Service            ▶     │ │
│ │      Haber · ~B2–C1                      │ │
│ ├──────────────────────────────────────────┤ │
│ │ [UK] BBC Radio 4                  ▶     │ │
│ │      Konuşma · ~B2–C1                    │ │
│ │ … (6–7 satır görünür, şu an 3,5)        │ │
│ └──────────────────────────────────────────┘ │
├──────────────────────────────────────────────┤
│ [UK] BBC World Service     ●CANLI      ❚❚   │ ← mini oynatıcı
└──────────────────────────────────────────────┘
```
- Halka: `CircularProgressIndicator` (Material 3, determinate), 56dp, ortasında yüzde. Hedef tutunca halka dolu + ortada ✓ ve metin "Bugünkü hedef tamam 🎉".
- Bilgi tekrarları kalkar: "0 sn / 1 sa" + "%0 tamamlandı" + "Hedefe … kaldı" + "Hedef: 1 sa" → 3 satıra iner, yüzde halkada.
- **Kaydırmada sabit kalsın mı?** Öneri: kart listeyle birlikte yukarı kayar (CollapsingToolbar/AppBarLayout `scroll|enterAlways`), ama üst çubukta, kart görünmez olunca 2dp'lik ince hedef çizgisi belirir — hedef hiçbir zaman tamamen kaybolmaz. (P1; ilk sürümde sabit kart da kabul edilebilir.)
- Karta dokununca takvim açılır (kart = bugünün özeti → takvim = geçmişin özeti; doğal bağ).
- Hafta sonu: "Hedef: 2 sa (hafta sonu)" mevcut metin korunur.
- TalkBack: kart tek odak, "Bugün 23 dakika, hedef 1 saat, yüzde 38. 4 gün seri. Takvimi açmak için iki kez dokunun."

### Ö3 (P0) — Takvim + Ayarlar ikonları; tarih/seri kartının kaldırılması

- Üst çubuk sağında: **📅 Takvim** (`ic_calendar_month`/`event`), **⚙ Ayarlar** (dişli; İngiliz anahtarı değil — Android'de beklenen simge dişli). Sıra: takvim solda, ayarlar en sağda (en az kullanılan en köşede; Material üst çubuk konvansiyonu).
- İkonlar `onSurfaceVariant` renginde (accent değil; 60-30-10, bkz. Ö4). `contentDescription`: "Takvim", "Ayarlar". Dokunma hedefi 48×48dp, aralarında 8dp.
- Alt "Perşembe, 3 Aralık 2026 · Takvimi Görüntüle →" kartı **kaldırılır**:
  - Tarih: durum çubuğunda zaten var; gereksiz.
  - Seri metni ("Seriyi bugün başlat", "Seri risk altında") → Ö2'deki Bugün kartının 3. satırına: "🔥 4 gün seri", "Seriyi bugün başlat", "Serin risk altında — 37 dk kaldı".
  - Takvime erişim: üst ikon + Bugün kartına dokunma (iki yol).
- Gece yarısı tarih yenileme Handler'ı artık Bugün kartını yeniler (mevcut mantık korunur, hedef artık değişebilir).

### Ö4 (P0) — 60-30-10 renk sistemi ve temalar

**Öğrenme uygulamasında 60-30-10'un anlamı:** Accent = "sayaç ve eylem". Kullanıcının gözü yalnız iki şeye gitmeli: **ilerlemem** ve **şimdi ne yapabilirim (▶)**. Bugün accent hem süs, hem başlık, hem durum, hem bağlantı olduğundan bu sinyal kayboluyor (G5).

| Pay | Rol | Bu uygulamada nereler | Token önerisi |
|---|---|---|---|
| **60 — baskın** | Zemin, büyük yüzeyler | Ekran arka planı, sheet zemini, metin okuma alanı | `bg` (karanlık #121212, açık #FAFAF7) |
| **30 — ikincil** | Yapı | Kartlar, istasyon satırları, mini oynatıcı, chip'ler (seçilmemiş), üst çubuk, sekme alanı, rozet zeminleri (nötr/tonal) | `surface`, `surface_container`, `surface_container_high`, `outline` |
| **10 — vurgu** | Yalnız eylem + ilerleme | Ana ▶/❚❚ (tek dolgu düğme), hedef halkası/çubuğu, podcast ilerleme çizgisi, seçili sekme göstergesi, senkron metin vurgusu, seçili chip işareti | `accent`, `on_accent`, `accent_container` |

Kurallar:
1. **Bir ekranda tek dolgu accent düğme** (ana eylem). Satırlardaki ▶'lar accent yerine `onSurfaceVariant` simge; yalnız **çalan satırın** göstergesi accent (çalıyor çubuk animasyonu/❚❚). Böylece "şu an çalan" listede tek bakışta bulunur.
2. Üst çubuklar (Takvim, Ayarlar, Bölüm listesi, Oynatıcı) dolgu accent **değil**, `surface` + `onSurface` başlık. (Şu an 3 ekranda dolgu yeşil bar var.)
3. Konuşmacı adları accent yerine ayrı bir ikincil renk (`transcript_speaker`, ör. açık temada mor-gri/koyu temada açık mavi) — accent'i senkron vurguya saklamak için.
4. "Kutlama/başarı" yeşili ile accent ayrılır: takvimde "tuttu" yeşili (`goal_reached`) accent'ten bağımsız token; tema değişse bile anlamsal renkler (tuttu yeşil, tutmadı turuncu-kırmızı, hata kırmızı) sabit kalır.
5. Kontrast: accent zeminde beyaz metin yasak değilse en az 4,5:1 (`#00B894` + beyaz ≈2,6:1 → kalın büyük metin için bile 3:1 altı). Dolgu düğmede koyu metin (#00221A) veya koyulaştırılmış accent (`accent_strong` #00806A, beyazla ~4,9:1) kullanılmalı.

**Temalar (istek 2):** Tema = yalnız accent ailesi + nötr ton sıcaklığı değişir; yapı aynı kalır. Ayarlar'a "Görünüm" kartı:

```
┌ Görünüm ─────────────────────────────────────┐
│ Tema                                          │
│ (●Sistem) (○Açık) (○Koyu)                     │
│                                               │
│ Renk                                          │
│  ◉ Nane   ○ Okyanus   ○ Gün batımı   ○ Mor    │ ← 40dp renk daireleri, seçili halka+✓
│  ○ Cihaz rengi (Android 12+)                  │ ← Material You dynamic color; <31'de gizli
└───────────────────────────────────────────────┘
```
- Önerilen 4 palet (accent / accent_container; her biri açık-koyu iki varyant, AA doğrulanmış):
  - **Nane** (varsayılan, mevcut kimlik): #00806A / koyuda #4FD8B6
  - **Okyanus**: #1F5FAF / koyuda #A8C8FF
  - **Gün batımı**: #B4521E / koyuda #FFB68F
  - **Mor**: #6B4FBB / koyuda #CDBDFF
- "Cihaz rengi" = `DynamicColors.applyToActivitiesIfAvailable` (Material 3 hazır, ek bağımlılık yok). minSdk 24'te sessizce Nane'ye düşer.
- Uygulama: her palet bir `ThemeOverlay` stili (`colorPrimary`, `colorPrimaryContainer`, `colorOnPrimary`…) + kodda `?attr/colorPrimary`; sabit `@color/accent` kullanımları attr'a taşınmalı (büyük ama mekanik iş — Arayüz Sorumlusu). Seçim değişince `recreate()`.
- Metin: "Tema", "Sistem", "Açık", "Koyu", "Renk", "Nane", "Okyanus", "Gün batımı", "Mor", "Cihaz rengi".

### Ö5 (P0) — Buton dili: 4 seviyeli hiyerarşi (istek 4)

Bugün 5 farklı stil var (G9). Material 3 hiyerarşisine bağla:

| Seviye | Bileşen | Kullanım | Örnek |
|---|---|---|---|
| 1 Birincil | Dolgu, yuvarlak (FAB benzeri 72dp oynatıcıda; diğer yerde `Button` pill) | Ekranda tek | Oynatıcı ▶/❚❚, Ayarlar "Kaydet" |
| 2 Tonal | `Button.Tonal` (accent_container zemin) | Önemli ikincil | "Devam et", "Tekrar dinle", hız "0,75×", "☾ Uyku" |
| 3 Çerçeveli / metin | `OutlinedButton` / `TextButton` | Az önemli | "İptal", "Takip et", "Kapat" |
| 4 Simge | `IconButton` 48dp, `onSurfaceVariant` | Araç çubuğu, satır içi | ⚙, 📅, ⟲10, ⟳10, indir ↓, ⋮ |

- Satırdaki ▶'lar: çıplak üçgen yerine 40dp yuvarlak tonal zemin içinde simge (dokunma hedefi 48dp, tüm satır da tıklanabilir). Çalan satırda ❚❚ + accent.
- Chip'ler: M3 `FilterChip` (seçili: tonal zemin + ✓), köşe yarıçapı 8dp — mevcut doğru, yalnız renk accent_container'a.
- Kaydet: Ayarlar'da zaten anında kayıt (chip) + geri tuşunda otomatik kayıt var. Kaydet düğmesi tonal'a indirilebilir veya yalnız metin alanı değiştiğinde görünür (P2).
- Köşe yarıçapı tek ölçek: kart 16dp, düğme pill, chip 8dp, rozet 6dp.

### Ö6 (P1) — "MMC" imzası

Rahatsız etmeyen, ama sahibin gururla gösterebileceği yerler:
1. **Ayarlar ekranının en altı** (birincil yer), ortalanmış, `onSurfaceVariant`, 12sp:
   ```
   ───────────────────────────────
          Radyo Zamanlayıcı 1.0
             MMC yapımı ♪
   ───────────────────────────────
   ```
   Uzun basınca (P2) küçük "Hakkında" diyaloğu: sürüm, içerik kaynakları (BBC/NPR/… kredileri — BBC koşulu için de iyi: Backlog §9), "Kişisel, ticari olmayan kullanım".
2. **Açılış (splash) ekranı**: Android 12 SplashScreen API'sinde `windowSplashScreenBrandingImage` alanı tam olarak bunun için var (alt kısımda küçük marka). minSdk 24'te `core-splashscreen` gerekir (yeni bağımlılık → PM kararı). P2.
3. **Yapılmaması gereken:** Ana ekran başlığına, mini oynatıcıya, bildirime veya her ekrana filigran — dikkat dağıtır ve "uygulama adı mı?" karışıklığı yaratır.
- Metin önerileri: "MMC yapımı" / "Yapımcı: MMC" / "MMC tarafından ♥ ile yapıldı". Kısa ve Türkçe doğal olan: **"MMC yapımı"**.

### Ö7 (P1) — Erişilebilirlik kontrol listesi (Adım 1'e özel)

1. Her sürükleme için dokunma alternatifi: mini oynatıcıya dokun = genişlet; tam ekranda ⌄ Küçült düğmesi; tutamak `BottomSheetDragHandleView` (TalkBack "genişlet/daralt" eylemlerini otomatik sağlar). (WCAG 2.5.7)
2. Sheet genişleyince odak "Şimdi çalıyor" başlığına; arkadaki liste `importantForAccessibility="noHideDescendants"`; küçülünce odak mini oynatıcıya döner.
3. Tüm simge düğmeleri 48×48dp; ⟲10/⟳10 `contentDescription` "10 saniye geri/ileri".
4. Durum değişimleri (Bağlanıyor → Çalıyor → Bağlantı koptu) için mini oynatıcı alt satırında `accessibilityLiveRegion="polite"` — ama saniyelik süre güncellemesini live region'a **koyma** (her saniye okunur).
5. Halka ilerlemesi için `stateDescription` ("yüzde 38").
6. Renk tek başına anlam taşımasın: "● CANLI" metinli; takvimde zaten açıklama var.
7. Büyük yazı ölçeğinde (1,3×) mini oynatıcı 64dp'yi taşmamalı → `minHeight`, metin 1 satır + `…`.
8. Hareket azaltma (`ANIMATOR_DURATION_SCALE`=0) açıksa sheet animasyonu anında geçiş.

## 3. Sıralama: Adım 1 mi, Tur 5 (MediaSession) mi önce?

**Kullanıcı açısından önerim: önce Adım 1'in P0'ı (Ö1–Ö5), hemen ardından Tur 5 — ama oynatıcıyı Tur 5'e hazır tasarlayarak.**

Gerekçe:
- Ürün sahibinin her gün gördüğü ve şu an rahatsız olduğu yer uygulama ekranı (G1–G9). Kilit ekranı/Bluetooth kontrolleri değerli ama mevcut bildirim (▶/❚❚, Kapat, ⟲10) asgariyi zaten sağlıyor.
- Ancak **mimari risk**: Tur 5'te `RadioService` → `MediaSessionService`, UI → `MediaController` olacak. Adım 1'de yeni oynatıcı UI'ı mevcut broadcast sözleşmesine (`ACTION_STATE_UPDATE`) sıkı bağlanırsa Tur 5'te ikinci kez söküp takılır. Önlem: oynatıcı UI'ı tek bir "durum kaynağı" arayüzü (ör. `PlaybackUiState` + `PlaybackCommands`) üzerinden beslensin; Adım 1'de bu arayüzü broadcast uygular, Tur 5'te `MediaController` uygular. UI dosyaları değişmez.
- Ters sıra (önce Tur 5) teknik olarak daha temiz ama kullanıcı ~1 tur boyunca görünür bir şey almaz ve Media3 1.2.1 → 1.9.x yükseltmesi büyük regresyon riski taşır; yeni UI ile eş zamanlı yapmak hata ayıklamayı zorlaştırır.
- Ö4'ün tema altyapısı (attr'a geçiş) Tur 5'ten bağımsız; Ö6 (MMC) 15 dakikalık iş — Adım 1'e dahil edilsin.

Önerilen dilimleme:
1. **Adım 1a:** Ö3 (ikonlar, tarih kartı kalkar) + Ö2 (Bugün kartı) + Ö6 (MMC) + Ö5 buton hiyerarşisi — düşük risk, hızlı görünür kazanç.
2. **Adım 1b:** Ö1 genişleyen oynatıcı (radyo + podcast, PlayerActivity içeriği ortaklaşır) + Ö7.
3. **Adım 1c:** Ö4 temalar (attr göçü + Ayarlar "Görünüm").
4. **Tur 5:** MediaSession, aynı UI'ın arkasındaki kaynağı değiştirir.

## 4. Açık sorular (PM / ürün sahibi)
1. İstasyona her dokunuşta tam ekran açılsın mı, yoksa yalnız oturum yokken ilk çalmada mı? (Önerim: her zaman aç + Ayarlar'da kapatma anahtarı.)
2. Bölüm listesi ayrı Activity mi kalsın, yoksa ana ekranda podcast sekmesi içinde iç gezinme mi? (Mini oynatıcı her iki durumda ortak bileşen olmalı.)
3. "Cihaz rengi" (dinamik renk) seçeneği isteniyor mu? Bazı duvar kâğıtlarında kimlik kaybolur.
4. Splash'ta MMC için `core-splashscreen` bağımlılığı kabul mü?

## Kaynaklar
- Spotify Lyrics kartı (yukarı kaydır + dokun = 2 etkileşim; kapak altında canlı satır testi): https://piunikaweb.com/2026/01/13/spotify-now-playing-lyrics-test/ · https://m.gsmarena.com/spotify_update_puts_lyrics_right_in_your_now_playing_screen-news-71340.php
- Spotify kullanıcı istekleri (aşağı kaydırarak kapatma): https://community.spotify.com/t5/Live-Ideas/Android-swipe-down-current-playing-song-view-instead-of-tapping/idc-p/5569433/highlight/true · https://community.spotify.com/t5/Live-Ideas/Your-Library-Keep-lyrics-up-at-all-times/idi-p/5523161/page/7
- Spotify mini oynatıcı ("Now Playing Bar") teardown: https://www.androidauthority.com/spotify-larger-music-video-apk-teardown-article-3635529
- YouTube Music mini oynatıcı yeniden tasarımı (yukarı = aç, yatay = parça, aşağı kaydırma kaldırıldı): https://9to5google.com/2023/06/29/new-youtube-music-miniplayer/ · https://9to5google.com/2023/05/10/youtube-music-miniplayer-redesign/ · https://9to5google.com/2023/07/13/youtube-music-dismiss-queue/
- YouTube Music Now Playing bölünmüş ekran: https://www.androidauthority.com/youtube-music-now-playing-redesign-split-screen-3657648/
- Pocket Casts (mini oynatıcı dokun/kaydır, Bölümler sayfası, Transkript düğmesi): https://support.pocketcasts.com/article/playing-episodes-and-managing-your-queue-android · https://9to5mac.com/2026/07/07/pocket-casts-update-brings-three-new-features-including-carplay-chapter-artwork/
- Apple Podcasts transkriptleri (kelime vurgusu, dokun-çal, arama): https://www.apple.com/newsroom/2024/03/apple-introduces-transcripts-for-apple-podcasts/ · https://support.apple.com/en-ca/127831
- Apple Music mini → tam ekran geçişi: https://www.kodeco.com/221-recreating-the-apple-music-now-playing-transition?page=1
- TuneIn canlı yayında seek çubuğunu gizleme: https://www.androidpolice.com/2020/02/27/tunein-updates-app-with-rewind-forward-buttons-in-notifications/ · kullanıcı yorumu: https://apps.apple.com/au/app/tunein-radio/id418987775
- WCAG 2.2 SC 2.5.7 Dragging Movements: https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements · G219: https://www.w3.org/WAI/WCAG22/Techniques/general/G219 · 2.5.1: https://www.w3.org/WAI/WCAG22/Understanding/pointer-gestures
- Material `BottomSheetDragHandleView` (TalkBack/Voice Access/Switch Access, 48dp): https://developer.android.com/reference/com/google/android/material/bottomsheet/BottomSheetDragHandleView
- `BottomSheetBehavior` (peekHeight, persistent sheet): https://developer.android.com/reference/com/google/android/material/bottomsheet/BottomSheetBehavior · https://material.io/components/sheets-bottom · https://super12138.github.io/material-components-android/components/BottomSheet.html
- Android erişilebilirlik temelleri: https://developer.android.com/design/ui/mobile/guides/foundations/accessibility
- Eski TalkBack bottom sheet odak sorunu: https://webaim.org/discussion/mail_message?id=35242
- 60-30-10 kuralı: https://www.nngroup.com/articles/color-enhance-design/ · https://uxplanet.org/the-60-30-10-rule-a-simple-way-to-creating-catchy-user-interfaces-e9e2cf957213 · https://www.freecodecamp.org/news/the-60-30-10-rule-in-design/ · erişilebilir palet: https://visionaustralia.org/business-consulting/digital-access/Creating-accessible-digital-colour-palettes-60-30-10-design-rule
