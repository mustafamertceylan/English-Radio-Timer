# Tur 6 — Yapay zekâ destekli kelime kartları: araştırma ve öneri

Tarih: 2026-12-09. Durum: **taslak, ürün sahibinin kararı bekleniyor** (kod yazılmadı). Ürün sahibi kartın arka yüzü önerisini (§3) beğendi; sağlayıcı olarak ücretsiz seçenek istiyor (§6.5).

## 0. Ürün sahibinin geri bildirimi (ilk ön gösterime)

İlk ön gösterimdeki kart çok zahmetliydi: anlamı elle yazmak gerekiyordu ve kart, kelimeyi yeterince anlamaya yetmiyordu. İstenenler:

1. **Otomatik kelime haznesi.** Dinlenen bölümün metninden ya da yayıncının verdiği kelime listesinden kartlar kendiliğinden oluşsun.
2. **Zengin kart arka yüzü:**
   - Türkçe anlam.
   - Kelimenin en az 5 farklı cümlede kullanımı ve bu cümlelerin Türkçesi.
   - Aynı kökten gelen kelimeler ve anlamları.
   - Hafıza ipucu (memory trick). Örnek: skirt → "eteğini **sıkı ört**".
3. **İçeriği yapay zekâ hazırlasın.** Kelime ve metin API ile gönderilsin, içerik geri gelsin.
4. **Beğenilmezse yeniden yaptırılabilsin.** Çeviri ya da açıklama beğenilmezse düzeltme istenebilsin.

## 1. Kaynaklar ne veriyor? (kelime listesi var mı?)

| Dizi | Yayıncının kelime listesi | Ne yapılır |
|---|---|---|
| 6 Minute English (BBC) | **Var.** Sayfada tanımlı sözlük bölümü var (ör. `cat-o'-nine-tails` + tanım). Ayrıca bölüm sonundaki özette kalın yazılmış terimler ve tanımları geçiyor (`eating for two … means to be pregnant`). Test fixture'ı `6me_2024.html`'de görülüyor. | Liste ayrıştırılır. Yapay zekâ seçim yapmaz, yalnız kartı zenginleştirir. |
| The English We Speak, BBC For Work | Var (bölüm tek bir deyimi ya da birkaç ifadeyi işliyor, sayfada kalın). | Aynı yol. |
| Simple English News Daily, Easy English, Quiet English, Down to Business | Yok. DTBE'nin PDF'leri ve kelime bölümleri ücretli üyelikte. | Metinden yapay zekâ seçer. |
| Short Wave, Planet Money, Up First (NPR) | Yok. Metin doğal konuşma. | Metinden yapay zekâ seçer. |
| Radyo | Metin yok. | Yalnız elle ekleme: kelimeyi yazarsın, gerisini yapay zekâ doldurur. |

Şu an `TranscriptParser` kalın bilgisini atıyor. BBC listesi için ayrıştırıcıya küçük bir ek gerekir (sözlük bölümü + kalın terimler).

## 2. Önerilen sistem: bütün akış

```
Bölüm tamamlanır (ya da %50 dinlenir)
   │
   ├─ BBC: yayıncının listesi ─────────────┐
   └─ Diğerleri: metin → YZ "seçici" ──────┤   (seviyene göre 6–10 öğe: kelime, phrasal verb, deyim
                                           │    + metindeki cümlenin yeri)
                                           ▼
              Yerel eleme: zaten kartı olan / "biliyorum" dediğin / çok temel kelimeler düşer
                                           ▼
              YZ "kart yazarı" (yapılandırılmış JSON): Türkçe, 5+ örnek, aynı kök, hafıza ipucu
                                           ▼
              Room'a kaydedilir → "Bu bölümden 8 yeni kelime" (gelen kutusu)
                                           ▼
              Günlük yeni kart sınırı (ör. 10) ile tekrar kuyruğuna girer
```

Önemli noktalar:

- **Elle ekleme tek dokunuş.** Metinde kelime seç → "Kelime kartına ekle" → kart hemen "hazırlanıyor…" olarak oluşur, birkaç saniyede dolar. Alan doldurma yok. İnternet yoksa sıraya girer, bağlantı gelince hazırlanır.
- **Gelen kutusu, sel değil.** Otomatik eklenen kelimeler önce "Yeni kelimeler" listesine düşer. Tanıdıklarını "Biliyorum" ile tek dokunuşla atarsın; gerisi kendiliğinden deftere geçer. Günlük yeni kart sınırı tekrarın birikip bıktırmasını önler (Anki'deki "günde yeni kart" mantığı).
- **Bağlam korunur.** Her kartta podcast'teki gerçek cümle ve anı (dizi · dakika) durur. "Cümleyi dinle" o anı çalar. Aynı kelime başka bölümde yine geçerse karta ikinci bağlam olarak eklenir, yeni kart açılmaz (kart **kök biçim** ile tutulur: ran/running → run).
- **Tekrar internetsiz çalışır.** İçerik bir kez üretilip telefonda saklanır. Örnek cümlelerin ve kelimenin okunuşu için Android'in kendi seslendirmesi (TextToSpeech) kullanılabilir: ücretsiz ve internetsiz.

## 3. Kartın içeriği (yapay zekâdan istenecek yapı)

Yapay zekâya serbest metin değil **JSON şeması** verilir (API'nin yapılandırılmış çıktı özelliği; yanıt şemaya uymak zorunda, ayrıştırma hatası olmaz).

| Alan | İçerik | Not |
|---|---|---|
| `lemma`, `pos`, `ipa`, `cefr` | kök biçim, tür (isim/fiil…), okunuş, yaklaşık seviye | |
| `meaning_in_context` | **Podcast'teki cümlede** ne demek (Türkçe) + cümlenin Türkçesi | En önemli alan: kelimenin çok anlamı olabilir, önce duyduğun anlam |
| `meanings_tr` | diğer yaygın anlamlar (1–3) | |
| `examples` | 5 cümle (farklı anlamlar ve kullanımlar, günlük + resmî), her biri Türkçesiyle | Podcast cümlesi bunlara 6. olarak eklenir |
| `family` | aynı kökten kelimeler: kelime, tür, Türkçe | **Yalnız gerçekten var olanlar**; yoksa boş liste (uydurma riskine karşı açık talimat) |
| `collocations` | sık birlikte kullanıldığı kalıplar (ör. *pinpoint the cause*) | İsteğe bağlı, kısa |
| `mnemonic` | 2–3 hafıza ipucu seçeneği; biri seçili | Aşağıda §4 |
| `pitfall` | Türk öğrencilerin sık hatası / yanlış arkadaş | Varsa |

## 4. Hafıza ipucu: araştırma ne diyor?

- Senin "skirt → eteğini sıkı ört" örneğin, literatürdeki **anahtar kelime yöntemi** (keyword method; Atkinson & Raugh, 1975). İngilizce kelimeye ses olarak benzeyen bir Türkçe parça bulunur ve anlamla bir sahnede birleştirilir. Yabancı kelimenin anlamını hatırlamada iyi sonuç verdiği çok kez gösterildi. Tek başına uzun süre kalıcılığı sınırlı; **aralıklı tekrarla** birlikte güçlü. Bizim kurgu tam da bu.
- Büyük dil modelleriyle otomatik anahtar kelime ipucu üretimi üzerine çalışmalar var (ör. Lee & Lan 2023; Balepur vd. 2024, "SMART"). Ortak bulguları şu: model ipucu üretebiliyor ama bir kısmı zorlama ya da tuhaf oluyor, ve **öğrencinin seçebilmesi** sonucu iyileştiriyor. Bu yüzden öneri:
  - Her kelimeye **3 ipucu** birden üretilir. Kartta biri gösterilir, "başka ipucu" ile diğerlerine geçilir. Tek istekte üç tane üretmek, art arda üç kez yeniden üretmekten ucuz.
  - İpucu türleri karışık olur: ses benzerliği (sıkı ört), Türkçeyle bağlantı, kökten ipucu, kısa sahne.
  - İpucu Türkçe olur ve tek cümleyi geçmez.

## 5. Beğenmediğin içeriği düzeltme sistemi

Üç katman öneriyorum. En ucuzu ve en hızlısı önce:

1. **Bölüm bölüm yeniden üret.** Kartın her bölümünde (Türkçe anlam · örnekler · aynı kök · hafıza ipucu) ⋮ menüsünde "Yeniden yaz" bulunur. Yalnız o bölüm yeniden üretilir; ucuzdur ve kartın beğendiğin kısımları bozulmaz.
2. **Notla yeniden üret.** "Yeniden yaz" bir not alanı açar: "anlam yanlış, burada 'tam yerini bulmak' demek", "örnekler daha günlük olsun", "ipucu daha komik olsun". Yapay zekâya kelime + bağlam + mevcut bölüm + notun gider.
3. **Elle düzenle.** Her alan elle düzeltilebilir. Elle düzenlenen alan "elle" işaretlenir ve sonraki yeniden üretimlerde **ezilmez**.

Ek olarak:

- **Sürüm geçmişi.** Her üretim saklanır; "Önceki sürüme dön" ile geri dönülür. Yeniden üretim hiçbir şeyi kaybettirmez.
- **Stil notları (kalıcı tercih).** Aynı türden düzeltmeyi sık yapıyorsan ("ipuçları kısa olsun", "örneklerde iş İngilizcesi olsun"), bu not Ayarlar'daki "Kart tercihlerim"e eklenebilir. Sonraki bütün kartlar buna göre yazılır.
- Yanlış bulduğun içerik için "Bu yanlış" işareti. Sayısı ileride model ya da yönerge değişikliğinin işe yarayıp yaramadığını ölçmek için kullanılır.

## 6. Yapay zekâ servisi: model, maliyet, anahtar

### 6.1 Model ve maliyet (Anthropic Claude API, 2026-11 liste fiyatları, 1M token başına)

| Model | Girdi | Çıktı | Kart başına* | 500 kart/ay* | Bölüm seçimi başına** |
|---|---|---|---|---|---|
| Claude Opus 5.5 | $4 | $20 | ~$0,027 | ~$14 | ~$0,03 |
| Claude Sonnet 5.5 | $2 | $10 | ~$0,014 | ~$7 | ~$0,015 |
| Claude Haiku 5.5 | $0,10 | $0,50 | ~$0,0007 | ~$0,35 | ~$0,001 |

\* Varsayım: ~800 token girdi, ~1200 token çıktı (düşünme dahil). Günde 2 bölüm × 8 kelime ≈ 500 kart/ay.
\*\* Varsayım: ~5000 token metin girdisi, ~500 token çıktı.

- Acil olmayan toplu üretim **Batch API** ile yapılabilir (%50 ucuz, sonuç birkaç dakika ile 24 saat içinde). Örnek: geçmiş bölümlerden kart çıkarmak.
- Sabit yönergeler için **prompt önbelleği** kullanılır; girdi maliyeti daha da düşer.
- **Kaliteyi ölçmeden model seçmeyelim.** Öneri: 20 kelimelik bir deneme seti hazırlanır (kolay, deyim, phrasal verb, çok anlamlı kelimeler karışık). Üç modelin çıktıları isimsiz olarak yan yana gösterilir, sen puanlarsın. Toplam maliyet birkaç sentin altında. En zor kısım Türkçe hafıza ipucunun doğallığı; modeller arasındaki fark en çok orada görünür. Karar sende: kalite farkı küçükse ucuz model, büyükse güçlü model. Karma da mümkün: seçici ucuz modelle, kart yazarı güçlü modelle.

### 6.2 API anahtarı: güvenlik

- **API anahtarı APK'nın içine gömülmez.** APK'dan kolayca çıkarılır ve anahtarın sahibine fatura çıkarabilir.
- **Öneri (kişisel kullanım): kendi anahtarın.**
  - Anahtarı console'da sen oluşturursun ve aynı yerde **aylık harcama sınırı** koyarsın (ör. $5).
  - Ayarlar → "Yapay zekâ anahtarı" alanına yapıştırırsın.
  - Anahtar telefonda Android Keystore ile şifreli saklanır, yedeğe ve loglara girmez.
  - Bu yol için ek sunucu gerekmez.
- **İleride uygulama başkalarıyla paylaşılırsa:** araya küçük bir sunucu (ör. Cloudflare Worker) konur. Anahtar sunucuda durur, kullanıcı başına sınır uygulanır. Şimdilik gerek yok.

### 6.3 Gizlilik

Gönderilen yalnız kelime, podcast cümlesi ve bölüm metnidir (kamuya açık içerik). Kişisel veri, dinleme geçmişi ya da hedefler gönderilmez. Ayarlarda bunu söyleyen bir satır ve özelliği tamamen kapatan bir anahtar olur.

### 6.4 Uygulama tarafı (teknik)

- Anthropic'in resmî **Java SDK**'sı denenir. Android'de çalışması, R8 ve APK boyutu (şu an 3,2 MB) için önce küçük bir deneme yapılır. Sorun çıkarsa yol yeniden değerlendirilir.
- İstekler `networkIO` üzerinden; sıra `ai_jobs` tablosunda tutulur. Uygulama kapanırsa iş kaybolmaz. Wi-Fi tercihine uyulur; ölçülü ağda istek küçük olduğu için sorulmaz.
- Hata ya da zaman aşımında yeniden denenir. Kart "hazırlanamadı · yeniden dene" olarak kalır, tekrarı engellemez.

### 6.5 Ücretsiz seçenekler (ürün sahibinin ilk tercihi: ücretsiz)

Araştırma 2026-12-09'da yapıldı. Ücretsiz kotalar sık değişiyor ve kaynaklar birbirini tutmuyor; sayılar anahtar alındıktan sonra AI Studio'da doğrulanmalı.

| Seçenek | Durum | Değerlendirme |
|---|---|---|
| **Gemini API ücretsiz katmanı** (Google AI Studio anahtarı, faturalama hesabı yok) | Var. 2026 sonu üçüncü taraf ölçümleri: Flash modellerinde ~20 istek/gün, Flash-Lite'ta ~500 istek/gün, Pro modelleri ücretsiz değil. Kota proje başına, gece yarısı Pasifik saatinde (TR 11:00) sıfırlanıyor. | **Önerilen.** Faturalama bağlanmadığı için para çekilemez. Ücretsiz katmanda gönderilen içerik Google'ın ürün geliştirmesinde kullanılabilir; bizim içerik kamuya açık podcast metni olduğu için kabul edilebilir. |
| Google arama "AI Mode", Gemini uygulaması | Tüketici ürünü, API'si yok. | Uygulamadan kullanılamaz. |
| Telefonda çalışan Gemini Nano (ML Kit Prompt API) | Yalnız listedeki cihazlarda (Pixel 10, bazı Samsung/vivo, Xiaomi 14T Pro/15/17 serisi). | Redmi `23021RAAEG` listede yok. |
| Telefona model indirme (Gemma, MediaPipe) | Mümkün, internetsiz çalışır. | Yüzlerce MB–birkaç GB indirme ve zayıf Türkçe yaratıcılık (hafıza ipucu). Önerilmez. |
| OpenRouter `:free` modelleri, Groq, Mistral Experiment, Cerebras, GitHub Models | Ücretsiz, kotalı (ör. OpenRouter ~50 istek/gün kredisiz). Modeller sık kaldırılıyor; çoğunda içerik eğitimde kullanılabilir. | Yedek sağlayıcı olarak uygun. |
| Ücretsiz sözlük verisi: Tatoeba (İng–Tr cümle çiftleri, CC BY), Wiktionary/kaikki (çeviri, türetilmiş kelimeler, CC BY-SA) | İnternetsiz, sınırsız, uydurma riski yok. | Hafıza ipucu ve bağlamdaki anlam için yine YZ gerekir. İleride "gerçek örnek cümle" katmanı olarak eklenebilir. |

**Kotaya göre tasarım değişikliği.** Kelime başına bir istek yerine **bölüm başına tek istek** atılır: seçim ve o bölümün 6–10 kartı aynı yanıtta gelir. Günde 2 bölüm ≈ 2 istek eder; böylece Flash'in ~20/gün kotası bile yeter. Elle eklenen kelimeler gün içinde biriktirilip tek istekte gönderilebilir. Kalan istekler yeniden yazdırmalar için kullanılır.

Kota dolarsa işler `ai_jobs` sırasında bekler ve kota sıfırlanınca (TR 11:00) kendiliğinden gönderilir. Uygulama günlük sayacı gösterir: "Bugün 3/20 YZ isteği".

**Sağlayıcıdan bağımsız katman.** Yönerge ve JSON şeması ortaktır. Sağlayıcı (Gemini / OpenRouter / ileride ücretli Claude) Ayarlar'dan seçilir. Ücretsiz katman kalkarsa ya da kalite yetmezse yalnız sağlayıcı değişir.

## 7. Veri modeli (Room v2, gerçek Migration ile)

| Tablo | Alanlar (özet) |
|---|---|
| `word_cards` | id, lemma (tekil), pos, durum (yeni/öğreniliyor/öğrenildi/biliyorum), eklenme, kaynak türü (bbc/yz/elle) |
| `card_contexts` | card_id, show_id, episode_id, start_ms, cümle, cümlenin Türkçesi |
| `card_versions` | card_id, bölüm (anlam/örnek/kök/ipucu/tümü), JSON, model, not, tarih, geçerli mi, elle mi |
| `card_reviews` | card_id, sonraki tarih, aralık, ardışık bilme, hata sayısı, son not |
| `ai_jobs` | tür (seç/kart/bölüm yenile), girdi, durum, deneme sayısı, hata |
| `card_prefs` | kalıcı stil notları |

`fallbackToDestructiveMigration` aynı turda kaldırılır. Geçiş room-testing ile test edilir ve bütün dinleme geçmişinin korunduğu doğrulanır.

## 8. Tekrar düzeni

Kart zenginleştikçe tekrar ekranında **ön yüz sade** kalır: kelime + podcast cümlesi + dinle. Arka yüz bölümlere ayrılır: Türkçe → hafıza ipucu → örnekler (Türkçeleri dokununca açılır) → aynı kök. Uzun içerik kaydırılır.

Aralıklar için iki seçenek var:

- **Basit merdiven** (1–3–7–16–35 gün). Bilemedim başa döndürür.
- **FSRS.** Anki'nin bugünkü varsayılanı, açık kaynak; her kelime için hatırlama olasılığını tahmin eder ve daha az tekrarla aynı kalıcılığı hedefler.

Öneri: ilk sürümde merdiven, veri biriktikten sonra FSRS. Tablo şeması ikisine de uygun kurulur.

## 9. Ürün sahibine sorular

1. ~~Model~~ → Ürün sahibi **ücretsizi** tercih etti (2026-12-09): Gemini API ücretsiz katmanı + sağlayıcıdan bağımsız katman. Kalite, 20 kelimelik denemeyle ücretsiz modeller (Gemini Flash / Flash-Lite, gerekirse bir OpenRouter modeli) arasında ölçülecek.
2. **API anahtarı:** Google AI Studio'dan (faturalama bağlamadan) alınan anahtar Ayarlar'a girilecek.
3. ~~Otomatik ekleme~~ → **Gelen kutusu** + "Biliyorum" ile eleme (2026-12-09). Günlük yeni kart sınırı varsayılan 10, Ayarlar'dan 5/10/15/20.
4. ~~Tetik~~ → Kelimeler bölüm **tamamlanınca** çıkarılır (2026-12-09).
5. ~~Aralıklar~~ → **Merdiven** 1–3–7–16–35 gün (2026-12-09); FSRS sonraya.

Ön gösterim v2 (2026-12-09): https://claude.ai/artifact/AH1JVQikLwQFGVS4wK6f7M — 7 ekran: tek dokunuşla yakalama, bölüm sonu, gelen kutusu, zengin tekrar kartı, kart ayrıntısı (yeniden yaz / elle düzenle / önceki sürüm), Bugün kartı + defter, Ayarlar › Yapay zekâ. Açık kalanlar: radyoda "+ Kelime", anlama puanı (1–5) ve favorilerin bu turda kalıp kalmayacağı.

Kararlardan sonra ön gösterim yeni kart yapısına göre yenilenir (gelen kutusu, zengin arka yüz, "Yeniden yaz" + not, sürüm geçmişi), sonra kodlamaya geçilir.
