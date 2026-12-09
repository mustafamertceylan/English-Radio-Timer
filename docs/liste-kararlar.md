# Bölüm listesi turu — PM kararları (taslak, ürün sahibi onayı bekliyor)

Tarih: 2026-12-09. Kaynak raporlar: `docs/liste-ekler/ajan4-kullanislilik.md` (L1–L9), `docs/liste-ekler/ajan5-denetim.md` (D1–D14).
Ürün sahibi istekleri: (1) eski bölümlere kolay ulaşmak, (2) dizinin dinlenme yüzdesi minik dairede.

## Önerilen paket (hedef v1.7.0, versionCode 9)
| Kimlik | Karar | Sahip |
|---|---|---|
| K1 (L1, D9) | Chip satırının başında sıralama chip'i "En yeni önce ⇅ / En eski önce"; dizi başına kalıcı (`PreferenceHelper`, `episode_sort_<showId>`), varsayılan en yeni; değişince liste başa. Tarihsiz (pub=0) bölümler her iki sırada sonda (D8). | UI + Backend |
| K2 (L2, D6) | "Dinlenmemiş" filtre chip'i; çalan/ekran açıkken tamamlanan bölüm anında düşmez (sonraki filtre uygulamasında). Hepsi dinlendiyse ayrı boş durum metni. | UI |
| K3 (L3, D13) | `showInfo` altında 40dp belirli halka + ortada "%18", yanında "18 / 100 bölüm dinlendi". Yüzde floor; dinlenen ≥1 ise en az %1, %100 yalnız hepsi; %100'de ✓. TalkBack: "100 bölümden 18'i dinlendi, yüzde 18". | UI |
| K4 (L5, D1, D2, D7) | Dinlendi = `everCompleted`. Pay ve payda = mevcut feed listesi (id tekilleştirilmiş), filtrelerden bağımsız. Kesilen feed'lerde (send, sw, uf) halka satırında "Son N bölüm" notu. | Backend |
| K5 (L4, D5) | Podcast sekmesi dizi kartında 36dp minik halka (%0'da gizli); Main'de feed/durum yenilendiğinde güncellenir. | UI |
| K6 (D4) | Ekran açıkken bölüm `completed` olunca veya `lastCreditId` değişince `loadStates` (✓ ve yüzde canlı). | UI |
| K7 (D14) | Saf `ShowProgress` (compute, percentFloor, sort, isUnplayed) + `ShowProgressTest`. | Backend |
| K8 (D10, D11) | Döndürmede kaydırma konumu (`PREVENT_WHEN_EMPTY`), DiffUtil. | UI |

## Ertelenen (BACKLOG)
- D3/L6: Birikimli feed önbelleği + `EpisodeRecord.showId` (SEND 1689 bölümün 227'si, SW 1607'nin 328'i görünüyor; Up First 500 kayan pencere). Ürün sahibine soruldu.
- L7: Hızlı kaydırıcı (mini oynatıcıyla çakışma, TalkBack erişimi). L8: "Sıradaki dinlenmemişe git".
