# Bölüm listesi: eski bölümlere erişim + dizi dinlenme yüzdesi — Ajan 5 (Denetçi) fizibilite/risk raporu

Tarih: 2026-12-09 · Kod sürümü: v1.6.0 (`tur3`, 5f247fa) · Kod değiştirilmedi.

## 0. Özet hüküm

- **Yüzde (istek 2): yapılabilir, düşük risk.** Veri hazır: `EpisodeState.everCompleted` (state.json) + feed listesi. Hem bölüm listesinde hem Podcast sekmesindeki dizi kartında ek ağ/disk maliyeti olmadan hesaplanır. Dikkat edilmesi gereken iki konu var. (a) Payda yalnız **feed'de şu an görünen** bölümler olabilir; iki dizide feed kesiliyor, üç dizide de yayıncı feed'i sınırlıyor. (b) Ekran açıkken yenileme yalnız kredi Snackbar'ına bağlı.
- **Eski bölümler (istek 1): sıralama değiştirici ve "Dinlenmemiş" filtresi kolay.** Ancak SEND ve Short Wave'de "en eski bölüm" aslında 1,5 MB kesme sınırının denk geldiği yer. Bu iki dizide bölümlerin **%87–80'i hiç görünmüyor** (aşağıda ölçüm). Sıralama tek başına bunu çözmez.

## 1. Ölçüm: gerçek feed'ler (curl, 2026-12-09, uygulama UA'sı, gzip)

Uygulamanın kesme kuralını uyguladım (`HttpFetcher.feedLimitFor`; send/sw 1,5 MB, diğerleri 4 MB) ve sınırın içinde kalan tamamlanmış `</item>` sayısını saydım. Sayılar RssParser filtrelerinden önceki öğe sayısıdır (TEWS/Work filtresi, https olmayan enclosure düşer; parse edilen sayı biraz daha az olabilir).

