# Radio_Timer — Tur 4c Karar Dokümanı: "İçerik çeşitlendirme"

Tarih: 2026-12-01 · Hazırlayan: Ajan 1 (Proje Yöneticisi) · Dal: `tur3` (Tur 4 commit'i `350e30e` üzerinde)
Girdi: `docs/icerik-cesitlendirme.md`, ürün sahibinin kararı, Ajan 5'in 2026-12-01 curl doğrulaması (§1).
Önceki sözleşmeler (`docs/tur1..4-kararlar.md`) geçerlidir; bu doküman yalnız eklemeleri tanımlar.

## 0. Ürün sahibinin bağlayıcı kararları
1. **Bütün paketler seçildi: A + B + C + D + E.**
2. Telif riski kabul edildi: uygulama yayınlanmayacak ve ticari değil (kişisel kullanım). D (NPR) eklenir.

Sınırlar (Tur 4'ten devam):
- Room şeması değişmez (v1). Podcast verisi JSON'da kalır.
- Media3 1.2.1'de kalır. Yeni bağımlılık ve yeni izin eklenmez. Cleartext kapalı; `allowCrossProtocolRedirects(false)`.
- Sayma kuralları (Tur 4 §2) bütün yeni dizilerde aynen geçerlidir: tamamlanınca tam içerik süresi, günde en çok 2.

## 1. Doğrulanmış kaynaklar
Ham çıktılar ve fixture'lar Ajan 5'in scratchpad'inde (`kaynaklar/`, `kaynaklar/fixtures/`). Kesin URL'ler §7'de.

Rapordaki bulgular ve kararlar:

| Bulgu | Karar |
|---|---|
| Mevcut "CBC Radio One" URL'si aslında **CBC Music** çalıyor | URL Toronto Radio One'a geçer. Eski URL `findByUrl`'de takma ad olarak yeni istasyona eşlenir |
| BBC `nonuk` master'ı http alt akışa yönlendiriyor | `ww` media playlist'i doğrudan https ile açılır |
| SEND 10,5 MB, Short Wave 6,1 MB (sınır 4 MB) | `HttpFetcher` feed modunda sınırda **hata vermez, okumayı keser**. RssParser yalnız tamamlanmış `</item>`'ları alır |
| Footglish'te 2026-04'ten beri metin yok | **Çıkarıldı.** Yerine Down to Business English ve Quiet English with Jacque (son 20 bölümün 20'sinde VTT) |
| Easy English'in yeni bölümleri çoğunlukla metinsiz | Eklenir; "Yalnız metinli" filtresi zaten var |
| SEND ve Buzzsprout'un konuşmacı etiketleri jenerik ("Speaker 1", "SPEAKER_00") | Paragraf bölmek için kullanılır ama **gösterilmez** (`speaker = null`) |
| NPR'de aynı gün transkript henüz yok | Başarısız sonuç önbelleğe yazılmaz. Yeni hata kodu `ERROR_NOT_READY` ("Metin henüz yayımlanmadı, birkaç saat sonra tekrar dene") |
| For Work: bazı bağlantılar şemasız, bölümlerin %46'sı metinsiz | `LE_LINK` şemasız bağlantıyı da kabul eder. İşaretçi `/features/(office-english\|business-jargon)/\d{6}`. TEWS'in `/features/` eleme kuralı uygulanmaz |
| StreamTheWorld uç düğümleri değişken | Her zaman `playerservices…/livestream-redirect/…` adresi kullanılır |
| RTÉ HLS adresi oturumlu (410) | MP3 Icecast (`icecast.rte.ie/radio1`) kullanılır |

## 2. Paket A — Dünya radyoları

### 2.1 Model (Backend)
```java
public final class Station {
    // Bölge sabitleri (chip ve başlık sırası bu sıradır)
    public static final String REGION_UK = "uk", REGION_NA = "na", REGION_IE = "ie",
                               REGION_OCEANIA = "oc", REGION_AFRICA = "af", REGION_ASIA = "as";
    public Station(String name, String url, String region, String badge,
                   @StringRes int genreRes, String level, boolean musicHeavy);
    public String getName(); public String getUrl();
    public String getRegion();    // REGION_*
    public String getBadge();     // iki harfli rozet: "UK","US","CA","IE","AU","NZ","ZA","SG"
    @StringRes public int getGenreRes(); // "Haber", "Konuşma", "Haber/sohbet", "Müzik ağırlıklı"…
    public String getLevel();     // "B2", "B2–C1", "C1"
    public boolean isMusicHeavy();
}
public final class StationRepository {
    public static List<Station> getStations();                 // bölge sırasına göre; bölge içinde müzik ağırlıklılar sonda
    public static List<String> regions();                      // REGION_* sırası
    public static List<Station> byRegion(@Nullable String region); // null ⇒ hepsi
    public static Station getDefault();                         // BBC World Service (değişmez)
    @Nullable public static Station findByUrl(String url);
}
```
- `ACCENT_*` ve `getAccent()` kaldırılır; `StationAdapter` rozet + "Bölge · Tür · ~Seviye" satırını gösterir.
- Mevcut 6 istasyonun URL'leri **değişmez** (kayıtlı "son istasyon" tercihi bozulmasın).

### 2.2 "Şu an çalan" (Backend → UI)
- Servis, canlı modda `Player.Listener.onMediaMetadataChanged` ile gelen `mediaMetadata.title`'ı (ICY `StreamTitle`; HLS ID3 başlığı) alır.
  Boşluklar kırpılır, en çok 120 karakter tutulur. İstasyon adına eşitse ya da boşsa "" olur.
- Yeni extra: `EXTRA_NOW_PLAYING = "now_playing"` (String, her yayında; yoksa ""). İstasyon değişince, durunca ve bölüm modunda "".
- Bildirim: canlı modda `now_playing` doluysa içerik metni olarak gösterilir (uyku alt metni aynen kalır).
- UI: üst kartta istasyon adının altında, tek satır, ellipsize end; boşsa `GONE`.

### 2.3 Arayüz (UI)
- Radyo sekmesi:
  - Üstte yatay kayan bölge chip'leri: **Tümü · Britanya · Kuzey Amerika · İrlanda · Avustralya/YZ · Afrika · Asya**. Tek seçim; seçim `PreferenceHelper.get/setStationRegion` ile hatırlanır.
  - "Tümü"de liste bölge başlıklıdır. En üstte, son istasyon varsa "Son çalınan" bölümünde o istasyon yer alır (listede ikinci kez de görünür).
- Satır:
  - İki harfli rozet (emoji bayrak yok).
  - Ad.
  - "İrlanda · Haber · ~B2" satırı.
  - Müzik ağırlıklı istasyonlar "Müzik ağırlıklı" etiketiyle gelir.
  - Mevcut çalma/bağlanıyor/hata göstergeleri aynen kalır.

## 3. Paket B + C + D — Yeni podcast dizileri

### 3.1 Model (Backend)
```java
public final class PodcastShow {
    // id'ler: "6me","tews","work" (B), C dizileri ve D dizileri (§7'deki id'ler)
    public final String id, title, feedUrl;
    @StringRes public final int descRes, levelRes, lengthRes;
    public final int levelGroup;     // LEVEL_BEGINNER=0 (A2–B1), LEVEL_INTERMEDIATE=1 (B1–B2), LEVEL_ADVANCED=2 (B2–C1)
    public final String source;      // SOURCE_BBC | SOURCE_RSS (genel, podcast:transcript) | SOURCE_NPR
    public final String badge;       // aksan rozeti "UK" | "US" | …
    public final boolean syncedTranscript; // VTT/SRT ⇒ "Senkron metin" rozeti
}
public final class Episode {
    public static final String TT_NONE = "", TT_BBC_PAGE = "bbc", TT_VTT = "vtt", TT_SRT = "srt", TT_NPR_PAGE = "npr";
    public final String id, showId, title;
    @Nullable public final String pageUrl;       // "Web sayfasında aç" bağlantısı (yalnız https), yoksa null
    @Nullable public final String vpid;          // yalnız BBC
    @Nullable public final String audioUrl;      // yalnız https; null ⇒ BbcAudioUrl.fromVpid(vpid)
    @Nullable public final String transcriptUrl; // BBC'de pageUrl; VTT/SRT/NPR'de ilgili https adres
    public final String transcriptType;          // TT_*
    public final long pubDateMillis, durationMs;
    public boolean hasTranscript();              // transcriptType != TT_NONE && transcriptUrl != null
    public boolean hasSyncedTranscript();        // TT_VTT | TT_SRT
    @Nullable public String audioUri();          // audioUrl ?? fromVpid(vpid); ikisi de yoksa null
}
```
- `hasTranscriptPage()` kaldırılır; bütün çağrılar `hasTranscript()`'e geçer.
- `Transcript.Paragraph` alanlarına `startMs`, `endMs` (long, bilinmiyorsa −1) eklenir. `Transcript.isSynced()` döner. `int indexAt(long positionMs)` ikili aramayla çalışır (yoksa −1).
- **JSON uyumluluğu (PodcastStore):**
  - Yeni anahtarlar: `audio`, `tUrl`, `tType`; `vpid` artık isteğe bağlı. Transkriptte `s`, `e`.
  - Eski önbellekte `tType` yoksa: `page` doluysa `bbc` sayılır, ve `tUrl = page`.
  - Kayıtlı `state.json` aynen okunur.
  - `vpid` ve `audioUrl` ikisi birden yoksa bölüm atlanır.

### 3.2 Ayrıştırıcılar (Backend, saf Java, bağımlılıksız)
- `RssParser.parse(xml, PodcastShow show)` kaynağa göre dallanır:
  - **BBC:** mevcut mantık. Sayfa işaretçisi diziye göre değişir ("6-minute-english", "the-english-we-speak", For Work işaretçisi §7).
  - **RSS (genel):**
    - Ses: `enclosure url`. http ise https'e yükseltilir; https olmayan ses atlanır.
    - Metin: `<podcast:transcript>` adayları arasından tercih sırası `text/vtt` > `application/x-subrip`/`application/srt` > yok.
    - `pageUrl` = `<link>` (https ise). Diğer alanlar: guid, pubDate, itunes:duration.
  - **NPR:** enclosure ses + §7'deki bölüm → transkript eşleme kuralı (`TT_NPR_PAGE`).
- `TimedTextParser` (yeni):
  - `@Nullable List<Paragraph> parseVtt(String)` ve `parseSrt(String)`.
  - Okuma kuralları: BOM, `WEBVTT` başlığı, NOTE/STYLE/REGION blokları, cue kimlikleri, `HH:MM:SS.mmm` / `MM:SS.mmm` / SRT virgüllü zamanlar, `<v Ad>` konuşmacı, diğer etiketler silinir, varlıklar çözülür.
  - **Cümle birleştirme:** ardışık cue'lar şu durumlardan biri olana kadar tek paragrafta birleşir:
    - metin `. ? ! …` (ardından tırnak/parantez olabilir) ile biter, ya da
    - paragraf 20 sn'yi geçer, ya da
    - konuşmacı değişir.
  - Paragrafın `startMs` değeri ilk cue'nun başlangıcı, `endMs` değeri son cue'nun bitişidir. Hiç cue yoksa sonuç `null`.
- `NprTranscriptParser` (yeni): §7'deki kural. Paragraflar ve "NAME:" konuşmacıları ayrıştırılır, zaman damgası yoktur.
- `PodcastRepository.loadTranscript` `transcriptType`'a göre dağıtır. Ayrıştırma başarısızsa mevcut `ERROR_PARSE` döner.
  - VTT/SRT boyut sınırı: `MAX_HTML_BYTES` (2 MB; §7.3 ile aynı).
- `PodcastDownloads` ve `RadioService` sesi `e.audioUri()` ile kurar; `audioUri()` null ise oynatma hata verir, çökme olmaz.

### 3.3 Senkron metin (UI, `PlayerActivity` + `TranscriptFormatter`)
- `TranscriptFormatter` her paragrafın metin içindeki [start, end) aralığını döndürür.
- Metin senkronsa:
  - **Vurgu:** çalan paragraf (`indexAt(position)`) `BackgroundColorSpan` ile vurgulanır (`transcript_highlight` token'ı, karanlık modda da okunur). Vurgu yalnız değişince yenilenir.
  - **Takip:** vurgulanan paragraf görünür alanın üst üçte birine yumuşak kaydırılır.
  - **Takibi bırakma:** kullanıcı elle kaydırırsa takip durur ve "Takip et" düğmesi (alt kontrollerin üstünde, küçük) çıkar. Düğmeye basınca takip ve kaydırma geri gelir.
  - **Dokununca atlama:** tek dokunuş `GestureDetector.onSingleTapConfirmed` ile yakalanır. `getOffsetForPosition` ile paragraf bulunur ve `SEEK_TO_MS = startMs` gönderilir. Uzun basınca metin seçimi (Kopyala/Çevir) **çalışmaya devam etmelidir**.
  - Bölüm modunda konum yayını saniyede birdir; vurgu bu yayınla güncellenir.
- Metin senkron değilse (BBC, NPR) davranış Tur 4'teki gibidir.
- Erişilebilirlik: "Takip et" düğmesinin `contentDescription`'ı olur. Vurgu yalnız renkle verilmez, kalın da yapılır.

## 4. Paket E — Seviye ve keşif
- `PreferenceHelper.getUserLevel()/setUserLevel(String)`: `"A2"|"B1"|"B2"|"C1"|""` (boş = Bilmiyorum, varsayılan).
- Ayarlar: "Seviyem" ChipGroup'u (A2 · B1 · B2 · C1 · Bilmiyorum); seçim anında kaydedilir. Not: "Yalnız sıralamayı etkiler, içerik gizlenmez."
- Podcast sekmesi:
  - Liste seviye başlıklıdır: **Başlangıç (A2–B1) / Orta (B1–B2) / İleri (B2–C1)**.
  - Grup sırası `PodcastCatalog.groupOrder(userLevel)` ile belirlenir:
    - A2 ⇒ 0, 1, 2
    - B1 ⇒ 0, 1, 2
    - B2 ⇒ 1, 2, 0
    - C1 ⇒ 2, 1, 0
    - Bilmiyorum ⇒ 0, 1, 2
  - Kart:
    - Kompakt yapı korunur.
    - Rozetler: aksan ("UK"/"US"), "Metinli", "Senkron metin" ve "Yeni".
    - "Yeni" rozeti: dizinin son bölümü 7 gün içinde yayımlanmış ve hiç dinlenmemişse (durum kaydı yoksa) gösterilir.
    - "Devam et ▶": dizide yarım kalmış bir bölüm varsa (konum > 0, tamamlanmamış, en son dinlenen) gösterilir ve oynatıcıyı o bölümle açar. Yoksa mevcut "Yeni: … ▶" kısayolu gösterilir.
  - Feed'ler önce önbellekten gösterilir. Ağ yenilemesi sırayla yapılır (aynı anda en çok 2, `networkIO`).
- Radyo sekmesinde "Son çalınan" (§2.3).

## 5. Sözleşme özeti (bağlayıcı)
- Yeni servis extra'sı: yalnız `EXTRA_NOW_PLAYING`. Diğer extra'lar ve eylemler değişmez.
- Yeni `PreferenceHelper` alanları: `get/setStationRegion` (String, "" = Tümü) ve `get/setUserLevel`.
- **Kaynak dosyası ayrımı:** Katalog metinleri (dizi açıklama/seviye/uzunluk, istasyon türleri) **Backend'in** yeni dosyasındadır: `res/values/strings_content.xml`. UI metinleri `strings.xml`'de kalır. İki dosyada aynı anahtar olmaz.

## 6. Dosya sahipliği
| Ajan | Dosyalar |
|---|---|
| **Backend (Ajan 3)** | `Station`, `StationRepository`, `RadioService`, `PreferenceHelper`, `PodcastShow`, `PodcastCatalog`, `Episode`, `Transcript`, `PodcastStore`, `PodcastRepository`, `PodcastDownloads`, `HttpFetcher`, `BbcAudioUrl`, `RssParser`, `TranscriptParser`, **yeni:** `TimedTextParser`, `NprTranscriptParser`; `res/values/strings_content.xml`; `app/src/test/**` |
| **UI (Ajan 2)** | `MainActivity`, `SettingsActivity`, `StationAdapter`, `PodcastShowAdapter`, `EpisodeListActivity`, `EpisodeAdapter`, `PlayerActivity`, `TranscriptFormatter`, `TranscriptSelectionCallback`; `res/**` (`strings_content.xml` hariç) |

**Testler (Backend):**
- `TimedTextParserTest`: VTT/SRT, BOM, NOTE, `<v>`, kısa zaman biçimi, birleştirme kuralları, bozuk giriş ⇒ null.
- `NprTranscriptParserTest`.
- `RssParserTest`: For Work, genel RSS (transkript tercihi, http ⇒ https, https olmayan sesin atlanması) ve NPR.
- `TranscriptIndexTest`: `indexAt`.
- `StationRepositoryTest`: URL'ler benzersiz ve https; her bölge en az bir istasyon içerir; varsayılan değişmez.
- `PodcastCatalogTest`: id'ler benzersiz; `groupOrder`.

## 7. Kaynak ayrıntıları (bağlayıcı)

### 7.1 İstasyonlar (17; bölge sırası, bölge içinde bu sıra)
| Bölge | Ad | URL | Rozet | Tür | Seviye |
|---|---|---|---|---|---|
| UK | BBC World Service | https://stream.live.vc.bbcmedia.co.uk/bbc_world_service | UK | Haber | B2–C1 |
| UK | BBC Radio 4 | https://as-hls-ww-live.akamaized.net/pool_55057080/live/ww/bbc_radio_fourfm/bbc_radio_fourfm.isml/bbc_radio_fourfm-audio%3d96000.norewind.m3u8 | UK | Konuşma | B2–C1 |
| UK | BBC Radio Scotland | https://as-hls-ww-live.akamaized.net/pool_43322914/live/ww/bbc_radio_scotland_fm/bbc_radio_scotland_fm.isml/bbc_radio_scotland_fm-audio%3d96000.norewind.m3u8 | UK | Haber/sohbet | C1 |
| UK | LBC News | https://media-ssl.musicradio.com/LBCNewsUK | UK | Haber | C1 |
| NA | NPR News | https://npr-ice.streamguys1.com/live.mp3 | US | Haber | B2–C1 |
| NA | WNYC 93.9 FM | https://fm939.wnyc.org/wnycfm | US | Haber/sohbet | C1 |
| NA | C-SPAN Radio | https://playerservices.streamtheworld.com/api/livestream-redirect/CSPANRADIO.mp3 | US | Konuşma (yavaş, net) | B2–C1 |
| NA | KCRW News24 | https://streams.kcrw.com/news24_mp3 | US | Haber | C1 |
| NA | CBC Radio One | https://playerservices.streamtheworld.com/api/livestream-redirect/CBLAFM_CBC.mp3 | CA | Haber/sohbet | B2–C1 |
| NA | KEXP 90.3 | https://kexp-mp3-128.streamguys1.com/kexp128.mp3 | US | Müzik ağırlıklı (musicHeavy) | C1 |
| IE | RTÉ Radio 1 | https://icecast.rte.ie/radio1 | IE | Haber/sohbet | B2–C1 |
| IE | Newstalk | https://edge.audioxi.com/NT | IE | Konuşma | C1 |
| OC | ABC NewsRadio | https://streaming.abc-cdn.net.au/audio/hls/newsradio.m3u8 | AU | Haber | B2–C1 |
| OC | ABC Radio National | https://streaming.abc-cdn.net.au/audio/hls/rnnsw.m3u8 | AU | Belgesel/sohbet | C1 |
| OC | RNZ National | https://radionz.streamguys1.com/national/national/national/national-mainstream/playlist.m3u8 | NZ | Haber/belgesel | B2 |
| AF | SAfm | https://playerservices.streamtheworld.com/api/livestream-redirect/SAFMAAC.aac | ZA | Konuşma | C1 |
| AS | CNA938 | https://playerservices.streamtheworld.com/api/livestream-redirect/938NOW_PREM.aac | SG | Haber/iş | B2 |

- Eski CBC URL'si `https://cbcradiolive.akamaized.net/hls/live/2041057/ES_R1ETR/master.m3u8`, `findByUrl` tarafından CBC Radio One'a eşlenir.
- Varsayılan istasyon BBC World Service'tir.
- `.m3u8` ile bitmeyen HLS adresi yok. Servisin mevcut HLS algılaması (uzantıya göre) yeterli. Backend bunu `norewind.m3u8` için doğrular.

### 7.2 Diziler (10; `levelGroup`: 0 = Başlangıç, 1 = Orta, 2 = İleri)
| id | Ad | Feed | Kaynak | Rozet | Grup | Metin | Uzunluk |
|---|---|---|---|---|---|---|---|
| 6me | 6 Minute English | (mevcut) | BBC | UK | 0 | BBC sayfası | ~6 dk |
| tews | The English We Speak | (mevcut) | BBC | UK | 1 | BBC sayfası | ~2,5 dk |
| work | Learning English For Work | https://podcasts.files.bbci.co.uk/p0h6ffwg.rss | BBC | UK | 1 | BBC sayfası (§1 işaretçisi) | ~5 dk |
| send | Simple English News Daily | https://www.spreaker.com/show/4907677/episodes/feed | RSS | UK | 0 | VTT (senkron) | ~7 dk |
| easy | Easy English Podcast | https://anchor.fm/s/282d8df4/podcast/rss | RSS | UK | 0 | SRT (senkron) | ~20 dk |
| quiet | Quiet English with Jacque | https://rss.buzzsprout.com/2503220.rss | RSS | US | 0 | VTT (senkron) | (feed'den) |
| dtbe | Down to Business English | https://downtobusinessenglish.com/rss.xml | RSS | US | 1 | VTT (senkron) | (feed'den) |
| sw | Short Wave (NPR) | https://feeds.npr.org/510351/podcast.xml | NPR | US | 2 | npr.org | ~13 dk |
| pm | Planet Money (NPR) | https://feeds.npr.org/510289/podcast.xml | NPR | US | 2 | npr.org | ~25 dk |
| uf | Up First (NPR) | https://feeds.npr.org/510318/podcast.xml | NPR | US | 2 | npr.org | ~15 dk |

- `quiet` ve `dtbe` için uzunluk metni Backend tarafından fixture'lardaki ortalamaya göre yazılır.
- Easy English'in rozeti fixture'daki aksana göre doğrulanır.

### 7.3 Ayrıştırma ayrıntıları
- **TimedText:** Ajan 5'in 9 kuralı uygulanır:
  - BOM ve `\r` temizlenir; boş satırla bloklara ayrılır.
  - Zaman deseni `^((?:\d+:)?\d{2}:\d{2}[.,]\d{3})\s*-->\s*((?:\d+:)?\d{2}:\d{2}[.,]\d{3})`.
  - id satırı trim edilir (baştaki boşluk).
  - Çok satırlı cue boşlukla birleştirilir.
  - Konuşmacı `<v X>` ya da `^(Speaker \d+|SPEAKER_\d+|[A-Z][\w .]{0,25}):\s` ile alınır; jenerikse gizlenir.
  - Etkin paragraf: başlangıcı ≤ konum olan son paragraf (çakışmalara dayanıklı).
  - Dosya sınırı 2 MB (`MAX_HTML_BYTES`).
- **NPR:** Ajan 5'in kuralı uygulanır. Bölüm → transkript eşlemesi: `<link>` üzerinde `https://www\.npr\.org/(?:sections/[\w-]+/)?\d{4}/\d{2}/\d{2}/(nx-s1-\d+|\d{6,})/` → `https://www.npr.org/transcripts/{id}`.
  - Bölüm başlangıcı `<div class="transcript storytext"`; bitişi ilk `<p class="disclaimer"` (yedek: ilk `</div>`).
  - `<b class="icn-story-transcript-wrap">` atılır. Bölme `<p>`/`</p>` üzerinden yapılır.
  - Konuşmacı deseni `^([A-Z0-9][A-Z0-9 .'\-]{1,40}(?:, [A-Z ]+)?):\s*(.*)$` (Title Case'e çevrilir); konuşmacısı boş paragraf sonrakine birleştirilir.
  - `[…]` / `(SOUNDBITE OF …)` satırları `heading` olur; sondaki "Stay tuned for the following announcements" paragrafı atılır.
  - Başlangıç işaretçisi yoksa `ERROR_NOT_READY` döner.

---

## 8. Faz D sonrası düzeltme turu (Tur 4c-b)

Durum: derleme, 183/183 test ve lint (0 hata) temiz. Ajan 4 ve Ajan 5 raporları ile cihaz testi (Redmi, API 35) birleştirildi.

### 8.1 Cihazda bulunan
- **R1 (KRİTİK, PM düzeltti):** Servis tarayıcı User-Agent'ı (`Mozilla/5.0 … Chrome`) gönderiyordu. StreamTheWorld tarayıcılara 32 KB önizleme verip bağlantıyı kesiyor; ExoPlayer bunu dosya sonu (`STATE_ENDED`, süre 1,6 sn) sayıyordu. CBC, C-SPAN, RTÉ, SAfm ve CNA938 "yayın vermiyor" hatasına düşüyordu. NPR de tarayıcı UA'sına hiç yanıt vermiyor.
  - Teşhis: `EventLogger` ile.
  - Karar: UA = `RadioTimer/1.0 (Linux; Android) ExoPlayerLib/1.2.1`. 17 istasyonun hepsi curl ile bu UA'da doğrulandı.
- **Cihazda çalıştı:**
  - KEXP, "♪ Happy Mondays - Wrote for Luck" (ICY "şu an çalan").
  - BBC Radio 4 (ww HLS), Newstalk, ABC NewsRadio, ABC RN, RNZ.
  - Bölge chip'leri, "Son çalınan".

### 8.2 Kararlar
| # | Kaynak | Karar | Sahibi |
|---|---|---|---|
| F1 | A5-1 | **KABUL.** Metinde seçim varken (`hasSelection()`) otomatik kaydırma yapılmaz. Vurgu güncellenmeye devam eder | UI |
| F2 | A4-2 | **KABUL.** Vurguda kalın yazı kaldırılır, çünkü metni yeniden diziyor. Renge dayanmayan işaret olarak paragrafın solunda 4dp dikey çubuk (`LeadingMarginSpan` ya da `LineBackgroundSpan`) + arka plan rengi kullanılır | UI |
| F3 | A4-1 | **KABUL.** İstasyon satırında bölge yazılmaz: `station_meta` = "%1$s · ~%2$s" (Tür · ~Seviye). `genre_talk_clear` = "Yavaş, net konuşma"; `genre_news_business` = "Haber/ekonomi" | UI + Backend |
| F4 | A4-3 | **KABUL.** `Transcript.autoGenerated` (boolean, JSON'da `auto`). TimedText ayrıştırıcısı jenerik konuşmacı etiketi görürse ya da dizi SEND ise true yapar. UI senkron ipucunun altında `transcript_auto_note` gösterir: "Bu metin otomatik oluşturulmuş; küçük hatalar olabilir. Emin olmadığın yeri dinleyerek kontrol et." | Backend + UI |
| F5 | A4-4 + A5-7 | **KABUL.** NPR dizilerinde ana ekran kısayolu 24 saatten eski en yeni bölümü seçer. `transcript_not_ready` = "NPR metni genelde yayından birkaç saat sonra çıkar. Şimdilik metinsiz dinleyebilir, sonra tekrar deneyebilirsin." Repository başlangıç işaretçisini bulamazsa: sayfada `no-transcript` varsa NOT_READY, yoksa PARSE döner | UI + Backend |
| F6 | A4-5 | **KABUL.** `region_oc` = "Okyanusya" | UI |
| F7 | A4-6, A4-7 | **KABUL.** `show_*_level` "Yaklaşık B1" yerine "~B1" olur. NPR açıklamalarındaki "NPR · " öneki kaldırılır | Backend |
| F8 | A4-8 | **KABUL.** `show_latest` = "Son bölüm: %1$s" (cd de uyarlanır) | UI |
| F9 | A4-9 + A5-5 | **KABUL.** `EpisodeState.lastPlayedAt` (epoch ms; JSON `lp`, eskide 0) konum kaydında güncellenir. "Devam et" adayı: konum ≥ 30 sn VE kalan ≥ 60 sn VE tamamlanmamış. Seçim `lastPlayedAt`'e göre en son dinlenendir (eşitlikte yayın tarihi) | Backend + UI |
| F10 | A4-10 | **KABUL.** `settings_level_desc` = "Seviyene uygun diziler Podcast sekmesinde önce gelir; hiçbir dizi gizlenmez." Ayrı not kaldırılır | UI |
| F11 | A4-11 | **KABUL.** Senkron ipucunda "Anladım" düğmesi olur; kapatılınca bir daha gösterilmez. `PreferenceHelper.isSyncHintDismissed/setSyncHintDismissed`. Kısa metin: "Paragrafa dokun: oradan dinle. Uzun bas: metni seç." | Backend + UI |
| F12 | A4-12 | **KABUL.** `easy` ve `work` dizilerinde bölüm listesi "Yalnız metinli" filtresi açık başlar. Kullanıcı değiştirirse o oturumda değişiklik korunur | UI |
| F13 | A5-2 | **KABUL.** (a) HttpFetcher `Accept-Encoding: gzip`'e izin verir; sınır açılmış veriye uygulanır. (b) Diziye özel feed sınırı: `send` ve `sw` için 1,5 MB. (c) ETag/Last-Modified ile koşullu GET; feed JSON'unda `etag`/`lastMod` tutulur, 304 gelirse yalnız `fetchedAt` güncellenir | Backend |
| F14 | A5-3 | **KABUL.** PodcastRepository showId başına sürmekte olan feed isteklerini birleştirir (callback listesi). Aynı dizi için ikinci ağ isteği açılmaz | Backend |
| F15 | A5-4 | **KABUL.** İndirme durumu yalnız indirme kaydı olan bölümler için sorgulanır. Klasör bir kez alınır. Yeni toplu API: `PodcastDownloads.queryAll(Context) → Map<String, Info>` | Backend + UI |
| F16 | A5-6 | **KABUL.** NPR'de jenerik konuşmacılar ("SPEAKER", "SPEAKER 1", "UNIDENTIFIED …") gösterilmez, ama paragrafı yine böler | Backend |
| F17 | A5-9 | **KABUL.** RssParser etiket Pattern'leri statik önbellekte tutulur | Backend |

### 8.3 Backlog
- A4-13: Afrika ve Asya chip'lerini birleştirmek.
- A4-14: uzun bölümlerde ilerleme metni ("%60 dinlendi · bitince +35 dk").
- A4-15: TalkBack ile paragraftan dinleme eylemi.
- A4-16: duraklatılmışken dokunmanın çalmayı başlatması. Şimdilik bilinçli sapma: atlama + çalma.
- A4-17: seviye adları.
- A5-10: dinamik reklamın senkronu kaydırması (cihazda gözlenecek).
- A5-11: bölüm yüklenirken yapılan dokunuşun yok sayılması.
- UI sapmaları kabul edildi: "Senkron metin" rozeti "Metinli"nin yerine geçer; "Son çalınan" yalnız "Tümü"de gösterilir.

### 8.4 Tur 4c-b sonrası doğrulama (2026-12-01)
- `assembleDebug` + **191/191 test** + lint (0 hata).
- **Redmi (API 35), radyo:**
  - R1 düzeltmesinden sonra RTÉ, SAfm, CNA938, CBC Radio One, C-SPAN ve NPR News 20 sn kesintisiz çaldı. KCRW de çaldı.
  - Toplam 16/17 istasyon cihazda çaldı. Radio Scotland denenmedi (Radio 4 ile aynı yapı).
- **Redmi, podcast:**
  - Podcast sekmesi seviye grupları ve rozetlerle açıldı; "Devam et" ve "Son bölüm" kısayolları çalıştı.
  - SEND senkron metin:
    - Vurgu çubuk + arka planla geldi, metni yeniden dizmedi.
    - Paragrafa dokununca atlama çalıştı (0:14 → 0:36).
    - Uzun basma ile seçim ve Çevir/Kopyala menüsü çalıştı.
  - Up First (NPR): ses takip yönlendirmeleri üzerinden çaldı. Metin konuşmacılarla ("Steve Inskeep, Host:") ve `(SOUNDBITE OF MUSIC)` başlığıyla geldi. Kısayol 24 saatten eski bölümü seçti.
- **Backlog'a eklenen:** `syncHint` ve `autoNote` metin kaydırma alanının içinde. Takip ilerledikçe ekran dışında kalıyorlar; kaydırma alanının dışına (üst bara yakın) taşınmalı.
