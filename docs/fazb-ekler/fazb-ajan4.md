# Faz B — Ajan 4 (Kullanışlılık Önericisi) ön raporu: sürüklenebilir oynatıcı

Tarih: 2026-12-03 · Kod değiştirilmedi. Kimlikler A4-70'ten başlar.
Okunanlar: CLAUDE.md; `docs/adim1-arayuz-arastirma.md` §2.3; `docs/adim1-kararlar.md` (S2, A10, A13); `docs/adim1-ekler/adim1-ajan4.md` Ö1, Ö7; `docs/tur5-ekler/tur5-ajan4.md` A4-64/65; `docs/tur5-kararlar.md` §8 (V5-61); `palet-onizleme.html` `player()`/`main()`; ekran görüntüleri `fa3/` (bordo yatay, oynatıcı) ve `t5b/` (s-12 ana ekran, s-21 podcast sekmesi + mini, s-22 senkron oynatıcı); `MiniPlayerController`, `PlaybackSnapshot`, `RadioService.contentIntentForMode`.

Ürün sahibi kararları (veri): sürüklenebilir bottom sheet; istasyona/bölüme dokununca oynatıcı açık gelir; PlayerActivity B2'ye kadar yedek. B1 = sayfa + radyo tam görünümü, B2 = podcast.

Öncelik: **P0** = B1'de mutlaka · **P1** = B1'de olmalı · **P2** = sonraya kalabilir.

## Özet tablo

