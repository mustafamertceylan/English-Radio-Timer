# Bölüm listesi turu (v1.7.0) — kararlar

Tarih: 2026-12-09. Raporlar: `docs/liste-ekler/ajan4-kullanislilik.md` (L1–L9), `docs/liste-ekler/ajan5-denetim.md` (D1–D14).
Ön gösterim (canvas): https://claude.ai/artifact/TG7YqEySkiTEwegfDeFmUv

Ürün sahibinin istekleri:
1. Eski bölümlere kolay ulaşmak.
2. Dizinin dinlenme yüzdesi minik bir dairede.

## Ürün sahibi kararları
- PM taslağındaki iki seçenek de reddedildi: A (kesik feed için yalnız not) ve B (birikimli önbellek). Seçilen yol: **önce gösterebildiğimizi göster, daha fazlası varsa "Geçmiş bölümleri getir" teklif et.**
- Yeni özellikler için ekrana düğme eklenmez. Sıralama ve bütün filtreler (eski "Yalnız metinli"/"İndirilenler" chip'leri dahil) **sağ alttaki tek bir açılır menüde** toplanır.
- Podcast sekmesindeki dizi kartı halkası önerildiği gibi kabul edildi.

## Uygulanan
| Kimlik | Karar |
|---|---|
| K1 | Seçenek menüsü: sağ altta bir FAB (`listOptionsFab`; mini oynatıcının üstünde, alt boşluğu koddan) + `PopupMenu` (`menu/episode_list_options.xml`). Menüdeki gruplar: sıralama (En yeni önce / En eski önce; dizi başına kalıcı, `PreferenceHelper.isEpisodeSortOldest`), filtreler (Yalnız dinlenmemişler, Yalnız metinli, İndirilenler; yalnız oturumda, döndürmede korunur), "Geçmiş bölümleri getir (~N MB)". Seçimden sonra liste başa kayar. |
| K2 | Etkin görünüm göstergeleri: listenin üstünde "Görünüm: en eski önce · yalnız dinlenmemişler" notu ve FAB simgesinde nokta (`ic_tune_active`). Her ikisi de TalkBack'te okunur. |
| K3 | Dinlenme özeti satırı (`progressRow`): 48dp belirli halka + "%18" + "41 / 227 bölüm dinlendi". Hepsi dinlenmişse halka yeşil ve ✓. TalkBack: "227 bölümden 41 tanesi dinlendi, yüzde 18". |
| K4 | Saf `ShowProgress`: Dinlendi = `everCompleted`. Pay ve payda mevcut listedir (id tekil, filtrelerden bağımsız). Yüzde aşağı yuvarlanır (en az %1, en çok %99); tarihsiz bölümler her sırada sonda; `merge`. `ShowProgressTest` 10 test. |
| K5 | Podcast kartında 38dp halka (%0'da gizli). Arşiv getirilince `listVersion` artar ve ana ekran kartların paydasını yeniler. |
| K6 | Geçmiş bölümler: `HttpFetcher.Response.truncated`, feed önbelleğinde `trunc` bayrağı (v1.7.0 öncesi önbellekte send/sw kesik sayılır). `PodcastRepository.loadArchive`: tam feed (en çok 24 MB) indirilir ve `feeds/{id}.archive.json`'a yazılır. Her yüklemede feed ∪ arşiv birleştirilir (diskIO'da, yarışsız); süren isteğe katılım döndürmede de geçerli. Ölçülü ağda boyut onayı istenir. Menü maddesi yalnız feed kesik ve arşiv yokken görünür (pratikte SEND ve Short Wave). |
| K7 | D4: ekran açıkken bölüm `completed` olunca durumlar bir kez yenilenir. D6: "dinlenmemişler" açıkken yeni tamamlanan bölüm hemen düşmez, çalan bölüm gizlenmez. D10: `PREVENT_WHEN_EMPTY`. |

## Doğrulama (Redmi, debug + release 1.7.0)
- Kartlarda halkalar görünüyor (6ME %1, SEND %10).
- SEND: "23 / 227 · Son 227 bölüm gösteriliyor".
- Menü → Geçmiş bölümleri getir: Wi-Fi'de ~10 sn sürdü, "25 / 1689 · %1 · Tüm bölümler yüklendi". Listeden önce düşmüş 2 tamamlanmış bölüm de sayıldı.
- En eski önce + dinlenmemişler: ilk satır 17 Nisan 2020, not ve nokta görünüyor.
- Görünüm varsayılana döndürüldü.
- 286/286 test, lint 0 hata.
- Bulunan ve düzeltilen: eski önbellekte `trunc` olmadığı ve sunucu 304 döndüğü için menü maddesi çıkmıyordu.

## Gözlemler / BACKLOG
- SEND'in 2020 bölümlerinde feed'de metin yok ("Senkron metin" rozeti çıkmıyor). "Yalnız metinli" bu bölümleri gizler.
- Up First: NPR feed'i 500 bölümde kesiyor; daha eskisini getirecek bir kaynak yok, bu yüzden menü maddesi de çıkmıyor.
- `PopupMenu` işaret kutuları ile radyo düğmeleri tam hizalı değil (platform görünümü).
- Denenmeyenler: döndürmede arşiv indirmesine katılım, ölçülü ağ diyaloğu, TalkBack okunuşu, kesik feed arşivden sonra yeni bölüm alınca birleşme (birim düzeyinde `merge` ile güvenceye alındı).
- L7 hızlı kaydırıcı, L8 "sıradaki dinlenmemişe git" ve DiffUtil ertelendi.
