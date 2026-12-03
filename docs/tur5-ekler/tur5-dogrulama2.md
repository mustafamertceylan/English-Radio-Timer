# Tur 5-b doğrulama raporu (Ajan 5, Denetçi)

- **Tarih:** 2026-12-03, 19:20–19:54. Kullanıcı kilidi açtıktan sonra test boyunca ekran açık tutuldu (`svc power stayon usb`).
- **Cihaz:** Redmi `c3368bbc` (API 35, HyperOS).
- **Debug APK:** 1.2.0, versionCode 3, 19:15'te derlendi. Release APK 19:17'de derlendi.
- **Kod:** çalışma ağacındaki commit edilmemiş R1–R6. Kodda değişiklik yapmadım.
- **Ekran görüntüleri:** `scratchpad/t5b/`. `c-*.jpg` HyperOS kartı kırpıntıları, `s-*.jpg` küçültülmüş tam ekran.

## Sonuç tablosu

| # | Kontrol | Sonuç | Kanıt |
|---|---|---|---|
| 1 | `custom actions`, canlı | ✅ `[Uyku zamanlayıcı, Kapat]` (rt.SLEEP, rt.STOP) | `dumpsys`, 19:21 |
| 1 | `custom actions`, bölüm | ✅ `[10 sn geri, 10 sn ileri, Hız: 1×, Kapat]` | `dumpsys`, 19:22 |
| 2 | HyperOS kartı, canlı | ✅ 🌙 Uyku · ⏮ · ⏯ · ⏭ · ■ Kapat. Uyku döngüsü kartta denendi: 15 → 30 → 45 → 60 → kapalı. Bildirim alt metni "Uyku: 15 dk", "Uyku: 30 dk", sonra yok. İptalden sonra bekleyen alarm kalmadı. | `c-05.jpg` |
| 2 | HyperOS kartı, bölüm | ✅ Hız · ⟲10 · ⏯ · ⟳10 · ■. ⟲10: 92→83 sn; ⟳10: 83→95→107 sn. Hız döngüsü: 1 → 1,25 → 0,75 → 0,9 → 1. Kapak üstünde kulaklık simgesi var. | `c-07.jpg` |
| 2 | Kartta Kapat | ✅ Servis tamamen durdu: `ServiceRecord` 0, session 0, bildirim 0 (`paused → idle`) | 19:23:46 |
| 2 | Kilit ekranı | — **denenmedi** (PM talimatı: kilit ekranı açılmayacak) | |
| 3 | Medya tuşları | ✅ Canlı: 85/85/127/126/87/88/79/79 beklendiği gibi; 86 servisi kapattı. Bölüm: 87/88 = ⟳10/⟲10. Gerileme yok. | 19:22–19:24 |
| 4 | T7, canlı | ✅ 19:25:52'de duraklatıldı, 19:35:52'de logcat'te "Oturum kapatılıyor (paused, 10 dk etkin değil)" görüldü. `ServiceRecord` yok. Kalan bildirim: `ONLY_ALERT_ONCE\|AUTO_CANCEL`, ongoing değil, "BBC World Service · Duraklatıldı · kaldığın yerden sürdürmek için Devam et". Eylemler: [Devam et → startForegroundService], [Kapat → startService]. Açık ana ekran "Son dinlenen · çalmak için dokun" gösteriyor (idle). Bildirimin gövdesine dokunmak MainActivity'yi açtı ve bildirim kalktı. | `s-12`, `s-14` |
| 4 | T7, bölüm | ✅ 19:37:49 → 19:47:48'de kapatıldı. Bildirim bölüm başlığını ve 6ME rozetini taşıyor. Yana kaydırınca bildirim kalktı ve servis başlamadı. Kaldığın yer (2:19) korundu: oynatıcıda ▶'a basınca 139 sn'den devam etti. | `s-18`, `s-19` |
| 4 | Bildirimdeki "Devam et" ve "Kapat" eylemleri | ⚠ **denenemedi.** HyperOS bu bildirimi daraltılmış gösteriyor ve eylemler görünmüyor. adb ile kaydırma ya da motionevent bildirimi genişletmedi (V5-61). PendingIntent'ler doğru türde (`dumpsys`). | `s-15…18` |
| 5 | B2: denemedeyken ⏯ | ✅ Durum ERROR değil (önce `BUFFERING(6) error=null`, duraklatınca `NONE(0) error=null`). Kart ▶ gösteriyor, 85 ile devam etti. ⚠ Platform durumu PAUSED değil NONE (V5-62). Uçak modu kapatıldı (0). | `c-09.jpg` |
| 6 | Podcast kartında kulaklık | ✅ Kapak rozetinde kulaklık var (canlıda dalga simgesi) | `c-07.jpg` |
| 7 | Hakkında | ✅ "Sürüm 1.2.0", alt bilgide "Radyo Zamanlayıcı 1.2.0 · MMC" | `s-10-about.jpg` |
| 8 | Hızlı gerileme (debug) | ✅ Radyo çal/duraklat; Easy English senkron vurgusu ve "%25 dinlendi · bitince +21 dk 50 sn"; 6ME kaldığı yerden devam ediyor. Crash buffer'da kayıt yok, FATAL/ANR yok. | `s-22` |
| — | Release APK | ✅ `install -r` (MIUI ilk denemede reddetti, sonraki deneme başarılı). BBC WS çaldı, custom actions tamam. 6ME bölümü ve metni sorunsuz. Palet Zümrüt → Okyanus, çalma sürüyor. FATAL yok. Ardından debug APK geri kuruldu (19:53:33, DEBUGGABLE, 1.2.0). | `s-23…27` |
| — | Geri alma | ✅ Uçak modu 0, Wi-Fi açık, palet okyanus, `theme_mode` -1, font 1.0, `podcast_speed` 1.0, çalma durduruldu (servis yok, bildirim yok), `mStayOn=false`. | |

