# Bölüm listesi: sıralama ve dizi ilerlemesi — Kullanışlılık önerileri (Ajan 4)

Tarih: 2026-12-09 · Taban: v1.6.0 (`tur3`) · Kod değiştirilmedi.

## 0. Mevcut durumun özeti (okunan kod)

- `EpisodeListActivity.load()`: feed listesi `pubDateMillis` azalan sıralanıp `episodes`'a konuyor; `applyFilter()` iki chip'e ("Yalnız metinli", "İndirilenler") göre süzüyor. Sıralama değiştirilemiyor, kaydırma konumu için kısayol yok.
- `loadStates()` yalnız `adapter.setStates(...)` çağırıyor; durumlara bağlı bir filtre ya da özet yok. `onResume`'da ve kredi Snackbar'ında yeniden yükleniyor.
- `EpisodeAdapter`: `st.everCompleted` ise "Tamamlandı ✓", yarım bölümde (`pos > 0 && pos < dur − 30 sn`) kaldığın yer çubuğu.
- `everCompleted` yalnız `RadioService.evaluateCompletion` içinde, `EpisodeProgressMath.isComplete` (kapsam ≥%90 + bitiş) sağlanınca `true` oluyor. Günde 2 sınırına takılan (kredisiz) tamamlanma da `true` yapıyor. Atlayarak sona gelinen bölüm tamamlanmış sayılmıyor. Bu yüzden "dinlendi" tanımı için güvenilir bir alan.
- `state.json` kayıtları (`PodcastStore.EpisodeRecord`) **guid ile tutuluyor, dizi kimliği yok**. Bir dizinin sayımı ancak feed'deki bölümlerle kesişimle yapılabiliyor.
- Feed sınırı: `HttpFetcher.feedLimitFor` send/sw için 1,5 MB, diğerleri için 4 MB. Payda "feed'de görünen bölümler" olur. Feed penceresinden düşen eski bir tamamlanmış bölüm sayımdan da düşer.
- Podcast sekmesi: `MainActivity.updateShowInfo()` her dizi için `episodesByShow` (sıralı feed) ve `podcastStates`'i zaten elinde tutuyor ve `PodcastShowAdapter.ShowInfo(latest, resume, isNew)` kuruyor. Kart başına ilerleme hesabı için ek yükleme gerekmiyor.

---

