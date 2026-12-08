# Radio_Timer — Tur 4 Karar Dokümanı: "Metinli podcast"

Tarih: 2026-11-26 · Hazırlayan: Ajan 1 (Proje Yöneticisi) · Dal: `tur3` (Tur 3 commit'i `8090130` üzerinde)
Girdi: Ürün sahibinin kararları, Ajan 2/4/5 pozisyon raporları ve tartışma turu.
Önceki sözleşmeler (`docs/tur1..3-kararlar.md`) geçerlidir; bu doküman yalnız eklemeleri tanımlar.

## 0. Ürün sahibinin bağlayıcı kararları
1. Önce basit podcast içeriği.
2. Podcast'ler internetten (akış) çalar; kullanıcı isterse bölümü indirebilir.
3. Hız yavaşlatılabilir. Toplam dinlemeye **yavaşlatılmamış süre** yansır ve **yalnız bölüm tamamlanınca** eklenir. Ayrı "odaklı dinleme" göstergesi yok.
4. **Metni olan podcast'leri uygulamada göstermek temel amaç.** Metin ileride (Tur 6) kelime kartlarına kaynak olacak.
5. Arayüz yerleşimine Arayüz ajanı karar verir.

Sınırlar:
- Room şeması değişmez (v1); podcast verisi JSON dosyalarında tutulur.
- Media3 1.2.1'de kalır (yükseltme Tur 5'te MediaSession ile birlikte, en fazla 1.9.4).
- Yeni bağımlılık eklenmez. Yeni izin eklenmez (DownloadManager + `getExternalFilesDir` izin gerektirmez).
- Cleartext kapalı kalır.

## 1. Tartışma sonuçları