| Kimlik | Öncelik | Konu |
|---|---|---|
| A4-70 | P0 | Üst satır: ⌄ Küçült + tutamaç + "Şu an çalıyor"; B1'de ⋮ YOK |
| A4-71 | P0 | Kimlik bloğu: rozet 112dp, ad, "Bölge · Tür · ~Seviye", CANLI |
| A4-72 | P0 | ♪ Şu an çalan: en çok 2 satır + "…", kayan yazı YOK |
| A4-73 | P0 | Hedef bloğu sayfada da var ama "canlı" sürümü (saniyeli), kart kopyası değil |
| A4-74 | P0 | Kontroller: ⏮ ( ❚❚ ) ⏭ + [☾ Uyku] [✕ Kapat]; Kapat'ta "Geri al" |
| A4-75 | P0 | Durumlar: bağlanıyor / yeniden bağlanıyor / internet yok / hata / duraklatıldı / bekleniyor |
| A4-76 | P1 | Mini ⇄ tam geçiş: yalnız rozet "akar", ▶ uçmaz; 300 ms; azaltılmış hareket |
| A4-77 | P0 | Dokunma kuralları (aynı istasyon, mini, geri tuşu, başka istasyon) |
| A4-78 | P0 | Mini oynatıcıyı aşağı kaydırıp kapatma + "Geri al" (A4-64'ün kesinleşmesi) |
| A4-79 | P0 | B1'de podcast: sayfa kilitli, mini → PlayerActivity (yarım podcast görünümü YOK) |
| A4-80 | P1 | Bildirim / medya kartı / "Devam et" (V5-61) / hatırlatma → sayfanın açılış durumu |
| A4-81 | P0 | TalkBack akışı ve etiketleri |
| A4-82 | P1 | Büyük yazı (1,3× ve 2,0×) |
| A4-83 | P1 | Yatay ekran: iki sütunlu tam görünüm |
| A4-84 | P2 | Ertelenenler (aynı bölge şeridi, "oynatıcıyı aç" anahtarı, uzun basma) |

---

## 1. Radyo tam görünümü

### Genel taslak (dikey, ~360×800dp, açık durum)

```
┌────────────────────────────────────────────┐ ← sayfa üstü durum çubuğunun altına uzanır (edge-to-edge)
│                   ────                     │ ← tutamaç (BottomSheetDragHandleView, 48dp dokunma alanı)
│ [⌄]            Şu an çalıyor          [  ] │ ← ⌄ 48dp; sağda boş 48dp (simetri, B2'de ⋮)
│                                            │
│              ┌──────────────┐              │
│              │              │              │
│              │      UK      │              │ ← rozet 112dp, köşe 28dp, secondaryContainer
│              │              │              │
│              └──────────────┘              │
│                                            │
│             BBC World Service              │ ← headlineSmall, en çok 2 satır
│        Britanya · Haber · ~B2–C1           │ ← bodyMedium, onSurfaceVariant
│                                            │
│        ● CANLI · Çalıyor                   │ ← durum satırı (live region)
│        ♪ Newshour — Ukraine talks resume   │ ← en çok 2 satır + "…"; ICY yoksa satır yok
│        in Geneva as envoys arrive…         │
│                                            │
│  ┌──────────────────────────────────────┐  │
│  │ ╭────╮  Bugün 53 dk 12 sn / 1 sa     │  │ ← halka 64dp; surfaceContainer kart
│  │ │%88 │  Hedefe 6 dk 48 sn kaldı      │  │
│  │ ╰────╯  🔥 4 gün seri                 │  │
│  └──────────────────────────────────────┘  │
│                                            │
│      [⏮]          ( ❚❚ )          [⏭]      │ ← ⏮/⏭ tonal 56dp; ❚❚ filled 80dp
│                                            │
│   [ ☾ Uyku          ]  [ ✕ Kapat         ] │ ← eşit genişlik; Uyku tonal, Kapat outlined
│                                            │
└────────────────────────────────────────────┘
```

### A4-70 (P0): Üst satır
- **Sol:** `⌄` icon button, 48×48dp, `contentDescription` "Oynatıcıyı küçült". Tutamaç da dokunulabilir (dokun = küçült). İkisi birlikte WCAG 2.5.7'nin "sürüklemenin dokunma karşılığı" koşulunu karşılar.
- **Orta:** "Şu an çalıyor" (`labelLarge`, onSurfaceVariant). İstasyon adını burada tekrarlamayın, aşağıda zaten büyük yazıyor. Bu satır TalkBack'te sayfa başlığı olarak kullanılır (A4-81).
- **Sağ: B1'de ⋮ menüsü önermiyorum.** Ö1-b'deki menünün iki maddesi gereksizleşti: "İstasyonu değiştir" = ⌄ + liste ya da ⏮/⏭; "Hata ayrıntısı" artık sayfada satır içinde gösteriliyor (A4-75). Boş menü kötü bir sürpriz olur. Sağda 48dp boşluk bırakın (başlık ortada kalsın). B2'de aynı yuvaya ⋮ gelir (metin boyutu, bölüm bilgisi, indir).
- Sayfanın üstü durum çubuğunun altına uzanır. İçerik `WindowInsets.statusBars` kadar aşağıdan başlar; tutamaç durum çubuğuyla çakışmaz.

### A4-71 (P0): Kimlik bloğu
- **Rozet:** 112dp kare, köşe 28dp, `secondaryContainer` zemin ve `onSecondaryContainer` harfler (`displaySmall`). Mini oynatıcıdaki 40dp rozetle aynı harfler ve aynı ton (A4-65 tutarlılığı). Kapak resmi yok (telif + ağ, Ö1-a kararı sürüyor). Ekran yüksekliği 640dp'nin altındaysa ya da yazı 1,3× ve üstündeyse 88dp (A4-82).
- Rozet **görsel amaçlıdır**: TalkBack'te `importantForAccessibility="no"` (bölge bilgisi zaten alt satırda var).
- **İstasyon adı:** `headlineSmall`, ortalı, `maxLines=2`, `ellipsize=end`.
- **Meta satırı:** "Britanya · Haber · ~B2–C1". Bu satır ana listedeki "Tür · ~Seviye" metnine bölgenin eklenmiş hâlidir, aynı string kaynaklarından üretilmeli. Müzik ağırlıklı istasyonlarda sona "· Müzik ağırlıklı" eklenir (listedeki etiketle aynı).
- **● CANLI:** metinli küçük rozet. Nokta rengi `primary`, **kırmızı değil**: 11 paletin bazılarında (Bordo, Gül) kırmızı accent'le karışıyor, ayrıca kırmızı hata gibi okunuyor. Renk tek başına anlam taşımaz, "CANLI" metni hep var. Çalmıyorken (duraklatıldı, hata) rozet `outline` tonunda soluklaşır.

### A4-72 (P0): ♪ Şu an çalan
- **Öneri: en çok 2 satır, sonu "…", kayan yazı (marquee) YOK.** Gerekçe:
  1. Kayan yazı 5 sn'den uzun süren hareket demektir. WCAG 2.2.2 durdurma düğmesi ister ve azaltılmış hareket ayarıyla çatışır.
  2. `TextView` marquee yalnız `selected/focused` iken kayar, sayfa kapanıp açılınca kırılgan.
  3. Öğrenen kullanıcı İngilizce başlığı okumak istiyor. Kayan metni okumak bekleyen metni okumaktan zor.
- Satıra dokununca tam metin 6 satıra kadar açılır, bir dokunuş daha kapatır. Bu P2'dir; B1'de 2 satır yeterli. TalkBack her zaman tam metni okur (`contentDescription` = "Şu an çalan: …").
- ICY/HLS başlığı yoksa (`now_playing` = "") satır **tamamen gizlenir**. "♪ —" ya da "Bilinmiyor" yazmayın.
- Başlık değişince metin 150 ms'lik bir geçişle değişir. Live region olmaz, her şarkıda TalkBack konuşmasın.

### A4-73 (P0): Hedef bloğu: sayfada da olsun, ama kartın kopyası olmasın
- **Neden sayfada da olmalı:** Sayfa açıkken ana ekrandaki "Bugün" kartı arkada kalıyor. Uygulamanın kalbi "sayaç yalnız ses çalarken ilerler" kuralı. Kullanıcı en çok oynatıcıdayken "şu an sayılıyor mu?" diye merak ediyor.
- **Farkı (tekrar hissini önler):**
  - Ana karttaki dakika hassasiyeti burada **saniyeli** olur: "Bugün 53 dk 12 sn / 1 sa". Saniyenin akması ya da durması "sayaç çalışıyor" bilgisini doğrudan verir. Bağlantı koptuğunda saniyenin durması kuralı açıklamadan öğretir.
  - Çalmıyorken (duraklatıldı, bağlanıyor, hata, bekleniyor) bloğun altında küçük bir not çıkar: **"Sayaç yalnız ses çalarken ilerler"** (bodySmall, onSurfaceVariant).
- **Düzen:** halka 64dp (ana karttaki halkanın küçüğü, aynı renkler) ve 3 satır:
  - "Bugün 53 dk 12 sn / 1 sa"
  - "Hedefe 6 dk 48 sn kaldı" · tutunca "Hedef tuttu ✓" · aşınca "Hedef tuttu ✓ · +23 dk fazla"
  - "🔥 4 gün seri" · ana karttaki seri metinleriyle aynı ("Seriyi bugün başlat" vb.)
- Hafta sonu gününde ikinci satırın sonuna " (hafta sonu)" eklenir (ana ekrandaki "Hedef: X (hafta sonu)" ile tutarlı).
- **Dokunma:** B1'de blok **dokunulamaz**. Dokunulsaydı oynatıcıdan çıkıp takvime giderdi, bu kazara bir dokunuşla dinleme ekranını kaybettirir. Takvim ana ekrandaki karttan ve üst çubuktan açılır. (PM isterse "dokununca takvim" P2 olabilir.)
- Ana ekrandaki "Bugün" kartı **olduğu gibi kalır**. Sayfa kapalıyken hedef onda görünür, açıkken sayfada. İkisi aynı anda görünmediği için tekrar sayılmaz.

### A4-74 (P0): Kontroller
| Öğe | Boyut / stil | Metin | contentDescription |
|---|---|---|---|
| ⏮ | 56dp tonal icon button | — | "Önceki istasyon: LBC News" (komşunun adıyla) |
| ❚❚ / ▶ | 80dp filled (primary) | — | "Duraklat" / "Devam et" / hata: "Yeniden dene" |
| ⏭ | 56dp tonal icon button | — | "Sonraki istasyon: NPR News" |
| ☾ Uyku | tonal, yarım genişlik, 48dp yükseklik | "Uyku" · etkinken "☾ 23 dk" | "Uyku zamanlayıcı" / "Uyku zamanlayıcı: 23 dakika kaldı" |
| ✕ Kapat | outlined, yarım genişlik | "Kapat" | "Oynatmayı kapat" |

- **⏮/⏭ sırası:** kilit ekranındaki ⏮/⏭ ile **aynı** `StationCycle` sırası olmalı (tek kaynak). PM kararı: sıra "tüm 17 istasyon" mu, yoksa ana ekranda seçili bölge chip'iyle mi sınırlı? Ben **seçili bölge filtresine uyan** sırayı öneriyorum (kullanıcının "gördüğüm liste" zihinsel modeli). Ancak kilit ekranıyla aynı sıra şart, iki yerde farklı davranmasın.
- ⏭'e hızlı art arda basılırsa ad anında değişsin, bağlanma yalnız son seçimle başlasın (≈400 ms bekleme). Böylece kullanıcı istasyonları "tarar" ve her basışta ağ isteği atılmaz. (Backend notu; sözleşme değişmez: son `PLAY_STATION` geçerli.)
- **Uyku:** dokununca mevcut diyalog açılır (15/30/45/60 dk, "Zamanlayıcıyı kapat"). Etkinken düğme metni kalan süreyi gösterir. Mini oynatıcıyla aynı yuvarlama kullanılır (`roundUpToMinute`, A4-65). Son 30 sn'de "☾ Ses azalıyor".
- **Kapat:** onay diyaloğu YOK. Sayfa küçülür, mini oynatıcı "Son dinlenen · çalmak için dokun" hâline geçer, mini'nin üstünde Snackbar çıkar: **"Oynatma kapatıldı" [Geri al]** (süre A4-78'deki gibi). "Geri al" aynı istasyonu yeniden başlatır (canlı yayın olduğundan baştan bağlanır). Uyku zamanlayıcı geri gelmez; bu kabul edilebilir.

