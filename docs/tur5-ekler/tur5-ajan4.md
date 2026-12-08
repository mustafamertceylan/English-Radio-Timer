# Tur 5 öncesi kullanıcı deneyimi ön raporu (Ajan 4, Kullanışlılık Önericisi)

Tarih: 2026-12-03 · Dal: `tur3` (son commit f472450, Faz A) · Kod değiştirilmedi.
Kapsam: MediaSession (kilit ekranı, Bluetooth, Android 13+ medya kartı), otomatik yeniden bağlanma, uyku zamanlayıcının bitişi, MIUI'de "Kapat", mini oynatıcıyla tutarlılık.

## 0. Bugünkü durum (kod okumasından)
- `RadioService.buildPlaybackNotification()` düz bir `NotificationCompat` kullanıyor: `MediaStyle` ve MediaSession yok. Bu yüzden Android 13+ hızlı ayarlardaki medya kartı (medya kontrolleri) görünmüyor, kilit ekranında da medya kontrolü çıkmıyor. Bluetooth düğmeleri uygulamaya ulaşmıyor (tek istisna: kulaklık çıkınca duraklatma, noisy ile zaten var).
- Eylemler: podcast'te [⟲10] [Duraklat/Devam et] [Kapat], radyoda [Duraklat/Devam et] [Kapat]. MIUI daraltılmış görünümde eylemler gizlendiği için "Kapat"a ulaşılamıyor (C6).
- Küçük ikon `android.R.drawable.ic_media_play`, yani uygulamaya ait bir ikon değil.
- Canlı yayında içerik metni şu sırayla seçiliyor: önce ICY başlığı (`nowPlaying`), yoksa "Kalan süre: X" (hedefe kalan), hedef tuttuysa "Günlük hedef tamamlandı · Bugün X". Alt metin uyku süresi ve/veya "Bitince +…". **Sorun:** ICY başlığı olan istasyonlarda (KEXP vb.) hedef ilerlemesi bildirimden tamamen kayboluyor. "Kalan süre" ifadesi de uyku zamanlayıcının kalan süresiyle karışabilir.
- Mini oynatıcı (`view_mini_player.xml`): rozet + başlık + alt başlık ("Çalıyor · ♪ Newshour"), uyku ikonu + kalan süre, ▶/❚❚. Podcast'te 2dp ilerleme çubuğu var. Mini oynatıcıda "Kapat" yok.