| # | Konu | Pozisyonlar | **Karar** | Gerekçe |
|---|---|---|---|---|
| 1 | Kaynaklar | A4: 6ME + VOA. A5: 6ME + TEWS (VOA 2025'ten beri donmuş, enclosure'ı jpg) | **BBC 6 Minute English + BBC The English We Speak** (TEWS feed'i filtrelenir) | A5 curl ile doğruladı; A4 tartışmada kabul etti |
| 2 | Tamamlandı eşiği | %85 / %90 / %95 | **Benzersiz içerik kapsamı ≥ %90 VE (son 30 sn'ye ulaşıldı VEYA STATE_ENDED)** | Oybirliği |
| 3 | Eklenen süre | A4: min(kapsanan, süre). A2 ve A5: tam içerik süresi | **Bölümün tam içerik süresi** (yavaşlatılmamış) | Ürün sahibinin "yavaşlatılmamış hali yansısın" sözü. Ekrandaki "Bitince +6 dk" sözü tutulur. %90 eşiği hileyi sınırlar |
| 4 | Tekrar dinleme | A4: sınırsız. A2 ve A5: günde 2 | **Aynı bölüm aynı gün en çok 2 kez sayılır** (oturum başına bir kez) | 2,5 dk'lık TEWS'i döngüye alarak hedef doldurmayı önler; "önce metinsiz, sonra metinle" iki dinlemeye izin verir |
| 5 | Transkript varsayılanı | Oybirliği | **Görünür.** "Metni gizle/göster" düğmesi, tercih hatırlanır; tek seferlik ipucu: "Önce metni gizleyip dinle, sonra metinle tekrar dinle" | Karar 4 |
| 6 | Hız | A4: 3 kademe. A2 ve A5: 4 kademe | **0.75× · 0.9× · 1× · 1.25×**, perde korunur, son seçim hatırlanır | A2 dört kademenin 360dp'ye sığdığını gösterdi |
| 7 | İndirme | — | **Android DownloadManager.** "Yalnız Wi-Fi ile indir" varsayılan açık (`setAllowedOverMetered(false)`). Mobil veride indirmeye basılınca diyalog: "Wi-Fi bekleniyor. Mobil veriyle şimdi indirilsin mi? (~5 MB)" [Wi-Fi'yi bekle] [Şimdi indir]. Transkript de birlikte kaydedilir | A4'ün koşulu ile A5'in tasarımı birleşti |
| 8 | Yerleşim | Ajan 2'nin yetkisinde | Ana ekranın orta alanında **"Radyo \| Podcast" sekmeleri** (Tur 6'da "Kelimelerim"). Podcast sekmesinde 2 dizi kartı → `EpisodeListActivity` → `PlayerActivity` (tam ekran metin + alttaki sabit kontroller) | Üst hedef kartı tek kalır |
| 9 | Bildirimde ⟲10 | A2: Tur 4'te | **Tur 4'te:** ⟲10 · ❚❚ · Kapat | Ucuz, öğrenme değeri yüksek |
| 10 | "Şu an nerede" vurgusu | — | **Yok** (metin kelimesi kelimesine değil, zaman damgası yok) | — |
| 11 | Mimari | — | **RadioService içinde "bölüm modu"** (tek player, tek odak, tek bildirim); radyo ve podcast birbirini dışlar | A5 |

## 2. Sayma kuralı (bağlayıcı)
- Bölüm modunda **canlı sayaç çalışmaz** (`counterShouldRun` false); tick yalnız konum ve kapsamı izler.
- **Kapsam ölçümü:**
  - Tick her saniye `getCurrentPosition()` okur.
  - Çalarken `0 < Δ ≤ 1000·hız + 1500` ise `[son, şimdiki]` aralığı kapsama eklenir.
  - Seek (`onPositionDiscontinuity`) ya da aralık dışı Δ olursa yalnız `son = şimdiki` yapılır.
  - Kapsam içerik zamanıyla ölçüldüğü için hızdan bağımsızdır; geri sarma kapsamı şişirmez.
- **Tamamlanma ve kredi:**
  - Tamamlanınca eklenen süre = bölümün içerik süresi: `player.getDuration()` biliniyorsa o, değilse feed'deki `itunes:duration`.
  - Kredi tamamlanma anındaki güne (`DateKeys.today()`) yazılır.
  - Kredi mevcut akıştan geçer: `timePlayedToday += kredi` → `saveUnsaved` → `maybeCelebrate`. Hedef, kutlama ve seri aynen çalışır.
- **Tekrar sınırı ve tekil kayıt:**
  - Aynı bölüm aynı gün en çok 2 kredi alır. Sınır dolduysa bekleyen kredi 0 ve neden `limit` olur.
  - Tamamlanma kaydı (`completionId` = guid + oturum başlangıcı) kredi ile **aynı diskIO görevinde** yazılır; aynı oturum iki kez sayılmaz.
- **Kaldığın yer:**
  - Konum 10 sn'de bir ve duraklat/durdur/istasyon değişiminde kaydedilir.
  - Açılışta `konum < süre − 30 sn` ise oradan devam edilir, değilse baştan başlanır.
  - Yeni oturum yeni bir kapsam kümesi demektir; kapsam yalnız aynı oturumda birikir. Uygulama kapanıp açıldığında kapsam kaydedilir ve aynı bölümde sürdürülür.

## 3. Sözleşme eklemeleri (bağlayıcı)

### 3.1 UI → Servis
```java
ACTION_PLAY_EPISODE = "com.example.radio_timer.action.PLAY_EPISODE"   // EXTRA_SHOW_ID, EXTRA_EPISODE_ID; startForegroundService
ACTION_SEEK         = "com.example.radio_timer.action.SEEK"           // EXTRA_SEEK_DELTA_MS (long) VEYA EXTRA_SEEK_TO_MS (long); startService + try/catch
ACTION_SET_SPEED    = "com.example.radio_timer.action.SET_SPEED"      // EXTRA_SPEED (float: 0.75/0.9/1/1.25); startService + try/catch
```
- Mevcut `TOGGLE`, `STOP`, `REQUEST_STATE`, `SLEEP_TIMER` ve `PLAY_STATION` her iki modda da geçerlidir.
- `PLAY_STATION` bölüm modundayken bölümün konumunu kaydeder ve canlı moda geçer. `PLAY_EPISODE` canlı moddayken de aynı şekilde geçiş yapar.
- `SEEK` ve `SET_SPEED` canlı modda yok sayılır. Hız tercihi `PreferenceHelper`'da saklanır.

### 3.2 Servis → UI (`ACTION_STATE_UPDATE`'e ek extra'lar)

| Extra | Tip | Anlam |
|---|---|---|
| `EXTRA_MEDIA_TYPE` | String | `"live"` \| `"episode"` |
| `EXTRA_SHOW_ID`, `EXTRA_EPISODE_ID`, `EXTRA_EPISODE_TITLE` | String | Bölüm modunda dolu |
| `EXTRA_POSITION_MS`, `EXTRA_DURATION_MS` | long | Bölüm modunda; süre bilinmiyorsa 0 |
| `EXTRA_SPEED` | float | Bölüm modunda |
| `EXTRA_PENDING_CREDIT_MS` | long | Tamamlanınca eklenecek süre; sınır dolduysa 0 |
| `EXTRA_CREDIT_BLOCKED` | String | `""` \| `"limit"` |
| `EXTRA_LAST_CREDIT_ID`, `EXTRA_LAST_CREDIT_MS` | String / long | Son verilen kredi; **her yayında taşınır**. UI aynı kimliği ikinci kez göstermez |

- Yeni durum değeri: `STATE_COMPLETED = "completed"` (bölüm sonuna gelindi). Bu durumda `is_playing = false`; `TOGGLE` bölümü baştan başlatır.
- Canlı moddaki extra'lar değişmez. Bölüm modunda `station_url`/`station_name` son istasyonu taşımaya devam eder; UI, kartta `media_type`'a bakar.
- Bölüm modunda yayın saniyede birdir (mevcut tick), seek ve hız değişiminde anında yapılır.
- Bildirim (bölüm modu):
  - Başlık: bölüm adı.
  - Metin: `notif_episode_text` ("%1$s · %2$s / %3$s · %4$s" = dizi · konum / süre · hız).
  - Alt metin: `notif_episode_pending` ("Bitince +%1$s"); sınır doluysa yok.
  - Eylemler: ⟲10 (`notif_action_replay10`), Duraklat/Devam, Kapat.

### 3.3 Veri katmanı (Backend yazar; UI bu imzaları kullanır)
```java
// PodcastCatalog — sabit dizi listesi
public final class PodcastShow { public final String id; /* "6me" | "tews" */ public final String title; public final int descRes; public final int levelRes; public final int lengthRes; public final String feedUrl; }
public final class PodcastCatalog { public static List<PodcastShow> all(); public static PodcastShow find(String id); }

public final class Episode {
    public final String id;          // guid (birincil anahtar; Tur 6'da Room'a taşınır)
    public final String showId, title, pageUrl /*nullable*/, vpid;
    public final long pubDateMillis, durationMs;   // durationMs feed'den, bilinmiyorsa 0
    public boolean hasTranscriptPage();            // pageUrl != null
}
public final class Transcript {
    public static final class Paragraph { public final String speaker /*nullable*/; public final String text; public final boolean heading; }
    public final List<Paragraph> paragraphs; public final String sourceUrl;
}
public final class EpisodeState { public final long positionMs, durationMs; public final int creditsToday; public final boolean everCompleted; }

// PodcastRepository — callback'ler ana thread'de
public static PodcastRepository get(Context c);
public interface Callback<T> { void onResult(@Nullable T data, boolean fromCache, @Nullable String error); }
public void loadEpisodes(String showId, boolean forceRefresh, Callback<List<Episode>> cb); // önce önbellek, 6 saatten eskiyse ağdan yeniler
public void loadTranscript(Episode e, Callback<Transcript> cb);                             // önce dosya önbelleği
public void loadStates(Callback<Map<String, EpisodeState>> cb);
@Nullable public Episode findCached(String episodeId);

// PodcastDownloads — DownloadManager sarmalayıcısı
public enum Status { NONE, QUEUED, WAITING_WIFI, WAITING_NETWORK, RUNNING, DONE, FAILED }
public static final class Info { public final Status status; public final int progressPercent; }
public static void start(Context c, Episode e, boolean allowMetered);   // transkripti de indirir/önbelleğe alır
public static void cancelOrDelete(Context c, String episodeId);
public static Info query(Context c, String episodeId);                  // diskIO/arka planda çağrılır
public static long totalBytes(Context c); public static int count(Context c); public static void deleteAll(Context c);
```
- Dosyalar:
  - `filesDir/podcasts/feeds/{showId}.json`
  - `filesDir/podcasts/transcripts/{sha1(guid)}.json`
  - `filesDir/podcasts/state.json`
  - Ses: `getExternalFilesDir("podcasts")/{sha1(guid)}.mp3`
  - Yazmalar atomiktir (tmp + rename) ve diskIO üzerinden yapılır.
- Ağ: yeni `AppExecutors.networkIO()` (2 thread). `HttpURLConnection`: 15/20 sn zaman aşımı, yalnız `https://`, boyut sınırları feed 4 MB / HTML 2 MB, User-Agent `RadioTimer/1.0 (Android)`.
- **Ses URL'si:** Feed'deki http enclosure **kullanılmaz**. vpid'den `https://open.live.bbc.co.uk/mediaselector/6/redir/version/2.0/mediaset/audio-nondrm-download/proto/https/vpid/{vpid}.mp3` kurulur. Son (imzalı) URL önbelleğe alınmaz. İndirilmiş dosya varsa o çalınır.
- **Transkript ayrıştırma:** saf Java, bağımlılıksız.
  - Başlangıç: büyük/küçük harfe duyarsız `TRANSCRIPT` başlıklı `<strong>`. Bitiş: ilk `</div>`.
  - `<p>`/`<br>` sınırlarından paragraflara bölünür; paragraf başındaki `<strong>X</strong>` konuşmacıdır.
  - "VOCABULARY" gibi tamamı büyük harf satırlar `heading` olur.
  - HTML varlıkları kendi çözücümüzle çözülür. Başarısız olursa `null` + "Web sayfasında aç".
- **Yeni PreferenceHelper alanları:** `getPodcastSpeed/setPodcastSpeed` (float, 1.0), `isTranscriptVisible/set` (true), `getTranscriptTextSp/set` (18, 14..24), `isDownloadWifiOnly/set` (true), `getMainTab/setMainTab` (0 = Radyo), `wasTranscriptTipShown/setTranscriptTipShown`.

### 3.4 Zorunlu string'ler (Backend kullanır, UI birebir ekler)

| Anahtar | Metin |
|---|---|
| `notif_episode_text` | %1$s · %2$s / %3$s · %4$s |
| `notif_episode_pending` | Bitince +%1$s |
| `notif_action_replay10` | 10 sn geri |
| `state_completed` | Bölüm tamamlandı |
| `show_6me_desc` | BBC · Yavaş ve net sohbet, her bölümde 6 yeni kelime |
| `show_tews_desc` | BBC · Kısa bölümlerde günlük deyimler |
| `show_6me_level` / `show_tews_level` | Yaklaşık B1 / Yaklaşık B1–B2 |
| `show_6me_length` / `show_tews_length` | ~6 dk / ~2,5 dk |

UI'ın diğer metinleri Ajan 2'nin raporundaki tabloya göre eklenir. Krediyle ilgili metinlerde "toplam" kullanılır: `credit_added` = "Bölüm tamamlandı! +%1$s günlük toplamına eklendi ✓". Ek metinler: `credit_limit` = "Bu bölüm bugün 2 kez sayıldı; tekrar dinleme süreye eklenmez", `dl_wifi_wait` = "Wi-Fi bekleniyor", `dl_metered_dialog` ve tek seferlik `transcript_tip`.

## 4. Dosya sahipliği

| Ajan | Dosyalar |
|---|---|
| **Backend (Ajan 3)** | `RadioService`, `PlaybackDecisions`, `PreferenceHelper`, `AppExecutors`, **yeni:** `PodcastShow`, `PodcastCatalog`, `Episode`, `Transcript`, `EpisodeState`, `PodcastRepository`, `RssParser`, `TranscriptParser`, `BbcAudioUrl`, `EpisodeProgressMath` (saf), `PodcastStore` (JSON), `PodcastDownloads`, `HttpFetcher`; `AndroidManifest.xml` (yeni activity'ler `EpisodeListActivity`, `PlayerActivity` + DownloadManager receiver'ı); `app/src/test/**` (+ `app/src/test/resources/` HTML/RSS örnekleri) |
| **UI (Ajan 2)** | `MainActivity`, `SettingsActivity`, **yeni:** `PodcastShowAdapter`, `EpisodeListActivity`, `EpisodeAdapter`, `PlayerActivity`, `TranscriptFormatter`, `TranscriptSelectionCallback`; `res/**` |

## 5. Testler (Backend)
- `EpisodeProgressMathTest`: aralık birleştirme, kapsam, seek'in kapsam eklememesi, hız 0.75'te Δ kabulü, eşik (%90 + son 30 sn/ENDED), günlük 2 sınırı.
- `TranscriptParserTest`: 6ME 2024/2025/2026 ve TEWS sayfa örnekleri (`src/test/resources`; gerçek sayfalardan küçültülmüş parçalar), varlık çözümü, başarısızlık → null.
- `RssParserTest`: 6ME ve karışık TEWS feed örneği (filtre), vpid çıkarımı, süre.
- `BbcAudioUrlTest`: vpid → HTTPS URL; http olmayan URL'nin reddi.

## 6. Faz D
- **Ajan 5:** sözleşme uyumu; kredi bir kez ve doğru güne mi yazılıyor; ağ ve disk thread'leri; cleartext; DownloadManager durumları.
- **Ajan 4:** öğrenme akışı ve metinler.
- **Cihazda (Ajan 1):** 6ME bölümünü akışla çalma, metni görme, 0.75× ile tamamlama ve kredi, indirip uçak modunda çalma, ⟲10.

---

## 7. Faz D sonrası düzeltme turu (Tur 4b)

Cihazda (Redmi, API 35) doğrulananlar:
- Sekmeler ve dizi kartları; feed'ler ve bölüm listesi.
- TEWS bölümü 0.75× ile sonuna kadar dinlendi. Günlük toplam 5:55 → 8:20 oldu (**+2:25, yavaşlatılmamış süre**). Tamamlanma sayfası çıktı.
- Metin varsayılan görünür.
- 6ME bölümü indirildi (6,5 MB). **Uçak modunda** hem çaldı hem metni göründü.

Cihazda bulunan yeni sorun:
- **R1:** Bölüm satırına dokunmak oynatıcıyı açıyor ama çalmayı başlatmıyor (radyo listesinden farklı davranış).

| # | Karar | Atanan |
|---|---|---|
| P1 | **KABUL.** Tamamlanma sayfası yalnız `STATE_COMPLETED`'de açılır; kredi eşikte erken verilebilir, kredi Snackbar'ı aynı kalır. "Tekrar dinle" / "Metinle tekrar dinle" önce `SEEK_TO_MS=0`, çalmıyorsa ardından TOGGLE gönderir. Servis: `handleSeek` içinde `sessionEvaluated` ise `newSession()`. | Backend + UI |
| P2 + P8 + Q3 | **KABUL.** İndirme başlarken wifiOnly bayrağı saklanır. `query()`, PENDING/WAITING_NETWORK durumunu bu bayrakla WAITING_WIFI'ye eşler. QUEUED/WAITING_WIFI satırına dokununca iptal yerine diyalog açılır: [Wi-Fi'yi bekle] [Şimdi indir] [İndirmeyi iptal et]. | Backend + UI |
| P3 | **KABUL.** Hazırlama sırasında yerel dosya yoksa akışa düşülür. | Backend |
| P4 | **KABUL.** `saveProgress`'te `max(millis, mevcut)`. | Backend |
| P6 | **KABUL.** `allowCrossProtocolRedirects(false)`. 6 istasyonun yönlendirmeleri curl ile kontrol edilir; https→http zinciri varsa raporlanır ve ayar değiştirilmez. | Backend |
| P7 | **KABUL.** Bölüm modunda bildirim gövdesi PlayerActivity'yi açar (geri tuşu MainActivity'ye döner). | Backend |
| Q1 | **KABUL.** Bölüm sonuna gelindi ama kapsam yetersizse `credit_not_enough` gösterilir: "Bölümün çoğu atlandı; süre eklenmedi. Baştan dinlersen +%1$s eklenir". Servis `STATE_COMPLETED`'de `notif_episode_pending` alt metnini göstermez. | UI + Backend |
| Q2 | **KABUL.** Kredi süresi her yerde (kart, oynatıcı, sayfa, bildirim) aynı biçimde gösterilir: `TimeFormatter.formatShort`, ör. "2 dk 25 sn". Hız her yerde `TimeFormatter.formatSpeed` ile ("0,75×"); `PlayerActivity`'deki kopya biçimlendiriciler kaldırılır. | UI + Backend |
| Q4 | **KABUL.** Yeni yüzeylerde (oynatıcı üst barı, mini oynatıcı, seçili sekme metni, "Şu an çalıyor") koyu accent token'ı `accent_strong` = #00806A (aydınlık); karanlık modda kontrastı ≥4,5:1 olacak şekilde seçilir. Ana kart U11'de ele alınacak. | UI |
| Q5–Q10 | **KABUL** (XS): mini oynatıcıda radyo hata metni; kaydırıcıya sabit etiket + `stateDescription`; ipucuna "Metni gizle" düğmesi; doğru hata/boş metinleri; podcast'te uyku toast'ı "Oynatma %1$d dakika sonra duracak"; "Kaldığın yer: %1$s"; `settings_title` = "Ayarlar"; "Sonraki bölüm" metinli bölüm seçer. | UI |
| R1 | **KABUL.** Bölüm satırına dokunmak oynatıcıyı açar ve çalmaya başlar; o bölüm zaten çalıyorsa yalnız oynatıcıyı açar. | UI |
| Q11, P5, P9 | **BACKLOG:** büyük yazı ölçeğinde metin alanı, süreç ölümünde kredi tekilliği, ana thread takılmasında kapsam kaybı. | — |