### A4-75 (P0): Durumların sayfadaki görünümü
Durum satırı (adın altında, "● CANLI ·" ile başlayan) tek yerden üretilir: mini oynatıcının alt satırı, medya kartının alt başlığı ve sayfadaki satır aynı metni gösterir (A4-65). `accessibilityLiveRegion="polite"`.

| Durum (`player_state` + snapshot) | Durum satırı | ❚❚ düğmesi | CANLI rozeti | Ek |
|---|---|---|---|---|
| connecting | "Bağlanıyor…" | ❚❚ + çevresinde belirsiz ilerleme halkası | soluk | — |
| buffering | "Arabelleğe alınıyor…" | aynı | soluk | — |
| playing | "Çalıyor" | ❚❚ | dolu | saniyeler akar |
| paused | "Duraklatıldı" | ▶ | soluk | "Sayaç yalnız ses çalarken ilerler" |
| interrupted | "Bekleniyor · başka bir ses çalıyor" | ❚❚ | soluk | — |
| retry (`retryAttempt>0`) | "Bağlantı koptu · yeniden bağlanıyor (2/5)" (mevcut `status_retrying`) | ❚❚ + halka | soluk | — |
| waitingNetwork | "İnternet yok · bağlantı gelince devam edecek" (mevcut) | ❚❚ | soluk | — |
| error | "Bu istasyona bağlanılamadı" | ▶ (cd "Yeniden dene") | gizli | altta `errorContainer` şerit: hata ipucu + [Yeniden dene] tonal; ⏭ de çalışır |
| uyku son 30 sn | "Çalıyor · ses azalıyor" | ❚❚ | dolu | — |

