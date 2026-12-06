package com.example.radio_timer;

import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Tur 5 T11: servisin {@link RadioService#ACTION_STATE_UPDATE} yayınının değişmez görüntüsü.
 *
 * <p>Alanlar CLAUDE.md'deki servis ⇄ activity sözleşmesinin tüm extra'larını ve T8 yeniden
 * bağlanma alanlarını taşır. Ayrıştırma {@link #parse(Extras)} ile saf yapılır (JUnit'te
 * {@code Map} tabanlı sahte {@link Extras} ile test edilir); {@link #fromIntent(Intent)} yalnız
 * Intent adaptörüdür.</p>
 *
 * <p>Eksik extra varsayılanları eski alıcılarla aynıdır (0, false, null); istisnalar:
 * {@code player_state} → {@code idle}, {@code media_type} → {@code live}, {@code now_playing} /
 * {@code credit_blocked} → "", {@code speed} → 1, {@code pending_credit_ms} → -1 (bilinmiyor).</p>
 */
public final class PlaybackSnapshot {

    /** Ayrıştırma için küçük okuma arayüzü (Intent / Bundle / test Map'i). */
    interface Extras {
        boolean has(@NonNull String key);
        @Nullable String getString(@NonNull String key);
        long getLong(@NonNull String key, long def);
        int getInt(@NonNull String key, int def);
        boolean getBoolean(@NonNull String key, boolean def);
        float getFloat(@NonNull String key, float def);
    }

    /** Servisten henüz yayın gelmedi: {@link #hasServiceState()} false. */
    public static final PlaybackSnapshot EMPTY = new PlaybackSnapshot();

    // --- sözleşme alanları
    private final long millisPlayed;
    private final long dailyGoal;
    private final boolean goalReached;
    @Nullable private final String dateKey;
    /** playWhenReady (connecting/buffering/playing/interrupted ⇒ true). */
    private final boolean isPlaying;
    @NonNull private final String playerState;
    /** Yalnız {@code error} durumunda dolu; aksi halde null. */
    @Nullable private final String errorCode;
    @Nullable private final String errorMessage;
    @Nullable private final String stationUrl;
    @Nullable private final String stationName;
    private final long sleepRemainingMs;
    @NonNull private final String nowPlaying;
    @NonNull private final String mediaType;
    // bölüm modu (canlı modda servis göndermez → null / 0)
    @Nullable private final String showId;
    @Nullable private final String episodeId;
    @Nullable private final String episodeTitle;
    private final long positionMs;
    private final long durationMs;
    private final float speed;
    /** -1 = bilinmiyor (extra yok). */
    private final long pendingCreditMs;
    /** "" ya da {@link RadioService#CREDIT_BLOCKED_LIMIT}. */
    @NonNull private final String creditBlocked;
    @Nullable private final String lastCreditId;
    private final long lastCreditMs;
    private final long coveredMs;
    // --- Tur 5 T8 yeniden bağlanma
    /** 0 = yeniden deneme yok. */
    private final int retryAttempt;
    private final int retryMax;
    private final long retryInMs;
    private final boolean waitingNetwork;
    /** Faz B2 S20: ertelenmiş STOP bekliyor. */
    private final boolean stopPending;

    private final boolean hasServiceState;

    private PlaybackSnapshot() {
        millisPlayed = 0L;
        dailyGoal = 0L;
        goalReached = false;
        dateKey = null;
        isPlaying = false;
        playerState = RadioService.STATE_IDLE;
        errorCode = null;
        errorMessage = null;
        stationUrl = null;
        stationName = null;
        sleepRemainingMs = 0L;
        nowPlaying = "";
        mediaType = RadioService.MEDIA_LIVE;
        showId = null;
        episodeId = null;
        episodeTitle = null;
        positionMs = 0L;
        durationMs = 0L;
        speed = 1f;
        pendingCreditMs = -1L;
        creditBlocked = RadioService.CREDIT_BLOCKED_NONE;
        lastCreditId = null;
        lastCreditMs = 0L;
        coveredMs = 0L;
        retryAttempt = 0;
        retryMax = 0;
        retryInMs = 0L;
        waitingNetwork = false;
        stopPending = false;
        hasServiceState = false;
    }

    private PlaybackSnapshot(@NonNull Extras e) {
        millisPlayed = e.getLong(RadioService.EXTRA_MILLIS_PLAYED, 0L);
        dailyGoal = e.getLong(RadioService.EXTRA_DAILY_GOAL, 0L);
        goalReached = e.getBoolean(RadioService.EXTRA_GOAL_REACHED, false);
        dateKey = e.getString(RadioService.EXTRA_DATE_KEY);
        isPlaying = e.getBoolean(RadioService.EXTRA_IS_PLAYING, false);
        playerState = orDefault(e.getString(RadioService.EXTRA_PLAYER_STATE), RadioService.STATE_IDLE);
        boolean error = RadioService.STATE_ERROR.equals(playerState);
        errorCode = error ? orDefault(e.getString(RadioService.EXTRA_ERROR_CODE), RadioService.ERROR_UNKNOWN) : null;
        errorMessage = error ? e.getString(RadioService.EXTRA_ERROR_MESSAGE) : null;
        stationUrl = e.getString(RadioService.EXTRA_STATION_URL);
        stationName = e.getString(RadioService.EXTRA_STATION_NAME);
        sleepRemainingMs = Math.max(0L, e.getLong(RadioService.EXTRA_SLEEP_REMAINING_MS, 0L));
        nowPlaying = orDefault(e.getString(RadioService.EXTRA_NOW_PLAYING), "");
        mediaType = orDefault(e.getString(RadioService.EXTRA_MEDIA_TYPE), RadioService.MEDIA_LIVE);
        showId = e.getString(RadioService.EXTRA_SHOW_ID);
        episodeId = e.getString(RadioService.EXTRA_EPISODE_ID);
        episodeTitle = e.getString(RadioService.EXTRA_EPISODE_TITLE);
        positionMs = e.getLong(RadioService.EXTRA_POSITION_MS, 0L);
        durationMs = e.getLong(RadioService.EXTRA_DURATION_MS, 0L);
        speed = e.getFloat(RadioService.EXTRA_SPEED, 1f);
        pendingCreditMs = e.getLong(RadioService.EXTRA_PENDING_CREDIT_MS, -1L);
        creditBlocked = orDefault(e.getString(RadioService.EXTRA_CREDIT_BLOCKED), RadioService.CREDIT_BLOCKED_NONE);
        lastCreditId = e.getString(RadioService.EXTRA_LAST_CREDIT_ID);
        lastCreditMs = e.getLong(RadioService.EXTRA_LAST_CREDIT_MS, 0L);
        coveredMs = e.getLong(RadioService.EXTRA_COVERED_MS, 0L);
        retryAttempt = Math.max(0, e.getInt(RadioService.EXTRA_RETRY_ATTEMPT, 0));
        retryMax = Math.max(0, e.getInt(RadioService.EXTRA_RETRY_MAX, 0));
        retryInMs = Math.max(0L, e.getLong(RadioService.EXTRA_RETRY_IN_MS, 0L));
        waitingNetwork = e.getBoolean(RadioService.EXTRA_WAITING_NETWORK, false);
        stopPending = e.getBoolean(RadioService.EXTRA_STOP_PENDING, false);
        hasServiceState = true;
    }

    /** Saf ayrıştırma (Robolectric'siz test edilir). */
    @NonNull
    static PlaybackSnapshot parse(@NonNull Extras extras) {
        return new PlaybackSnapshot(extras);
    }

    /** Servis yayınından görüntü; intent null ise {@link #EMPTY}. */
    @NonNull
    public static PlaybackSnapshot fromIntent(@Nullable Intent intent) {
        if (intent == null) return EMPTY;
        return parse(new IntentExtras(intent));
    }

    // ------------------------------------------------------------------ alanlar

    public long getMillisPlayed() {
        return millisPlayed;
    }

    public long getDailyGoal() {
        return dailyGoal;
    }

    public boolean isGoalReached() {
        return goalReached;
    }

    @Nullable public String getDateKey() {
        return dateKey;
    }

    public boolean isPlaying() {
        return isPlaying;
    }

    @NonNull public String getPlayerState() {
        return playerState;
    }

    @Nullable public String getErrorCode() {
        return errorCode;
    }

    @Nullable public String getErrorMessage() {
        return errorMessage;
    }

    @Nullable public String getStationUrl() {
        return stationUrl;
    }

    @Nullable public String getStationName() {
        return stationName;
    }

    public long getSleepRemainingMs() {
        return sleepRemainingMs;
    }

    @NonNull public String getNowPlaying() {
        return nowPlaying;
    }

    @NonNull public String getMediaType() {
        return mediaType;
    }

    @Nullable public String getShowId() {
        return showId;
    }

    @Nullable public String getEpisodeId() {
        return episodeId;
    }

    @Nullable public String getEpisodeTitle() {
        return episodeTitle;
    }

    public long getPositionMs() {
        return positionMs;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public float getSpeed() {
        return speed;
    }

    public long getPendingCreditMs() {
        return pendingCreditMs;
    }

    @NonNull public String getCreditBlocked() {
        return creditBlocked;
    }

    @Nullable public String getLastCreditId() {
        return lastCreditId;
    }

    public long getLastCreditMs() {
        return lastCreditMs;
    }

    public long getCoveredMs() {
        return coveredMs;
    }

    public int getRetryAttempt() {
        return retryAttempt;
    }

    public int getRetryMax() {
        return retryMax;
    }

    public long getRetryInMs() {
        return retryInMs;
    }

    public boolean isWaitingNetwork() {
        return waitingNetwork;
    }

    /** Faz B2 S20: ertelenmiş STOP bekliyor ({@code player_state} paused kalır); EMPTY'de false. */
    public boolean isStopPending() {
        return stopPending;
    }

    // ------------------------------------------------------------------ türetilmiş

    /** false ⇒ {@link #EMPTY}: servisten henüz yayın alınmadı (DB değerlerini göstermeye devam et). */
    public boolean hasServiceState() {
        return hasServiceState;
    }

    public boolean isEpisode() {
        return RadioService.MEDIA_EPISODE.equals(mediaType);
    }

    /** Bir oturum var (idle değil; paused/completed/error da etkin sayılır). */
    public boolean isActive() {
        return hasServiceState && !RadioService.STATE_IDLE.equals(playerState);
    }

    /** T8: yeniden bağlanma sürüyor ya da ağ bekleniyor ({@code player_state} = connecting). */
    public boolean isRetrying() {
        return !isError() && (retryAttempt > 0 || waitingNetwork);
    }

    /** {@code is_playing} ile aynı (playWhenReady). */
    public boolean isPlayingIntent() {
        return isPlaying;
    }

    public boolean isError() {
        return RadioService.STATE_ERROR.equals(playerState);
    }

    public boolean isCreditLimitBlocked() {
        return RadioService.CREDIT_BLOCKED_LIMIT.equals(creditBlocked);
    }

    /** Gösterilebilir bir kredi taşıyor mu (id dolu ve süre &gt; 0). Bir kez göstermek için Store'un consumeCredit'i. */
    public boolean hasCredit() {
        return lastCreditId != null && !lastCreditId.isEmpty() && lastCreditMs > 0L;
    }

    /** max(0, hedef − dinlenen). */
    public long remainingToGoalMs() {
        return Math.max(0L, dailyGoal - millisPlayed);
    }

    @NonNull
    @Override
    public String toString() {
        return "PlaybackSnapshot{" + playerState + ", media=" + mediaType + ", date=" + dateKey
                + ", played=" + millisPlayed + "/" + dailyGoal + ", retry=" + retryAttempt + "/" + retryMax
                + (waitingNetwork ? " waitNet" : "") + (stopPending ? " stopPending" : "") + (hasServiceState ? "" : " EMPTY") + "}";
    }

    @NonNull
    private static String orDefault(@Nullable String s, @NonNull String def) {
        return s != null ? s : def;
    }

    /** Intent adaptörü. */
    private static final class IntentExtras implements Extras {
        private final Intent intent;

        IntentExtras(@NonNull Intent intent) {
            this.intent = intent;
        }

        @Override public boolean has(@NonNull String key) { return intent.hasExtra(key); }
        @Nullable @Override public String getString(@NonNull String key) { return intent.getStringExtra(key); }
        @Override public long getLong(@NonNull String key, long def) { return intent.getLongExtra(key, def); }
        @Override public int getInt(@NonNull String key, int def) { return intent.getIntExtra(key, def); }
        @Override public boolean getBoolean(@NonNull String key, boolean def) { return intent.getBooleanExtra(key, def); }
        @Override public float getFloat(@NonNull String key, float def) { return intent.getFloatExtra(key, def); }
    }
}
