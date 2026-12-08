# English Radio Timer (Radyo Zamanlayıcı)

> An Android app for learning English by listening: live English radio from around the world plus podcasts with synced transcripts, with a daily listening goal you can track. The interface is in Turkish.

İngilizce öğrenmek için dünyanın farklı bölgelerinden **17 İngilizce radyo istasyonunu** ve **10 metinli podcast dizisini** dinleten bir Android uygulaması. Uygulama **günlük dinleme hedefini** takip eder; varsayılan hedef 4 saattir ve isteğe bağlı olarak hafta sonu için ayrı bir hedef konabilir.

**Sürüm:** 1.6.0 · **Android:** 7.0+ (API 24) · **Arayüz dili:** Türkçe

<p align="center">
  <img src="docs/screenshots/ana-ekran-radyo.png" width="240" alt="Ana ekran: Bugün kartı ve radyo istasyonları">
  <img src="docs/screenshots/radyo-oynatici.png" width="240" alt="Canlı radyo oynatıcısı">
  <img src="docs/screenshots/podcast-senkron-metin.png" width="240" alt="Senkron metinli podcast oynatıcısı">
</p>
<p align="center">
  <img src="docs/screenshots/podcast-sekmesi.png" width="240" alt="Podcast sekmesi: seviye grupları">
  <img src="docs/screenshots/takvim.png" width="240" alt="Çalışma takvimi ve haftalık özet">
  <img src="docs/screenshots/tema-paletleri.png" width="240" alt="Ayarlar: renk paletleri ve seviye">
</p>

## Özellikler

### Canlı radyo
- 17 istasyon, 6 bölgede: Britanya, Kuzey Amerika, İrlanda, Okyanusya, Afrika ve Asya.
  - Örnekler: BBC World Service, BBC Radio 4, LBC, NPR, WNYC, KEXP, CBC Radio One, RTÉ, ABC, RNZ, SAfm, CNA938, C-SPAN.
- Bölge filtreleri ve "Son çalınan" listesi.
- Her istasyonda tür ve yaklaşık seviye (ör. "Haber · ~B2–C1").
- Destekleyen istasyonlarda o an çalan parçanın adı.
- Bağlantı koparsa otomatik yeniden bağlanma: 5 deneme; ağ gelince hemen devam eder.
- Sayaç yalnızca ses gerçekten çalarken ilerler.

### Metinli podcast'ler
- 10 dizi:
  - BBC: 6 Minute English, The English We Speak, Learning English For Work.
  - Senkron metinli: Simple English News Daily, Easy English Podcast, Quiet English with Jacque, Down to Business English.
  - NPR: Short Wave, Planet Money, Up First.
- **Senkron metin:**
  - Çalan paragraf vurgulanır ve metin otomatik olarak takip edilir.
  - Bir paragrafa dokununca oradan çalar.
  - Uzun basınca metin seçilir; seçili metin kopyalanabilir ya da sistem çevirisine gönderilebilir.
- Diğer oynatıcı özellikleri:
  - ⟲10 / ⟳10 düğmeleri.
  - Hız: 0,75×, 0,9×, 1× ve 1,25×.
  - Yazı boyutu ayarı.
  - Uyku zamanlayıcı.
- Bölümler Wi-Fi'de indirilip çevrimdışı dinlenebilir.
- Diziler seviye gruplarına ayrılır (Kolay / Orta / İleri). "Seviyem" ayarına uyan diziler önce gelir.
- **Dinleme süresi kuralı:** Bölüm tamamlanınca, yani en az %90'ı dinlenip son 30 saniyesine gelinince, yavaşlatılmamış içerik süresi günlük toplama bir kez eklenir. Aynı bölüm günde en fazla 2 kez sayılır.

### Oynatıcı
- Spotify tarzı sürüklenebilir alt sayfa: küçük oynatıcı ile tam görünüm arasında geçiş yapılır.
- Küçük oynatıcıyı kaydırarak kapatma, 5 saniye içinde "Geri al".
- Bildirimde ve kilit ekranında medya kontrolleri.
  - Android 13+ / HyperOS medya kartında: canlı radyoda Uyku, ⏮, ⏯, ⏭; podcast'te Hız, ⟲10, ⟳10.
- Bluetooth ve kulaklık tuşları.

### Hedef ve istatistik
- **Bugün kartı:** hedef halkası, kalan süre ve seri (art arda hedefin tutulduğu gün sayısı).
- **Haftalık özet:** son 7 günün çubuk grafiği, ortalama ve önceki haftaya göre değişim.
- **Takvim:** hedefin tutulduğu günler yeşil, tutulmadığı günler kırmızı; bir güne dokununca ayrıntısı açılır.
- Hedefe ulaşınca kutlama bildirimi.
- İsteğe bağlı günlük hatırlatma: hedef tutulmadıysa seçilen saatte bildirim gönderir.

### Görünüm
- 11 renk paleti (Zümrüt, Okyanus, Lavanta, Grafit vb.), her biri açık, koyu ve sistem modunda.
- Bütün paletler metin kontrastı için test edildi (WCAG ≥ 4,5:1).
- Ekran okuyucu (TalkBack) için açıklamalar ve erişilebilirlik eylemleri.

## Teknoloji

| | |
|---|---|
| Dil | Java 11 |
| Derleme | Gradle (Kotlin DSL), AGP 8.10, `compileSdk`/`targetSdk` 35, `minSdk` 24 |
| Oynatma | Media3 1.9.4 (ExoPlayer, HLS, MediaSession), foreground service |
| Veri | Room 2.6 (günlük dinleme kayıtları), JSON dosyaları (podcast önbelleği ve bölüm durumu) |
| Arayüz | Material Components 1.12, `core-splashscreen` |
| Test | JUnit, 276 birim testi |

Takvim ızgarası ve ağ katmanı için harici kütüphane kullanılmadı. RSS, VTT/SRT ve BBC/NPR metin ayrıştırıcıları projenin kendi kodu.

## Derleme

```bash
# Proje kökünden (Android Studio'nun JDK'sıyla)
./gradlew assembleDebug            # debug APK
./gradlew testDebugUnitTest        # birim testleri
./gradlew lintDebug                # lint
./gradlew assembleRelease          # R8 küçültmeli release APK
```

APK'lar `app/build/outputs/apk/` altında oluşur.

## Proje yapısı

- `app/src/main/java/com/example/radio_timer/`:
  - `RadioService`: oynatma, sayaç, MediaSession ve bildirimler.
  - `MainActivity` ve `PlayerSheetController` / `PodcastPlayerController`: arayüz.
  - Saf kural sınıfları (`PlaybackDecisions`, `EpisodeProgressMath`, `GoalRules` …): birim testli iş kuralları.
- `docs/`: tasarım ve karar belgeleri, doğrulama raporları.
- `tools/`: palet temalarını üreten betik (`gen_palettes.py`).
- `CLAUDE.md`: ayrıntılı dosya haritası, servis ve arayüz sözleşmesi, değişiklik günlüğü.

## Notlar

- BBC ve diğer kaynakların ses dosyaları ile metinleri yalnızca cihazda önbelleğe alınır ve yeniden dağıtılmaz. Uygulama kişisel, ticari olmayan öğrenme amaçlıdır.
- Ekran görüntüleri Redmi telefonda (Android 15, HyperOS), Okyanus paleti ve koyu modla alındı.
