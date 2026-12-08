# Radio_Timer — İngilizce Öğrenimi İçin Öneri Raporu

Tarih: 2026-11-26 · Hazırlayan: Ajan 1 (Proje Yöneticisi)
Girdi: Ajan 4 (pedagoji/kullanışlılık önerileri L1–L14), Ajan 5 (teknik fizibilite).

## 1. Teşhis: Uygulama bugün ne yapıyor, ne eksik?

Uygulama bugün **maruz kalma süresini** iyi ölçüyor: sayaç, hedef, seri, takvim ve hatırlatma. Dil öğrenimi açısından ise iki büyük boşluk var:

1. **Girdi çoğu zaman anlaşılır değil.** 6 istasyonun hepsi doğal hızda ve yaklaşık C1 düzeyinde; KEXP büyük ölçüde müzik çalıyor. Dil öğreniminde en çok "seviyenin biraz üstündeki" anlaşılır girdi işe yarar (i+1). A2–B2 seviyesindeki bir öğrenci için bugünkü içeriğin önemli kısmı gürültü.
2. **Dinleme pasif kalıyor.** Kaçırılan cümleyi tekrar dinlemenin, duyulan kelimeyi not almanın, tekrar etmenin ve ne kadar anlaşıldığını ölçmenin hiçbir yolu yok.

## 2. Öneriler

### A. Hızlı kazanımlar (küçük iş, veritabanı değişikliği yok)

| # | Öneri | Öğrenmeye katkısı | Kullanıcı ne görür | Efor | Teknik hüküm |
|---|---|---|---|---|---|
| L1 | İstasyon zorluk ve içerik etiketi | Kullanıcı seviyesine uygun kaynağı seçebilir | Satırda "Konuşma · C1", KEXP için "Müzik ağırlıklı" | S | Yapılabilir |
| L2 | Seviye seçimi + önerilen istasyon | Kullanıcıyı anlaşılır girdiye yönlendirir | Ayarlar'da "İngilizce seviyen: A2 · B1 · B2 · C1"; ana ekranda "Seviyene uygun: …" | S | Yapılabilir |
| L3 | "Şu an ne çalıyor" | Konuyu bilmek, dinlerken bağlamdan tahmin etmeyi kolaylaştırır | Kartta ve bildirimde program/parça adı, ör. "Newshour" | S | Yapılabilir. Hangi istasyonların bu bilgiyi gönderdiği cihazda doğrulanmalı |
| L4 | Aksan dağılımı | Farklı aksanlara maruz kalmak anlama esnekliğini artırır | Haftalık kartta "UK %72 · US %20 · CA %8" + "Biraz da Kanada aksanı dene" | S | Yapılabilir (prefs) |
| L11a | Sistem çevirisine gönderme | Anlam aramanın zahmetini azaltır | Başlığa ya da kelimeye uzun basınca "Çevir" (Google Çeviri vb. açılır) | S | Yapılabilir, bağımlılık yok |

### B. Çekirdek öğrenme özellikleri (orta iş)

| # | Öneri | Öğrenmeye katkısı | Kullanıcı ne görür | Efor | Ön koşul |
|---|---|---|---|---|---|
| **L6** | **Öğrenci içerikleri (podcast):** BBC "6 Minute English", VOA Learning English | **En büyük boşluğu kapatır:** yavaş, net, kelime açıklamalı ve transkriptli anlaşılır girdi | "Öğrenci içerikleri" sekmesi, bölüm listesi; oynatırken **⟲ 10 sn**, **hız 0.75× / 1× / 1.25×**, **"Transkripti aç"**. Süre aynı günlük hedefe eklenir | M | Ağ; feed URL'leri doğrulanmalı; yalnız akış (indirme yok) |
| L5 | Odaklı dinleme + "Ne kadarını anladın?" (1–5) | Aktif dinleme pasiften çok daha verimli; öz-değerlendirme ilerlemeyi görünür kılar | "Odaklı dinle (15 dk)" düğmesi; bitince 1–5 puan; takvimde "Odaklı 45 dk · Anlama 3,4"; anlama grafiği | M | Geçmiş ve grafik için veritabanı v2 |
| L7 | "Kelime yakala" | Bağlamda duyulan kelime, listeden ezberlenenden çok daha kalıcı | Kartta ve bildirimde "＋ Kelime"; kelime, istasyon ve saatle kaydedilir ("BBC · 21:14"); podcast'te o ana dönülebilir | M | Veritabanı v2 |
| L8 | Kelime defteri + aralıklı tekrar | Unutma eğrisine karşı en kanıtlanmış yöntem | "Bugün 8 kart tekrar bekliyor"; Bilemedim / Zorlandım / Bildim; akşam hatırlatmasında "…ve 8 kartın var" | M | L7 + veritabanı v2 |
| L9 | Odaklı dinlemeye ağırlık | Arka planda açık bırakmak yerine dikkatli dinlemeyi ödüllendirir | "Odaklı dinleme ×1,5 sayılsın" (varsayılan kapalı) | M | L5. **Öneri: bunun yerine ayrı bir "odaklı süre" göstergesi; hedef sayacı değişmesin** |