## Yeni bulgular

- **V5-60 — DÜŞÜK (bilgi):** "Devam et" bildirimi kaydırılınca bir eylem çalışmıyor. Cihazda doğrulandı: bildirim kalkıyor, servis başlamıyor. Doğru davranış.
- **V5-61 — ORTA:** HyperOS, `radio_playback` kanalındaki (IMPORTANCE_LOW) "Devam et" bildirimini daraltılmış gösteriyor. ▶ Devam et ve ✕ Kapat yalnız kullanıcı bildirimi genişletirse görünüyor; adb ile genişletemedim, bu yüzden iki eylem cihazda denenemedi.
  - Gövdeye dokunmak uygulamayı açıyor. Kullanıcı ana ekrandan ▶ ile devam edebiliyor, yani bir yedek yol var.
  - Öneriler:
    - (a) Gövde intent'i doğrudan devam ettirsin, ya da `MainActivity`'ye `EXTRA_AUTO_PLAY` ile açılsın; hatırlatmadaki "Dinlemeye başla" ile aynı yol.
    - (b) Bildirim ayrı ve sessiz, IMPORTANCE_DEFAULT bir kanala alınsın.
  - Kullanıcının bir kez elle genişletip ▶'a basarak doğrulaması önerilir.
- **V5-62 — DÜŞÜK:** Yeniden bağlanma sırasında duraklatınca platform durumu `NONE(0)` oluyor (ExoPlayer IDLE). Kart ▶ ile çalışmaya devam ediyor. Ancak bazı Bluetooth/AVRCP cihazları NONE durumunu "oturum yok" diye yorumlayabilir. İsteğe bağlı düzeltme: `AppForwardingPlayer.getPlaybackState()` servis `paused` iken IDLE yerine READY göstersin.
- **V5-63 — DÜŞÜK:** R4'ün canlı kısmı etkili olmadı. HyperOS canlı kartında 00:00–00:00 çubuğu hâlâ görünüyor (`c-05.jpg`). Kozmetik; backlog'a gidebilir.
- **V5-64 — BİLGİ:** "Devam et" bildirimi launcher'da uygulama simgesine "1" rozeti ekliyor. İstenmiyorsa `setNumber(0)` ya da kanalda `setShowBadge(false)`.

## Değerlendirme
R1 (V5-50), R2 (V5-51), R3 (V5-52), R5 ve R6 cihazda doğrulandı. R4 kısmen geçti: kulaklık simgesi var, ama canlıdaki 00:00 çubuğu duruyor.

Kabulü engelleyen bir bulgu yok. Kabul öncesi önerim V5-61 için kullanıcının bir kez elle doğrulaması ya da öneri (a)'nın uygulanması.