| Dizi | Feed boyutu | Feed'deki öğe | Uygulamanın gördüğü | En eski görünen | Feed'in en eskisi | Not |
|---|---|---|---|---|---|---|
| 6me | 0,88 MB | 352 | 352 | 26.04.2018 | aynı | tam |
| tews | 1,66 MB | 837 | 837 | 06.09.2010 | aynı | tam (en büyük liste) |
| work | 0,38 MB | 113 | 113 | 22.01.2024 | aynı | tam |
| **send** | **10,5 MB** | **1689** | **227** | **28.01.2026** | 17.04.2020 | **kesiliyor: %13'ü görünüyor** |
| easy | 0,68 MB | 242 | 242 | 04.07.2020 | aynı | tam (188'inde VTT/SRT) |
| quiet | 0,47 MB | 64 | 64 | 02.10.2025 | aynı | tam |
| dtbe | 0,63 MB | 155 | 155 | 10.03.2010 | aynı | tam (yalnız ~59'unda metin) |
| **sw** | **6,1 MB** | **1607** | **328** | **26.05.2025** | 06.10.2019 | **kesiliyor: %20'si görünüyor** |
| pm | 2,2 MB | 355 | 355 | 04.08.2023 | aynı | yayıncı tarafında sınırlı olabilir (NPR) |
| uf | 2,0 MB | **500** | 500 | 20.08.2025 | aynı | **NPR 500'de kesiyor**: günlük dizi, pencere her gün kayıyor |

Fixture'lar (`app/src/test/resources/podcast/*_feed.xml`) 3–7 öğelik kırpılmış örnekler, sayım için kullanılamaz. Öğe başına ortalama boyut fixture'larda send ≈4,9 KB, sw ≈4,7 KB; 1,5 MB / 4,8 KB ≈ 310. Bu tahmin ölçümle aynı mertebede.

## 2. Bulgular

### D1 — Payda "feed'de görünen bölüm", dizinin gerçek bölüm sayısı değil (Yüksek, ürün kararı)
- `HttpFetcher.java:23,25,48-51` (sınır), `RssParser.java:18,42` (yalnız tamamlanmış `<item>`), `PodcastRepository.java:131-141` (ağdan gelen liste önbelleği **tümüyle değiştirir**, birleştirme yok).
- SEND'de "100 bölümden 18" aslında "görünen 227 bölümden 18" olur (gerçekte 1689 bölüm var). UF ve SW'de pencere kaydığı için yeni bölüm gelince payda **artmaz**: bir bölüm girer, en eskisi düşer. Düşen bölüm tamamlanmışsa pay da azalır ve yüzde, kullanıcı hiçbir şey yapmadan **düşer**. Ürün sahibinin beklediği "100 → 101" davranışı yalnız kesilmeyen 7 dizide gerçekleşir.
- Kesme sınırı bayt cinsinden. Öğe boyutu değiştikçe görünen sayı da oynar (send 227 ± birkaç), yani payda kendiliğinden kıpırdayabilir.
- **Öneri:** Pay ve payda **mevcut listenin kesişimi** olsun (D2). Etiket dürüst olsun: halkanın yanına ya da TalkBack metnine "Listedeki 227 bölümün 18'i". Kesilen dizilerde (send/sw/uf) kısa bir not: "Son ~N bölüm gösteriliyor". Sınırı yükseltmek ya da birikimli önbelleğe geçmek ayrı karar (D3).

### D2 — Feed'den düşen tamamlanmış bölüm diziye atanamıyor (Orta)
- `PodcastStore.java:57-69`: `EpisodeRecord`'da `showId` yok, kayıt yalnız guid ile tutuluyor (`state.json` → `episodes{guid:{pos,dur,ever,…}}`). `PodcastStore.java:383-393` `snapshot` bütün dizilerin kayıtlarını tek haritada döndürür.
- Feed'den düşen bölümün kaydı silinmez, ama hangi diziye ait olduğu bilinemez. Bu yüzden payın dışında kalır. Payda da onu içermediği için tutarlı bir sonuç çıkar.
- **Öneri:** Kesişim kuralı: `done = |{e ∈ liste : states[e.id].everCompleted}|`, `total = |liste|` (id'ye göre tekilleştirilmiş). Geçmişi de saymak istenirse `EpisodeRecord`'a `show` alanı eklenir (JSON'da geriye uyumlu, `optString`; yazan yer `RadioService.java:2944` ve `saveEpisodeProgress`). Ancak bu durumda paydanın da "liste ∪ geçmiş" olması gerekir, aksi halde %100'ü aşar. Bu turda önermiyorum.

### D3 — Eski bölümlere erişimin asıl engeli kesme; sıralama tek başına yetmez (Yüksek, SEND/SW için)
- Eski→Yeni sıralamada SEND'in ilk satırı 28.01.2026 olur (gerçek ilk bölüm 2020). Kullanıcı bunu "en eski" sanar. UF'de en eski satır her gün değişir.
- Seçenekler:
  1. **Birikimli önbellek** (`PodcastRepository.fetchFeed`): yeni listeyi önbellektekiyle id'ye göre birleştirmek (üst sınır ör. 1500). Bir kez görülen bölüm kaybolmaz, yüzde de kararlı kalır (UF penceresi sorunu çözülür). Kurulumdan önceki geçmiş yine görünmez. Risk: yayıncının kaldırdığı bölüm listede kalır ve ölü URL oynatma hatası verir (çökme yok, `Episode.audioUri` null ⇒ hata). Birleştirilmiş öğelere "arşiv" işareti konabilir. Önbellek JSON'u büyür (send ~1,5k öğe ≈ 0,5–1 MB, diskIO'da okunur).
  2. **Sınırı yükseltmek:** 10,5 MB'ı tek `String` olarak okuyup regex ile işlemek ~21 MB char[] demek; düşük RAM'li cihazda OOM riski taşır ve 6 saatte bir mobil veri harcar. Akışlı ayrıştırma (`XmlPullParser`) gerekir. Bu turun kapsamı dışında.
  3. Hiçbir şey yapmayıp D1'deki "Son ~N bölüm" notuyla dürüst olmak (en ucuz yol).
- **Öneri:** Bu tur için 3. seçenek + sıralama. 1. seçenek ayrı bir Backend kalemi olarak değerlendirilmeli; yüzdenin kararlılığı açısından en iyi çözüm bu.

### D4 — Ekran açıkken "Tamamlandı ✓"/yüzde yalnız yeni kredide yenileniyor (Orta)
- `EpisodeListActivity.java:407-414`: `loadStates()` yalnız `PlaybackLabels.takeNewCredit` true dönünce çağrılıyor. Diğer çağrı yeri onResume (`:184`).
- `RadioService.java:2944-2960`: `everCompleted` kredi verilmese de `true` yapılıyor (`credit == 0`, yani süre bilinmiyor; ya da günlük 2 sınırı). Sınır durumunda bölüm zaten daha önce tamamlanmış olduğu için zarar yok. Ama süresi bilinmeyen bölüm ilk kez tamamlandığında (`creditFor` = 0) ✓ ve yüzde ekran yeniden açılana kadar güncellenmez.
- `consumeCredit` uygulama genelinde tek seferlik (`PlaybackStateStore.java:111-116`). Bölüm listesi ön plandayken onu yalnız bu ekran tüketir, şu an sorun yok. Yine de kredi gösterimini veri yenilemeye bağlamak kırılgan: başka bir ekran ileride `takeNewCredit` çağırırsa liste yenilenmez.
- Yarış yok: `evaluateCompletion` önce `commitState` (diskIO), sonra `handler.post(onCreditResult)` → yayın. `loadStates` aynı tek thread'li diskIO'da çalıştığı için güncel veriyi okur.
- **Öneri:** `onState` içinde, (a) `takeNewCredit`'ten bağımsız olarak `getLastCreditId()` değiştiğinde **veya** (b) mevcut bölüm `completed` durumuna geçtiğinde (önceki durum completed değilken; `PodcastPlayerController.java:684` aynı kalıbı kullanıyor) `loadStates()` çağrılsın. Saniyelik yayında çağrılmamalı (ViewUpdates ilkesi). Yüzde `loadStates` callback'inde yeniden hesaplanmalı; şu an callback yalnız `adapter.setStates` çağırıyor (`:227-232`), Activity durum haritasını tutmuyor.

### D5 — Dizi kartında yüzde ucuz, ama kartın feed verisi bayatlıyor (Orta)
- `MainActivity.java:712-733` Podcast sekmesi açılınca 10 dizinin feed'ini zaten yüklüyor (önbellek, eskiyse ağ) ve `episodesByShow`'a koyuyor. `:736-742` durumları yüklüyor. Yüzde `updateShowInfo` (`:744-784`) içinde O(N) bir döngüyle eklenebilir (toplam ~3,8k bölüm). Ek disk veya ağ işi gerekmiyor.
- `podcastLatestLoaded` (`:87, :713-714`) Activity ömrü boyunca bir kez `true` olur. Feed'ler onResume'da yeniden okunmaz, yalnız durumlar okunur (`:537`). Sonuç: kullanıcı bölüm listesinde "Yenile" yapıp yeni bölüm alsa da kartın paydası Main yeniden oluşturulana kadar eski kalır. Ayrıca Main açık kaldıkça 6 saatlik bayatlık kuralı da hiç tetiklenmez.
- İlk açılışta ya da çevrimdışıyken önbelleği olmayan dizide liste yok, o kartta halka gizlenmeli.
- **Öneri:** onResume'da (Podcast sekmesi görünürken) `loadEpisodes(id, false, …)` yeniden çağrılmalı. Önbellek tazeyse yalnız disk okunur (TEWS JSON'u en büyüğü, birkaç yüz KB). İsteğe bağlı olarak `PodcastRepository`'ye "dizi listesi değişti" sürüm sayacı eklenebilir. Not: `updateShowInfo`'daki Yeni→Eski sıralama ("Son bölüm", "Yeni" rozeti, "Devam et") kullanıcının sıralama tercihinden **bağımsız** kalmalı.

### D6 — Filtreler ve yüzde (Düşük, karar)
- `EpisodeListActivity.java:280-293` filtreli listeyi adapter'a verir. Varsayılan "Yalnız metinli" EASY ve WORK'te açık (`:133`).
- Yüzde **tüm listeden** (`episodes`) hesaplanmalı, `filtered`'dan değil. Aksi halde chip'e her dokunuşta değişir ve dizi kartıyla çelişir. Metinli alt kümeye ilgi varsa ikincil satır kullanılabilir: "Metinli: 12/188".
- "Dinlenmemiş" filtresi = `!everCompleted` (yarım kalanlar dahil). Bu filtre açıkken D4'teki yenileme bölümü listeden **anında düşürür**; çalan satır kaybolur ve TalkBack odağı kayar. **Öneri:** Bu oturumda tamamlanan id'ler bir sonraki filtre değişikliğine ya da onResume'a kadar listede tutulsun, ya da durum değişiminde filtre yeniden uygulanmasın. Şu an `applyFilter` durum değişiminde zaten çağrılmıyor; yeni filtre bunu gerektirecek.
- "İndirilenler" ile birlikte boş liste mesajı mevcut (`episodes_empty_filtered`), yeterli.

### D7 — Episode id kararlılığı (Düşük)
- `RssParser.java:150-151` (BBC: guid, yoksa `vpid:`) ve `:187-188` (genel: guid, yoksa `url:`+audio).
- Ölçüm: 10 feed'in hepsinde guid var ve kalıcı biçimde (BBC `urn:bbc:podcast:p0…`, Spreaker `https://api.spreaker.com/episode/N`, Buzzsprout `Buzzsprout-N`, NPR/anchor UUID). BBC feed'lerinde yinelenen guid yok. `url:` yedeği, izleme parametreli dinamik enclosure'larda kararsız olurdu, ama bugün hiçbir dizide devreye girmiyor.
- Risk: Yayıncı platform değiştirirse (ör. SEND Spreaker'dan taşınırsa) guid'ler değişir; `everCompleted` sessizce yetim kalır ve yüzde %0'a düşer. Bu sırada kredi geçmişine (Room) dokunulmaz.
- **Öneri:** Şimdilik kabul. Yüzde hesabında id'ler `Set` ile tekilleştirilmeli; feed içi yinelenen guid paydayı şişirmesin.

### D8 — Sıralama: tarihsiz bölümler ve kararlılık (Düşük)
- `EpisodeListActivity.java:209` Yeni→Eski sıralıyor. `parsePubDate` başarısız olursa `pub=0` döner: Eski→Yeni'de bu bölümler **en üste** çıkar.
- **Öneri:** `pub<=0` olan bölümler her iki sırada da sona konsun. Eşit tarihte feed sırası korunsun (`Collections.sort` kararlıdır; ters sırada karşılaştırıcıyı tersine çevirmek de eşitleri bozmaz). Sıralama `load` içinde değil `applyFilter`'da (ya da iki hazır listeden seçerek) yapılmalı. Sıralama değişince `scrollToPosition(0)` çağrılmalı.

### D9 — Tercihin saklanması ve döndürmede kaydırma konumu (Orta)
- Sıralama tercihi `PreferenceHelper`'a girmeli. Dizi başına anahtar (`episode_sort_<showId>`) mı yoksa genel bir tercih mi, ürün kararı; Ajan 5'in önerisi genel tercih. "Dinlenmemiş" chip'i oturumluk kalabilir; mevcut chip'ler de böyle (Chip durumu kendini geri yükler, `:131-135`).
- Döndürmede: liste async geliyor (`load` → diskIO callback). `RecyclerView` varsayılan `StateRestorationPolicy.ALLOW` ile kaydırma konumunu ilk (boş) yerleşimde tüketir. Bu yüzden 837 öğeli TEWS'te ortadayken döndürünce büyük olasılıkla başa dönülüyor (bugün de geçerli; sıralama ve uzun listeyle görünür hale gelecek).
- **Öneri:** `adapter.setStateRestorationPolicy(PREVENT_WHEN_EMPTY)` kullanılmalı (RecyclerView ≥1.2; projedeki sürüm uygun olmalı, Arayüz kontrol etsin). Önbellek callback'inden sonra gelen ağ callback'i listeyi yeniden kurar; Yeni→Eski'de üste yeni bölüm eklenirse görünüm 1 satır kayar. DiffUtil ile bu durum anchor korunarak çözülür (D10).

### D10 — `notifyDataSetChanged` ve saniyelik indirme yoklaması (Düşük→Orta, uzun listede)
- `EpisodeAdapter.java:57-82`: `setItems`, `setStates`, `setDownloads`, `setCurrentEpisode` ve `setOffline` hepsi tüm listeyi geçersiz kılıyor. İndirme sürerken `EpisodeListActivity.java:271` saniyede bir `setDownloads` → `notifyDataSetChanged` çağırıyor. 800 satırda bile yalnız görünür satırlar bağlanır, performans kabul edilebilir. Ancak TalkBack odağı her saniye sıfırlanabilir (bilinen lint uyarısı `NotifyDataSetChanged`, Backlog #7).
- **Öneri:** `setItems` için `DiffUtil` (`ListAdapter`/`AsyncListDiffer`, id = guid; bağımlılık eklemeden RecyclerView içinde). `setStates`/`setDownloads` için değişen id'lere `notifyItemChanged(pos, PAYLOAD)` kullanılmalı. Yüzde halkası saniyelik akıştan **hiç** beslenmemeli; yalnız liste ya da durum değişince yazılmalı. `setHasStableIds` kullanılırsa yinelenen guid çökme değil görsel bozulma yaratır, bu yüzden tekilleştirme (D7) önce gelmeli.

### D11 — Hızlı kaydırma (Düşük, tasarım)
- `activity_episode_list.xml:95-103`: RecyclerView'da `fastScrollEnabled` yok. Yerleşik `app:fastScrollEnabled` 4 drawable ister (StateListDrawable thumb + track ×2), bağımlılık gerekmez.
- Riskler: FastScroller dolguyu yok sayar ve RecyclerView'un tam yüksekliğini kullanır. Altta mini oynatıcı peek'i listeye biniyor (`updateListBottomPadding`, `:435-442`), bu yüzden tutamacın alt kısmı oynatıcının altında kalır. Tutamaç TalkBack'e erişilebilir değil. 64 öğelik dizide gereksiz.
- **Öneri:** Önce sıralama değiştiriciyle başlanmalı (en eskiye tek dokunuşla ulaşılır). Hızlı kaydırma gerekiyorsa yalnız 150'den uzun listelerde açılmalı ve alt boşluk hesabı ayrıca doğrulanmalı. Alternatif olarak yıl başlıkları ya da "Yıla git" menüsü, TalkBack ile de çalışır.

### D12 — "Son bölüm"/"Devam et" kısayolları ve çalan bölüm (Düşük)
- Kartlardaki kısayollar (`PodcastShowAdapter` → `onOpenEpisode`) listeyi açmadan doğrudan çalar, sıralamadan etkilenmez.
- Bölüm listesinde Eski→Yeni seçiliyken çalan ya da "kaldığın yer" bölümü yüzlerce satır aşağıda kalabilir. **Öneri (isteğe bağlı):** Listeye ilk girişte (kayıtlı kaydırma konumu yoksa) çalan bölüme kaydırılsın, ya da araç çubuğuna "Çalan bölüme git" eklensin.

### D13 — Yüzde etiketi ve yuvarlama (Düşük)
- TEWS'te 1/837 = %0,12, düz yuvarlamayla "%0" görünür. 836/837 = %99,9 de "%100" görünür.
- **Öneri:** `floor`, ama `done>0` ise en az %1; %100 yalnız `done==total`. `total==0` (ya da liste yüklenmemişse) halka gizli. `done==0` iken halkayı gizlemek ya da soluk göstermek ürün kararı; kartta gürültüyü azaltmak için gizlemeyi öneririm.
- TalkBack: Halkanın metni okunmasın; içerik açıklaması "837 bölümden 18'i dinlendi, yüzde 2" olsun (çoğul için plurals). "%" sembolüne ve `PlaybackLabels.spoken`'a güvenilmemeli. Kartta ayrı odak gerekmez, kart açıklamasına eklenmeli. Durum yenilenince `liveRegion` kullanılmamalı.
- Renk: Halka `?attr/colorPrimary` + iz `?attr/colorSurfaceVariant` olmalı. İçindeki küçük metin 22 tema için `ColorContrastTest` kapsamına alınmalı.

### D14 — Saf yardımcı ve birim testleri (öneri)
Yeni `ShowProgress` (saf, Android'siz; `EpisodeProgressMath`'e eklemek yerine ayrı sınıf, çünkü o sınıf tek bölümün kapsam/kredi mantığını taşıyor):
- `static Result compute(List<Episode> list, Map<String, EpisodeState> states)` → `done`, `total` (id tekil), `percent` (D13 kuralı), isteğe bağlı `transcriptDone/transcriptTotal`.
- `static int percentFloor(int done, int total)`.
- `static List<Episode> sort(List<Episode> in, boolean oldestFirst)` (pub≤0 sonda, kararlı).
- `static boolean isUnplayed(EpisodeState st)` (= `st == null || !st.everCompleted`).

Testler (`ShowProgressTest`):
- boş liste → total 0, halka gizli
- yinelenen guid tek sayılır
- listede olmayan tamamlanmış kayıt sayılmaz
- 1/837 → 1; 836/837 → 99; 837/837 → 100
- `everCompleted=false` + konum>0 dinlenmemiş sayılır
- Eski→Yeni ve Yeni→Eski'de pub=0 sonda, eşit tarihte feed sırası korunur
- yeni bölüm eklenince payda artar (birikimli önbellek seçilirse birleştirme testi: kayıp yok, sınır, en yeni sürüm kazanır)

`PreferenceHelper` sıralama tercihi için `PreferenceThemeTest`/`PreferenceLastMediaTest` kalıbıyla küçük bir test yazılabilir.

## 3. Uygulama sırası önerisi (risk sırasıyla)
1. `ShowProgress` + testler (Backend).
2. Bölüm listesi: halka (tüm listeden), sıralama (tercihli), "Dinlenmemiş" chip'i, `PREVENT_WHEN_EMPTY`, D4 yenileme tetikleyicisi (UI).
3. Dizi kartı yüzdesi + D5 onResume feed yeniden okuma (UI).
4. Kesilen dizilerde "Son ~N bölüm" notu (UI, strings).
5. Ayrı kalem/karar: birikimli feed önbelleği (Backend, D3-1); DiffUtil'e geçiş (D10).

## 4. Cihazda doğrulanacaklar
- Bölüm tamamlanırken liste açık: ✓ ve halka anında güncelleniyor mu (krediyle ve süresi bilinmeyen bölümde).
- Eski→Yeni + döndürme (TEWS ortası), font 1.3'te halka/etiket, TalkBack okunuşu, "Dinlenmemiş" açıkken tamamlanma.
- Ağ yenilemesinde yeni bölüm: payda artışı (6me/quiet) ve SEND/UF'de sabit payda.
- Main'e dönüşte kart yüzdesinin güncellenmesi (D5).
