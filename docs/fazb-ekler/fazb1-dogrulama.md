# Faz B1 doğrulaması (Ajan 5 — Denetçi)

Tarih: 2026-12-05 · Dal `tur3` @ `454c8cc` (`5f73993..HEAD`). Cihaz: Redmi c3368bbc (API 35, HyperOS, 3 tuşlu gezinme, koyu sistem modu). Kod değiştirilmedi.
Ekran görüntüleri ve dump'lar: `scratchpad/b1/`.

**Ölçüm yöntemi**
- Sayfa durumu `dumpsys activity top` ile okundu (playerSheet/miniPlayer/playerFull görünürlük bayrağı ve konumu). Bu yöntem güvenilir.
- `uiautomator dump`, sayfa açıkken sık sık "could not get idle state" verdi; saniyelik sayaç metni sürekli olay üretiyor. Çözüm `--compressed` + yeniden deneme. Ayrıntı: V5-76.

## Kod denetimi

| Konu | Sonuç |
|---|---|
| Sürükleme kapısı (`PlayerSheetBehavior.java:52-74`) | DOĞRU. Durum her ACTION_DOWN'da yeniden belirleniyor: açıkken yalnız `playerTopBar` içinden sürüklenir (torun dikdörtgeni `offsetDescendantRectToMyCoords` ile hesaplanıyor), kilitliyken hiç sürüklenmez. `isHideableWhenDragging=false`. |
| Geri tuşu + hideable (`PlayerSheetController.java:188-213`) | DOĞRU. hideable geçici kapatılıyor; geri çağrısı yalnız açıkken etkin (`:340`) ve yalnız genişleyebilen sayfada kayıtlı (`:213`). |
| peek/inset (`:285-311`) | DOĞRU. peek = mini'nin ölçülen yüksekliği + nav payı (cihazda 176+130 px; podcast ilerleme çubuğuyla 182+130). Sayfa köküne alt/yan pay, tam görünüme üst pay veriliyor; `setGestureInsetBottomIgnored(true)`. |
| OPEN_PLAYER tek kullanımlık (`MainActivity` `consumeOpenPlayer`) | DOĞRU. Extra intent'ten siliniyor. `savedInstanceState` varsa ve FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY ile açılışta yok sayılıyor; onNewIntent'te de işleniyor. |
| Request code'lar (`RadioService.java` rc 12/13/14) | DOĞRU. Canlı içerik intent'i rc 12 (OPEN), Devam et canlıda rc 13 (AUTO_PLAY+OPEN), bölümde rc 14 (PlayerActivity autoplay). Kutlama bildirimi rc 0'da ve OPEN taşımıyor. Hatırlatma rc 11'e (Dinlemeye başla) OPEN eklenmiş; gövde rc 10 açmıyor. |
| Aynı istasyona dokunma (`playStation`) | DOĞRU. Çalan/bağlanan istasyonda servise komut gitmiyor; duraklatılmış aynı istasyonda PLAY_STATION gidiyor ve servis devam ettiriyor (istenen davranış). |

## Cihaz test tablosu

