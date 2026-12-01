# Radio_Timer — İçerik Çeşitlendirme Raporu

Tarih: 2026-11-26 · Hazırlayan: Ajan 1 (Proje Yöneticisi)
Girdi:
- Ajan 4: öğrenme açısından değerlendirme
- Ajan 5: 2026-11-26'da Türkiye'den curl ile yapılan kaynak doğrulaması (ham çıktılar scratchpad'de)
- Ajan 2: arayüz önerisi

## 1. Teşhis
İçerik iki eksende dengesiz:
- **Aksan:** 6 istasyonun 5'i UK/US, iki podcast'in ikisi de BBC (yalnız İngiliz aksanı).
- **Seviye:** Canlı radyonun tamamı ~C1, podcast'lerin tamamı ~B1. Arada merdiven yok.

Türk bir öğrenci İngilizceyi çoğunlukla uluslararası ortamda kullanacak. Bu yüzden "Dünya İngilizceleri"ne maruz kalmak değerli.

## 2. Radyo: doğrulanmış adaylar (✅ = HTTPS, Türkiye'den çalışıyor)

| İstasyon | Bölge / aksan | Tür | ~Seviye | Teknik not |
|---|---|---|---|---|
| **BBC Radio 4** | UK (RP) | Konuşma: kültür, bilim, drama | B2–C1 | HLS (`a.files.bbci.co.uk …/nonuk/…/bbc_radio_fourfm.m3u8`) |
| **BBC Radio Scotland** | İskoçya | Haber/sohbet + müzik | C1 | HLS, aynı kalıp |
| **RTÉ Radio 1** | İrlanda | Haber/sohbet | B2–C1 | HLS + MP3 yedek |
| **Newstalk** | İrlanda | Tamamen konuşma | C1 | AAC |
| **ABC NewsRadio** | Avustralya | Haber | B2–C1 | HLS (yeni CDN; önceki ❌ çözüldü) |
| ABC Radio National | Avustralya | Belgesel/sohbet | C1 | HLS |
| **RNZ National** | Yeni Zelanda | Haber/belgesel | B2 | HLS (önceki ❌ çözüldü) |
| **SAfm** | Güney Afrika | Kamu yayını, konuşma | C1 | AAC 48k |
| **CNA938** | Singapur | Haber/iş | B2 | AAC, "şu an çalan" bilgisi var |
| CKNW | Kanada (Vancouver) | Talk | C1 | MP3, program adı geliyor |
| KCRW News24 | ABD | Kesintisiz haber | C1 | MP3 |
| C-SPAN Radio | ABD | Meclis/konuşma, yavaş ve net | B2–C1 | MP3 40k |
| BBC Radio 5 Live, Times Radio, talkSPORT | UK | Spor/haber sohbeti | C1 | HLS / AAC |
| Nigeria Info | Nijerya | Talk (yer yer Pidgin) | C1 | MP3 |

- **Çalışmayanlar:** Hindistan (All India Radio'nun akış parçaları 404 veriyor), Kenya (Capital FM müzik ağırlıklı, Radio Citizen Svahili), RFI/DW/VOA (canlı İngilizce radyo yok).
- **Bulgu:** Mevcut 4 Icecast istasyonu (BBC WS, LBC, NPR, WNYC) "şu an çalan" bilgisi (ICY) gönderiyor; bu bilgi kartta gösterilebilir.

## 3. Podcast: metinli adaylar

| Dizi | ~Seviye, aksan | Metin | Zaman damgası | Efor | Risk |
|---|---|---|---|---|---|
| **BBC Learning English For Work** | B1–B2, UK | BBC sayfası, mevcut ayrıştırıcıyla doğrulandı | Yok | Çok küçük (katalog girişi) | Düşük-orta |
| **Simple English News Daily** | A2–B1, UK, günlük ~7 dk | VTT (feed'de `podcast:transcript`) | **Var** | Zaman damgalı metin altyapısı gerekir | Orta (otomatik metin) |
| **Easy English Podcast (Oliver)** | B1, yavaş | SRT | **Var** | Aynı altyapı | Orta |
| **Footglish** | B1–B2, futbol temalı | SRT/VTT | **Var** | Aynı altyapı | Orta |
| NPR Short Wave (ve Planet Money, Up First) | B2–C1, **US** | npr.org metin sayfası | Yok | Yeni ayrıştırıcı (~1 gün) | **Orta-yüksek (NPR telif hakkı)** |
| This American Life | C1, US | Sayfada paragraf düzeyi zaman damgası | Var | Yeni ayrıştırıcı | **Yüksek (telif hakkı)** |

**Eklenemeyenler:**
- BBC Grammar ve Real Easy English: metin yalnız PDF'te.
- BBC Learning English from the News: sayfada yalnız özet var.
- TED: bağlantılar kırık.
- Popüler öğrenci podcast'lerinin çoğu (All Ears English, Luke's, ESLPod, Plain English…): metin ücretli ya da hiç yok.

**Zaman damgalı metnin getirdiği:**
- Çalan cümle metinde vurgulanır ve ekran onu takip eder.
- Cümleye dokununca o ana atlanır; elle kaydırılınca "Takip et" düğmesi çıkar.
- Tur 6'daki kelime kartları için kelime, geçtiği andaki bağlamla kaydedilebilir.

## 4. Arayüz önerisi (Ajan 2)
- **Radyo:** bölge başlıklı tek liste. Üstte kaymayan bölge chip'leri (Tümü · UK · US · İrlanda · AU/NZ · Afrika · Asya). Bayrak yerine iki harfli rozet ("IE", "AU"), çünkü emoji bayrak bazı cihazlarda bozuk görünüyor. Satırda "İrlanda · Haber · ~B2". Listenin en üstünde "Son çalınan". "Şu an çalan" bilgisi üst kartta. KEXP sonda, "Müzik ağırlıklı" etiketiyle.
- **Podcast:** seviye başlıklı dikey liste (Başlangıç A2–B1 / Orta B1–B2 / İleri C1). Kompakt kartlar; "Yeni", "Metinli" ve "Senkron metin" rozetleri; yarım bölüm için "Devam et ▶". Feed'ler önce önbellekten, sonra sırayla yüklenir.
- **Seviye seçimi:** Ayarlar'da A2 · B1 · B2 · C1 · Bilmiyorum. Listelerde yalnız sıralamayı etkiler, hiçbir içeriği gizlemez.

## 5. Önerilen paketler (ürün sahibi seçer)

| Paket | İçerik | Efor |
|---|---|---|
| **A. Dünya radyoları** | 8 yeni istasyon (Radio 4, Scotland, RTÉ, Newstalk, ABC, RNZ, SAfm, CNA938) + bölge grupları/chip'leri + rozetler + "şu an çalan" | M |
| **B. BBC For Work** | 3. BBC dizisi (mevcut ayrıştırıcı) | S |
| **C. Senkron metinli podcast'ler** | VTT/SRT altyapısı + Simple English News Daily + Easy English + Footglish + vurgulama/takip/dokununca atlama | L |
| **D. ABD aksanlı podcast** | NPR Short Wave (+ Planet Money) — telif riski | M |
| **E. Seviye ve keşif** | Seviye seçimi, podcast seviye grupları, "Yeni" rozeti, son çalınan | S–M |

Ekibin önerisi: **A + B + C + E**. D'nin ABD aksanı ihtiyacını şimdilik radyo karşılıyor (NPR, WNYC, KCRW, C-SPAN). Lisans riski yüzünden D ürün sahibinin onayına bağlı.