## L1 — Sıralama değiştirici: chip satırının başında tek "sıralama" chip'i
**Öncelik: Yüksek** (şikâyet 1'in doğrudan çözümü)

**Gerekçe:** Öğrenme dizilerinde (6 Minute English, TEWS, Quiet English, DTBE) kullanıcı genellikle eskiden yeniye sırayla gidiyor. Haber dizilerinde (SEND, Up First) ise en yeni bölüm önemli. Tek bir varsayılan iki kullanımı birden karşılamıyor.

**Seçenekler:**
- *Toolbar menüsü (⋮ → Sırala):* keşfedilmesi zor, iki dokunuş ister, mevcut durum görünmez. **Reddedildi.**
- *Segmented button (Yeni | Eski):* durumu iyi gösterir ama dar ekranda ve font 1.3'te chip satırıyla yan yana sığmaz, ayrı bir satır ister. Liste alanını daraltır. **Reddedildi.**
- *Chip satırında tek chip (önerilen):* filtrelerle aynı yerde ve aynı görsel dilde durur, durum metinde yazar, tek dokunuşla değişir, yeni satır gerektirmez.

**Önerilen davranış:**
- `filterGroup`'un ilk çocuğu yeni bir chip (`chipSort`): işaretlenemez (checkable=false), başında ↕ simgesi (yeni `ic_swap_vert` vektörü). Metin "En yeni önce" ya da "En eski önce". Dokununca iki durum arasında geçer.
- Stil: mevcut `Widget.RadioTimer.Chip.Filter` işaretli görünümü yanlış ("filtre açık" gibi) algılanır. `Widget.Material3.Chip.Assist` tabanlı yeni bir `Widget.RadioTimer.Chip.Action` stili önerilir (`res/values/styles.xml`).
- Sıralama değişince `recyclerView.scrollToPosition(0)` çağrılır: kullanıcı yeni sıranın başını görür.
- **Kalıcılık dizi başına:** `PreferenceHelper.getEpisodeSort(showId)` / `setEpisodeSort(showId, boolean oldestFirst)`, anahtar `episode_sort_<showId>`. Global tercih, haber dizisinde de eskiden başlamaya zorlardı. Varsayılan bütün dizilerde "En yeni önce" (bugünkü davranış). İstenirse sonra öğrenme dizileri için `PodcastShow`'a varsayılan alanı eklenebilir. Şimdilik gerek yok.
- Eşitlik ve `pubDateMillis == 0`: tarihsiz bölümler iki yönde de sonda kalır. Sıralama kararlı olmalı (aynı tarihte feed sırası korunur).
- `episodes` her zaman yeni→eski tutulsun. Ters çevirme `applyFilter()` sonunda yapılsın: `latest`/indirme mantığı listenin sırasına bağlı kalmaz.
- Erişilebilirlik: `contentDescription` = "Sıralama: en yeniden eskiye", `stateDescription` yok. Dokununca TalkBack yeni metni okur (chip metni değiştiği için yeterli; gerekirse `announceForAccessibility`).

**Dosyalar:** `EpisodeListActivity` (load/applyFilter, chip bağlama), `activity_episode_list.xml`, `res/drawable/ic_swap_vert.xml` (yeni), `values/styles.xml`, `values/strings.xml` (`episode_sort_newest`, `episode_sort_oldest`, `cd_episode_sort`), `PreferenceHelper` (+ `PreferenceThemeTest` benzeri küçük test isteğe bağlı).

---

## L2 — "Dinlenmemiş" filtre chip'i
**Öncelik: Yüksek** (L1 ile birlikte "sıradaki bölümü bulma" sorununu kökten çözer)

**Gerekçe:** 100 bölümün 18'ini dinlemiş kullanıcı, "En eski önce" + "Dinlenmemiş" ile listenin **ilk satırında** sıradaki bölümü görür. Ayrı bir "atla" kısayoluna gerek kalmaz.

**Önerilen davranış:**
- Üçüncü Filter chip: "Dinlenmemiş" (`chipUnlistened`). `everCompleted == true` olan bölümleri gizler. Yarım dinlenenler görünür kalır (kaldığın yer çubuğuyla).
- Şu an `loadStates()` yalnız adapter'a durum veriyor. `EpisodeListActivity` durumları alan olarak tutmalı (`states`) ve bu chip açıkken callback'te `applyFilter()` çağırmalı.
- **Çalan bölüm gizlenmez:** bölüm bitip kredi Snackbar'ı `loadStates()`'i tetiklediğinde satır, sayfa açıkken listeden kaybolmasın. `currentEpisodeId` her zaman listede kalsın.
- Boş sonuç: bütün bölümler dinlenmişse genel "Bu filtreye uyan bölüm yok" yerine "Bu dizide listedeki bütün bölümleri dinledin" (`episodes_all_listened`) yazsın.
- Kalıcılık: oturum içi (diğer chip'ler gibi; döndürmede Chip kendini geri yükler). Kalıcı yapmak "bölümler nereye gitti?" şaşkınlığı yaratır.

**Dosyalar:** `EpisodeListActivity`, `activity_episode_list.xml`, `strings.xml`.

---

## L3 — Bölüm listesinde dizi ilerleme özeti (halka + metin)
**Öncelik: Yüksek** (şikâyet 2)

**Yer:** `showInfo` metninin hemen altında, chip satırının üstünde yeni bir yatay satır (`showProgressRow`). Toolbar'a koymak başlık alanını daraltır, chip satırında ise yanlışlıkla filtre gibi algılanır.

**Görsel:**
- Solda `FrameLayout` 40dp içinde belirli (determinate) `CircularProgressIndicator`: `indicatorSize=40dp`, `trackThickness=4dp`, `indicatorColor=?attr/colorPrimary`, `trackColor=?attr/colorSurfaceContainerHighest`. İndirme halkasıyla aynı dil. Ortada `TextView` "%18": 11sp, kalın, `?attr/colorOnSurface`, `includeFontPadding=false`. Halka ve iç metin `importantForAccessibility="no"`.
- Sağında iki satır: "18 / 100 bölüm dinlendi" (14sp, `colorOnSurface`) ve ikincil "82 bölüm kaldı" (12sp, `colorOnSurfaceVariant`).
- **Metin biçimi: ikisi birden.** Halkada "%18" (kısa, görsel), yanında "18 / 100" (somut sayı; kullanıcı "100 bölüm var, 18'ini dinledim" diye düşünüyor). Türkçe yazımla yüzde işareti başta: `<string name="percent_short">%%%1$d</string>`.
- Okunaklılık: 40dp halkanın iç çapı ~32dp. Font 1.3'te 11sp ≈ 14dp yükseklik, "%18" genişliği ~22dp, sığar. "%100" sığmaz, bu yüzden %100'de simge kullanılır (aşağıda).

**Durumlar:**
- **%0** (hiç tamamlanmış yok): halka boş, içinde "%0", metin "Henüz tamamlanan bölüm yok · 100 bölüm". Satır gizlenmez: dizinin büyüklüğünü göstermek de yararlı.
- **Yuvarlama:** aşağı yuvarlanır. En az 1 bölüm varsa en az %1 gösterilir, hepsi bitmemişse en çok %99 (99,6 → "%100" görünüp 1 bölüm kalmasın).
- **%100:** halka dolu, içinde ✓ simgesi (`ic_check`, 20dp, `colorPrimary`), metin "Bütün bölümleri dinledin · 100 / 100". Yeni bölüm gelince kendiliğinden %99'a düşer. Bu doğru davranış.
- Feed yüklenmemişken (yükleniyor/hata, `episodes` boş) satır GONE.

**Güncelleme:** `updateProgressSummary()` hem `load()` callback'inde (feed değişti, yeni bölüm geldi) hem `loadStates()` callback'inde (bölüm tamamlandı, onResume, kredi Snackbar'ı) çağrılır. İkisinden biri henüz gelmediyse hesaplanmaz. Saf hesap L5'teki yardımcıdan gelir.

**Erişilebilirlik:** Satır tek odak birimi (`focusable=true`, `importantForAccessibility=yes`). `contentDescription`, iyelik ekiyle uğraşmamak için (18'i/20'si/100'ü) eksiz kalıpla yazılır: **"Dinlenen bölüm: 18, toplam 100. Yüzde 18."** (`cd_show_progress`: `Dinlenen bölüm: %1$d, toplam %2$d. Yüzde %3$d.`). %100'de "Bütün bölümler dinlendi, toplam 100.", %0'da "Henüz tamamlanan bölüm yok, toplam 100 bölüm." "%" ve "/" işaretleri TalkBack'e verilmez (`PlaybackLabels.spoken` gerekmez, metin zaten düz).

**Dosyalar:** `activity_episode_list.xml`, `EpisodeListActivity`, `strings.xml`, `res/drawable/ic_check.xml` (yoksa).

---

## L4 — Podcast sekmesindeki dizi kartında minik halka
**Öncelik: Orta** (ürün sahibinin "minik yuvarlak" fikri en çok burada işe yarar: 10 diziyi bir bakışta karşılaştırmak)

**Önerilen davranış:**
- `item_podcast_show.xml`'de `showHeader`'ın chevron'undan önce 36dp `FrameLayout`: halka (`indicatorSize=36dp`, `trackThickness=3dp`) + ortada "%18" (10sp kalın). Font 1.3'te 10sp ≈ 13dp, "%18" ~20dp: iç çap ~30dp'ye sığar. "%5" ve "%18" rahat sığar. %100'de ✓ simgesi (16dp).
- **%0'da kartta gizlenir** (GONE): hiç başlanmamış 10 dizide 10 boş halka gürültü yaratır, "Yeni" rozetiyle de yarışır. Listede (L3) ise %0 gösterilir.
- Feed henüz yüklenmemişse gizli.
- Hesap: `MainActivity.updateShowInfo()` içinde, elde zaten var olan `sorted` + `podcastStates` ile. `ShowInfo`'ya `completedCount`, `totalCount` alanları eklenir. Durumlar gelince (`loadPodcastStates`) zaten bütün diziler yeniden hesaplanıyor. Ek yükleme ya da ağ isteği yok.
- Erişilebilirlik: `h.header`'ın mevcut açıklamasına ", dinlenen bölüm 18, toplam 100" eklenir. Halka `importantForAccessibility="no"`.

**Dosyalar:** `item_podcast_show.xml`, `PodcastShowAdapter` (ShowInfo + bind), `MainActivity.updateShowInfo`, `strings.xml`.

---

## L5 — "Dinlendi" tanımı ve payda (karar maddesi)
**Öncelik: Yüksek** (L3/L4'ün doğruluğu buna bağlı)

**Öneri:**
- **Pay = feed'deki bölümlerden `everCompleted == true` olanlar.** Kısmen dinlenen sayılmaz. Gerekçe: uygulamanın kredi kuralıyla tutarlı (kapsam ≥%90). "Dinlendi" yazıp yarım bölümü saymak, "Tamamlandı ✓" rozetiyle çelişir. Kredisiz (günlük 2 sınırına takılan) tamamlanma da sayılır, bölüm gerçekten dinlenmiştir.
- Yarım bölümler isteğe bağlı olarak ikincil satırda gösterilebilir: "82 bölüm kaldı · 3'ü yarım". Bu düşük öncelikli, minimum pakette yok.
- **Payda = feed'deki bütün bölümler, chip filtrelerinden bağımsız.** Filtre açıp kapatınca yüzdenin zıplaması kafa karıştırır. "Yalnız metinli" filtresi Easy English ve For Work'te varsayılan açık. Orada metinsiz bölümler de paydada olduğu için yüzde düşük görünür, ama bölümler çalınabilir olduğu için dürüst olan budur.
- Saf yardımcı (Backend, test edilebilir): `EpisodeProgressMath.listenedSummary(List<Episode> feed, Map<String, EpisodeState> states)` → `{completed, total, partial}` ve `displayPercent(completed, total)` (aşağı yuvarlama, 1..99 sıkıştırma, 0 ve 100 uç durumları). Birim testi: 0/0, 0/100, 1/300 → %1, 299/300 → %99, 100/100 → %100, feed dışı guid'in sayılmaması.
- Feed sınırı uyarısı: send/sw feed'i 1,5 MB'ta kesildiğinden "toplam" dizinin gerçek bölüm sayısı değil, **listede görünen** bölüm sayısıdır. Kullanıcı zaten yalnız bunları görüp dinleyebildiği için metin tutarlı ("18 / 100" = listedeki 100). Metinde "dizinin tamamı" gibi bir iddia kullanılmasın.

**Dosyalar:** `EpisodeProgressMath`, `EpisodeProgressMathTest`.

---

## L6 — Feed penceresinden düşen tamamlanmış bölümler
**Öncelik: Düşük–Orta** (sonraki tur olabilir; şema değişmez, yalnız JSON alanı)

**Sorun:** Feed sınırlı pencere olduğundan (send/sw 1,5 MB, NPR feed'leri de sınırlı) eski bir tamamlanmış bölüm feed'den düşünce pay 18 → 17 olur. Kullanıcı açısından "dinlediğim bölüm silindi" hissi verir.

**Öneri:** `EpisodeRecord`'a isteğe bağlı `show` alanı eklensin. `RadioService` kaydı oluştururken ya da tamamlanmada `currentShowId`'yi yazar (eski kayıtlarda boş, geriye uyumlu). Özet hesabında feed dışında kalan ama `show == showId && everCompleted` olan kayıtlar **hem paya hem paydaya** eklenir. Böylece dinlenen sayısı hiç azalmaz, yüzde ise yalnız yeni bölüm gelince düşer. Eski (alansız) kayıtlar için iyileştirme yok, kabul edilebilir.

**Dosyalar:** `PodcastStore` (oku/yaz), `RadioService` (tamamlanma görevi), `EpisodeState`/`snapshot` (show alanı), L5 yardımcısı.

---

## L7 — Hızlı kaydırma
**Öncelik: Orta–Düşük**

**Gerekçe:** L1 ve L2 sonrası uzun kaydırma ihtiyacı büyük ölçüde kalkıyor. Yine de 100+ bölümde ortalara (ör. "geçen yılın bölümleri") gitmek için yararlı.

**Önerilen davranış:**
- RecyclerView'ın yerleşik hızlı kaydırıcısı: `app:fastScrollEnabled="true"` + `fastScrollVerticalThumbDrawable/TrackDrawable`, `fastScrollHorizontalThumbDrawable/TrackDrawable` (StateListDrawable, yeni 4 drawable, palet renkleriyle `?attr/colorPrimary`/`colorSurfaceContainerHighest`). Ek bağımlılık yok. Kaydırıcı yalnız liste ekrandan uzunsa görünür.
- Dikkat: başparmak 48dp dokunma alanı için thumb drawable en az 8dp genişlik, 48dp yükseklik olmalı. Alt dolgu sayfa peek'i kadar olduğundan (`updateListBottomPadding`) kaydırıcı mini oynatıcının altına inmez, çünkü `clipToPadding=false` olsa da FastScroller padding'i hesaba katmaz. **Cihazda kontrol edilmeli.** Sorun çıkarsa L7 ertelenir.
- "Başa dön" FAB'ı **önerilmez:** alttaki sürüklenebilir oynatıcı sayfası ve Snackbar anchor'ıyla çakışır, sıralama değişince otomatik başa dönüldüğü için gereği az.

**Dosyalar:** `activity_episode_list.xml`, `res/drawable/fastscroll_*.xml` (yeni).

---

## L8 — "Sıradaki dinlenmemiş" kısayolu
**Öncelik: Düşük** (L1 ve L2 aynı işi daha şeffaf görüyor)

İlerleme satırına (L3) dokununca listede, mevcut sıralamaya göre ilk `everCompleted == false` bölüme `LinearLayoutManager.scrollToPositionWithOffset(i, 0)` ile kaydırılabilir. Satır kısa süre vurgulanır, çalma başlatılmaz. Satıra davranış eklenirse `ACTION_CLICK` etiketi "Sıradaki dinlenmemiş bölüme git" olmalı. Minimum pakette yok. L2 kullanılmıyorsa değerlendirilebilir.

---

## L9 — Küçük tutarlılık notları
**Öncelik: Düşük**

- `MainActivity.updateShowInfo`'daki "Devam et" adayı seçimi sıralamadan bağımsız kalmalı. L1 yalnız `EpisodeListActivity`'nin görünüm sırasını değiştirsin, `episodesByShow` yeni→eski kalsın.
- L2 + "İndirilenler" birlikte açıkken boş sonuçta mesaj genel filtre mesajı olarak kalsın. "Hepsini dinledin" mesajı yalnız tek başına "Dinlenmemiş" filtresinde ve gerçekten bütün bölümler tamamlanmışken çıksın.
- `notifyDataSetChanged` lint uyarısı (backlog 7) sıralama değişiminde de geçerli. Şimdilik kabul, `DiffUtil` sonraki tura.

---

## Önerilen minimum paket

| Kimlik | Ne | Sahip |
|---|---|---|
| **L1** | Chip satırında dizi başına kalıcı "En yeni önce / En eski önce" sıralama chip'i, değişince başa kaydırma | UI (+ `PreferenceHelper` Backend) |
| **L2** | "Dinlenmemiş" filtre chip'i (çalan bölüm gizlenmez, "hepsini dinledin" boş durumu) | UI |
| **L3** | Bölüm listesinde 40dp halka "%18" + "18 / 100 bölüm dinlendi · 82 bölüm kaldı", %0/%100 durumları, eksiz TalkBack metni | UI |
| **L4** | Podcast sekmesi kartında 36dp minik halka (%0'da gizli), `ShowInfo`'ya sayılar | UI |
| **L5** | Tanım: pay = feed ∩ `everCompleted`, payda = filtresiz feed. Saf `listenedSummary`/`displayPercent` + birim testi | Backend |

Sonraki tura: L6 (feed'den düşen tamamlanmışların korunması, `state.json`'a `show` alanı), L7 (hızlı kaydırıcı, cihazda sayfa çakışması kontrolüyle), L8, yarım bölüm sayısı.

Doğrulama önerisi (cihaz): 6ME'de "En eski önce" seçip ekrandan çıkıp dönünce tercihin korunması; SEND'de varsayılanın değişmemesi; bir bölümü tamamlayınca listede ve Podcast sekmesinde yüzdenin artması (onResume); "Dinlenmemiş" açıkken çalan bölümün bitince satırının sayfa açıkken kaybolmaması; font 1.3'te "%18" ve %100 ✓; TalkBack ile ilerleme satırının okunuşu; yenilemede yeni bölüm gelince paydanın artması.
