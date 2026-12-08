# Radio_Timer — Tur 3 Karar Dokümanı

Tarih: 2026-11-26 · Hazırlayan: Ajan 1 (Proje Yöneticisi) · Dal: `tur3`
Girdi: Ajan 4 önerileri (C1–C6), Ajan 5 denetimi (D1–D8 + Tur 3 teknik riskleri), `docs/tur2-kararlar.md` §8.
Önceki sözleşmeler (`docs/tur1-kararlar.md` §2, `docs/tur2-kararlar.md` §3) geçerlidir. Bu doküman yalnız **eklemeleri ve değişiklikleri** tanımlar.

**Tur 3 teması: "Özellik turu (şemasız)": haftalık özet, günlük hatırlatma, hafta sonu hedefi.**
Sınırlar: Room şeması değişmez (v1; DAO'ya yalnız sorgu eklenir). Bağımlılık eklenmez ya da yükseltilmez (WorkManager yok). Tek yeni izin `RECEIVE_BOOT_COMPLETED`. Tur sonunda `./gradlew assembleDebug testDebugUnitTest lintDebug` temiz geçmeli.

---

## 1. Çelişkilerin çözümü

### 1.1 Haftalık kart: "son 7 gün" (Ajan 4) mü, "Pazartesi haftası" (Ajan 5) mı?
**Karar: son 7 gün (kayan pencere). Bugün en sağda.**
- Pazartesi haftasında haftanın ilk günlerinde kart boş ve "başarısız" görünür. Ajan 5'in "yanıltıcı yüzde" endişesi de buradan geliyor.
- Kayan pencerede karşılaştırma her zaman 7 güne karşı 7 gündür (8–14 gün önce). Ortalama 7'ye bölünür.
- Bugün henüz bitmediği için pencere biraz dezavantajlıdır. Bu kabul edildi.
- `DateKeys.weekStart` gerekmez. `addDays` ve `dayOfWeekIso` yeterli.
- Ay ızgarası Pazartesi başlangıçlı kalır.

### 1.2 Hatırlatmadaki "Şimdi dinle" eylemi: FGS mi, Activity mi?
**Karar: Activity üzerinden.**
- Bildirim gövdesi ve "Dinlemeye başla" eylemi `PendingIntent.getActivity` ile `MainActivity`'yi açar. Eylem buna ek olarak `ReminderScheduler.EXTRA_AUTO_PLAY=true` gönderir.
- `MainActivity` bu extra'yı görünce son istasyonu (yoksa `StationRepository.getDefault()`) `ACTION_PLAY_STATION` ile başlatır. Başlatma ön planda olduğu için MIUI'nin ve Android 12+'nın arka plan kısıtlarına takılmaz.
- Receiver'lar servisi **asla** başlatmaz.

### 1.3 Uyku kısması sırasında istasyon değişimi (D3)
**Karar: zamanlayıcı sürer. Sözleşme buna göre netleşir, kod değişmez.**
- Yeni `PLAY_STATION` sesi 1.0'a döndürür.
- Ancak son 30 saniyedeyse kısma devam eder.
- Kullanıcı kısmayı iptal etmek isterse zamanlayıcıyı kapatır.

### 1.4 Hiç kaydı olmayan geçmiş günler (D6)
**Karar: nötr kalır (renksiz).** Kayıt olmayan gün "veri yok" demektir, kırmızı boyanmaz.
- `MonthGridAdapter` javadoc'u buna göre düzeltilir.
- Haftalık çubuklarda bu günler sıfır yükseklikte görünür, renk almaz.
- "x/7 gün" sayısı yalnız `isGoalReached` olan günleri sayar.

---

## 2. Kararlar

| # | Konu | Efor | Karar | Atanan |
|---|---|---|---|---|
| C1 | Haftalık özet kartı (B4/U8) | M | **KABUL** (§1.1) | Backend (sorgu + saf hesap) + UI (`WeekBarsView`, kart) |
| C2 | Günlük hatırlatma (R1), varsayılan KAPALI | M | **KABUL** (§1.2). "Her akşam hatırlatayım mı?" teklif satırı **BACKLOG** | Backend (zamanlama, receiver, kanal) + UI (Ayarlar, auto-play) |
| C3 | Hafta sonu için ayrı hedef | M | **KABUL** | Backend (`GoalRules`, prefs, bütün çağrı yerleri) + UI (Ayarlar, etiket) |
| C4 | Ana ekranda "Hedefe X kaldı" | S | **KABUL** | UI |
| C5 | Uyku etiketi kısa ("14 dk") + contentDescription | S | **KABUL** | UI |
| C6 | MIUI'de daraltılmış oynatma bildirimi | S | **BACKLOG → Tur 5** (MediaStyle/MediaSession ile) | — |
| D1 | Broadcast'teki `goal_reached` DB bayrağını yok sayıyor | S | **KABUL**: `reached = todayFlagReached \|\| played >= goal` | Backend |
| D2 | Uyku zamanlayıcı derin uykuda gecikiyor | S | **KABUL**: her komutta ve `setState`'te süresi geçmişse hemen `handleStop()`. Kalıcı çözüm Tur 5 | Backend |
| D3 | Kısma sırasında istasyon değişimi | — | **Sözleşme netleşir** (§1.3) | — |
| D4 | `onTaskRemoved` kaydı asenkron | S | **KABUL**: `onTaskRemoved`/`onDestroy`'da kayıt görevinin `Future`'ı en fazla 300 ms beklenir | Backend |
| D5 | Saat dilimi geri alınınca `date_key` filtresi ekranı donduruyor | S | **KABUL**: MainActivity `TIME_SET`/`TIMEZONE_CHANGED`'de ve onResume'da `shownDateKey=null` yapar | UI |
| D6 | Kayıtsız geçmiş gün rengi | — | **Nötr** (§1.4); yalnız javadoc düzeltilir | UI |
| D7 | Takvim gece yarısında yenilenmiyor | S | **KABUL**: takvim ekranı açıkken gece yarısında ızgarayı ve haftalık kartı yeniler | UI |
| D8 | Soğuk `STOP` sonrası ölü servisin yayın yapması | S | **KABUL**: `destroyed` bayrağı | Backend |

**Sayılar:** 11 kalem kabul edildi: C1, C2, C3, C4, C5, D1, D2, D4, D5, D7, D8. D3 ve D6 sözleşmeye ya da dokümana bağlandı. BACKLOG'a giden: C6 ve hatırlatma teklif satırı. Reddedilen yok.

---

## 3. Sözleşme eklemeleri (bağlayıcı)

### 3.1 Hedef kuralları (C3)
- Prefs'teki mevcut `daily_goal` anahtarı **hafta içi hedefi** olarak kalır, veri taşıma gerekmez. Yeni anahtarlar: `weekend_goal` (long ms; ilk değer hafta içi hedefinin kopyası) ve `weekend_goal_enabled` (boolean, false).
- Cumartesi ve Pazar hafta sonudur.
- Her gün **kendi tarihinin** hedefiyle değerlendirilir. Geçmiş günlerin `isGoalReached` bayrağı yeniden hesaplanmaz. Ayar değişince yalnız bugün `recomputeGoalFlag(today)` ile yeniden değerlendirilir; bayrak yalnız yükselir.
- Cuma→Cumartesi gece yarısında son Cuma kaydı **Cuma'nın hedefiyle** yazılır.
- Broadcast'teki `EXTRA_DAILY_GOAL` = `getGoalFor(currentDayKey)`. UI hedefi broadcast'ten alır. Broadcast yoksa `getGoalFor(DateKeys.today())` kullanılır.
- `EXTRA_GOAL_REACHED` = bugünün DB bayrağı **veya** `played >= goal` (D1).

### 3.2 Yeni / değişen sınıflar ve imzalar (Backend yazar)

```java
// DateKeys: EKLEMELER (UTC'de GregorianCalendar aritmetiği; java.time YOK)
public static String addDays(String dateKey, int delta);
public static int dayOfWeekIso(String dateKey);   // 1=Pzt .. 7=Paz
public static boolean isWeekend(String dateKey);  // Cmt/Paz

// GoalRules: YENİ, saf
public final class GoalRules {
    public static long goalFor(String dateKey, long weekdayGoal, long weekendGoal, boolean weekendEnabled);
}

// PreferenceHelper: DEĞİŞİKLİK
// getDailyGoal / setDailyGoal / getDailyGoalInHours / setDailyGoalInHours KALDIRILIR (derleyici çağrı yerlerini gösterir).
public long getGoalFor(String dateKey);            // GoalRules.goalFor(...)
public long getWeekdayGoal();  public void setWeekdayGoal(long millis);   // MIN/MAX sınırlı, anahtar "daily_goal"
public long getWeekendGoal();  public void setWeekendGoal(long millis);   // MIN/MAX sınırlı
public boolean isWeekendGoalEnabled();  public void setWeekendGoalEnabled(boolean enabled);
public boolean isReminderEnabled();     public void setReminderEnabled(boolean enabled);   // varsayılan false
public int getReminderMinuteOfDay();    public void setReminderMinuteOfDay(int minute);     // varsayılan 1140 (19:00), 0..1439
public String getLastReminderDate();    public void setLastReminderDate(String dateKey);

// ListeningDao: EKLEME (şema değişmez)
@Query("SELECT * FROM listening_logs WHERE date BETWEEN :startKey AND :endKey ORDER BY date ASC")
List<ListeningLog> getLogsBetween(String startKey, String endKey);

// StatsHelper: EKLEMELER
public static final class WeekSummary {
    public final String[] dayKeys;     // 7 eleman, eskiden yeniye; [6] = bugün
    public final long[] dayMillis;     // 7
    public final boolean[] dayReached; // 7 (DB bayrağı)
    public final long total;           // 7 günün toplamı
    public final long avgPerDay;       // total / 7
    public final int reachedCount;
    public final long prevTotal;       // 8–14 gün önce
    public final Integer changePct;    // prevTotal == 0 ise null; aksi halde round((total-prev)*100/prev)
    public boolean isEmpty();          // total == 0
}
public static WeekSummary weekSummary(List<ListeningLog> logs14, String todayKey);  // saf
public static WeekSummary loadWeekSummary(Context context);  // diskIO thread'inde çağrılır (14 günlük sorgu)

// ReminderMath: YENİ, saf
public final class ReminderMath {
    public static long nextTriggerMillis(long nowMillis, int minuteOfDay, java.util.TimeZone tz); // saat geçmişse ertesi gün; DST güvenli
    public static boolean shouldNotify(boolean enabled, long playedMillis, long goalMillis,
                                       boolean reachedFlag, boolean isPlaying,
                                       String lastReminderDate, String todayKey);
    // enabled && !reachedFlag && played < goal && !isPlaying && !todayKey.equals(lastReminderDate)
}

// NotificationChannels: YENİ (servis + receiver ortak)
public final class NotificationChannels {
    public static final String PLAYBACK = "radio_playback";  // mevcut ID'ler korunur
    public static final String GOAL = "goal_events";
    public static final String REMINDER = "daily_reminder";  // IMPORTANCE_DEFAULT
    public static void ensure(Context context);              // API 26+ idempotent
}

// ReminderScheduler: YENİ
public final class ReminderScheduler {
    public static final String EXTRA_AUTO_PLAY = "com.example.radio_timer.extra.AUTO_PLAY";
    public static void sync(Context context);
    // açıksa setAndAllowWhileIdle(RTC_WAKEUP, next, pi), kapalıysa cancel.
    // Sabit requestCode, FLAG_IMMUTABLE|FLAG_UPDATE_CURRENT. setRepeating YOK.
}

// RadioService: EKLEME
public static volatile boolean sessionActive;  // playWhenReady && !idle; ReminderReceiver okur (process yoksa false)
```

**Receiver'lar (manifest, Backend):**
- `ReminderReceiver` (`exported=false`): alarm hedefi.
  - Akış: `goAsync()`, sonra `diskIO`'da bugünün kaydı okunur ve `shouldNotify` sorulur. Bildirim gönderilirse `setLastReminderDate(today)` çağrılır. Her durumda `ReminderScheduler.sync` ile ertesi gün kurulur, `finally` içinde `finish()`.
  - Bildirim yalnız `areNotificationsEnabled()` ve kanal önemi `!= NONE` ise gönderilir; `notify` try/catch(SecurityException) içindedir. Bildirim ID'si 3.
  - Metinler (string anahtarları §3.4):
    - Hiç dinlenmediyse: `reminder_title_none` + `reminder_text_none`.
    - Kısmen dinlendiyse: `reminder_title_partial` + `reminder_text_partial`.
    - Seri ≥ 2 ise `setSubText(reminder_streak_risk)`.
  - Bildirim gövdesi MainActivity'yi açar. "Dinlemeye başla" eylemi (`reminder_action_listen`) MainActivity'yi `EXTRA_AUTO_PLAY=true` ile açar. İki PendingIntent'in requestCode'u farklıdır. `setAutoCancel(true)`.
- `SystemEventsReceiver` (`exported=true`): yalnız `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED` ⇒ `ReminderScheduler.sync`. Servis başlatmaz.
- İzin: `RECEIVE_BOOT_COMPLETED`.

### 3.3 UI'ın Backend'i çağırdığı noktalar
- `MainActivity.onCreate`: `ReminderScheduler.sync(this)` (force-stop sonrası silinen alarmlar için).
- `MainActivity`: intent'te (`onCreate` ve `onNewIntent`) `EXTRA_AUTO_PLAY` varsa son istasyonu `ACTION_PLAY_STATION` ile başlatır. Extra tüketilir, döndürmede tekrar çalmaz.
- `SettingsActivity`:
  - Hedef kaydında `setWeekdayGoal` / `setWeekendGoal` / `setWeekendGoalEnabled`, ardından `StatsHelper.recomputeGoalFlag(today)`.
  - Hatırlatma ayarı değişince `setReminderEnabled` / `setReminderMinuteOfDay`, ardından `ReminderScheduler.sync`.
- `CalendarActivity`: `StatsHelper.loadWeekSummary` diskIO'da çağrılır. Çubuk çentikleri için `prefs.getGoalFor(dayKey)` kullanılır.

### 3.4 String kaynakları (res/ yalnız UI'da)

**Backend'in kullandığı, UI'ın birebir eklemesi ZORUNLU olanlar:**

| Anahtar | Metin |
|---|---|
| `channel_reminder_name` | Günlük hatırlatma |
| `channel_reminder_desc` | Günlük hedefin tamamlanmadıysa akşam hatırlatır |
| `reminder_title_none` | Bugün henüz dinlemedin |
| `reminder_text_none` | Günlük hedefin %1$s. Birkaç dakikayla başla. |
| `reminder_title_partial` | Hedefine %1$s kaldı |
| `reminder_text_partial` | Bugün %1$s dinledin. Devam et! |
| `reminder_streak_risk` | %1$d günlük serin risk altında |
| `reminder_action_listen` | Dinlemeye başla |

(Mevcut `channel_*` playback/goal adları ve açıklamaları NotificationChannels'ta aynen kullanılır; anahtarlar değişmez.)

**UI'ın kendi kullanımı için eklediği anahtarlar (adlar bağlayıcı, metinler önerilen):**

| Anahtar | Metin |
|---|---|
| `week_title` | Son 7 gün |
| `week_total` | Toplam: %1$s |
| `week_avg` | Ortalama: %1$s/gün |
| `week_reached` | Hedef: %1$d/7 gün |
| `week_change` | Önceki 7 güne göre: %1$s |
| `week_change_new` | Önceki 7 güne göre: yeni |
| `week_empty` | Son 7 günde henüz dinleme yok. Bir istasyon seçip başla. |
| `week_cd_summary` | Son 7 gün: toplam %1$s, %2$d gün hedef tuttu |
| `calendar_weekdays_letter` (string-array, Pzt'den) | Pt, Sa, Ça, Pe, Cu, Ct, Pz |
| `goal_remaining` | Hedefe %1$s kaldı |
| `goal_label_weekend` | Hedef: %1$s (hafta sonu) |
| `settings_weekend_switch` | Hafta sonu için farklı hedef |
| `settings_weekday_goal` | Hafta içi hedefi |
| `settings_weekend_goal` | Cumartesi–Pazar hedefi |
| `settings_reminder_title` | Hatırlatma |
| `settings_reminder_switch` | Günlük hatırlatma |
| `settings_reminder_desc` | Hedefin tamamlanmadıysa her gün %1$s\'de hatırlatır |
| `settings_reminder_time` | Saat: %1$s |
| `settings_reminder_permission` | Hatırlatma için bildirim iznine ihtiyaç var |
| `settings_reminder_miui_hint` | Bazı telefonlarda pil tasarrufu hatırlatmayı geciktirebilir |
| `cd_sleep_remaining` | Uyku zamanlayıcı: %1$s kaldı |

---

## 4. Dosya sahipliği (Tur 3)

| Ajan | Dosyalar |
|---|---|
| **Backend (Ajan 3)** | `RadioService`, `PreferenceHelper`, `StatsHelper`, `DateKeys`, `ListeningDao`, `TimeFormatter`, `AppExecutors`; **yeni:** `GoalRules`, `ReminderMath`, `ReminderScheduler`, `ReminderReceiver`, `SystemEventsReceiver`, `NotificationChannels`; `AndroidManifest.xml`; `app/src/test/**` |
| **UI (Ajan 2)** | `MainActivity`, `SettingsActivity`, `CalendarActivity`, `MonthGridAdapter`, `StationAdapter`; **yeni:** `WeekBarsView`; `res/**` |
| **Ajan 1** | `CLAUDE.md`, `docs/**` |

Entegrasyon notu: `getDailyGoal` kaldırıldığı için tam derleme ancak iki taraf da bitince geçer (Faz C).

## 5. Backend iş listesi (Ajan 3)
1. `DateKeys` eklemeleri + `GoalRules` + testler. Testler: yıl/ay sınırında `addDays` (2026-12-31 +1, 2024-02-28 +1, 2025-01-01 −1), `dayOfWeekIso` (2026-11-26 = 4), `isWeekend`, `goalFor`'un üç dalı.
2. `PreferenceHelper` değişiklikleri (§3.2). `getDailyGoal` ailesi kaldırılır. Bütün çağrı yerleri `getGoalFor(currentDayKey)` olur:
   - `RadioService`: `lastKnownGoal` başlangıcı ve **gün değişiminde yeni günün hedefine sıfırlanması**; `saveUnsaved`, `saveIfDirty`, broadcast, bildirim, `maybeCelebrate`.
   - `StatsHelper.recomputeGoalFlag`.
3. D1: `todayFlagReached` alanı. Yüklemede DB'den okunur, kutlama ve `markGoalReached` sonrası true yapılır, gün değişiminde false olur.
4. D2, D4, D8 (§2).
5. `getLogsBetween`, `WeekSummary`, `weekSummary` + testler: boş, önceki 7 gün 0 ⇒ `changePct` null, eksik günler, ay/yıl sınırı, %±.
6. `NotificationChannels`: RadioService'teki kanal oluşturma buraya taşınır.
7. `ReminderMath` + testler: saat geçmiş/gelecek, gece yarısı (1439), DST (`Europe/Berlin` 2026-03-29 ve 2026-10-25), `shouldNotify`'ın her dalı.
8. `ReminderScheduler`, `ReminderReceiver`, `SystemEventsReceiver`, `RadioService.sessionActive`, manifest.

## 6. UI iş listesi (Ajan 2)
1. **C3 Ayarlar:**
   - Hedef bölümünün başlığı switch kapalıyken mevcut başlık, açıkken `settings_weekday_goal`.
   - `settings_weekend_switch` switch'i. Açılınca ikinci bölüm görünür: `settings_weekend_goal`, aynı giriş alanı ve chip seti.
   - Kayıt akışı mevcut davranışla aynıdır: chip anında kaydeder, programatik işaretleme kaydetmez (T8 kuralı her iki chip grubunda geçerli).
2. **C2 Ayarlar:**
   - `settings_reminder_title` bölümü: switch, `settings_reminder_desc` alt metni, `settings_reminder_time` satırı. Satıra dokununca `TimePickerDialog` açılır (`DateFormat.is24HourFormat`). Switch kapalıyken satır devre dışıdır.
   - Switch açılırken API 33+'da izin yoksa:
     - Daha önce sorulmadıysa izin istenir.
     - Sorulmuşsa bildirim ayarlarına yönlendirilir.
     - Reddedilirse switch geri kapanır ve `settings_reminder_permission` gösterilir.
   - `settings_reminder_miui_hint` küçük not metni olarak eklenir.
3. **C1 Takvim:**
   - Ay ızgarasının üstüne bir kart eklenir: `week_title`, `WeekBarsView`, 4 metrik satırı.
   - `WeekBarsView` özel bir View'dur (`onDraw`):
     - 7 sütun, alt etiketler `calendar_weekdays_letter` (her günün `dayOfWeekIso`'suna göre). Bugünün etiketi kalın.
     - Ölçek: `max(en uzun gün, en yüksek çentik hedefi)`. Her çubuğun üstünde o günün hedefi kısa yatay bir çentikle gösterilir.
     - Renkler: hedef tuttu ⇒ `goal_reached` token'ı. Tutmadı ⇒ soluk accent. Bugün ⇒ nötr. Token'lar `values` ve `values-night`'ta tanımlanır.
     - Sütuna dokunmak mevcut gün detayını gösterir.
     - `contentDescription` = `week_cd_summary`.
   - Boş durumda çubuklar ve metrikler gizlenir, `week_empty` gösterilir. `changePct` null ise `week_change_new`; aksi halde işaretli yüzde ("%+18" / "%−12").
   - D6 javadoc düzeltmesi. D7: ekran açıkken gece yarısında ızgara ve kart yenilenir.
4. **C4:** ana kartta yüzde satırının altında `goal_remaining` gösterilir; hedef tutulunca mevcut metin kullanılır.
   - Hafta sonu hedefi aktifse ve bugün hafta sonuysa hedef etiketi `goal_label_weekend` olur.
   - **Seri kartı:** bugün hedef tutulmuşsa (bayrak ya da broadcast) "risk altında" yazmaz. D1 bunu servisten sağlar.
5. **C5:** uyku etiketi yalnız süreyi gösterir ("14 dk"), `maxLines=1`, contentDescription `cd_sleep_remaining`.
6. **D5:** `TIME_SET`/`TIMEZONE_CHANGED` alıcısı (Activity ömrüyle kayıtlı) ve onResume'da `shownDateKey` sıfırlanır.
7. **Auto-play:** §3.3.
8. §3.4'teki string'ler eklenir (Backend'in zorunlu 8 anahtarı birebir). Kullanılmayan kaynak kalmaz.

## 7. Faz D doğrulama
- **Ajan 4:**
  - Ayarlar akışı (iki hedef, hatırlatma switch'i ve saati, izin reddi).
  - Haftalık kartın okunabilirliği ve karanlık modu.
  - Hafta sonu etiketi; "kalan süre" satırı; uyku etiketi.
- **Ajan 5:**
  - Sözleşme uyumu (§3); bütün `getGoalFor` çağrı yerleri, gece yarısı kaydının doğru hedefle yazılması.
  - Receiver'ların servis başlatmaması; manifest `exported` değerleri.
  - Kanal oluşturmanın servis çalışmadan da gerçekleşmesi.
  - Test kapsamı (56'dan fazla); lint `MissingPermission`/`UnspecifiedRegisterReceiverFlag` temiz.
- **Cihaz** (Ajan 1):
  - Redmi'de `adb shell dumpsys alarm` ile alarmın kurulduğunu görmek.
  - Debug'da `adb shell am broadcast` ile `ReminderReceiver`'ı tetiklemek mümkün değil (`exported=false`). Bunun yerine hatırlatma saatini 1–2 dk sonraya ayarlayıp gerçek tetiklenmeyi beklemek.
  - Haftalık kart, hafta sonu hedefi, auto-play.

## 8. Yol haritası güncellemesi
- **Tur 4** (bağımlılık) ve **Tur 5** (MediaSession; C6 ve D2'nin kalıcı çözümü dahil) değişmedi. **Tur 6** (Room v2) değişmedi.
- BACKLOG'a eklenen: hatırlatma teklif satırı ("Her akşam hatırlatayım mı?"); haftalık çubuklarda `ExploreByTouchHelper` ile gün gün erişilebilirlik.

---

## 9. Faz D sonrası düzeltme turu (Tur 3b)

Girdi: Ajan 4 (U1–U11), Ajan 5 (V1–V7), cihaz testi. Cihazda (Redmi, API 35) şunlar doğrulandı:
- Ayarlar ekranı ve hafta sonu bölümü.
- Hatırlatma alarmının kurulması (`dumpsys alarm`). 11:28'e kurulan hatırlatma 11:29:56'da geldi; metin ve "Dinlemeye başla" eylemi doğru.
- Haftalık kart ve "Hedefe X kaldı" satırı.

Cihazda yeni bir bulgu çıktı:
- **R2:** 19:00'a kurulan alarma sistem **+1 saatlik pencere** verdi (`setAndAllowWhileIdle`, API 31+'da inexact).

| # | Karar | Atanan |
|---|---|---|
| V1 | **KABUL.** Süresi geçmiş zamanlayıcı varken `PLAY_STATION`/`TOGGLE`/`SLEEP_TIMER` komutu gelirse zamanlayıcı iptal edilir, komut uygulanır. Diğer komutlarda (`REQUEST_STATE`, `STOP`), tick'te ve `setState`'te `handleStop`. | Backend |
| V2 | **KABUL.** (a) `MainActivity.handleAutoPlay` hatırlatma bildirimini iptal eder. (b) Servis `STATE_PLAYING`'e geçince hatırlatma bildirimini iptal eder. (c) Auto-play'de seçilen istasyon zaten çalıyorsa (`playWhenReady`) `PLAY_STATION` gönderilmez, yalnız durum istenir. Paylaşılan sabit: `ReminderReceiver.NOTIFICATION_ID = 3` (public). | Backend (a için sabit, b) + UI (a, c) |
| V3 | **KABUL.** `setWeekendGoalEnabled(true)` çağrısında `weekend_goal` anahtarı yoksa, aynı `edit()` içinde o anki hafta içi hedefi yazılır. | Backend |
| V4 | **KABUL.** Alarm intent'i planlanan anı taşır (`trigger_at`). Receiver bu anın günü bugünden farklıysa bildirim göndermez, yalnız `sync` yapar. Karar saf `ReminderMath.isSameDay(triggerAtMillis, nowMillis, tz)` ile verilir ve testlenir. | Backend |
| V5 | **KABUL.** `MainActivity.onCreate` `NotificationChannels.ensure(this)` çağırır. | UI |
| V6 | **KABUL.** `lastSaveFuture` alanı; `onDestroy` en fazla 300 ms bekler. | Backend |
| V7 | Kısmen: V4 testi eklenir. Gün değişimi mantığının saf bir yardımcıya çıkarılması **BACKLOG**. | Backend |
| R2 | **KABUL.** `ReminderScheduler.sync` iki alarm kurar: birincil `setWindow(RTC_WAKEUP, t, 10 dk)` (requestCode 100), yedek `setAndAllowWhileIdle(RTC_WAKEUP, t + 20 dk)` (requestCode 101). Gün içinde bildirim gönderildiyse `lastReminderDate` ikincisini bastırır. Kapatınca ikisi de iptal edilir. | Backend |
| U1 | **KABUL.** `settings_reminder_desc` = "Hedefin tamamlanmadıysa seçtiğin saatte hatırlatır" (format argümanı yok). | UI |
| U3 | **KABUL.** Haftalık sütuna dokununca detay görünür olacak şekilde ScrollView kaydırılır. | UI |
| U4 | **KABUL.** Geri/üst geri basıldığında girişler geçerliyse ve kayıtlı değerden farklıysa otomatik kaydedilir. Geçersizse sessizce atılır. | UI |
| U6 | **KABUL.** API 33+'da `shouldShowRequestPermissionRationale` true ise izin yeniden istenir, değilse ayarlara yönlendirilir. "Günlük hatırlatma" kanalının önemi NONE ise uyarı satırı gösterilir ("Açmak için dokun" eki). | UI |
| U7 | **KABUL.** Renkler: gece `week_bar_missed` #9900B894; gündüz `week_bar_missed` #8000B894 ve `week_bar_today` #95A5A6. | UI |
| U9 | **KABUL.** \|%\| > 999 ise "%999+" gösterilir. "yeni" metni aynı kalır. | UI |
| U5, U8, U10, U11 | **BACKLOG.** Toast metinleri, geçmiş günlerin çentikleri, `labelFor`/kontrast, başlık biçimi ve `settings_note` metni. | — |