| # | Test | Sonuç | Kanıt |
|---|---|---|---|
| 1 | Açılış: mini peek'te, liste dolgusu peek kadar, Bugün kartı | GEÇTİ | 01_main.png (son satır sayfanın üstünde bitiyor) |
| 2 | Başka istasyona dokunma → çalar + sayfa açılır | GEÇTİ | 02_tap_npr.png (NPR, "● CANLI · Çalıyor") |
| 3 | Çalan istasyona dokunma → yalnız açılır, duraklamaz | GEÇTİ | 07a |
| 4 | Açıkken içerikten aşağı sürükleme (yavaş, hızlı fırlatma, hedef kartı) → açık kalır | GEÇTİ | 04a/b/c_top |
| 5 | Tutamaçtan ve başlık satırından aşağı sürükleme → küçülür | GEÇTİ | 04d, 05b |
| 6 | Mini'yi yukarı sürükleme / yarıya kadar çekip bırakma → açılır | GEÇTİ (ayrıca V5-75) | 05a, 05c, 06c |
| 7 | ⌄ Küçült, mini gövdeye dokunma | GEÇTİ | 05e/f |
| 8 | ⏭ ×2 hızlı (birleştirme), ⏮ (Kuzey Amerika filtresi sırası) | GEÇTİ | 08a-c: C-SPAN → CBC; ⏮ → KCRW |
| 9 | Uyku 15 dk: tam görünümde "15 dk", mini'de "☾ 15 dk", açıklamada kalan süre | GEÇTİ | 09b, 09c_mini_sleep.png |
| 10 | ✕ Kapat → servis durur, sayfa küçülür, "Oynatma kapatıldı" mini'nin üstünde | GEÇTİ | 10a_close.png |
| 11 | Boştaki mini'ye dokunma → son istasyon çalar + açılır | GEÇTİ | 11a |
| 12 | Geri tuşu: açıkken küçültür, ikinci basışta ana ekrana çıkar | GEÇTİ | 11b. Predictive back animasyonu denenmedi (cihaz 3 tuşlu gezinmede). |
| 13 | Bölüm listesinde geri (sayfa kilitli) → listeden çıkar; boşta sayfa gizli | GEÇTİ | 28a (y=2400, HIDDEN) |
| 14 | Döndürme: açık durum korunur; yatayda iki sütun, içerik kaydırılır, aşağı kaydırma sayfayı kapatmaz | GEÇTİ (ayrıca V5-73) | 12b_land.png, 12c_land_scrolled.png, 13a |
| 15 | `am kill` (sayfa açık, servis yok) → açık geri gelir, boşta düzeni gösterilir | GEÇTİ (ayrıca V5-74) | 17a_after_kill.png |
| 16 | Palet değişimi (Okyanus → Zümrüt → Okyanus): edge-to-edge doğru, sayfa yeni paletle açılıyor | GEÇTİ | 18b, 18c. "Sayfa açıkken" yolu arayüzden erişilemiyor (V5-77). |
| 17 | Çalarken medya bildirimine dokunma → Main açılır, sayfa açık | GEÇTİ | 19c |
| 18 | OPEN tek kullanımlık: ardından uygulamayı yeniden açma → sayfa kapalı | GEÇTİ | 20a |
| 19 | Duraklatılmışken bildirime dokunma → çalmayı BAŞLATMAZ, sayfa açık | GEÇTİ | 21b ("Duraklatıldı") |
| 20 | Activity yokken (geri ile kapatılmış) bildirim → yeni örnekte sayfa açık | GEÇTİ | 30b |
| 21 | Hatırlatma "Dinlemeye başla": aynı extra ve bayraklarla `am start` benzetimi → çalar + açık | GEÇTİ (benzetim) | 22a. Gerçek alarm beklenmedi; receiver dışa kapalı. |
| 22 | Kutlama bildirimi açmamalı | YALNIZ KODLA DOĞRULANDI | rc 0, OPEN yok. Cihazda tetiklemek bugünün DB bayrağını kalıcı yapacağı için denenmedi. |
| 23 | Devam et (10 dk, canlı): servis 12:38:57'de kapandı; bildirime dokununca çalar + sayfa açık | GEÇTİ | 31b ("idle → connecting → playing") |
| 24 | Font 1.3: rozet 88dp, düzen sığıyor; ayar değişiminde sayfa açık kalıyor | GEÇTİ | 23a, 23b |
| 25 | Podcast çalarken: sayfa kilitli (sürükleme açmıyor), mini → PlayerActivity | GEÇTİ | 25c/d |
| 26 | Podcast çalarken istasyona dokunma → radyo çalar, canlı gelince sayfa açılır | GEÇTİ (ayrıca V5-71) | 26a_from_podcast.png |
| 27 | Bölüm listesinde radyo mini'si → Main, sayfa açık; listede sürükleme açmıyor | GEÇTİ | 27a-c |
| 28 | TalkBack odak taşıma | DENENMEDİ | V5-78 |
| 29 | Logcat FATAL/ANR/crash | TEMİZ | crash tamponu boş; uygulama pid'inde yalnız sistemin "FramePredict" hatası |

## Bulgular