## 1. Platform gerçekleri (araştırma özeti)
- **Android 13+ medya kontrolleri** düğmeleri bildirim eylemlerinden değil, `PlaybackState` eylemlerinden (Media3'te oyuncu komutları ve medya düğmesi tercihlerinden) üretiyor. Android 12 ve altında, ya da PlaybackState vermeyen uygulamalarda, `MediaStyle` bildirim eylemleri kullanılıyor. [1][2]
- Medya kartında 5 yuva var: oynat/duraklat, geri yuvası (SLOT_BACK), ileri yuvası (SLOT_FORWARD) ve iki taşma (overflow) yuvası. Özel `CommandButton` geri/ileri yuvasına konursa önceliği alır. Konmazsa yuvada, `COMMAND_SEEK_TO_PREVIOUS`/`NEXT` varsa standart önceki/sonraki düğmesi çıkar. Taşma düğmeleri eklenme sırasıyla dizilir. [2][3]
- **Seek çubuğu** yalnızca seek komutu açık ve süre biliniyorsa ilerleme gösteriyor. [1][2] Canlı yayında (süre `C.TIME_UNSET`, seek komutu yok) çubuk ilerleme göstermez. Belgede bu durum açıkça anlatılmıyor, **cihazda doğrulanmalı**. Canlı modda `COMMAND_SEEK_*` komutlarını oyuncudan düşürmek gerekiyor. Media3 1.5 bunun için `ForwardingSimpleBasePlayer`'ı öneriyor. [4]
- Media3 MediaSession kullanıldığında PlaybackState otomatik güncel tutuluyor. [1] Medya bildirimini Media3'ün `DefaultMediaNotificationProvider`'ı üretiyor, Bluetooth/kablolu kulaklık düğmeleri de oturuma kendiliğinden yönleniyor.
- **Android 13/14'te kapatılabilir FGS bildirimleri:** Android 13'ten itibaren FGS bildirimleri kaydırılarak kapatılabiliyor. Medya oynatma kategorisi bu kuralın dışında. [5][6] Android 14'te `setOngoing(true)` bildirimleri de kapatılabilir hale geldi. [7] Medya bildiriminin istisna listesinde olup olmadığı arama sonuçlarından kesinleşmedi. Pratikte Media3 çalarken bildirimi kaldırılamaz tutuyor, duraklatılınca kaldırılabilir yapıyor. MIUI'de cihazda denenmeli.
- Media3 1.5 yenilikleri: medya öğelerine komut düğmeleri ve `ForwardingSimpleBasePlayer`. [4] Proje sınırı compileSdk 35 olduğu için hedef en fazla 1.9.x (CLAUDE.md).
- **Benzer uygulamalar** (kaynak: genel kullanım gözlemi; arama sonuçları zayıf):
  - Pocket Casts ve BBC Sounds podcast'te geri yuvasına ⟲10/15, ileri yuvasına ⟳30 koyuyor, seek çubuğu açık. Hız ve "bölüm bitince dur" gibi seçenekler taşma yuvasında.
  - BBC Sounds canlı radyoda seek çubuğunu kapatıyor. Başlık istasyon adı, alt başlık çalan program.
  - TuneIn canlı istasyonda önceki/sonraki ile favori/son istasyonlar arasında dolaşıyor. Bu özellik kullanıcılarca uzun zamandır isteniyordu. [8]
  - Spotify ve müzik oynatıcılarında kulaklık tekli/çiftli/üçlü basma ve BT sonraki/önceki parça değiştiriyor. [9]

## 2. Öneriler

| ID | Öncelik | Öneri |
|---|---|---|
| A4-50 | P0 | MediaSession + `MediaStyle` medya bildirimi (medya kartı, kilit ekranı, BT) |
| A4-51 | P0 | Radyo medya kartı düğmeleri: ⏮ önceki istasyon · ⏯ · ⏭ sonraki istasyon · taşma: Uyku, Kapat |
| A4-52 | P0 | Podcast medya kartı düğmeleri: ⟲10 · ⏯ · ⟳10 + seek çubuğu · taşma: Hız, Kapat |
| A4-53 | P0 | Canlı yayında seek çubuğu yok, seek komutları kapalı |
| A4-54 | P1 | Başlık/alt başlık metinleri (aşağıda) |
| A4-55 | P1 | Hedef ilerlemesi alt başlıkta kalıcı: "Bugün 23 dk / 1 sa" |
| A4-56 | P1 | Kapak görseli: palete uygun renkli kare + iki harfli rozet |
| A4-57 | P0 | BT "sonraki/önceki" radyoda istasyon değiştirsin (sıra kuralı) |
| A4-58 | P1 | Kulaklık tek/çift/üçlü basma eşlemesi |
| A4-59 | P0 | Otomatik yeniden bağlanma görünümü ve metinleri |
| A4-60 | P1 | Yeniden bağlanırken sayaç kuralı |
| A4-61 | P1 | Uyku zamanlayıcı bitişi: sessiz kapanış + tek seferlik bilgi |
| A4-62 | P2 | Uyku zamanlayıcı: "+15 dk" uzatma ve "bölüm bitince" seçeneği |
| A4-63 | P0 | MIUI/daraltılmış bildirimde durdurma yolları |
| A4-64 | P1 | Mini oynatıcıda "Kapat" yolu (uzun basma / kaydırma) |
| A4-65 | P1 | Mini oynatıcı ↔ medya kartı tutarlılık sözleşmesi |
| A4-66 | P2 | Küçük ikon uygulamaya özgü olsun |
| A4-67 | P2 | Hedef tutunca medya kartında kısa kutlama metni |
| A4-68 | P2 | Kilit ekranında yalnız güvenli bilgi; metin notu yok |
| A4-69 | — | Kapsam dışı: Android Auto, Wear, Cast |

### A4-50 (P0): MediaSession tabanlı medya bildirimi
**Gerekçe:** Kullanıcı İngilizce dinlerken çoğunlukla telefon cebinde ya da kilitli, kulaklık takılı. Bugün duraklatmak için telefonu açıp bildirimi bulmak gerekiyor, BT düğmesi çalışmıyor. Bu, günlük hedefi besleyen dinleme süresini doğrudan azaltan bir sürtünme.
**Ne:** Media3 `MediaSessionService` (ya da mevcut servise bağlanan `MediaSession`) ile Android 13+ medya kartı, kilit ekranı kontrolleri ve BT/kablolu kulaklık düğmeleri. Android 12 ve altında aynı eylemler `MediaStyle` bildirimde (kompakt görünümde 3 eylem).
**Kabul ölçütü:** Redmi'de (API 35) kilit ekranında ve hızlı ayarlar medya kartında başlık, kapak ve düğmeler görünmeli. BT kulaklıkla oynat/duraklat çalışmalı. Mevcut servis ⇄ UI broadcast sözleşmesi değişmemeli.

### A4-51 (P0): Radyo modu düğmeleri
| Yuva | Düğme | Türkçe etiket (contentDescription) |
|---|---|---|
| Geri (SLOT_BACK) | ⏮ | "Önceki istasyon" |
| Orta | ⏯ | "Duraklat" / "Devam et" |
| İleri (SLOT_FORWARD) | ⏭ | "Sonraki istasyon" |
| Taşma 1 | 🌙 uyku | "Uyku zamanlayıcı" (dokunuşla 15→30→45→60→kapalı döngüsü; etiket "Uyku: 30 dk") |
| Taşma 2 | ✕ | "Kapat" |

- Gerekçe: Canlı yayında ⟲/⟳ anlamsız. İstasyon değiştirmek ise "bu aksanı anlamıyorum, başka bölgeye geç" ihtiyacını kilit ekranından karşılar (17 istasyon, 6 bölge: aksan çeşitliliği uygulamanın amacı).
- Uyku döngüsü medya kartında diyalog açamayacağı için tek dokunuşla ilerlemeli. Durumu etiket ve ikon göstermeli. Bir hafta kullanım sonrasında taşma 1 kullanılmıyorsa kaldırılabilir.
- Android 12 ve altı kompakt görünüm: [⏯] [⏭] [✕]. "Kapat" en azından genişletilmiş görünümde mutlaka bulunmalı.

### A4-52 (P0): Podcast modu düğmeleri
| Yuva | Düğme | Etiket |
|---|---|---|
| Geri | ⟲10 | "10 sn geri" |
| Orta | ⏯ | "Duraklat" / "Devam et" (COMPLETED'de "Baştan çal") |
| İleri | ⟳10 | "10 sn ileri" |
| Taşma 1 | hız | "Hız: 0,9×" (dokunuşla 0,75→0,9→1→1,25 döngüsü, uygulamadaki biçimle aynı) |
| Taşma 2 | ✕ | "Kapat" |

- Seek çubuğu açık olmalı (süre biliniyor). Kilit ekranında sürükleyerek konuma gitmek, öğrenci için "şu cümleyi tekrar dinle" anlamına geliyor.
- ⟳ için 30 sn yerine 10 sn: Uygulama içi ⟲10/⟳10 ile tutarlı olsun. Ayrıca öğrenme bağlamında uzun atlama kapsamı (≥%90 eşiği) bozup krediyi kaçırtabilir.
- Önceki/sonraki bölüm **eklenmemeli**: Kredi ve kapsam mantığı bölüm bazlı, yanlışlıkla atlamak "süre eklenmedi" hayal kırıklığı yaratır. BT "sonraki" podcast'te ⟳10 gibi davranmalı (A4-57).

### A4-53 (P0): Canlıda seek yok
Canlı modda oyuncu `COMMAND_SEEK_*` komutlarını yayınlamamalı, süre bilinmiyor olarak kalmalı. Böylece medya kartında yanıltıcı çubuk veya "00:00 / 00:00" görünmez. Media3 sürümü ve cihaz davranışı Redmi'de doğrulanmalı. CBC/BBC HLS DVR penceresi seek'i açabilir, bu yüzden canlıda açıkça kapatılmalı.

### A4-54 (P1): Başlık ve alt başlık metinleri
| Mod / durum | Başlık (title) | Alt başlık (artist/subtitle) |
|---|---|---|
| Radyo, çalıyor, ICY var | İstasyon adı ("KEXP") | "♪ {şu an çalan}" |
| Radyo, çalıyor, ICY yok | İstasyon adı | "{Bölge} · {Tür}" (ör. "Britanya · Haber") |
| Radyo, bağlanıyor / arabellek | İstasyon adı | "Bağlanıyor…" / "Arabelleğe alınıyor…" |
| Radyo, yeniden bağlanıyor | İstasyon adı | "Bağlantı koptu · yeniden bağlanıyor (2/5)" (A4-59) |
| Radyo, hata | İstasyon adı | "Yayın açılamadı · Devam et'e dokunun" |
| Radyo, kesildi (interrupted) | İstasyon adı | "Başka bir ses çalıyor · bekleniyor" |
| Podcast, çalıyor | Bölüm başlığı | "{Dizi adı} · {hız}" (konum/süre seek çubuğunda, metinde tekrar yok) |
| Podcast, tamamlandı | Bölüm başlığı | "Tamamlandı · +2 sa 25 dk eklendi" / "Tamamlandı · süre eklenmedi" |

- Medya kartının üçüncü satırı yok. Hedef ilerlemesi için A4-55'e bakın.
- Bildirim şablonunda (Android 12 ve altı) içerik metni = alt başlık, `subText` = hedef/uyku satırı (A4-55).
- "Kalan süre: X" yerine **"Hedefe X kaldı"** kullanılmalı (ana ekranla aynı ifade). Böylece uyku süresiyle karışmaz.

### A4-55 (P1): Günlük hedef ilerlemesi medya kartında/bildirimde
**Karar önerisi: Evet, ama tek yerde ve sade.** Uygulamanın tek ayırt edici özelliği hedef. Kullanıcı kilit ekranında "ne kadar kaldı"yı görünce dinlemeye devam etme motivasyonu artar.
- Bildirim (`subText`, başlık satırının yanında küçük): `"Bugün 23 dk / 1 sa"`. Hedef tuttuysa `"Hedef tamam · bugün 1 sa 12 dk"`. Uyku etkinse `"Bugün 23 dk / 1 sa · Uyku 14 dk"`. Podcast'te bekleyen kredi varsa `"Bugün 23 dk / 1 sa · Bitince +12 dk"`.
- Medya kartında `subText` gösterilmiyor. Burada ICY'yi bozmamak için hedef metni ICY **yoksa** alt başlığa konmalı ("Britanya · Haber" yerine "Bugün 23 dk / 1 sa"). Seçim Proje Yöneticisinin: (a) ICY yoksa hedef, (b) her zaman bölge·tür. Öneri (a).
- Dakikalık güncelleme yeterli (saniyelik metadata değişimi kart animasyonu ve pil için kötü). Podcast'te sayaç ilerlemediğinden değer bölüm bitene kadar sabit kalır, bu doğru davranış.

### A4-56 (P1): Kapak görseli
- Radyo: istasyonun iki harfli rozeti (mini oynatıcıdaki `miniPlayerBadge` ile aynı harfler), aktif paletin `primaryContainer` zemini ve `onPrimaryContainer` yazısıyla, 512×512 kare bitmap. Bölgeye göre ton farkı istenirse paletten türetilmiş 6 ton kullanılabilir. Android 13+ medya kartı kapağı arka plana bulanık yaydığı için düz renk temiz görünür.
- Podcast: dizinin feed kapağı (BBC/NPR görselleri önbellekteyse). Yoksa aynı rozet yöntemi (dizi kısaltması: "6M", "EE"…).
- Palet değişince yeniden üretilmeli (Faz A'daki 11 palet). Karanlık mod için ayrı üretim gerekmez, kart kendi kontrastını uyguluyor.
- Kapak oluşturma ana thread'i tutmamalı, istasyon başına önbelleklenmeli.

### A4-57 (P0): Bluetooth "sonraki/önceki" davranışı
- **Radyo:** Sonraki/önceki istasyon. Sıra = ana ekranda **o an görünen liste sırası** (bölge filtresi etkinse yalnız o bölge, döngüsel). Kullanıcı aklındaki sırayı listeden tanır. Sayaç kuralı değişmez (yeni istasyon `STATE_PLAYING`'e geçince sayaç ilerler).
  - Alternatif (P2): "Son çalınanlar" sırası (TuneIn tarzı). Favoriler Tur 6'ya kadar olmadığı için şimdilik liste sırası.
  - Hızlı arka arkaya basmada (ör. 3 kez ⏭) her basışta bağlanma başlatılmamalı. 600 ms'lik bekleme ile son seçilen istasyona bağlanılmalı. Bu sürede başlıkta yeni istasyon adı hemen görünmeli.
  - İstasyon değişince `PreferenceHelper` "son istasyon" güncellenmeli, ana ekrandaki "Son çalınan" ile tutarlı olmalı.
- **Podcast:** Sonraki = ⟳10, önceki = ⟲10. Bölüm değiştirmez (A4-52 gerekçesi).
- Kulaklık çıkınca duraklatma zaten var, korunmalı. Tekrar takılınca otomatik devam **olmamalı** (Android geleneği).

### A4-58 (P1): Kablolu kulaklık tek düğme
Media3 varsayılanı: tek basma = oynat/duraklat, çift = sonraki, üçlü = önceki. Varsayılan yeterli, A4-57 eşlemesiyle uyumlu. Ek iş gerekmez, yalnız cihazda doğrulanmalı.

### A4-59 (P0): Otomatik yeniden bağlanma (B2) kullanıcıya nasıl görünmeli
- **Ne zaman:** Yalnız canlı modda ve kullanıcı çalmak istiyorken (`playWhenReady`). Kaynak/ağ hatası sonrası devreye girer. Podcast'te ExoPlayer'ın kendi yeniden denemesi + mevcut hata yolu yeterli.
- **Deneme planı:** 5 deneme, artan bekleme (2 → 4 → 8 → 15 → 30 sn, toplam ≈1 dk). Ağ yoksa (uçak modu) sayaç bekletilip ağ geri gelince hemen denenmeli (ConnectivityManager geri çağrısı). Böylece 5 deneme boşa harcanmaz.
- **Metinler:**
  - Bildirim/medya kartı alt başlığı: `"Bağlantı koptu · yeniden bağlanıyor (2/5)"`
  - Ağ yokken: `"İnternet yok · bağlantı gelince devam edecek"`
  - Denemeler bitti: `"Yayına ulaşılamadı · tekrar denemek için Devam et'e dokunun"` (mevcut hata metniyle aynı eylem)
  - Mini oynatıcı alt başlığı aynı metinleri kısaltılmış biçimde: `"Yeniden bağlanıyor (2/5)"`, `"İnternet yok"`.
  - Başarılı dönüşte Toast **yok**, metin sessizce "♪ …"/hedef satırına döner (U5 Toast backlog'uyla uyumlu).
- **Durum:** Yeni bir `player_state` yerine mevcut `connecting` + yeni extra (`reconnect_attempt`, `reconnect_max`) önerilir. UI eski sürümde de bozulmaz. Bu sözleşme değişikliği Proje Yöneticisinin kararı.
- Medya kartında ⏯ yeniden bağlanırken "Duraklat" göstermeli. Basılırsa denemeler iptal edilip paused'a geçilmeli (kullanıcı vazgeçebilmeli).

### A4-60 (P1): Yeniden bağlanırken sayaç
Sayaç yalnız `STATE_PLAYING`'de ilerler (değişmeyen kural). Yeniden bağlanma süresi **sayılmaz**. Kullanıcıya bu açıkça hissettirilmeli: Ana kartta süre donar, yanında küçük "duraklatıldı" ipucu yerine yukarıdaki alt başlık görünür. "Dinlemediğin süre sayılmaz" ilkesi güven veriyor, bu yüzden korunmalı.

### A4-61 (P1): Uyku zamanlayıcı bittiğinde
- Mevcut: son 30 sn ses kısma, sonra `handleStop` (servis ve bildirim tamamen kapanır).
- Öneri: Kapanış sessiz kalmalı (uyuyan kullanıcıyı titreşim/ses ile uyandırmamak). Ancak sabah "neden durdu?" sorusu için kısa, sessiz, `IMPORTANCE_MIN`/`goal_events` kanalında, otomatik silinen tek bildirim düşünülebilir: `"Uyku zamanlayıcı radyoyu kapattı · bugün 1 sa 05 dk dinledin"`. Varsayılan **kapalı** önerilir. Uygulama içinde ana karta bir kerelik bilgi satırı da yeterli olabilir: `"Uyku zamanlayıcı 23:40'ta durdurdu."` (sonraki açılışta, bugün için bir kez).
- Kayıt bitiş anında yapılmalı (zaten var). D2 (derin uykuda kesinlik) çözülünce bitiş saati ±1 dk içinde olmalı. Kabul ölçütü olarak cihazda ekran kapalı 15 dk testi.
- Podcast'te bitiş ortada kalırsa "kaldığın yer" kaydı ve "Bitince +…" kredisinin korunduğu yeni bildirimde değil, ertesi açılışta "Devam et" kısayoluyla hissettirilmeli (zaten var).

### A4-62 (P2): Uyku zamanlayıcı ekleri
- Son 30 sn ses kısılırken medya kartı alt başlığı `"Uyku: kapanıyor…"` göstermeli ve bir dokunuşla **"+15 dk"** (taşma 1 düğmesi bu sürede "+15 dk" olur) imkânı sunmalı.
- Podcast için "Bölüm bitince" seçeneği (Pocket Casts benzeri). Kredi mantığıyla doğal uyumlu.

### A4-63 (P0): MIUI daraltılmış bildirimde durdurma yolu (C6)
Katmanlı çözüm, biri başarısız olursa diğeri kalsın:
1. **MediaStyle kompakt görünüm** (Android 12 ve altı / MIUI şablonu): kompakt 3 eylemden biri ✕ "Kapat" olsun (radyoda [⏯][⏭][✕], podcast'te [⟲10][⏯][✕]).
2. **Duraklatınca kaydırarak kapatma:** Duraklatılmış durumda bildirim `ongoing=false` olmalı, kaydırınca `setDeleteIntent` → `ACTION_STOP`. Bugün duraklatınca servis foreground'da kalıyor (CLAUDE.md sözleşmesi). Öneri: Duraklatılınca bildirim kaldırılabilir olsun, kaldırılırsa servis kapansın. Böylece "durdurmak için önce duraklat, sonra kaydır" evrensel yolu çalışır. Bu, START_NOT_STICKY ve "duraklatınca foreground'da kalır" sözleşmesini değiştirir, Proje Yöneticisi kararı.
3. **Uygulama içinde:** A4-64.
4. Medya kartında taşma ✕ "Kapat" (A4-51/52). Android 13+ kartı uzun basınca sistem "Gizle" de sunuyor, bu durumda servis durdurulmalı.
Kabul ölçütü: Redmi'de daraltılmış bildirimden ya da kaydırarak, uygulamayı açmadan durdurulabilmeli.

### A4-64 (P1): Mini oynatıcıda "Kapat"
Mini oynatıcıda yalnız ▶/❚❚ ve uyku var. Önerilen sıra:
- Mini oynatıcıyı **aşağı kaydırma → kapat** (Spotify/YouTube Music alışkanlığı). Faz B BottomSheet ile doğal uyumlu. Kaydırma sonrası 4 sn'lik Snackbar: `"Oynatma kapatıldı" [Geri al]`.
- Erişilebilirlik için uzun basma menüsünde/özel erişilebilirlik eyleminde "Kapat" bulunmalı (kaydırma TalkBack'te keşfedilemez).
- Tam ekran oynatıcıda ve ana kartta zaten durdurma yoksa ana kartta "⏹ Kapat" metin düğmesi (yalnız oturum varken).

### A4-65 (P1): Mini oynatıcı ↔ medya kartı tutarlılığı
Tek kaynaktan türetilen tek "görünüm modeli" sözleşmesi önerilir. Servis medya metadata'sını ve broadcast extra'larını aynı fonksiyondan üretsin:
| Öğe | Medya kartı | Mini oynatıcı | Kural |
|---|---|---|---|
| Başlık | istasyon / bölüm | `miniPlayerTitle` | birebir aynı |
| Alt başlık | A4-54 tablosu | `miniPlayerSubtitle` | aynı metin (mini'de "Çalıyor · " öneki kalabilir) |
| Rozet/kapak | A4-56 bitmap | `miniPlayerBadge` | aynı harfler, aynı palet tonu |
| Uyku | taşma düğmesi etiketi | `miniPlayerSleepText` | aynı yuvarlama (`roundUpToMinute`) |
| Podcast ilerleme | seek çubuğu | 2dp çubuk | aynı konum kaynağı |
| Hız | taşma etiketi "0,9×" | (oynatıcıda) | `formatSpeed` |
| Hata/yeniden bağlanma | alt başlık | alt başlık | aynı metin |
- Kilit ekranından istasyon değişince (⏭) uygulama açıksa liste vurgusu ve "Son çalınan" anında güncellenmeli. Bu, mevcut `ACTION_STATE_UPDATE` yayınıyla zaten gelir, `station_url` takibi yeterli.

### A4-66 (P2): Küçük ikon
`android.R.drawable.ic_media_play` yerine uygulamanın tek renkli ikonu (Faz A'daki MMC imzası/radyo dalgası). Durum çubuğunda uygulama tanınır olur. Lint'teki `MonochromeLauncherIcon` uyarısıyla birlikte ele alınabilir.

### A4-67 (P2): Hedef tutunca medya kartı
Mevcut kutlama bildirimi (ID 2) kalmalı. Ek olarak medya kartı alt başlığı 1 dakikalığına `"🎯 Günlük hedef tamam!"` gösterip sonra normale dönebilir. Kullanıcı kilit ekranındayken ikinci bildirim titreşimi istemiyorsa kanal ayarı yeterli.

### A4-68 (P2): Kilit ekranı gizliliği
`VISIBILITY_PUBLIC` doğru (istasyon/bölüm adı hassas değil). Kilit ekranında metin notu ve transkript gösterilmemeli, yalnız başlık, alt başlık ve kapak.

### A4-69: Kapsam dışı
Android Auto, Wear OS, Cast, medya tarayıcısı (`MediaLibraryService`): ürün sahibi istemedi. MediaSession bunlara kapı açar, ama Tur 5'te test yükü getirmemeli.

## 3. Proje Yöneticisi için açık kararlar
1. A4-55: ICY yokken medya kartı alt başlığında hedef mi, bölge·tür mü? (öneri: hedef)
2. A4-59: Yeniden bağlanma için yeni extra (`reconnect_attempt/max`) mı, yeni `player_state` mi? (öneri: extra)
3. A4-63/2: Duraklatılmış oturumda bildirim kaydırılarak kapatılabilsin ve servis kapansın mı? (öneri: evet. Mevcut "duraklatınca foreground'da kalır" sözleşmesini değiştirir.)
4. A4-57: Sonraki istasyon sırası: görünen liste mi, son çalınanlar mı? (öneri: görünen liste)
5. A4-61: Uyku bitişinde sessiz bilgi bildirimi varsayılan kapalı mı? (öneri: kapalı + uygulama içi tek satır)

## 4. Cihazda doğrulanacaklar (Tur 5 test listesi önerisi)
- Redmi (MIUI, API 35): medya kartı düğme yuvaları (taşma düğmeleri MIUI kartında görünüyor mu?), canlıda seek çubuğu yok, kilit ekranı, BT kulaklık ⏯/⏭/⏮, kablolu çift/üçlü basma, daraltılmış bildirimde ✕, duraklatınca kaydırarak kapatma.
- Uçak modu aç/kapa sırasında yeniden bağlanma metinleri ve sayaç donması (test sonunda uçak modunu MUTLAKA kapat).
- Ekran kapalı uyku zamanlayıcı 15 dk: bitiş saati ve sessiz kapanış.
- Emülatör (API 34) + mümkünse API 24–28: MediaStyle bildirim eski şablonu.

## Kaynaklar
1. Android Developers: Media controls (Android 13 değişiklikleri, PlaybackState, seek çubuğu): https://developer.android.com/media/implement/surfaces/mobile · (Türkçe) https://developer.android.com/media/implement/surfaces/mobile?hl=tr
2. Android Developers: Media controls (önizleme sayfası): https://developer.android.com/preview/features/media-controls
3. AOSP: Media control: https://source.android.com/docs/core/display/media-control
4. Android Developers Blog: Media3 1.5.0, what's new (ForwardingSimpleBasePlayer, komut düğmeleri): https://android-developers.googleblog.com/2025/01/media3-150-whats-new.html
5. Android Developers: Foreground services (Android 13 kapatılabilir bildirim ve medya istisnası): https://developer.android.com/guide/components/foreground-services
6. Android Developers: FGS service types: https://developer.android.com/develop/background-work/services/fgs/service-types
7. Android 14 behavior changes (all apps): kapatılabilir ongoing bildirimler: https://developer.android.com/about/versions/14/behavior-changes-all
8. Android Central forum: TuneIn, favoriler arasında BT ile dolaşma isteği: https://forums.androidcentral.com/threads/tunein-radio-app-skip-through-my-favorites.197655/
9. Spotify Community: kulaklık üçlü basma = önceki parça: https://community.spotify.com/t5/Android/Android-Headset-triple-click-does-not-go-to-previous-song-like/td-p/2017471
10. androidx/media issue #805 (Android 14'te son uygulamalardan kaydırınca servis/bildirim davranışı): https://github.com/androidx/media/issues/805

Not: Pocket Casts, BBC Sounds ve Spotify'ın bildirim düzenleri genel kullanım gözlemine dayanıyor. Aramada birincil kaynak bulunamadı.