- Hata şeridindeki metinler mevcut `error_code` ipuçlarından gelir: network → "İnternet bağlantını kontrol et", source → "Yayın şu an erişilemiyor, başka bir istasyon dene".
- Hiçbir durumda sayfa kendiliğinden kapanmaz. Hata durumunda kullanıcı sayfada kalır ve ⏭ ile başka istasyona geçebilir (hata anı en sık istasyon değiştirme anıdır).

---

## 2. A4-76 (P1): Mini ⇄ tam geçiş

**Neyin nereye aktığı** (`onSlide(slideOffset)`, 0 = mini, 1 = tam):

| Öğe | Davranış |
|---|---|
| Rozet | **Tek "akan" öğe:** mini'deki 40dp rozetten tam görünümdeki 112dp rozete büyüyerek ve kayarak gider (offset'e bağlı ölçek + çeviri). Göz bağlamı bununla takip eder. |
| Başlık / alt satır | Mini'deki metinler 0–0,3 aralığında solar. Tam görünümdeki ad/meta 0,4–1 aralığında belirir. Konum animasyonu yok (çapraz geçiş). |
| ▶/❚❚ | **Uçmaz.** Mini'deki 48dp düğme 0–0,3'te solar, tam görünümdeki 80dp düğme 0,5–1'de belirir. Accent renkli dairenin ekranı çapraz geçmesi dikkat dağıtır ve pahalıdır. Spotify da böyle yapar. |
| Mini zemin | Sayfa zemini `surfaceContainer`'dan (mini) `surface`'a (tam) renk geçişi yapar. |
| Arka plan | Liste üstünde 0 → %32 scrim (`scrim` rengi). Tam açıkken arkadaki liste dokunmaya ve TalkBack'e kapalıdır. |
| Tutamaç | Mini'de görünmez, 0,6'dan sonra belirir. |
| Podcast ilerleme çizgisi (B2) | Mini'nin üstündeki 2dp çizgi solar, tam görünümdeki kaydırıcıya dönüşmez. |

- **Süre:** dokunarak aç/kapa (programatik) ≈ **300 ms**, M3 "emphasized decelerate" eğrisi. Parmakla sürüklemede sayfa parmağı izler, bırakınca `BottomSheetBehavior`'ın yerleşme animasyonu çalışır (≈250 ms). Ayrıca ayarlamaya gerek yok.
- **Azaltılmış hareket** (`ANIMATOR_DURATION_SCALE` = 0 ya da `ValueAnimator.areAnimatorsEnabled()` = false):
  - Rozet ölçek/kayma ve çapraz geçişler **anında** olur (offset ≥ 0,5 ise tam görünüm, değilse mini).
  - Programatik aç/kapa animasyonsuz ya da ≤ 100 ms olur. Not (Ajan 5 kontrol etsin): `BottomSheetBehavior` yerleşmesi `ViewDragHelper` scroller'ı kullanıyor ve animatör ölçeğine uymayabilir. Gerekirse azaltılmış harekette içerik anında değişsin, kayma kısa kalsın.
  - Parmakla sürükleme her durumda parmağı izler (kullanıcı başlattığı hareketten rahatsız olmaz).

---

## 3. Dokunma davranışları

### A4-77 (P0): Dokunma kuralları
| Eylem | Sonuç |
|---|---|
| Çalmayan bir istasyon satırına dokun | Çalma başlar + sayfa **açılır** (ürün sahibi kararı) |
| **Zaten çalan / bağlanan** istasyona dokun | Akış **yeniden başlatılmaz**, yalnız sayfa açılır (canlı akışı kesmek ve bağlanma beklemek kötü bir sürpriz olur) |
| Duraklatılmış güncel istasyona dokun | Devam eder + sayfa açılır |
| Hata durumundaki güncel istasyona dokun | Yeniden dener + sayfa açılır |
| Mini oynatıcı gövdesine dokun (oturum var) | Sayfa açılır (çalma durumu değişmez) |
| Mini oynatıcı gövdesine dokun (boşta: "Son dinlenen") | Son istasyon çalar + sayfa açılır (satıra dokunmayla aynı) |
| Mini'deki ▶/❚❚ | Yalnız oynat/duraklat, sayfa **açılmaz** |
| Mini'yi yukarı kaydır | Sayfa açılır |
| Mini'yi aşağı kaydır | Oynatma kapanır + "Geri al" (A4-78) |
| Sayfada aşağı sürükle / ⌄ / tutamaca dokun | Sayfa küçülür (oynatma sürer) |
| **Geri tuşu / geri hareketi, sayfa açık** | Sayfa küçülür. Predictive back ile sayfa parmakla birlikte küçülür (`enableOnBackInvokedCallback`, Material 1.12 desteği). Uygulamadan **çıkmaz**. |
| Geri, sayfa kapalı | Normal davranış (Activity kapanır, servis çalmaya devam eder) |