### C. Büyük / uzun vadeli

| # | Öneri | Efor | Teknik hüküm |
|---|---|---|---|
| L10 | Canlı radyoda geri sarma (son 15–30 sn) | CBC'de S, diğer 5 istasyonda L | CBC'de kısa bir pencereyle mümkün. Diğer istasyonlar için cihazda özel bir ses tamponu gerekir; riskli, ayrı bir deneme ister |
| L11b | Çevrimiçi sözlük (tanım, IPA, telaffuz) | S–M | Yapılabilir. Ücretsiz servisin hizmet garantisi yok ve aranan kelimeler dışarı gider |
| L12 | Shadowing (dinle → tekrar et → kendi sesini karşılaştır) | L | Podcast'ten sonra yapılabilir; mikrofon izni gerekir |
| L13 | Rozetler, seviye, haftalık rapor | L | L4, L5 ve L8'e bağlı |
| L14 | Otomatik canlı altyazı / transkript | XL | **Önerilmez.** Android, çalınan yayının sesini doğrudan tanıyamaz. Cihazda çalışan model ağır (40–150 MB, pil); bulut çözümü sunucu, maliyet ve gizlilik sorunu getiriyor. Transkript ihtiyacını podcast transkriptleri karşılıyor |

## 3. Ekip içi görüş ayrılığı ve karar

- **Ajan 4:** Podcast (L6) hemen Tur 4'te yapılsın, çünkü öğrenmeye katkısı en büyük olan özellik bu.
- **Ajan 5:** Podcast oynatıcıyı (geri sarma, hız, bölüm modu) değiştiriyor. Önce Media3 yükseltmesi (Tur 4) ve MediaSession (Tur 5) yapılmazsa aynı kod iki kez yazılır.
- **Karar (Ajan 1):** Tur 4 **iki aşamalı** olsun:
  1. Önce Media3 yükseltmesi. Yalnız sürüm güncellemesi, davranış değişmez.
  2. Ardından podcast kodu doğrudan yeni sürümün üzerine yazılır.

  Böylece kod bir kez yazılır ve öğrenmeye en çok katkı yapan özellik bekletilmez. Geri sarma ve hız gibi komutlar Tur 5'te MediaSession'a standart komutlar olarak doğal biçimde taşınır.

## 4. Önerilen yol haritası

| Tur | Tema | İçerik |
|---|---|---|
| **Tur 4** | **"Anlaşılır girdi"** | Media3 yükseltmesi → **L6 podcast'ler** (⟲ 10 sn, hız, transkript bağlantısı) + **L1** zorluk etiketleri + **L2** seviye seçimi + **L3** "şu an çalan" + **L4** aksan dağılımı + **L11a** sistem çevirisi |
| Tur 5 | MediaSession | Kilit ekranı ve kulaklık kontrolleri (podcast dahil), MIUI bildirimi, otomatik yeniden bağlanma, CBC'de geri sarma (L10a) |
| Tur 6 | **"Aktif öğrenme"** (veritabanı v2) | **L7** kelime yakala + **L8** aralıklı tekrar + **L5** odaklı dinleme/öz-değerlendirme + favoriler; sözlük (L11b). Tek ve test edilmiş geçiş; mevcut dinleme geçmişi korunur |
| Tur 7+ | İleri | Shadowing (L12), rozetler ve haftalık rapor (L13), canlı radyoda tam geri sarma (L10b) |

## 5. Senin vermen gereken kararlar

1. **Tur 4 paketi** bu haliyle uygun mu? Ya da önce kelime defterini mi (Tur 6'yı öne çekmek) istersin?
2. **Podcast süresi** günlük hedefe sayılsın mı? *Öneri: evet.*
3. **Yavaş hızda (0.75×) dinleme** gerçek geçen süre olarak sayılsın mı? *Öneri: evet.*
4. **Odaklı dinleme** hedefe ağırlıklı mı sayılsın, yoksa ayrı bir gösterge mi olsun? *Öneri: ayrı gösterge.*
5. **Podcast'ler** yalnız internetten mi çalınsın, yoksa indirme de olsun mu? *Öneri: yalnız akış (lisans ve depolama nedeniyle).*
6. Seviye etiketleri (A2–C1) ekibin tahmini olacak. "Yaklaşık" ibaresiyle gösterilmesi uygun mu?