| ID | Şiddet | Bulgu | Öneri |
|---|---|---|---|
| V5-70 | Bilgi (test ortamı) | 12:10'da cihaza gerçek bir telefon çağrısı geldi; bildirim panelinde "Cevapsız çağrı" görünüyor, yani çağrı yanıtlanmadı. Sistem medya oturumunu duraklattı (12:10:20 playing → paused). Test sırasındaki dokunuşlar uygulamaya gitti, çağrıyla ilgisi yok. Kişisel bilgi içeren bildirim panelinin ekran görüntüsünü sildim. | — |
| V5-71 | Orta | Podcast çalarken istasyona dokunulunca "Podcast duraklatıldı · 4:22" Snackbar'ı açılıyor. Snackbar sayfa açılmadan önce mini'ye çapalandığı için, sayfa açılınca **Uyku/Kapat düğmelerinin üstünde** kalıyor (~2 sn düğmeleri örtüyor). | Snackbar'ı `expandForStation`'dan sonra (sayfa EXPANDED'a yerleşince) göster, ya da çapayı `snackbarAnchor()` ile o anda yeniden hesapla (açıkken `buttonsRow`'un üstü). |
| V5-72 | Düşük | Tam görünümün başlığı her durumda "Şu an çalıyor". Boşta ("Son dinlenen · çalmak için dokun"), duraklatılmışta ve süreç ölümünden sonra yanıltıcı. | Boşta "Son dinlenen", duraklatılmışta "Duraklatıldı" ya da nötr "Oynatıcı" başlığı. |
| V5-73 | Düşük | Yatay ekranda üst şerit (tutamaç + başlık + status bar) ~264 px kaplıyor; Uyku/Kapat ilk görünümde ekranın dışında, "● CANLI" satırı yarım kesik. Kaydırma çalışıyor. | Yatayda üst şeridi sıkılaştır (tutamaç ile başlığı tek satıra al) ya da kontrol sütununu ortalamak yerine üstten başlat. |
| V5-74 | Düşük | ♪ şu an çalan satırı belirip kaybolunca istasyon kimliği ve kontroller ~33 px dikey kayıyor (NPR 1665 → WNYC 1698). | ♪ satırına sabit yer ayır (görünmezken INVISIBLE) ya da düzeni üstten hizala. |
| V5-75 | Bilgi | Material'ın kuralı gereği aşağı yönde bırakılan her sürükleme (22 % gibi kısa mesafede de) sayfayı küçültüyor; yukarı yönde de açıyor. Spotify ile tutarlı. | Gerek yok; ürün sahibine bilgi. |
| V5-76 | Bilgi (araç) | Sayfa açıkken saniyelik "Bugün X dk Y sn" güncellemesi uiautomator'ın "idle" beklemesini sık sık düşürüyor. Kullanıcıya etkisi yok; TalkBack açıklaması dakika hassasiyetinde. | Cihaz testlerinde `uiautomator dump --compressed` + yeniden deneme; sayfa durumu için `dumpsys activity top`. |
| V5-77 | Düşük | S9'un "sayfa açıkken palet değişimi" yolu B1'de arayüzden erişilemiyor: Ayarlar ikonu açık sayfanın arkasında, ⋮ menüsü yok. Kod doğru (`isExpanded` ise restart intent'ine OPEN ekleniyor), ama cihazda tetiklenemedi. | B2'de ⋮ → Ayarlar eklenince yeniden dene. |
| V5-78 | Orta (doğrulama açığı) | TalkBack ilk kez açılınca eğitim ekranı (TrainingActivity) çıktı; test hareketleri eğitime gitti. TalkBack hemen kapatıldı ve eğitim force-stop ile kapatıldı. Odak taşıma (açılınca başlık, kapanınca mini) ve tutamaç çift dokunuşu **denenmedi**. Statik kontrolde: açıkken `mainContent` erişilebilirlik ağacından çıkıyor, kapalıyken tam görünüm düğümleri yok, mini gövde açıklaması uyku süresini içeriyor. | Kullanıcı eğitimi bir kez elle tamamlarsa ya da emülatörde TalkBack ile ayrı kısa tur. |
| V5-79 | Düşük (doğrulanamadı) | Bir kez, Kapat'tan ~2 sn sonra (Snackbar açıkken) ve bir kez süreç geri yüklemesinden ~3 sn sonra, boştaki mini'yi `input swipe` ile yukarı çekmek sayfayı açmadı. Aynı senaryo 3 kez yeniden denendi, hepsinde açıldı; `input motionevent` ile adım adım sürükleme de çalıştı. | Elle denemede gözlenirse yeniden ele alınsın. Olası neden pencere geçiş animasyonu sırasında gelen dokunuş. |
| V5-80 | Düşük | Bölüm listesinden radyo mini'siyle Main'e geçiş CLEAR_TOP olduğu için listeyi yığından siliyor; Main'de geri tuşu listeye dönmüyor. | Bilinçli olabilir (S7). Ürün sahibine bilgi. |

Kritik ya da yüksek şiddetli bulgu yok. B1 kabul edilebilir; V5-71 kısa bir düzeltme turunda giderilmeli.

## Geri alma (yapıldı)

| Ayar | Son durum |
|---|---|
| palet | `okyanus` |
| `theme_mode` | -1 (Sistem; hiç değiştirilmedi) |
| font | 1.0 |
| `podcast_speed` | 1.0 |
| `main_tab` | 0 |
| bölge | `na` |
| döndürme | otomatik (`accelerometer_rotation=1`, `user_rotation=0`) |
| uçak modu | 0 (hiç açılmadı) |
| TalkBack | kapalı (`enabled_accessibility_services=null`, `accessibility_enabled=0`) |
| çalma | durduruldu (servis yok) |
| `svc power stayon` | false |
| ekran | `KEYCODE_SLEEP` ile kilitlendi; `mWakefulness=Dozing` doğrulandı |

Yan etkiler:
- Bugünkü dinleme süresi test sırasında ~13 dk arttı (gerçek çalma).
- 6 Minute English "Are microplastics harming us?" bölümünün kaldığı yer 4:22–4:23 civarına kaydı.
- Son istasyon yine KCRW News24.