- **Mini'deki ☾ düğmesi:** Sayfada Uyku düğmesi olduğu için mini'den kaldırılmasını öneriyorum. Zamanlayıcı etkinken mini'de yalnız **gösterge** kalır ("☾ 23 dk", gövdenin parçası). Böylece başlığa yer açılır ve mini'deki dokunma hedefleri 2'ye iner (gövde, ▶). Bunun bedeli, uyku kurmanın 1 dokunuştan 2 dokunuşa çıkması (mini → sayfa → Uyku). Bu bir **PM kararı**; ben kaldırılmasından yanayım.
- **Sayfa açıkken başka istasyon seçmek:** B1'de **⏮/⏭ yeterli**, sayfaya istasyon listesi alt sekmesi eklemeyin.
  - Komşu istasyona geçiş 1 dokunuş (en sık durum: "bu aksanı anlamadım, bir sonrakine geç").
  - Uzak bir istasyon için ⌄ ya da geri, sonra listeden seçim: 2 dokunuş. Bu kabul edilebilir.
  - Sayfada ikinci bir liste olması iç içe kaydırma çatışması (sayfa sürüklemesiyle) ve TalkBack karmaşası getirir.
  - P2: "Aynı bölgeden" yatay şerit (A4-84).
- Sayfa küçükken listede başka istasyona dokunmak sayfayı **yeniden açar** (kural tutarlı kalsın). Sık gezinen kullanıcının bundan rahatsız olması ihtimali A4-84'teki ayarla çözülür.

