package com.example.radio_timer;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;

public class PreferenceHelper {
    private static final String PREF_NAME = "radio_prefs";
    /** Hafta içi hedefi (geriye uyumluluk için anahtar adı değişmedi). */
    private static final String KEY_DAILY_GOAL = "daily_goal";
    private static final String KEY_WEEKEND_GOAL = "weekend_goal";
    private static final String KEY_WEEKEND_GOAL_ENABLED = "weekend_goal_enabled";
    private static final String KEY_REMINDER_ENABLED = "reminder_enabled";
    private static final String KEY_REMINDER_MINUTE = "reminder_minute_of_day";
    private static final String KEY_LAST_REMINDER_DATE = "last_reminder_date";
    private static final int DEFAULT_REMINDER_MINUTE = 19 * 60;
    private static final String KEY_LAST_STATION_URL = "last_station_url";
    private static final String KEY_LAST_STATION_NAME = "last_station_name";
    private static final String KEY_LAST_CELEBRATED_DATE = "last_celebrated_date";
    private static final String KEY_NOTIF_PERMISSION_ASKED = "notif_permission_asked";
    private static final long DEFAULT_GOAL = 14_400_000L; // 4 saat (varsayılan)
    private static final String KEY_PODCAST_SPEED = "podcast_speed";
    private static final String KEY_TRANSCRIPT_VISIBLE = "transcript_visible";
    private static final String KEY_TRANSCRIPT_TEXT_SP = "transcript_text_sp";
    private static final String KEY_DOWNLOAD_WIFI_ONLY = "download_wifi_only";
    private static final String KEY_MAIN_TAB = "main_tab";
    private static final String KEY_TRANSCRIPT_TIP_SHOWN = "transcript_tip_shown";
    private static final String KEY_USER_LEVEL = "user_level";
    private static final String KEY_STATION_REGION = "station_region";
    /** Bölüm listesi sıralaması, dizi başına: anahtar + showId; true = en eski önce. */
    private static final String KEY_EPISODE_SORT_OLDEST_PREFIX = "episode_sort_oldest_";
    private static final String KEY_SYNC_HINT_DISMISSED = "sync_hint_dismissed";
    private static final String KEY_THEME_MODE = "theme_mode";
    private static final String KEY_PALETTE = "palette";
    /** Varsayılan palet (Adım 1 §6.3). */
    public static final String DEFAULT_PALETTE = "zumrut";
    /** Geçerli palet kimlikleri (küçük harf; sıra = Ayarlar'daki gösterim sırası, §6.2). */
    static final String[] PALETTE_IDS = {
            "zumrut", "mercan", "amber", "okyanus", "lavanta", "gul",
            "orman", "kum", "bordo", "turuncu", "grafit"
    };
    /** Kullanıcı seviyeleri (Tur 4c §4); "" = Bilmiyorum. */
    public static final String LEVEL_A2 = "A2";
    public static final String LEVEL_B1 = "B1";
    public static final String LEVEL_B2 = "B2";
    public static final String LEVEL_C1 = "C1";
    public static final String LEVEL_UNKNOWN = "";
    public static final int MIN_TRANSCRIPT_SP = 14;
    public static final int MAX_TRANSCRIPT_SP = 24;
    private static final int DEFAULT_TRANSCRIPT_SP = 18;

    public static final long MIN_GOAL_MILLIS = 60_000L;        // 1 dk
    public static final long MAX_GOAL_MILLIS = 86_400_000L;    // 24 sa

    private final SharedPreferences prefs;

