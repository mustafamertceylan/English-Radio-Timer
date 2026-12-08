# Faz B3-b — cihaz yeniden doğrulaması (2026-12-08)

Cihaz: Redmi 23021RAAEG (API 35, HyperOS), release APK (`a493b89` + V7-26), debug anahtarıyla imzalı, `install -r`. PM yürüttü (arayüz ajanı kullanım sınırındaydı). Ekran görüntüleri kişisel bildirim simgesi içerdiği için depoya eklenmedi.

| # | Madde | Adımlar | Sonuç |
|---|---|---|---|
| 1 | V7-01 (sıcak, oturum kapandıktan sonra) | Easy English "Devam et" → çalıyor → ⋮ → Oynatmayı kapat → servis durdu → mini'ye dokun → sayfa | GEÇTİ: başlık "Son dinlenen", ▶ simgesi, "Kaldığın yer: 6:16", ⟲10/⟳10/☾ soluk; ▶ → aynı bölüm 6:19'dan (medya oturumu: Easy English, NPR değil) |
| 2 | V7-01 (STOP bekleme süresi içinde) | çalarken ⋮ → kapat → Snackbar biter → mini → sayfa → ▶ | GEÇTİ: boşta görünüm, ▶ → bölüm 6:33'ten devam |
| 3 | V7-04 | 1 ve 2'deki boşta görünüm | GEÇTİ: "Bitince +25 dk 27 sn eklenecek" yerine "Kaldığın yer: m:ss" |
| 4 | V7-02 | force-stop → aç → (sayfa küçük) mini ▶ → 12 sn → mini gövdesi → sayfa; 15 sn bekle | GEÇTİ: "Takip et" yok, vurgulu paragraf görünür; 15 sn sonra metin yeni paragrafa kendiliğinden kaydı |
| 5 | V7-20 | 1,25× → yatay, font 1.0 ve 1.3 | GEÇTİ: "1,25×" tam (64dp), ☾ 132 px = 48dp, ⟳10 ile 29 px (~10dp) |
| 6 | V7-26 (yeni) | yatay + font 1.3, duraklatılmış | İlk kurulumda "Duraklatıld / ı" harf ortasından bölünüyordu → durum/ilerleme alt alta yapıldı → yeniden kurulumda GEÇTİ |
| 7 | V7-22 | 6 Minute English son bölümü → kaydırıcıyla sona → completed (kredisiz, beklenen) → ⋮ | GEÇTİ: menüde "Oynatmayı kapat"; seçince sayfa gizlendi, "Oynatma kapatıldı · Geri al", 5 sn sonra medya oturumu kapandı |
| 8 | V7-03 | Podcast sekmesi dökümü | GEÇTİ: dizi kartı açıklamalarında "·" yok ("6 Minute English, BBC, Yavaş ve net sohbet…") |
| 9 | V7-24 | mini/hedef kartı | Birim testi (`PlaybackLabelsTest`: "?." → "?", "✓ ·" → ","); cihazda "?" ile biten başlık bu turda denk gelmedi |

**Bilgi:** STOP bekleme süresinde (5 sn) Bugün kartı "Bitince +25 dk 27 sn eklenecek" gösteriyor (servis henüz duraklatılmış oturumu yayınlıyor). Backlog.
**Yan etkiler:** Easy English bölümü 9:13'e ilerledi; 6 Minute English "Is ignoring someone ever OK?" sona atlanıp kredisiz tamamlandı (günlük toplam değişmedi). Hız 1×, yazı boyutu 1.0, otomatik döndürme açık, palet Okyanus; telefon kilitlendi.
FATAL/ANR yok.