### A4-78 (P0): Mini'yi aşağı kaydırıp kapatma + "Geri al"
Ö1-a'da (Adım 1) "kaydırarak kapatma yok" demiştim. Tur 5'te A4-64'te bunu değiştirdim. **Faz B için kesin önerim: VAR, iki güvenceyle.** Gerekçe: sürüklenebilir sayfada aşağı kaydırmak kullanıcıların Spotify/YouTube Music'ten bildiği kapatma hareketi. Uygulamada "Kapat" düğmesi bugün yalnız bildirimde ve (B1'de) sayfanın içinde var.
- **Güvence 1:** Gizleme (`STATE_HIDDEN`) **yalnız sayfa küçükken (mini) başlayan** aşağı harekette olur. Tam görünümden hızlı fırlatma sayfayı mini'ye indirir, **asla doğrudan kapatmaz**. Teknik not (Ajan 2/5): `isHideable` sayfa `COLLAPSED`'ta yerleşince true, sürükleme `EXPANDED`'tan başlarsa false olmalı. Aksi hâlde Material'ın hız kuralı tam görünümden tek fırlatmada gizleyebilir.
- **Güvence 2:** Snackbar **"Oynatma kapatıldı" [Geri al]**.
  - Süre 6 sn, TalkBack açıksa `AccessibilityManager.getRecommendedTimeoutMillis(6000, FLAG_CONTENT_TEXT|FLAG_CONTENT_CONTROLS)` kadar.
  - Konum: alt kenar, gezinme inset'inin üstünde.
  - "Geri al" canlıda aynı istasyonu, podcast'te aynı bölümü kayıtlı konumdan başlatır.
  - Snackbar süresi dolunca mini gizli kalır. Bir sonraki çalmada ya da uygulama açılışında ("Son dinlenen") geri gelir.
- **Boştaki mini ("Son dinlenen · çalmak için dokun")** kaydırılarak gizlenemez. Durdurulacak bir şey yok, kısayol işlevi görüyor.
- **Ajan 5'e soru (podcast):** B1'de podcast mini'si de kaydırılarak kapanırsa ve "Geri al" ile devam edilirse, kapsam (≥%90) takibi oturum başına mı sıfırlanıyor? Sıfırlanıyorsa "Geri al" tamamlanma kredisini kaybettirebilir. Öyleyse B1'de podcast mini'sinde kaydırarak kapatma kapalı kalsın, B2'de birlikte çözülsün.
- **Erişilebilirlik:** Kaydırma TalkBack'te keşfedilemez. Mini'de özel eylem "Oynatmayı kapat" bulunur (A4-81).

---

## 4. A4-79 (P0): B1'de podcast: net öneri

**Öneri: B1'de sayfa yalnız radyo içindir. Podcast oturumunda sayfa kilitli mini olarak kalır ve gövdeye dokununca bugünkü PlayerActivity açılır. B1'de "basit podcast görünümü" yapılmasın.**

Gerekçe:
1. Basit görünüm (başlık + ❚❚ + kaydırıcı, metin yok) uygulamanın temel amacına ("metni göstermek") ters düşer. Kullanıcıyı metinsiz bir oynatıcıya alıştırır, B2'de ikinci kez değişir.
2. Aynı içeriğin iki ayrı oynatıcısı (yarım sayfa + PlayerActivity) iki ayrı hata ve bakım yüzeyi demek.
3. PlayerActivity sahada denenmiş: senkron metin, tamamlanma sayfası, kredi Snackbar'ı. B2'ye kadar "yedek" olması zaten ürün sahibi kararı.

Kurallar:
- Podcast modunda `setDraggable(false)`. Mini'yi yukarı kaydırmak sayfayı açmaz, gövdeye dokunmak PlayerActivity'yi açar. Açılış geçişi aşağıdan kayan bir activity animasyonu olsun (sayfa hissine yakın; azaltılmış harekette animasyonsuz).
- **Bölüm satırına dokunma** (`EpisodeListActivity`): bugünkü gibi PlayerActivity açılır ve çalar. Ürün sahibinin "dokununca oynatıcı açık gelir" kararı podcast için B1'de PlayerActivity ile karşılanmış olur.
- **EpisodeListActivity'deki mini, radyo çalarken:** gövdeye dokunma bugün MainActivity'ye dönüyor. B1'de MainActivity'yi **sayfa açık** olarak açsın (`EXTRA_OPEN_PLAYER`). Bölüm listesine sayfa gömmek B2'nin işi.
- **Mod değişimi sayfa açıkken:** canlıdan bölüme geçilirse (ör. "Devam et" bildirimi bölüm için) sayfa mini'ye iner ve kilitlenir. Bölümden canlıya geçilirse kilit kalkar, sayfa kapalı kalır (kendiliğinden açılmaz; açılış yalnız kullanıcı dokunuşuyla olur).
- Podcast sekmesindeyken radyo çalıyorsa mini radyoyu gösterir ve sayfa radyo görünümüyle açılır. Sekme, sayfanın içeriğini belirlemez.

---

## 5. A4-80 (P1): Bildirim, medya kartı, "Devam et" (V5-61), hatırlatma

| Giriş | Bugün | Faz B önerisi |
|---|---|---|
| Oynatma bildirimine / medya kartına dokunma (canlı) | MainActivity | MainActivity + **sayfa açık** (Spotify alışkanlığı: kart → oynatıcı). `contentIntentForMode` canlı dalına `EXTRA_OPEN_PLAYER` |
| Aynısı (bölüm) | PlayerActivity (TaskStack) | Değişmez (B2'de sayfaya döner) |
| **"Devam et" bildirimine dokunma (V5-61)** | Uygulama açılıyor, oynatma yok | Canlıda: MainActivity + `EXTRA_AUTO_PLAY` (son istasyon) + **sayfa açık**. Kullanıcı "Bağlanıyor… → Çalıyor" akışını görür. Bölümde: PlayerActivity, otomatik çalma ile (kayıtlı konumdan). HyperOS'ta eylemler görünmese de gövdeye dokunmak işi görür. |
| Hatırlatma: "Dinlemeye başla" eylemi | Main + otomatik çalma | Aynı + **sayfa açık** (çağrı "dinle" diyor, dinleme ekranı gelsin) |
| Hatırlatma: bildirim gövdesi | Main | Main, sayfa **kapalı**, otomatik çalma yok (kullanıcı önce hedefini görsün) |
| Kutlama bildirimi (hedef tuttu) | Main | Main, sayfa **kapalı** ("Bugün" kartında ✓ görünsün) |
| Başlatıcıdan soğuk açılış | — | Sayfa kapalı. Oturum varsa mini, yoksa "Son dinlenen" |
| Döndürme / süreç ölümü sonrası geri dönüş | — | `savedInstanceState`'teki sayfa durumu korunur. Açık kaydedilmiş olsa da servis oturumu yoksa kapalı açılır. Servisten ilk durum gelene kadar mini gizli (araştırma §2.3 önlemi). |

- `EXTRA_OPEN_PLAYER` ve `EXTRA_AUTO_PLAY` **tek kullanımlıktır**: okununca intent'ten silinir (bugünkü `EXTRA_AUTO_PLAY` deseni). Böylece döndürmede sayfa yeniden açılmaz ve çalma yeniden başlamaz.
- `onNewIntent` (SINGLE_TOP) yolunda da aynı kurallar geçerli. Uygulama açıkken bildirime dokunulursa sayfa açılır.

---

## 6. Erişilebilirlik, büyük yazı, yatay ekran

### A4-81 (P0): TalkBack akışı
**Sayfa açılınca:**
- Sayfaya `setAccessibilityPaneTitle("Oynatıcı")` (API 28+) verilir. TalkBack "Oynatıcı" der, odak "Şu an çalıyor" başlığına (`accessibilityHeading=true`) gider.
- Arkadaki içerik `importantForAccessibility="noHideDescendants"` olur (`setUpdateImportantForAccessibilityOnSiblings(true)`).
- Küçülünce odak mini oynatıcıya döner.

**Okuma sırası (tam görünüm):**
1. "Oynatıcıyı küçült, düğme"
2. "Şu an çalıyor, başlık"
3. "BBC World Service. Britanya, Haber, yaklaşık B2 ile C1 arası" (ad + meta tek düğüm; "~" ve "–" okunur metne çevrilir)
4. "Canlı yayın, çalıyor" (durum satırı, live region polite)
5. "Şu an çalan: Newshour …" (yalnız varsa)
6. Hedef bloğu tek düğüm: "Bugün 53 dakika, hedef 1 saat, yüzde 88. Hedefe 7 dakika kaldı. 4 gün seri." Bu açıklama **dakika hassasiyetinde** güncellenir. Saniyeli görünen metin TalkBack'e verilmez, yoksa odaktaki düğüm her saniye yeniden okunur.
7. "Önceki istasyon: LBC News, düğme" → "Duraklat, düğme" → "Sonraki istasyon: NPR News, düğme"
8. "Uyku zamanlayıcı, 23 dakika kaldı, düğme" → "Oynatmayı kapat, düğme"

Diğer kurallar:
- Tutamaç `BottomSheetDragHandleView`'dır, "genişlet/daralt" eylemlerini kendisi verir. Rozet görsel amaçlıdır, okunmaz.
- **⏭ ile istasyon değişince:** durum satırı live region'ı "LBC News, bağlanıyor" der. Ad değişimi bu yolla duyurulur, ayrıca `announceForAccessibility` kullanılmaz (deprecated).
- **Mini oynatıcı:**
  - Tek düğüm: "Şimdi çalıyor: BBC World Service, canlı, çalıyor. Oynatıcıyı açmak için iki kez dokunun." (mevcut `cd_mini_player` genişletilir)
  - Özel eylemler: "Duraklat"/"Devam et", "Oynatıcıyı aç", "Oynatmayı kapat" (kaydırmanın karşılığı)
  - ▶ ayrıca odaklanabilir (48dp)
  - Mini'nin alt satırında saniyeli süre varsa live region dışında tutulur (Ö7-4)
- **Dokunma hedefleri:** tüm düğmeler ≥ 48×48dp. ⏮/⏭ 56dp, ▶ 80dp, Uyku/Kapat 48dp yükseklik. Komşu hedefler arasında ≥ 8dp boşluk.
- **Kontrast:** palet testinde (`ColorContrastTest`) yeni çiftler bulunmalı: CANLI rozeti / sayfa zemini, durum satırı (onSurfaceVariant) / surface, hata şeridi metni / errorContainer.

### A4-82 (P1): Büyük yazı (1,3× ve Android 14 doğrusal olmayan 2,0×)
- Tam görünümün gövdesi `NestedScrollView` içinde olur. Üst satır (⌄, başlık) sabit kalır, içerik kısa ekranda kayar. Radyo görünümünde içerik kaydırıldığında aşağı sürükleme önce içeriği başa kaydırır, sonra sayfayı indirir (BottomSheet'in standart iç içe kaydırması). Radyoda bu kabul edilebilir. Podcast metninde (B2) sürükleme yalnız tutamaçtan olur.
- 1,3× ve üstünde ya da ekran yüksekliği < 640dp ise rozet 88dp olur. Ad en çok 2 satır, durum 2 satır, şu an çalan 2 satır.
- Uyku/Kapat düğmeleri `maxLines=1`. Metin sığmazsa düğmeler alt alta iki tam genişlik satıra geçer (`Flow`/`LinearLayout` yönü ölçüye göre). Metin kesilmez.
- **Mini oynatıcı:** `peekHeight` sabit 64dp OLMAMALI. Ölçülen mini yüksekliği + gezinme inset'i kadar olmalı (1,3×'te ~72dp). Aksi hâlde alt satır kesilir. Başlık 1 satır + "…" (Ö7-7).
- Doğrulama: `adb shell settings put system font_scale 1.3` ve `2.0`, iki modda (açık/koyu) ekran görüntüsü.

### A4-83 (P1): Yatay ekran
Redmi yatayda yükseklik ~360dp (`fa3/bordo_light_land.png`: "Bugün" kartı ve chip'ler ekranı dolduruyor, mini zaten alanın ~%15'i). Dikey düzen yatayda sığmaz.

```
┌──────────────────────────────────────────────────────────────────────────┐
│ [⌄]                      Şu an çalıyor                              [  ] │
│ ┌──────┐  BBC World Service              ╭────╮ Bugün 53 dk 12 sn / 1 sa  │
│ │  UK  │  Britanya · Haber · ~B2–C1      │%88 │ Hedefe 6 dk 48 sn kaldı   │
│ └──────┘  ● CANLI · Çalıyor              ╰────╯ 🔥 4 gün seri              │
│           ♪ Newshour — Ukraine talks…                                    │
│                                          [⏮]     ( ❚❚ )     [⏭]          │
│                                          [ ☾ Uyku ]     [ ✕ Kapat ]       │
└──────────────────────────────────────────────────────────────────────────┘
```
- İki sütun (`layout-land`): solda kimlik (rozet 72dp, ad, meta, durum, şu an çalan), sağda hedef + kontroller. Gezinme çubuğu yatayda sağda olduğu için `navigationBars` inset'i sağ dolguya eklenir (ekran görüntüsündeki gibi).
- M3 `BottomSheetBehavior` varsayılan olarak en çok 640dp genişlikte ortalanır. Tam görünüm için `behavior_maxWidth` ekran genişliğine eşitlenmeli. Aksi hâlde yatayda ortada dar bir kart görünür.
- Yatayda mini 56dp'ye iner (başlık 1 satır, alt satır 1 satır). Döndürmede sayfa durumu (açık/kapalı) korunur.
- Not (Faz B dışı, backlog): yatayda ana ekranda liste neredeyse görünmüyor. "Bugün" kartının yatayda tek satıra inmesi ayrı bir iş.

---

## 7. A4-84 (P2): Ertelenenler
- Ayarlar'da "Çalmaya başlayınca oynatıcıyı aç" anahtarı (varsayılan açık). Sık istasyon değiştiren kullanıcı için. Bir hafta kullanımdan sonra şikâyet olursa eklenir.
- Sayfada "Aynı bölgeden" yatay istasyon şeridi (keşif; aksan çeşitliliği).
- Şu an çalan satırına dokununca tam metin (6 satır).
- Hedef bloğuna dokununca takvim.
- İstasyon satırına uzun basma: "Oynatıcıyı açmadan çal".

---

## 8. Yeni Türkçe metinler (öneri)

| Anahtar (öneri) | Metin |
|---|---|
| `player_sheet_title` | Şu an çalıyor |
| `player_sheet_pane` | Oynatıcı |
| `cd_player_collapse` | Oynatıcıyı küçült |
| `player_live` | CANLI |
| `cd_player_live_state` | Canlı yayın, %1$s |
| `player_meta` | %1$s · %2$s · %3$s (Bölge · Tür · Seviye) |
| `cd_now_playing_full` | Şu an çalan: %1$s |
| `player_today_live` | Bugün %1$s / %2$s |
| `player_goal_over` | Hedef tuttu ✓ · +%1$s fazla |
| `player_counter_note` | Sayaç yalnız ses çalarken ilerler |
| `cd_prev_station` | Önceki istasyon: %1$s |
| `cd_next_station` | Sonraki istasyon: %1$s |
| `player_sleep` | Uyku |
| `player_sleep_active` | ☾ %1$s |
| `player_sleep_fading` | ☾ Ses azalıyor |
| `player_close` | Kapat |
| `cd_player_close` | Oynatmayı kapat |
| `status_buffering` | Arabelleğe alınıyor… |
| `status_interrupted` | Bekleniyor · başka bir ses çalıyor |
| `status_error_station` | Bu istasyona bağlanılamadı |
| `player_retry` | Yeniden dene |
| `snackbar_playback_closed` | Oynatma kapatıldı |
| `snackbar_undo` | Geri al |
| `cd_action_open_player` | Oynatıcıyı aç |
| `cd_mini_player_hint` | Oynatıcıyı açmak için iki kez dokunun |

(Mevcut `status_retrying`, `status_waiting_network`, `sleep_*`, `cd_sleep_remaining` aynen kullanılır.)

---

## 9. Doğrulama senaryoları (Ajan 4'ün B1 sonrası kontrol listesi)
1. Çalmayan istasyona dokun → çalar + açık. Çalan istasyona dokun → akış kesilmeden açılır.
2. ⌄, tutamaç, geri hareketi (predictive) ve aşağı sürükleme ile küçült. Tam görünümden hızlı fırlatma oynatmayı **kapatmamalı**.
3. Mini'yi aşağı kaydır → Snackbar 6 sn → "Geri al" aynı istasyonu çalar. TalkBack'te "Oynatmayı kapat" özel eylemi.
4. Uçak modu: Çalıyor → "Bağlantı koptu · yeniden bağlanıyor (n/m)" → "İnternet yok…". Saniyeler durur, "Sayaç yalnız…" notu görünür. Uçak modu MUTLAKA kapatılır.
5. ⏭ ile 3 hızlı geçiş → yalnız sonuncusu bağlanır, adlar anında değişir. Kilit ekranındaki ⏭ ile aynı sıra.
6. Podcast çalarken mini → PlayerActivity. Sayfa yukarı çekilmiyor.
7. Bildirim/medya kartı (canlı) → sayfa açık. "Devam et" bildirimi gövdesi → çalmaya başlar + açık. Hatırlatma "Dinlemeye başla" → açık. Kutlama → kapalı.
8. Döndürme (açıkken/kapalıyken), "Etkinlikleri tutma" + `am kill`.
9. `font_scale` 1,3 ve 2,0; yatay; 11 paletten en az Bordo/Grafit, açık + koyu.
10. TalkBack: odak "Şu an çalıyor"a gidiyor, arkadaki liste okunmuyor, hedef bloğu saniyede bir konuşmuyor. Accessibility Scanner'da 48dp ve kontrast uyarısı yok.

## 10. PM'in vermesi gereken kararlar
1. **⏮/⏭ sırası:** seçili bölge filtresine mi uyar (önerim), yoksa 17 istasyonun tümünde mi döner? Kilit ekranıyla aynı olmalı.
2. **Mini'deki ☾ düğmesi** kaldırılsın mı (önerim: evet, yalnız gösterge kalsın), yoksa kalsın mı?
3. **Kaydırarak kapatma + Geri al** B1'de radyoda kesin. Podcast mini'sinde de olsun mu? (Ajan 5'in kapsam/kredi yanıtına bağlı; yanıt olumsuzsa B2'ye.)
4. **B1'de podcast:** sayfa kilitli + PlayerActivity (önerim). Yoksa basit podcast görünümü mü?
5. **Hedef bloğu saniyeli** gösterilsin mi (önerim: evet, yalnız sayfada)? Dokunulamaz mı kalsın?
6. **Bildirim/medya kartı/"Devam et"/hatırlatma eylemi sayfayı açık mı getirsin** (önerim: evet; kutlama ve hatırlatma gövdesi kapalı)? V5-61'in B1'e alınması.
7. ⋮ menüsünün B1'de olmaması (önerim) ve sağ yuvanın B2'ye bırakılması.