    public PreferenceHelper(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    /** Bölüm listesi en eski önce mi (varsayılan: en yeni önce). */
    public boolean isEpisodeSortOldest(String showId) {
        return prefs.getBoolean(KEY_EPISODE_SORT_OLDEST_PREFIX + showId, false);
    }

    public void setEpisodeSortOldest(String showId, boolean oldest) {
        prefs.edit().putBoolean(KEY_EPISODE_SORT_OLDEST_PREFIX + showId, oldest).apply();
    }

    private static long clampGoal(long millis) {
        return Math.max(MIN_GOAL_MILLIS, Math.min(MAX_GOAL_MILLIS, millis));
    }

    /** O tarihin hedefi (ms): hafta sonu hedefi açıksa Cmt/Paz için hafta sonu hedefi. */
    public long getGoalFor(String dateKey) {
        return GoalRules.goalFor(dateKey, getWeekdayGoal(), getWeekendGoal(), isWeekendGoalEnabled());
    }

    /** Hafta içi hedefi (ms); her zaman MIN..MAX aralığında. Anahtar eski "daily_goal". */
    public long getWeekdayGoal() {
        return clampGoal(prefs.getLong(KEY_DAILY_GOAL, DEFAULT_GOAL));
    }

    public void setWeekdayGoal(long millis) {
        prefs.edit().putLong(KEY_DAILY_GOAL, clampGoal(millis)).apply();
    }

    /** Hafta sonu hedefi (ms); hiç kaydedilmediyse hafta içi hedefinin kopyası. */
    public long getWeekendGoal() {
        if (!prefs.contains(KEY_WEEKEND_GOAL)) return getWeekdayGoal();
        return clampGoal(prefs.getLong(KEY_WEEKEND_GOAL, DEFAULT_GOAL));
    }

    public void setWeekendGoal(long millis) {
        prefs.edit().putLong(KEY_WEEKEND_GOAL, clampGoal(millis)).apply();
    }

    public boolean isWeekendGoalEnabled() {
        return prefs.getBoolean(KEY_WEEKEND_GOAL_ENABLED, false);
    }

    /** V3: ilk açılışta hafta sonu hedefi o anki hafta içi hedefiyle sabitlenir (aynı edit içinde). */
    public void setWeekendGoalEnabled(boolean enabled) {
        SharedPreferences.Editor editor = prefs.edit().putBoolean(KEY_WEEKEND_GOAL_ENABLED, enabled);
        if (enabled && !prefs.contains(KEY_WEEKEND_GOAL)) {
            editor.putLong(KEY_WEEKEND_GOAL, getWeekdayGoal());
        }
        editor.apply();
    }

    /** Günlük hatırlatma; varsayılan kapalı. */
    public boolean isReminderEnabled() {
        return prefs.getBoolean(KEY_REMINDER_ENABLED, false);
    }

    public void setReminderEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_REMINDER_ENABLED, enabled).apply();
    }

    /** Hatırlatma saati, gece yarısından itibaren dakika (0..1439); varsayılan 1140 (19:00). */
    public int getReminderMinuteOfDay() {
        return clampMinute(prefs.getInt(KEY_REMINDER_MINUTE, DEFAULT_REMINDER_MINUTE));
    }

    public void setReminderMinuteOfDay(int minute) {
        prefs.edit().putInt(KEY_REMINDER_MINUTE, clampMinute(minute)).apply();
    }

    private static int clampMinute(int minute) {
        return Math.max(0, Math.min(1439, minute));
    }

    /** Aynı gün ikinci hatırlatmayı engellemek için. */
    @Nullable
    public String getLastReminderDate() {
        return prefs.getString(KEY_LAST_REMINDER_DATE, null);
    }

    public void setLastReminderDate(String dateKey) {
        prefs.edit().putString(KEY_LAST_REMINDER_DATE, dateKey).apply();
    }

    /** Son istasyonun adresi; eski CBC adresi güncel adrese çevrilmiş olarak döner (Tur 4c §1). */
    @Nullable
    public String getLastStationUrl() {
        return StationRepository.canonicalUrl(prefs.getString(KEY_LAST_STATION_URL, null));
    }

    @Nullable
    public String getLastStationName() {
        return prefs.getString(KEY_LAST_STATION_NAME, null);
    }

    public void setLastStation(String url, String name) {
        prefs.edit()
                .putString(KEY_LAST_STATION_URL, url)
                .putString(KEY_LAST_STATION_NAME, name)
                .apply();
    }

    // ------------------------------------------------------------------ son ortam (Faz B3 C6)

    /** Son ortam türü: canlı radyo. */
    public static final String MEDIA_LIVE = "live";
    /** Son ortam türü: podcast bölümü. */
    public static final String MEDIA_EPISODE = "episode";
    private static final String KEY_LAST_MEDIA_TYPE = "last_media_type";
    private static final String KEY_LAST_SHOW_ID = "last_show_id";
    private static final String KEY_LAST_EPISODE_ID = "last_episode_id";

    /** Bilinen tür aynen; bilinmeyen/null ⇒ {@link #MEDIA_LIVE}. Bölüm türü kimliksizse de canlıya düşülür. */
    static String normalizeMediaType(@Nullable String type, @Nullable String episodeId) {
        if (MEDIA_EPISODE.equals(type) && episodeId != null && !episodeId.isEmpty()) return MEDIA_EPISODE;
        return MEDIA_LIVE;
    }

    /**
     * C6: servis oturum başında yazar (apply ⇒ ana thread bloklanmaz). {@code live} için kimlikler silinmez:
     * son bölüm bilgisi korunur, yalnız tür değişir. Mevcut son istasyon tercihi ayrıdır ve aynen kalır.
     */
    public void setLastMedia(String type, @Nullable String showId, @Nullable String episodeId) {
        SharedPreferences.Editor editor = prefs.edit();
        if (MEDIA_EPISODE.equals(type) && episodeId != null && !episodeId.isEmpty()) {
            editor.putString(KEY_LAST_MEDIA_TYPE, MEDIA_EPISODE)
                    .putString(KEY_LAST_SHOW_ID, showId)
                    .putString(KEY_LAST_EPISODE_ID, episodeId);
        } else {
            editor.putString(KEY_LAST_MEDIA_TYPE, MEDIA_LIVE);
        }
        editor.apply();
    }

    /** {@code "live"} ya da {@code "episode"}; varsayılan {@code "live"} (kimliksiz bölüm kaydı da canlı sayılır). */
    public String getLastMediaType() {
        return normalizeMediaType(prefs.getString(KEY_LAST_MEDIA_TYPE, null), getLastEpisodeId());
    }

    @Nullable
    public String getLastShowId() {
        return prefs.getString(KEY_LAST_SHOW_ID, null);
    }

    @Nullable
    public String getLastEpisodeId() {
        return prefs.getString(KEY_LAST_EPISODE_ID, null);
    }

    /** U4: aynı gün ikinci kutlamayı engellemek için. */
    @Nullable
    public String getLastCelebratedDate() {
        return prefs.getString(KEY_LAST_CELEBRATED_DATE, null);
    }

    public void setLastCelebratedDate(String dateKey) {
        prefs.edit().putString(KEY_LAST_CELEBRATED_DATE, dateKey).apply();
    }

    /** T10: bildirim izni daha önce soruldu mu (yalnız bir kez sorulur). */
    public boolean wasNotificationPermissionAsked() {
        return prefs.getBoolean(KEY_NOTIF_PERMISSION_ASKED, false);
    }

    public void setNotificationPermissionAsked() {
        prefs.edit().putBoolean(KEY_NOTIF_PERMISSION_ASKED, true).apply();
    }

    // ------------------------------------------------------------------ podcast (Tur 4, §3.3)

    /** Podcast hızı; yalnız 0.75 / 0.9 / 1 / 1.25 (en yakın kademeye yuvarlanır). Varsayılan 1. */
    public float getPodcastSpeed() {
        return EpisodeProgressMath.normalizeSpeed(prefs.getFloat(KEY_PODCAST_SPEED, 1f));
    }

    public void setPodcastSpeed(float speed) {
        prefs.edit().putFloat(KEY_PODCAST_SPEED, EpisodeProgressMath.normalizeSpeed(speed)).apply();
    }

    /** Transkript görünür mü; varsayılan true. */
    public boolean isTranscriptVisible() {
        return prefs.getBoolean(KEY_TRANSCRIPT_VISIBLE, true);
    }

    public void setTranscriptVisible(boolean visible) {
        prefs.edit().putBoolean(KEY_TRANSCRIPT_VISIBLE, visible).apply();
    }

    /** Transkript yazı boyutu (sp), 14..24; varsayılan 18. */
    public int getTranscriptTextSp() {
        return clampTextSp(prefs.getInt(KEY_TRANSCRIPT_TEXT_SP, DEFAULT_TRANSCRIPT_SP));
    }

    public void setTranscriptTextSp(int sp) {
        prefs.edit().putInt(KEY_TRANSCRIPT_TEXT_SP, clampTextSp(sp)).apply();
    }

    private static int clampTextSp(int sp) {
        return Math.max(MIN_TRANSCRIPT_SP, Math.min(MAX_TRANSCRIPT_SP, sp));
    }

    /** "Yalnız Wi-Fi ile indir"; varsayılan true. */
    public boolean isDownloadWifiOnly() {
        return prefs.getBoolean(KEY_DOWNLOAD_WIFI_ONLY, true);
    }

    public void setDownloadWifiOnly(boolean wifiOnly) {
        prefs.edit().putBoolean(KEY_DOWNLOAD_WIFI_ONLY, wifiOnly).apply();
    }

    /** Ana ekran sekmesi: 0 = Radyo (varsayılan), 1 = Podcast. Negatif değer 0 olur. */
    public int getMainTab() {
        return Math.max(0, prefs.getInt(KEY_MAIN_TAB, 0));
    }

    public void setMainTab(int tab) {
        prefs.edit().putInt(KEY_MAIN_TAB, Math.max(0, tab)).apply();
    }

    /** Tek seferlik "önce metni gizleyip dinle" ipucu gösterildi mi. */
    public boolean wasTranscriptTipShown() {
        return prefs.getBoolean(KEY_TRANSCRIPT_TIP_SHOWN, false);
    }

    public void setTranscriptTipShown() {
        prefs.edit().putBoolean(KEY_TRANSCRIPT_TIP_SHOWN, true).apply();
    }

    // ------------------------------------------------------------------ Tur 4c: seviye ve bölge

    /** "A2" | "B1" | "B2" | "C1" | "" (Bilmiyorum, varsayılan). Bilinmeyen kayıt "" sayılır. */
    public String getUserLevel() {
        return normalizeLevel(prefs.getString(KEY_USER_LEVEL, LEVEL_UNKNOWN));
    }

    public void setUserLevel(@Nullable String level) {
        prefs.edit().putString(KEY_USER_LEVEL, normalizeLevel(level)).apply();
    }

    static String normalizeLevel(@Nullable String level) {
        if (LEVEL_A2.equals(level) || LEVEL_B1.equals(level) || LEVEL_B2.equals(level) || LEVEL_C1.equals(level)) {
            return level;
        }
        return LEVEL_UNKNOWN;
    }

    /**
     * Radyo sekmesinde seçili filtre ({@link StationRepository#filterGroups()} değeri); "" = Tümü (varsayılan).
     * Göç (K13): eski "af"/"as" kaydı "afas" olarak döner ve yazılır. Bilinmeyen kayıt "" sayılır.
     */
    public String getStationRegion() {
        String r = prefs.getString(KEY_STATION_REGION, "");
        String migrated = migrateStationFilter(r);
        if (r != null && !r.equals(migrated) && Station.FILTER_AFRICA_ASIA.equals(migrated)) {
            prefs.edit().putString(KEY_STATION_REGION, migrated).apply();
        }
        return migrated;
    }

    /** Saf göç: af/as ⇒ afas; geçerli filtre aynen; diğerleri "". */
    static String migrateStationFilter(@Nullable String r) {
        if (r == null) return "";
        if (Station.REGION_AFRICA.equals(r) || Station.REGION_ASIA.equals(r)) return Station.FILTER_AFRICA_ASIA;
        return StationRepository.filterGroups().contains(r) ? r : "";
    }

    /** Senkron metin ipucu "Anladım" ile kapatıldı mı (F11); kapatılınca bir daha gösterilmez. */
    public boolean isSyncHintDismissed() {
        return prefs.getBoolean(KEY_SYNC_HINT_DISMISSED, false);
    }

    public void setSyncHintDismissed() {
        prefs.edit().putBoolean(KEY_SYNC_HINT_DISMISSED, true).apply();
    }

    public void setStationRegion(@Nullable String region) {
        String r = migrateStationFilter(region);
        prefs.edit().putString(KEY_STATION_REGION, r).apply();
    }

    // ------------------------------------------------------------------ Adım 1 Faz A: tema (§6.3)

    /**
     * Gece modu: {@link AppCompatDelegate#MODE_NIGHT_FOLLOW_SYSTEM} (varsayılan),
     * {@link AppCompatDelegate#MODE_NIGHT_NO} veya {@link AppCompatDelegate#MODE_NIGHT_YES}.
     * Bilinmeyen kayıt FOLLOW_SYSTEM sayılır.
     */
    public int getThemeMode() {
        return normalizeThemeMode(prefs.getInt(KEY_THEME_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
    }

    public void setThemeMode(int mode) {
        prefs.edit().putInt(KEY_THEME_MODE, normalizeThemeMode(mode)).apply();
    }

    /** Saf: yalnız FOLLOW_SYSTEM / NO / YES geçer; diğerleri (AUTO_BATTERY, UNSPECIFIED…) FOLLOW_SYSTEM. */
    static int normalizeThemeMode(int mode) {
        if (mode == AppCompatDelegate.MODE_NIGHT_NO || mode == AppCompatDelegate.MODE_NIGHT_YES) return mode;
        return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
    }

    /** Renk paleti kimliği ({@link #PALETTE_IDS}); bilinmeyen kayıt "zumrut". */
    public String getPalette() {
        return normalizePalette(prefs.getString(KEY_PALETTE, DEFAULT_PALETTE));
    }

    public void setPalette(@Nullable String paletteId) {
        prefs.edit().putString(KEY_PALETTE, normalizePalette(paletteId)).apply();
    }

    /** Saf: geçerli kimlik aynen (büyük/küçük harf ve boşluk duyarsız); diğerleri "zumrut". */
    static String normalizePalette(@Nullable String paletteId) {
        if (paletteId == null) return DEFAULT_PALETTE;
        String id = paletteId.trim().toLowerCase(java.util.Locale.ROOT);
        for (String p : PALETTE_IDS) {
            if (p.equals(id)) return p;
        }
        return DEFAULT_PALETTE;
    }

    // ------------------------------------------------------------------ Tur 6: kelime kartları / YZ

    private static final String KEY_AI_ENABLED = "ai_cards_enabled";
    private static final String KEY_DAILY_NEW_CARDS = "daily_new_cards";
    private static final String KEY_CARD_NOTES = "card_style_notes";
    private static final String KEY_AI_USAGE_DAY = "ai_usage_day";
    private static final String KEY_AI_USAGE_COUNT = "ai_usage_count";
    private static final String KEY_AI_BLOCKED_UNTIL = "ai_blocked_until";
    private static final String KEY_AI_LAST_ERROR = "ai_last_error";
    private static final String KEY_AI_LAST_MODEL = "ai_last_model";
    public static final int DEFAULT_DAILY_NEW_CARDS = 10;
    public static final int[] DAILY_NEW_CARD_CHOICES = {5, 10, 15, 20};

    public boolean isAiCardsEnabled() {
        return prefs.getBoolean(KEY_AI_ENABLED, true);
    }

    public void setAiCardsEnabled(boolean on) {
        prefs.edit().putBoolean(KEY_AI_ENABLED, on).apply();
    }

    public int getDailyNewCards() {
        int v = prefs.getInt(KEY_DAILY_NEW_CARDS, DEFAULT_DAILY_NEW_CARDS);
        return v < 1 ? DEFAULT_DAILY_NEW_CARDS : Math.min(v, 50);
    }

    public void setDailyNewCards(int n) {
        prefs.edit().putInt(KEY_DAILY_NEW_CARDS, n).apply();
    }

    /** Kalıcı kart tercihleri ("ipuçları kısa olsun"); her yeni kart bunlara göre yazılır. */
    public java.util.List<String> getCardNotes() {
        java.util.List<String> out = new java.util.ArrayList<>();
        String raw = prefs.getString(KEY_CARD_NOTES, "");
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\n")) {
            if (!line.trim().isEmpty()) out.add(line.trim());
        }
        return out;
    }

    public void setCardNotes(java.util.List<String> notes) {
        StringBuilder b = new StringBuilder();
        for (String n : notes) {
            String t = n == null ? "" : n.replace('\n', ' ').trim();
            if (t.isEmpty()) continue;
            if (b.length() > 0) b.append('\n');
            b.append(t);
        }
        prefs.edit().putString(KEY_CARD_NOTES, b.toString()).apply();
    }

    /** Bugün (Pasifik günü) gönderilen YZ isteği sayısı. */
    public int getAiUsageToday(long now) {
        String day = AiQuota.pacificDay(now);
        return day.equals(prefs.getString(KEY_AI_USAGE_DAY, "")) ? prefs.getInt(KEY_AI_USAGE_COUNT, 0) : 0;
    }

    public synchronized void addAiUsage(long now) {
        String day = AiQuota.pacificDay(now);
        int n = day.equals(prefs.getString(KEY_AI_USAGE_DAY, "")) ? prefs.getInt(KEY_AI_USAGE_COUNT, 0) : 0;
        prefs.edit().putString(KEY_AI_USAGE_DAY, day).putInt(KEY_AI_USAGE_COUNT, n + 1).apply();
    }

    /** Kota doldu: bu ana kadar istek gönderilmez (0 = engel yok). */
    public long getAiBlockedUntil() {
        return prefs.getLong(KEY_AI_BLOCKED_UNTIL, 0L);
    }

    public void setAiBlockedUntil(long millis) {
        prefs.edit().putLong(KEY_AI_BLOCKED_UNTIL, millis).apply();
    }

    /** Son YZ hatası (Ayarlar'da gösterilir: "Anahtar geçersiz" gibi); null = yok. */
    @Nullable
    public String getAiLastError() {
        return prefs.getString(KEY_AI_LAST_ERROR, null);
    }

    public void setAiLastError(@Nullable String kind) {
        if (kind == null) prefs.edit().remove(KEY_AI_LAST_ERROR).apply();
        else prefs.edit().putString(KEY_AI_LAST_ERROR, kind).apply();
    }

    @Nullable
    public String getAiLastModel() {
        return prefs.getString(KEY_AI_LAST_MODEL, null);
    }

    public void setAiLastModel(String model) {
        prefs.edit().putString(KEY_AI_LAST_MODEL, model).apply();
    }
}
