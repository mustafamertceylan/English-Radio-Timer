package com.example.radio_timer;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.TaskStackBuilder;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Radyo oynatma servisi: ExoPlayer, saniyelik sayaç, Room kaydı, bildirimler, uyku zamanlayıcı.
 * Sözleşme: docs/tur1-kararlar.md §2, §8.2, docs/tur2-kararlar.md §3, docs/tur3-kararlar.md §3 ve
 * docs/tur4-kararlar.md §2–§3 (bölüm modu: podcast çalma, kapsam ölçümü, tamamlanınca kredi).
 */
public class RadioService extends Service {

    private static final String TAG = "RadioService";

    // ---- Servis -> Activity broadcast ----
    public static final String ACTION_STATE_UPDATE = "com.example.radio_timer.STATE_UPDATE";

    public static final String EXTRA_MILLIS_PLAYED = "millis_played";
    public static final String EXTRA_DAILY_GOAL = "daily_goal";
    public static final String EXTRA_GOAL_REACHED = "goal_reached";
    public static final String EXTRA_DATE_KEY = "date_key";
    public static final String EXTRA_IS_PLAYING = "is_playing";
    public static final String EXTRA_PLAYER_STATE = "player_state";
    public static final String EXTRA_ERROR_CODE = "error_code";
    public static final String EXTRA_ERROR_MESSAGE = "error_message";
    public static final String EXTRA_STATION_URL = "station_url";
    public static final String EXTRA_STATION_NAME = "station_name";
    /** long: uyku zamanlayıcı yoksa 0, varsa kalan ms (>0). */
    public static final String EXTRA_SLEEP_REMAINING_MS = "sleep_remaining_ms";
    /**
     * String (Tur 4c §2.2): canlı yayının "şu an çalan" başlığı (ICY StreamTitle / HLS ID3). Her yayında
     * bulunur; yoksa, bölüm modunda, istasyon değişince ve durunca "".
     */
    public static final String EXTRA_NOW_PLAYING = "now_playing";
    /** "Şu an çalan" başlığının en uzun hali (karakter). */
    static final int MAX_NOW_PLAYING_CHARS = 120;
    /** String: {@link #MEDIA_LIVE} | {@link #MEDIA_EPISODE}. */
    public static final String EXTRA_MEDIA_TYPE = "media_type";
    /** String; bölüm modunda dolu (PLAY_EPISODE'un da girdisi). */
    public static final String EXTRA_SHOW_ID = "show_id";
    public static final String EXTRA_EPISODE_ID = "episode_id";
    public static final String EXTRA_EPISODE_TITLE = "episode_title";
    /** long; bölüm modunda konum ve süre (bilinmiyorsa 0). */
    public static final String EXTRA_POSITION_MS = "position_ms";
    public static final String EXTRA_DURATION_MS = "duration_ms";
    /** float; bölüm modunda hız (SET_SPEED'in de girdisi). */
    public static final String EXTRA_SPEED = "speed";
    /** long: tamamlanınca eklenecek süre; sınır dolduysa ya da bu oturum sayıldıysa 0. */
    public static final String EXTRA_PENDING_CREDIT_MS = "pending_credit_ms";
    /** String: {@link #CREDIT_BLOCKED_NONE} | {@link #CREDIT_BLOCKED_LIMIT}. */
    public static final String EXTRA_CREDIT_BLOCKED = "credit_blocked";
    /** Son verilen kredi (her yayında taşınır; yoksa "" / 0). UI aynı kimliği ikinci kez göstermez. */
    public static final String EXTRA_LAST_CREDIT_ID = "last_credit_id";
    public static final String EXTRA_LAST_CREDIT_MS = "last_credit_ms";
    /** long: bölümde dinlenmiş benzersiz içerik süresi (kapsam toplamı); canlı modda 0 (docs/tur4d-kararlar.md K11). */
    public static final String EXTRA_COVERED_MS = "covered_ms";

    public static final String MEDIA_LIVE = "live";
    public static final String MEDIA_EPISODE = "episode";
    public static final String CREDIT_BLOCKED_NONE = "";
    public static final String CREDIT_BLOCKED_LIMIT = "limit";

    public static final String STATE_IDLE = "idle";
    public static final String STATE_CONNECTING = "connecting";
    public static final String STATE_BUFFERING = "buffering";
    public static final String STATE_PLAYING = "playing";
    public static final String STATE_PAUSED = "paused";
    public static final String STATE_ERROR = "error";
    /** playWhenReady true ama oynatma geçici olarak bastırılmış (kısa focus kaybı vb.). Sayaç ilerlemez. */
    public static final String STATE_INTERRUPTED = "interrupted";
    /** Bölüm sonuna gelindi (yalnız bölüm modu). is_playing=false; TOGGLE baştan başlatır. */
    public static final String STATE_COMPLETED = "completed";

    public static final String ERROR_NETWORK = "network";
    public static final String ERROR_SOURCE = "source";
    public static final String ERROR_UNKNOWN = "unknown";

    // ---- Activity -> Servis action'ları ----
    public static final String ACTION_PLAY_STATION = "com.example.radio_timer.action.PLAY_STATION";
    public static final String ACTION_TOGGLE = "com.example.radio_timer.action.TOGGLE";
    public static final String ACTION_STOP = "com.example.radio_timer.action.STOP";
    public static final String ACTION_REQUEST_STATE = "com.example.radio_timer.action.REQUEST_STATE";
    public static final String ACTION_SLEEP_TIMER = "com.example.radio_timer.action.SLEEP_TIMER";
    /** int: 0 = iptal; servis 1..180 aralığına sıkıştırır. */
    public static final String EXTRA_SLEEP_MINUTES = "sleep_minutes";
    /**
     * EXTRA_SHOW_ID + EXTRA_EPISODE_ID; startForegroundService. İsteğe bağlı EXTRA_SEEK_TO_MS (long):
     * kaldığın yer yerine o konumdan başlar (K8).
     */
    public static final String ACTION_PLAY_EPISODE = "com.example.radio_timer.action.PLAY_EPISODE";
    /** EXTRA_SEEK_DELTA_MS (long) VEYA EXTRA_SEEK_TO_MS (long); startService + try/catch. Canlı modda yok sayılır. */
    public static final String ACTION_SEEK = "com.example.radio_timer.action.SEEK";
    public static final String EXTRA_SEEK_DELTA_MS = "seek_delta_ms";
    public static final String EXTRA_SEEK_TO_MS = "seek_to_ms";
    /**
     * boolean (SEEK için, varsayılan false): true ise seek'ten sonra çalmaya başlar; {@code completed} durumunda
     * seek_to_ms ile birlikte gelirse bölüm o konumdan yeni oturumla yeniden oynatılır (K7).
     */
    public static final String EXTRA_PLAY = "play";
    /** EXTRA_SPEED (float: 0.75/0.9/1/1.25); startService + try/catch. Canlı modda yok sayılır. */
    public static final String ACTION_SET_SPEED = "com.example.radio_timer.action.SET_SPEED";

    // ---- Bildirim ----
    private static final int NOTIFICATION_ID_PLAYBACK = 1;
    private static final int NOTIFICATION_ID_GOAL = 2;
    private static final int REQUEST_CODE_TOGGLE = 1;
    private static final int REQUEST_CODE_STOP = 2;
    private static final int REQUEST_CODE_REPLAY = 3;
    private static final int REQUEST_CODE_OPEN_PLAYER = 4;
    private static final long REPLAY_MS = 10_000L;
    /** Bölüm modunda kaldığın yer en az bu aralıkla kaydedilir. */
    private static final long EPISODE_SAVE_INTERVAL_MS = 10_000L;

    private static final long TICK_INTERVAL_MS = 1000L;
    /** T2: process ölümünde en fazla bu kadar süre kaybolur. */
    private static final long SAVE_INTERVAL_MS = 15_000L;
    /** Tek hesaplamada eklenebilecek en büyük süre (güvenlik sınırı). */
    private static final long MAX_ACCOUNT_DELTA_MS = 60_000L;
    /** D4: onTaskRemoved/onDestroy'da kayıt görevinin en fazla beklenme süresi. */
    private static final long SAVE_AWAIT_MS = 300L;

    private static final int SLEEP_MIN_MINUTES = 1;
    private static final int SLEEP_MAX_MINUTES = 180;
    private static final long SLEEP_FADE_MS = 30_000L;
    private static final long SLEEP_FADE_STEP_MS = 1000L;

    /**
     * Uygulamaya özgü UA. Tarayıcı UA'sı (Mozilla/Chrome) KULLANILMAZ: StreamTheWorld (CBC, C-SPAN, RTÉ,
     * SAfm, CNA938) tarayıcılara yalnız 32 KB önizleme verip bağlantıyı kesiyor, NPR ise hiç yanıt vermiyor
     * (curl + cihaz, 2026-12-01; docs/tur4c-kararlar.md §8). 17 istasyonun hepsi bu UA ile akış veriyor.
     */
    private static final String USER_AGENT = "RadioTimer/1.0 (Linux; Android) ExoPlayerLib/1.2.1";

    /**
     * Çalma oturumu var mı (playWhenReady açık ve idle/error değil). ReminderReceiver okur;
     * process yoksa varsayılan false.
     */
    public static volatile boolean sessionActive = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!tickRunning) return;
            onTick();
            if (tickRunning) handler.postDelayed(this, TICK_INTERVAL_MS);
        }
    };
    private boolean tickRunning = false;

    // Uyku zamanlayıcı: ayrı Handler, iki iş (ses kısma + bitiş)
    private final Handler sleepHandler = new Handler(Looper.getMainLooper());
    private long sleepEndElapsed = 0L;
    private final Runnable sleepFadeRunnable = new Runnable() {
        @Override
        public void run() {
            if (sleepEndElapsed <= 0) return;
            long remaining = sleepEndElapsed - SystemClock.elapsedRealtime();
            if (remaining <= 0) return;
            float volume = Math.max(0f, Math.min(1f, remaining / (float) SLEEP_FADE_MS));
            if (exoPlayer != null) exoPlayer.setVolume(volume);
            sleepHandler.postDelayed(this, SLEEP_FADE_STEP_MS);
        }
    };
    private final Runnable sleepEndRunnable = new Runnable() {
        @Override
        public void run() {
            Log.d(TAG, "Uyku zamanlayıcı bitti");
            cancelSleepTimer();
            handleStop();
        }
    };

    private ExoPlayer exoPlayer;
    private PreferenceHelper prefs;
    private NotificationManager notificationManager;
    private NotificationCompat.Builder playbackBuilder;
    private String lastNotificationKey;

    // Oynatma durumu
    private String playerState = STATE_IDLE;
    @Nullable private String errorCode;
    @Nullable private String errorMessage;
    private boolean inError = false;
    private boolean hasMedia = false;
    /** Son prepare'den beri en az bir kez READY olundu mu. */
    private boolean isPlayerReady = false;
    /** Kaynak değişirken/hazırlanırken geçici playWhenReady=false kaynaklı PAUSED yayınını bastırır. */
    private boolean isSwitchingSource = false;
    /** Yalnız playWhenReady true -> false geçişinde basılır. */
    private long pausedAtElapsed = 0L;
    private boolean isForeground = false;

    private String currentStationUrl;
    private String currentStationName;
    /** Canlı moddaki "şu an çalan" başlığı; yoksa "". */
    private String nowPlaying = "";

    // Sayaç / kalıcılık
    private String currentDayKey;
    private long timePlayedToday = 0L;
    private long lastAccountedElapsed = 0L;
    private long unsavedMillis = 0L;
    private boolean dirty = false;
    private boolean isLoaded = false;
    /** DB yüklemesi bitmeden çalınan süre; yükleme bitince DB değerine eklenir. */
    private long pendingMillisBeforeLoad = 0L;
    /** T7: hedef değişikliğini algılamak için son bilinen hedef. */
    private long lastKnownGoal;
    /** D1: bugünün DB'deki isGoalReached bayrağı (yalnız yükselir; gün değişiminde false). */
    private boolean todayFlagReached = false;
    /** D8: onDestroy sonrası gecikmeli callback'lerin yayın/kayıt yapmasını engeller. */
    private boolean destroyed = false;
    /** V6: son kayıt görevi; onDestroy en fazla SAVE_AWAIT_MS bekler (tek thread'li executor, sıra korunur). */
    @Nullable private Future<?> lastSaveFuture;
    private final List<Integer> pendingStateRequests = new ArrayList<>();

    // Bölüm modu (Tur 4)
    private boolean episodeMode = false;
    /** Çözülmüş bölüm; çözülürken ya da bulunamadıysa null. */
    @Nullable private Episode currentEpisode;
    @Nullable private String currentShowId;
    @Nullable private String requestedEpisodeId;
    @Nullable private Uri currentEpisodeUri;
    private int episodeLoadToken = 0;
    private float speed = 1f;
    private long episodePosMs = 0L;
    private long sessionStart = 0L;
    private boolean sessionEvaluated = false;
    private EpisodeProgressMath.Coverage coverage = new EpisodeProgressMath.Coverage();
    private EpisodeProgressMath.Tracker tracker = new EpisodeProgressMath.Tracker(coverage);
    @Nullable private String creditDay;
    private int creditCount = 0;
    private long lastEpisodeSaveElapsed = 0L;
    private String lastCreditId = "";
    private long lastCreditMs = 0L;
    /**
     * K8: bölüm çözülürken istenen başlangıç konumu (PLAY_EPISODE seek_to_ms ya da SEEK; son gelen kazanır);
     * yoksa -1. Hazırlanınca kaldığın yerin yerine kullanılır; hata/durdurma/başka kaynak temizler.
     */
    private long pendingSeekMs = -1L;

    // ------------------------------------------------------------------ yaşam döngüsü

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new PreferenceHelper(this);
        notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannels.ensure(this);
        restoreLastStation();
        currentDayKey = DateKeys.today();
        lastKnownGoal = prefs.getGoalFor(currentDayKey);
        loadInitialProgress(currentDayKey);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (isSleepTimerExpired()) {
            if (ACTION_PLAY_STATION.equals(action) || ACTION_TOGGLE.equals(action)
                    || ACTION_SLEEP_TIMER.equals(action) || ACTION_PLAY_EPISODE.equals(action)
                    || (ACTION_SEEK.equals(action) && intent.getBooleanExtra(EXTRA_PLAY, false))) {
                // V1: kullanıcı yeni bir şey istedi; gecikmiş zamanlayıcıyı iptal et, komutu uygula.
                Log.d(TAG, "Uyku zamanlayıcı süresi geçmiş, iptal edildi; komut uygulanıyor");
                cancelSleepTimer();
            } else {
                // D2: derin uykuda gecikmiş uyku zamanlayıcı (REQUEST_STATE/STOP vb.): oturumu kapat.
                Log.d(TAG, "Uyku zamanlayıcı süresi geçmiş, durduruluyor");
                handleStop();
                return START_NOT_STICKY;
            }
        }
        if (ACTION_PLAY_STATION.equals(action)) {
            if (!startForegroundCompat()) return START_NOT_STICKY;
            handlePlayStation(intent.getStringExtra(EXTRA_STATION_URL),
                    intent.getStringExtra(EXTRA_STATION_NAME));
        } else if (ACTION_TOGGLE.equals(action)) {
            if (!startForegroundCompat()) return START_NOT_STICKY;
            ensurePlayer();
            checkDayChange();
            toggle();
        } else if (ACTION_PLAY_EPISODE.equals(action)) {
            if (!startForegroundCompat()) return START_NOT_STICKY;
            handlePlayEpisode(intent.getStringExtra(EXTRA_SHOW_ID), intent.getStringExtra(EXTRA_EPISODE_ID),
                    intent.hasExtra(EXTRA_SEEK_TO_MS) ? Math.max(0L, intent.getLongExtra(EXTRA_SEEK_TO_MS, 0L)) : -1L);
        } else if (ACTION_SEEK.equals(action)) {
            // G1: SEEK startForegroundService ile de gelebilir (servis yokken "atla + çal"); 5 sn kuralı için
            // her zaman önce ön plana geç. Zaten ön plandaysa yalnız bildirim tazelenir.
            if (!startForegroundCompat()) return START_NOT_STICKY;
            if (!handleSeek(intent)) handleSeekWithoutSession(intent);
        } else if (ACTION_SET_SPEED.equals(action)) {
            if (!handleSetSpeed(intent.getFloatExtra(EXTRA_SPEED, 1f))) handleRequestState(startId);
        } else if (ACTION_STOP.equals(action)) {
            handleStop();
        } else if (ACTION_REQUEST_STATE.equals(action)) {
            handleRequestState(startId);
        } else if (ACTION_SLEEP_TIMER.equals(action)) {
            handleSleepTimer(intent.getIntExtra(EXTRA_SLEEP_MINUTES, 0), startId);
        } else if (!isForeground) {
            stopSelfResult(startId);
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // T2: uygulama son kullanılanlardan kaldırıldığında kaydedilmemiş süreyi hemen yaz.
        // Servis çalışmaya devam edebileceği için yükleme bitmediyse yazılmaz (yükleme sonrası kaydedilir).
        accountPlayTime();
        awaitQuietly(saveIfDirty()); // D4
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        stopTick();
        sleepHandler.removeCallbacksAndMessages(null);
        if (episodeMode) {
            captureEpisodePosition();
            saveEpisodeProgress();
        }
        saveUnsaved(); // yazma varsa lastSaveFuture güncellenir
        Future<?> pendingSave = lastSaveFuture; // V6: handleStop'taki kayıt dahil son kayıt
        destroyed = true;
        sessionActive = false;
        handler.removeCallbacksAndMessages(null);
        if (exoPlayer != null) {
            exoPlayer.release();
            exoPlayer = null;
        }
        awaitQuietly(pendingSave); // D4
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ------------------------------------------------------------------ kurulum

    private void restoreLastStation() {
        Station station = StationRepository.findByUrl(prefs.getLastStationUrl());
        if (station == null) station = StationRepository.getDefault();
        currentStationUrl = station.getUrl();
        currentStationName = station.getName();
    }

    /** ExoPlayer yalnız ilk PLAY_STATION/TOGGLE'da kurulur; onCreate, REQUEST_STATE ve SLEEP_TIMER kurmaz. */
    @OptIn(markerClass = UnstableApi.class)
    private void ensurePlayer() {
        if (exoPlayer != null) return;
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(30000, 60000, 1500, 3000)
                .build();

        DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory()
                .setUserAgent(USER_AGENT)
                // P6: 6 istasyonun hepsi https ve yönlendirmesiz (curl, 2026-11-26); https→http izlenmez.
                .setAllowCrossProtocolRedirects(false);
        // DefaultDataSource: http(s) istekleri aynı httpFactory'ye gider; indirilen bölümler için file:// da çalar.
        DefaultMediaSourceFactory mediaSourceFactory = new DefaultMediaSourceFactory(this)
                .setDataSourceFactory(new DefaultDataSource.Factory(this, httpFactory));

        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build();

        exoPlayer = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(mediaSourceFactory)
                .setLoadControl(loadControl)
                .setAudioAttributes(audioAttributes, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();

        exoPlayer.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY) {
                    isPlayerReady = true;
                    boolean wasSwitching = isSwitchingSource;
                    isSwitchingSource = false;
                    if (wasSwitching && !episodeMode && exoPlayer != null) {
                        // Kaynak değişirken gelen ilk ICY/ID3 başlığı (READY'den önce) kaçmasın.
                        nowPlaying = cleanNowPlaying(exoPlayer.getMediaMetadata().title, currentStationName);
                    }
                }
                deriveState();
            }

            @Override
            public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
                // Yalnız değişimde çağrılır: false ise true -> false geçişidir (kullanıcı, kalıcı
                // focus kaybı veya kulaklık çıkarılması). Kısa focus kaybı buraya değil,
                // onPlaybackSuppressionReasonChanged'e gelir ve damga basmaz.
                if (!playWhenReady) pausedAtElapsed = SystemClock.elapsedRealtime();
                deriveState();
            }

            @Override
            public void onPlaybackSuppressionReasonChanged(int playbackSuppressionReason) {
                deriveState();
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                handlePlayerError(error);
            }

            @Override
            public void onMediaMetadataChanged(MediaMetadata mediaMetadata) {
                // §2.2: ICY StreamTitle / HLS ID3 başlığı yalnız canlı modda; kaynak değişirken gelen eskisi alınmaz.
                if (episodeMode || isSwitchingSource) return;
                setNowPlaying(cleanNowPlaying(mediaMetadata.title, currentStationName));
            }

            @Override
            public void onPositionDiscontinuity(Player.PositionInfo oldPosition,
                                                Player.PositionInfo newPosition, int reason) {
                // §2: seek kapsama eklenmez; yalnız referans taşınır.
                if (episodeMode) {
                    tracker.resync(newPosition.positionMs);
                    episodePosMs = newPosition.positionMs;
                }
            }
        });
    }

    // ------------------------------------------------------------------ komutlar

    private void handlePlayStation(@Nullable String url, @Nullable String name) {
        checkDayChange();
        if (url == null || url.isEmpty() || name == null || name.isEmpty()) {
            // T9: eksik istek. Aktif oturum yoksa tamamen kapan, varsa yok say.
            Log.w(TAG, "PLAY_STATION: station_url veya station_name eksik, istek yok sayıldı");
            if (STATE_IDLE.equals(playerState)) {
                handleStop();
            } else {
                broadcastState();
                updateNotification(true);
            }
            return;
        }
        ensurePlayer();
        restoreVolume();
        prefs.setLastStation(url, name);
        boolean fromEpisode = episodeMode;
        if (fromEpisode) leaveEpisodeMode();

        if (!fromEpisode && url.equals(currentStationUrl)) {
            currentStationName = name;
            toggle();
        } else {
            currentStationUrl = url;
            currentStationName = name;
            startPlayback(true);
        }
    }

    private void toggle() {
        if (episodeMode) {
            episodeToggle();
            return;
        }
        boolean playWhenReady = exoPlayer != null && exoPlayer.getPlayWhenReady();
        PlaybackDecisions.ToggleAction decision = PlaybackDecisions.decideToggle(
                playerState, playWhenReady, pausedAtElapsed, SystemClock.elapsedRealtime());
        switch (decision) {
            case PAUSE:
                pausePlayback();
                break;
            case REPREPARE:
                startPlayback(true);
                break;
            case RESUME:
            default:
                startPlayback(false);
                break;
        }
    }

    /** Çalmayı başlatır; {@code prepare} true ise kaynak baştan hazırlanır (bekleyen çalma iptal olur). */
    private void startPlayback(boolean prepare) {
        if (exoPlayer == null) return;
        inError = false;
        errorCode = null;
        errorMessage = null;

        int ps = exoPlayer.getPlaybackState();
        if (prepare || !hasMedia || ps == Player.STATE_IDLE || ps == Player.STATE_ENDED) {
            nowPlaying = ""; // yeni kaynak: eski başlık taşınmaz
            isSwitchingSource = true;
            exoPlayer.setPlayWhenReady(false);
            exoPlayer.stop();
            isPlayerReady = false;
            exoPlayer.setMediaItem(MediaItem.fromUri(currentStationUrl));
            hasMedia = true;
            exoPlayer.prepare();
        }
        exoPlayer.setPlayWhenReady(true);
        deriveState();
        // Durum aynı kalsa bile (ör. istasyon değişti, yine CONNECTING) UI ve bildirim güncellensin.
        broadcastState();
        updateNotification(true);
    }

    private void pausePlayback() {
        if (exoPlayer == null) return;
        isSwitchingSource = false;
        exoPlayer.setPlayWhenReady(false); // pausedAtElapsed listener'da basılır
        deriveState();
    }

    private void handleStop() {
        if (!isForeground) {
            // Bildirim aksiyonundan getForegroundService ile gelmiş olabilir; zaman aşımı crash'ini önle.
            startForegroundCompat();
        }
        cancelSleepTimer();
        accountPlayTime();
        pendingSeekMs = -1L; // K8c
        if (episodeMode) {
            captureEpisodePosition();
            saveEpisodeProgress();
        }
        if (exoPlayer != null) {
            exoPlayer.setPlayWhenReady(false);
            exoPlayer.stop();
            exoPlayer.release();
            exoPlayer = null;
        }
        hasMedia = false;
        isPlayerReady = false;
        isSwitchingSource = false;
        inError = false;
        errorCode = null;
        errorMessage = null;
        nowPlaying = "";
        setState(STATE_IDLE);
        saveIfDirty();
        broadcastState();
        stopTick();
        stopForegroundCompat();
        stopSelf();
    }

    private void handleRequestState(int startId) {
        checkDayChange();
        if (isForeground) {
            broadcastState();
            return;
        }
        if (isLoaded) {
            broadcastState();
            stopSelfResult(startId);
        } else {
            pendingStateRequests.add(startId);
        }
    }

    // ------------------------------------------------------------------ uyku zamanlayıcı

    private void handleSleepTimer(int minutes, int startId) {
        if (!isForeground || STATE_IDLE.equals(playerState)) {
            // Aktif oturum yok: yok say, REQUEST_STATE gibi davran (startForeground yok).
            handleRequestState(startId);
            return;
        }
        if (minutes <= 0) {
            cancelSleepTimer();
        } else {
            int clamped = Math.max(SLEEP_MIN_MINUTES, Math.min(SLEEP_MAX_MINUTES, minutes));
            scheduleSleepTimer(clamped * 60_000L);
        }
        updateNotification(true);
        broadcastState();
    }

    private void scheduleSleepTimer(long durationMs) {
        sleepHandler.removeCallbacksAndMessages(null);
        restoreVolume();
        long now = SystemClock.elapsedRealtime();
        sleepEndElapsed = now + durationMs;
        sleepHandler.postDelayed(sleepFadeRunnable, Math.max(0L, durationMs - SLEEP_FADE_MS));
        sleepHandler.postDelayed(sleepEndRunnable, durationMs);
    }

    private void cancelSleepTimer() {
        sleepHandler.removeCallbacksAndMessages(null);
        sleepEndElapsed = 0L;
        restoreVolume();
    }

    private void restoreVolume() {
        if (exoPlayer != null) exoPlayer.setVolume(1f);
    }

    /** D2: zamanlayıcı kurulu ve bitiş anı geçmiş (Handler derin uykuda gecikmiş olabilir). */
    private boolean isSleepTimerExpired() {
        return sleepEndElapsed > 0 && SystemClock.elapsedRealtime() >= sleepEndElapsed;
    }

    private long sleepRemainingMs() {
        if (sleepEndElapsed <= 0) return 0L;
        return Math.max(1L, sleepEndElapsed - SystemClock.elapsedRealtime());
    }

    // ------------------------------------------------------------------ durum makinesi

    private void deriveState() {
        if (exoPlayer == null) {
            if (!hasMedia) setState(STATE_IDLE);
            return;
        }
        int exoState = exoPlayer.getPlaybackState();
        String next = PlaybackDecisions.resolveState(hasMedia, inError, isSwitchingSource,
                exoPlayer.getPlayWhenReady(), exoPlayer.getPlaybackSuppressionReason(),
                exoState, isPlayerReady, episodeMode);
        if (STATE_ERROR.equals(next) && !inError) {
            // Exo STATE_ENDED: canlı yayın beklenmedik şekilde kesildi.
            inError = true;
            errorCode = ERROR_SOURCE;
            errorMessage = "STATE_ENDED";
        }
        setState(next);
    }

    private void setState(String next) {
        if (isSleepTimerExpired() && !destroyed) {
            // D2: listener içinden player'ı serbest bırakmamak için bir sonraki döngüde durdur.
            handler.post(() -> {
                if (!destroyed && isSleepTimerExpired()) handleStop();
            });
        }
        if (next.equals(playerState)) return;
        String prev = playerState;
        accountPlayTime(); // önceki durum PLAYING ise süreyi kapat
        if (episodeMode && STATE_PLAYING.equals(prev)) onEpisodeTick(true); // son parçayı kapsama ekle
        playerState = next;
        sessionActive = isPlayingIntent();
        if (STATE_PLAYING.equals(next)) cancelReminderNotification(); // V2b
        if (PlaybackDecisions.counterShouldRun(next, episodeMode)) {
            lastAccountedElapsed = SystemClock.elapsedRealtime();
        } else if (PlaybackDecisions.counterShouldRun(prev, episodeMode)) {
            saveIfDirty();
        }
        if (episodeMode) {
            if (STATE_PLAYING.equals(next) && exoPlayer != null) {
                tracker.resync(exoPlayer.getCurrentPosition());
            } else if (STATE_PLAYING.equals(prev)) {
                saveEpisodeProgress(); // duraklatma, odak kaybı, kulaklık çıkarılması
            }
            if (STATE_COMPLETED.equals(next)) onEpisodeEnded();
        }
        if (isPlayingIntent()) {
            startTick();
        } else {
            stopTick(); // PAUSED/IDLE/ERROR'da servis her saniye uyanmaz
        }
        Log.d(TAG, "State: " + prev + " -> " + next);
        updateNotification(false);
        broadcastState();
    }

    private void handlePlayerError(PlaybackException error) {
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && exoPlayer != null) {
            // HLS canlı pencerenin gerisinde kaldı: canlı kenara dön ve devam et.
            exoPlayer.seekToDefaultPosition();
            exoPlayer.prepare();
            return;
        }
        Log.w(TAG, "Oynatma hatası: " + error.getErrorCodeName(), error);
        pendingSeekMs = -1L; // K8c
        isSwitchingSource = false;
        inError = true;
        errorCode = classifyError(error.errorCode);
        errorMessage = error.getErrorCodeName();
        if (exoPlayer != null) exoPlayer.setPlayWhenReady(false);
        deriveState();
        updateNotification(true);
    }

    private static String classifyError(int code) {
        switch (code) {
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED:
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT:
            case PlaybackException.ERROR_CODE_TIMEOUT:
                return ERROR_NETWORK;
            case PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS:
            case PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE:
            case PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND:
            case PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED:
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED:
            case PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED:
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED:
            case PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED:
            case PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED:
            case PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES:
                return ERROR_SOURCE;
            default:
                return ERROR_UNKNOWN;
        }
    }

    /** = playWhenReady: CONNECTING/BUFFERING/PLAYING/INTERRUPTED ⇒ true. */
    private boolean isPlayingIntent() {
        return STATE_PLAYING.equals(playerState)
                || STATE_BUFFERING.equals(playerState)
                || STATE_CONNECTING.equals(playerState)
                || STATE_INTERRUPTED.equals(playerState);
    }

    // ------------------------------------------------------------------ sayaç

    private void startTick() {
        if (tickRunning) return;
        tickRunning = true;
        handler.postDelayed(tickRunnable, TICK_INTERVAL_MS);
    }

    private void stopTick() {
        tickRunning = false;
        handler.removeCallbacks(tickRunnable);
    }

    private void onTick() {
        if (isSleepTimerExpired()) {
            handleStop(); // D2
            return;
        }
        checkDayChange();
        accountPlayTime();
        if (episodeMode) onEpisodeTick(false);
        maybeCelebrate();
        if (unsavedMillis >= SAVE_INTERVAL_MS) {
            saveIfDirty();
        }
        updateNotification(false);
        broadcastState();
    }

    /** Yalnız sayaç çalışırken (STATE_PLAYING), son hesaplamadan bu yana geçen gerçek süreyi ekler. */
    private void accountPlayTime() {
        if (!PlaybackDecisions.counterShouldRun(playerState, episodeMode)) return;
        long now = SystemClock.elapsedRealtime();
        long delta = now - lastAccountedElapsed;
        lastAccountedElapsed = now;
        if (delta <= 0) return;
        if (delta > MAX_ACCOUNT_DELTA_MS) delta = MAX_ACCOUNT_DELTA_MS;

        timePlayedToday += delta;
        if (!isLoaded) pendingMillisBeforeLoad += delta;
        unsavedMillis += delta;
        dirty = true;
        maybeCelebrate();
    }

    private void checkDayChange() {
        String today = DateKeys.today();
        if (today.equals(currentDayKey)) return;
        saveUnsaved(); // kalan süre eski güne, ESKİ günün hedefiyle yazılır (currentDayKey henüz eski)
        currentDayKey = today;
        // Yeni günün hedefi: gün geçişi "hedef değişti" sayılıp kutlama tetiklenmesin.
        lastKnownGoal = prefs.getGoalFor(today);
        todayFlagReached = false;
        timePlayedToday = 0L;
        pendingMillisBeforeLoad = 0L;
        unsavedMillis = 0L;
        dirty = false;
        lastAccountedElapsed = SystemClock.elapsedRealtime();
        loadInitialProgress(today);
        updateNotification(true);
        broadcastState();
    }

    // ------------------------------------------------------------------ kalıcılık

    private void loadInitialProgress(final String dayKey) {
        isLoaded = false;
        final Context appContext = getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            ListeningLog log = AppDatabase.getInstance(appContext).listeningDao().getLogByDate(dayKey);
            final long dbValue = log != null ? log.durationMillis : 0L;
            final boolean dbReached = log != null && log.isGoalReached;
            handler.post(() -> onInitialProgressLoaded(dayKey, dbValue, dbReached));
        });
    }

    private void onInitialProgressLoaded(String dayKey, long dbValue, boolean dbReached) {
        if (destroyed) return; // D8: servis bu arada kapandı
        if (!dayKey.equals(currentDayKey)) return; // gün bu arada değişti; yeni yükleme beklenir
        if (dbReached) todayFlagReached = true;
        accountPlayTime();
        timePlayedToday = dbValue + pendingMillisBeforeLoad;
        pendingMillisBeforeLoad = 0L;
        isLoaded = true;
        saveIfDirty();
        broadcastState();
        updateNotification(false);
        if (!pendingStateRequests.isEmpty()) {
            List<Integer> ids = new ArrayList<>(pendingStateRequests);
            pendingStateRequests.clear();
            if (!isForeground) {
                for (int id : ids) stopSelfResult(id);
            }
        }
    }

    /**
     * Süreyi kapatıp kaydedilmemiş kısmı yazar (yüklenmediyse mevcut kayda ekleyerek).
     * Hedef her zaman kaydın kendi gününün hedefidir. Yazma yoksa null döner.
     */
    @Nullable
    private Future<?> saveUnsaved() {
        accountPlayTime();
        if (!dirty) return null;
        long goal = prefs.getGoalFor(currentDayKey);
        if (isLoaded) {
            return saveProgress(currentDayKey, timePlayedToday, goal);
        } else {
            return saveMerged(currentDayKey, pendingMillisBeforeLoad, goal);
        }
    }

    @Nullable
    private Future<?> saveIfDirty() {
        if (!isLoaded || !dirty) return null;
        return saveProgress(currentDayKey, timePlayedToday, prefs.getGoalFor(currentDayKey));
    }

    /** V2b: çalma başladıysa bekleyen günlük hatırlatma bildirimi anlamsızdır. */
    private void cancelReminderNotification() {
        if (notificationManager != null) {
            notificationManager.cancel(ReminderReceiver.NOTIFICATION_ID);
        }
    }

    /** D4: kayıt görevini en fazla SAVE_AWAIT_MS bekler; hata/zaman aşımı yutulur. */
    private static void awaitQuietly(@Nullable Future<?> future) {
        if (future == null) return;
        try {
            future.get(SAVE_AWAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            Log.w(TAG, "Kayıt beklenirken: " + e);
        }
    }

    /** Değerleri parametre olarak alır, yalnız diskIO üzerinde yazar. */
    private Future<?> saveProgress(final String dateKey, final long millis, final long goal) {
        dirty = false;
        unsavedMillis = 0L;
        final Context appContext = getApplicationContext();
        return lastSaveFuture = AppExecutors.diskIO().submit(() -> {
            ListeningDao dao = AppDatabase.getInstance(appContext).listeningDao();
            ListeningLog existing = dao.getLogByDate(dateKey);
            // P4: DB'deki değer (ör. aynı görevde yazılmış bölüm kredisi) asla geri alınmaz.
            long value = Math.max(millis, existing != null ? existing.durationMillis : 0L);
            // Bayrak bir kez true olunca geri false olmaz (old || new).
            boolean reached = (existing != null && existing.isGoalReached) || value >= goal;
            dao.insertOrUpdate(new ListeningLog(dateKey, value, reached));
        });
    }

    /** DB yüklemesi bitmeden kaydedilirken: yüklenmemiş süreyi mevcut kayda ekleyerek yaz. */
    private Future<?> saveMerged(final String dateKey, final long pendingMillis, final long goal) {
        dirty = false;
        unsavedMillis = 0L;
        pendingMillisBeforeLoad = 0L;
        final Context appContext = getApplicationContext();
        return lastSaveFuture = AppExecutors.diskIO().submit(() -> {
            ListeningDao dao = AppDatabase.getInstance(appContext).listeningDao();
            ListeningLog existing = dao.getLogByDate(dateKey);
            long value = (existing != null ? existing.durationMillis : 0L) + pendingMillis;
            boolean reached = (existing != null && existing.isGoalReached) || value >= goal;
            dao.insertOrUpdate(new ListeningLog(dateKey, value, reached));
        });
    }

    // ------------------------------------------------------------------ şu an çalan (Tur 4c §2.2)

    private void setNowPlaying(String value) {
        if (value.equals(nowPlaying)) return;
        nowPlaying = value;
        updateNotification(false);
        broadcastState();
    }

    /**
     * Saf: yayın başlığı ⇒ gösterilecek metin. Boşluklar sadeleşir, en çok {@link #MAX_NOW_PLAYING_CHARS}
     * karakter; boşsa ya da istasyon adına eşitse (büyük/küçük harf duyarsız) "".
     */
    static String cleanNowPlaying(@Nullable CharSequence title, @Nullable String stationName) {
        if (title == null) return "";
        String t = title.toString().replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) return "";
        if (stationName != null && t.equalsIgnoreCase(stationName.trim())) return "";
        if (t.length() > MAX_NOW_PLAYING_CHARS) t = t.substring(0, MAX_NOW_PLAYING_CHARS).trim();
        return t;
    }

    // ------------------------------------------------------------------ broadcast

    private void broadcastState() {
        if (destroyed) return; // D8
        long goal = prefs.getGoalFor(currentDayKey);
        if (goal != lastKnownGoal) {
            // T7: hedef değişti (ör. düşürüldü); koşul sağlanıyorsa kutla.
            lastKnownGoal = goal;
            maybeCelebrate();
        }
        boolean error = STATE_ERROR.equals(playerState);
        Intent i = new Intent(ACTION_STATE_UPDATE);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_MILLIS_PLAYED, timePlayedToday);
        i.putExtra(EXTRA_DAILY_GOAL, goal);
        // D1: bugünün DB bayrağı (hedef sonradan yükseltilmiş olabilir) veya eşik.
        i.putExtra(EXTRA_GOAL_REACHED, todayFlagReached || timePlayedToday >= goal);
        i.putExtra(EXTRA_DATE_KEY, currentDayKey);
        i.putExtra(EXTRA_IS_PLAYING, isPlayingIntent());
        i.putExtra(EXTRA_PLAYER_STATE, playerState);
        i.putExtra(EXTRA_ERROR_CODE, error ? (errorCode != null ? errorCode : ERROR_UNKNOWN) : null);
        i.putExtra(EXTRA_ERROR_MESSAGE, error ? errorMessage : null);
        i.putExtra(EXTRA_STATION_URL, currentStationUrl);
        i.putExtra(EXTRA_STATION_NAME, currentStationName);
        i.putExtra(EXTRA_SLEEP_REMAINING_MS, sleepRemainingMs());
        i.putExtra(EXTRA_NOW_PLAYING, episodeMode ? "" : nowPlaying);
        i.putExtra(EXTRA_MEDIA_TYPE, episodeMode ? MEDIA_EPISODE : MEDIA_LIVE);
        i.putExtra(EXTRA_LAST_CREDIT_ID, lastCreditId);
        i.putExtra(EXTRA_LAST_CREDIT_MS, lastCreditMs);
        i.putExtra(EXTRA_PENDING_CREDIT_MS, pendingCreditMs());
        i.putExtra(EXTRA_CREDIT_BLOCKED, creditBlocked());
        i.putExtra(EXTRA_COVERED_MS, episodeMode && currentEpisode != null ? coverage.coveredMs() : 0L); // K11
        if (episodeMode) {
            i.putExtra(EXTRA_SHOW_ID, currentShowId);
            i.putExtra(EXTRA_EPISODE_ID, currentEpisode != null ? currentEpisode.id : requestedEpisodeId);
            i.putExtra(EXTRA_EPISODE_TITLE, currentEpisode != null ? currentEpisode.title : "");
            i.putExtra(EXTRA_POSITION_MS, livePositionMs());
            i.putExtra(EXTRA_DURATION_MS, durationMs());
            i.putExtra(EXTRA_SPEED, speed);
        }
        sendBroadcast(i);
    }

    // ------------------------------------------------------------------ bildirimler

    /** Başarısızsa log + stopSelf, false döner (çalma başlatılmaz). */
    private boolean startForegroundCompat() {
        Notification notification = buildPlaybackNotification();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID_PLAYBACK, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID_PLAYBACK, notification);
            }
            isForeground = true;
            return true;
        } catch (RuntimeException e) {
            // API 31+: arka plandan foreground başlatma yasağı (ForegroundServiceStartNotAllowedException).
            Log.e(TAG, "startForeground başarısız", e);
            stopSelf();
            return false;
        }
    }

    private void stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE); // minSdk 24
        isForeground = false;
        lastNotificationKey = null;
    }

    private String currentNotificationText() {
        if (episodeMode) return episodeNotificationText();
        switch (playerState) {
            case STATE_CONNECTING:
            case STATE_IDLE:
                return getString(R.string.notif_connecting);
            case STATE_BUFFERING:
                return getString(R.string.notif_buffering);
            case STATE_PAUSED:
                return getString(R.string.notif_paused);
            case STATE_ERROR:
                return getString(R.string.notif_error);
            case STATE_INTERRUPTED:
                return getString(R.string.notif_interrupted);
            default: {
                if (!nowPlaying.isEmpty()) return nowPlaying; // §2.2: çalan parça/program
                long goal = prefs.getGoalFor(currentDayKey);
                if (timePlayedToday >= goal) {
                    return getString(R.string.notif_goal_done_ongoing,
                            TimeFormatter.formatGoal(timePlayedToday));
                }
                // Kalan süreyi dakikaya yukarı yuvarla (30 sn kala "0 dk" görünmesin).
                return getString(R.string.notif_remaining,
                        TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(goal - timePlayedToday)));
            }
        }
    }

    /** Uyku zamanlayıcı aktifse alt metin (dakika granülerliği), değilse null. */
    @Nullable
    private String currentNotificationSubText() {
        long remaining = sleepRemainingMs();
        String sleep = remaining <= 0 ? null
                : getString(R.string.notif_sleep_sub, TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(remaining)));
        // Q1: bölüm sonunda (kapsam yetersiz olsa da) "Bitince +…" gösterilmez. Q2: ortak biçim formatShort.
        long credit = STATE_COMPLETED.equals(playerState) ? 0L : pendingCreditMs();
        String pending = credit <= 0 ? null
                : getString(R.string.notif_episode_pending, TimeFormatter.formatShort(credit));
        if (sleep != null && pending != null) return sleep + " · " + pending;
        return sleep != null ? sleep : pending;
    }

    private String episodeNotificationText() {
        switch (playerState) {
            case STATE_CONNECTING:
            case STATE_IDLE:
                return getString(R.string.notif_connecting);
            case STATE_BUFFERING:
                return getString(R.string.notif_buffering);
            case STATE_ERROR:
                return getString(R.string.notif_error);
            case STATE_INTERRUPTED:
                return getString(R.string.notif_interrupted);
            case STATE_COMPLETED:
                return getString(R.string.state_completed);
            default: {
                PodcastShow show = PodcastCatalog.find(currentShowId);
                return getString(R.string.notif_episode_text, show != null ? show.title : "",
                        TimeFormatter.formatMinSec(livePositionMs()), TimeFormatter.formatMinSec(durationMs()),
                        TimeFormatter.formatSpeed(speed));
            }
        }
    }

    @Nullable private PendingIntent mainContentIntent;
    @Nullable private PendingIntent episodeContentIntent;
    @Nullable private String episodeContentIntentKey;

    /** P7: bölüm modunda PlayerActivity (geri ⇒ MainActivity), canlı modda MainActivity. */
    private PendingIntent contentIntentForMode() {
        String showId = currentShowId;
        String episodeId = currentEpisode != null ? currentEpisode.id : requestedEpisodeId;
        if (episodeMode && showId != null && episodeId != null) {
            String key = showId + '|' + episodeId;
            if (episodeContentIntent == null || !key.equals(episodeContentIntentKey)) {
                episodeContentIntent = TaskStackBuilder.create(this)
                        .addNextIntentWithParentStack(PlayerActivity.intent(this, showId, episodeId, false))
                        .getPendingIntent(REQUEST_CODE_OPEN_PLAYER,
                                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                episodeContentIntentKey = key;
            }
            return episodeContentIntent;
        }
        if (mainContentIntent == null) {
            Intent openApp = new Intent(this, MainActivity.class)
                    .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            mainContentIntent = PendingIntent.getActivity(this, 0, openApp, PendingIntent.FLAG_IMMUTABLE);
        }
        return mainContentIntent;
    }

    private String notificationTitle() {
        if (!episodeMode) return currentStationName;
        if (currentEpisode != null) return currentEpisode.title;
        PodcastShow show = PodcastCatalog.find(currentShowId);
        return show != null ? show.title : currentStationName;
    }

    private Notification buildPlaybackNotification() {
        if (playbackBuilder == null) {
            Intent openApp = new Intent(this, MainActivity.class)
                    .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent contentIntent = PendingIntent.getActivity(this, 0, openApp,
                    PendingIntent.FLAG_IMMUTABLE);
            playbackBuilder = new NotificationCompat.Builder(this, NotificationChannels.PLAYBACK)
                    // Küçük ikon duruma göre değişmez; durum metin ve aksiyonla anlatılır.
                    .setSmallIcon(android.R.drawable.ic_media_play)
                    .setContentIntent(contentIntent)
                    .setOnlyAlertOnce(true)
                    .setShowWhen(false)
                    .setOngoing(true)
                    .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE);
        }
        boolean playing = isPlayingIntent();
        playbackBuilder.setContentIntent(contentIntentForMode());
        playbackBuilder.clearActions();
        if (episodeMode) {
            Intent replay = new Intent(this, RadioService.class).setAction(ACTION_SEEK)
                    .putExtra(EXTRA_SEEK_DELTA_MS, -REPLAY_MS);
            // Servis zaten ön planda; startForeground gerektirmeyen düz getService yeterli.
            playbackBuilder.addAction(android.R.drawable.ic_media_rew, getString(R.string.notif_action_replay10),
                    PendingIntent.getService(this, REQUEST_CODE_REPLAY, replay,
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        }
        playbackBuilder
                .setContentTitle(notificationTitle())
                .setContentText(currentNotificationText())
                .setSubText(currentNotificationSubText())
                .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        getString(playing ? R.string.notif_action_pause : R.string.notif_action_play),
                        serviceIntent(ACTION_TOGGLE, REQUEST_CODE_TOGGLE))
                .addAction(android.R.drawable.ic_menu_close_clear_cancel,
                        getString(R.string.notif_action_stop),
                        serviceIntent(ACTION_STOP, REQUEST_CODE_STOP));
        return playbackBuilder.build();
    }

    private PendingIntent serviceIntent(String action, int requestCode) {
        Intent intent = new Intent(this, RadioService.class).setAction(action);
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return PendingIntent.getForegroundService(this, requestCode, intent, flags);
        }
        return PendingIntent.getService(this, requestCode, intent, flags);
    }

    /** Yalnız metin veya durum değiştiğinde notify eder (force ile koşulsuz). */
    private void updateNotification(boolean force) {
        if (destroyed || !isForeground || notificationManager == null) return;
        String key = playerState + '|' + episodeMode + '|' + notificationTitle() + '|' + currentNotificationText()
                + '|' + currentNotificationSubText();
        if (!force && key.equals(lastNotificationKey)) return;
        lastNotificationKey = key;
        notificationManager.notify(NOTIFICATION_ID_PLAYBACK, buildPlaybackNotification());
    }

    /**
     * T7: {@code timePlayedToday >= goal && lastCelebrated != today} ise kutla.
     * Hedef düşürüldüğünde de çalışır (eşik geçişi aranmaz).
     */
    private void maybeCelebrate() {
        final String today = currentDayKey;
        if (today == null) return;
        final long goal = prefs.getGoalFor(today);
        if (timePlayedToday < goal || today.equals(prefs.getLastCelebratedDate())) {
            return;
        }
        prefs.setLastCelebratedDate(today);
        todayFlagReached = true; // D1: aşağıda DB'ye de yazılıyor
        postGoalNotification(goal);
        saveIfDirty(); // isGoalReached=true anında kaydedilsin
        final Context appContext = getApplicationContext();
        AppExecutors.diskIO().execute(() ->
                AppDatabase.getInstance(appContext).listeningDao().markGoalReachedIfAtLeast(today, goal));
        updateNotification(true);
    }

    private void postGoalNotification(long goal) {
        if (notificationManager == null
                || !NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            return; // API 33+ izin yoksa sessizce atla
        }
        Intent openApp = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0, openApp,
                PendingIntent.FLAG_IMMUTABLE);
        Notification n = new NotificationCompat.Builder(this, NotificationChannels.GOAL)
                .setSmallIcon(android.R.drawable.star_on)
                .setContentTitle(getString(R.string.notif_goal_reached_title))
                .setContentText(getString(R.string.notif_goal_reached_text, TimeFormatter.formatGoal(goal)))
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build();
        try {
            notificationManager.notify(NOTIFICATION_ID_GOAL, n);
        } catch (SecurityException e) {
            Log.w(TAG, "Kutlama bildirimi gösterilemedi", e);
        }
    }

    // ------------------------------------------------------------------ bölüm modu (Tur 4)

    /**
     * PLAY_EPISODE: canlı moddan ya da başka bölümden geçiş; bölüm diskIO'da çözülür.
     * {@code seekToMs} ≥ 0 ise kaldığın yer yerine o konumdan başlar (K8a); -1 = yok.
     */
    private void handlePlayEpisode(@Nullable String showId, @Nullable String episodeId, long seekToMs) {
        checkDayChange();
        if (episodeId == null || episodeId.isEmpty()) {
            Log.w(TAG, "PLAY_EPISODE: episode_id eksik, istek yok sayıldı");
            if (STATE_IDLE.equals(playerState)) {
                handleStop();
            } else {
                broadcastState();
                updateNotification(true);
            }
            return;
        }
        ensurePlayer();
        restoreVolume();
        if (episodeMode && currentEpisode != null && currentEpisode.id.equals(episodeId)) {
            if (seekToMs >= 0) {
                // K8a: aynı bölüm etkin: o konuma atla ve çal (SEEK play=true ile aynı yol).
                seekEpisode(seekToMs, true);
                return;
            }
            // Aynı bölüm: çalıyorsa dokunma, değilse devam ettir.
            if (isPlayingIntent()) {
                broadcastState();
                updateNotification(true);
            } else {
                episodeToggle();
            }
            return;
        }
        if (episodeMode && currentEpisode == null && episodeId.equals(requestedEpisodeId)
                && !STATE_ERROR.equals(playerState)) {
            // Aynı bölüm hâlâ çözülüyor: yeniden başlatma; yalnız istenen konumu güncelle (K8b).
            if (seekToMs >= 0) {
                pendingSeekMs = seekToMs;
                episodePosMs = seekToMs; // K9
            }
            broadcastState();
            updateNotification(true);
            return;
        }
        if (episodeMode) {
            captureEpisodePosition();
            saveEpisodeProgress();
        } else {
            accountPlayTime();
            saveIfDirty();
        }
        episodeMode = true;
        nowPlaying = "";
        currentEpisode = null;
        currentEpisodeUri = null;
        currentShowId = showId;
        requestedEpisodeId = episodeId;
        pendingSeekMs = seekToMs; // K8c: başka bölüm ⇒ eski bekleyen seek silinir
        episodePosMs = Math.max(0L, seekToMs); // K9: başlayacağı konum (kaldığın yer çözülünce gelir)
        newSession();
        speed = prefs.getPodcastSpeed();
        inError = false;
        errorCode = null;
        errorMessage = null;
        isSwitchingSource = true;
        exoPlayer.setPlayWhenReady(false);
        exoPlayer.stop();
        isPlayerReady = false;
        hasMedia = true;
        exoPlayer.setPlaybackParameters(new PlaybackParameters(speed));
        deriveState();
        broadcastState();
        updateNotification(true);

        final int token = ++episodeLoadToken;
        final Context app = getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            Episode e = PodcastRepository.get(app).findOnDisk(showId, episodeId);
            File local = e != null ? PodcastDownloads.localFileIfDone(app, e.id) : null;
            PodcastStore.EpisodeRecord r = PodcastStore.state(app).get(episodeId);
            final long pos = r != null ? r.positionMs : 0L;
            final long dur = r != null ? r.durationMs : 0L;
            final long session = r != null ? r.sessionStart : 0L;
            final long[] cov = r != null ? r.coverage.clone() : new long[0];
            final String cDay = r != null ? r.creditDay : null;
            final int cCount = r != null ? r.creditCount : 0;
            handler.post(() -> onEpisodeResolved(token, e, local, pos, dur, session, cov, cDay, cCount));
        });
    }

    private void onEpisodeResolved(int token, @Nullable Episode e, @Nullable File local, long savedPos,
                                   long savedDur, long savedSession, long[] savedCoverage,
                                   @Nullable String cDay, int cCount) {
        if (destroyed || token != episodeLoadToken || !episodeMode || exoPlayer == null) return;
        Uri uri = null;
        if (e != null) {
            try {
                String remote = e.audioUri();
                if (local != null) {
                    uri = Uri.fromFile(local);
                } else if (remote != null) {
                    uri = Uri.parse(remote);
                }
            } catch (IllegalArgumentException ex) {
                Log.w(TAG, "Bölüm URL'si kurulamadı", ex);
            }
        }
        if (e == null || uri == null) {
            Log.w(TAG, "Bölüm bulunamadı: " + requestedEpisodeId);
            pendingSeekMs = -1L; // K8c
            isSwitchingSource = false;
            inError = true;
            errorCode = ERROR_SOURCE;
            errorMessage = "EPISODE_NOT_FOUND";
            deriveState();
            updateNotification(true);
            broadcastState();
            return;
        }
        currentEpisode = e;
        currentShowId = e.showId;
        currentEpisodeUri = uri;
        creditDay = cDay;
        creditCount = cCount;
        long knownDur = savedDur > 0 ? savedDur : e.durationMs;
        long resume = EpisodeProgressMath.resumePosition(savedPos, knownDur);
        // Oturum sürekliliği kayıtlı konuma bağlıdır; bekleyen seek yalnız başlangıç konumunu değiştirir (K8).
        long start = resume;
        if (pendingSeekMs >= 0) {
            // G12: player'ın gerçek süresi burada henüz bilinmez; feed/kayıtlı süreye kırpılmaz.
            // Sondan öteye seek'i ExoPlayer ele alır (ENDED ⇒ COMPLETED kuralları).
            start = pendingSeekMs;
            pendingSeekMs = -1L;
        }
        if (savedSession > 0 && resume > 0) {
            // Kapanıp açılan uygulamada aynı oturum sürer (§2).
            sessionStart = savedSession;
            coverage = EpisodeProgressMath.Coverage.fromArray(savedCoverage);
            tracker = new EpisodeProgressMath.Tracker(coverage);
            sessionEvaluated = false;
        } else {
            newSession();
        }
        prepareEpisodeAt(start);
    }

    /** Mevcut bölümü verilen konumdan hazırlar ve çalar (hata sonrası yeniden deneme dahil). */
    private void prepareEpisodeAt(long positionMs) {
        if (exoPlayer == null || currentEpisodeUri == null) return;
        if ("file".equals(currentEpisodeUri.getScheme()) && currentEpisode != null) {
            String path = currentEpisodeUri.getPath();
            if (path == null || !new File(path).isFile()) {
                // P3: indirilen dosya silinmiş: akışa düş.
                try {
                    String remote = currentEpisode.audioUri();
                    if (remote != null) currentEpisodeUri = Uri.parse(remote);
                } catch (IllegalArgumentException ex) {
                    Log.w(TAG, "Akış URL'si kurulamadı", ex);
                }
            }
        }
        inError = false;
        errorCode = null;
        errorMessage = null;
        isSwitchingSource = true;
        exoPlayer.setPlayWhenReady(false);
        exoPlayer.stop();
        isPlayerReady = false;
        episodePosMs = Math.max(0L, positionMs);
        exoPlayer.setMediaItem(MediaItem.fromUri(currentEpisodeUri), episodePosMs);
        hasMedia = true;
        exoPlayer.setPlaybackParameters(new PlaybackParameters(speed));
        exoPlayer.prepare();
        tracker.resync(episodePosMs);
        exoPlayer.setPlayWhenReady(true);
        deriveState();
        broadcastState();
        updateNotification(true);
    }

    private void episodeToggle() {
        if (exoPlayer == null) return;
        if (currentEpisode == null) {
            // Bölüm hâlâ çözülüyor ya da bulunamadı: yapılacak bir şey yok.
            broadcastState();
            updateNotification(true);
            return;
        }
        switch (PlaybackDecisions.decideEpisodeToggle(playerState, exoPlayer.getPlayWhenReady())) {
            case PAUSE:
                isSwitchingSource = false;
                exoPlayer.setPlayWhenReady(false); // setState konumu kaydeder
                deriveState();
                break;
            case RESTART:
                newSession();
                episodePosMs = 0L;
                exoPlayer.seekTo(0L);
                tracker.resync(0L);
                exoPlayer.setPlayWhenReady(true);
                deriveState();
                broadcastState();
                updateNotification(true);
                break;
            case REPREPARE:
                prepareEpisodeAt(episodePosMs);
                break;
            case RESUME:
            default:
                int ps = exoPlayer.getPlaybackState();
                if (ps == Player.STATE_IDLE) {
                    prepareEpisodeAt(episodePosMs);
                } else {
                    inError = false;
                    exoPlayer.setPlayWhenReady(true);
                    deriveState();
                    broadcastState();
                    updateNotification(true);
                }
                break;
        }
    }

    /** SEEK: canlı modda false (yok sayılır). Bölüm çözülürken seek_to_ms bekletilir (K8b). */
    private boolean handleSeek(Intent intent) {
        if (!episodeMode || exoPlayer == null) return false;
        boolean play = intent.getBooleanExtra(EXTRA_PLAY, false);
        if (currentEpisode == null) {
            if (requestedEpisodeId == null || STATE_ERROR.equals(playerState)) return false;
            // Çözülme penceresi: mutlak hedef saklanır (son gelen kazanır); hazırlanınca zaten çalınır,
            // bu yüzden play bayrağı ayrıca tutulmaz. Göreli (⟲10) atlama henüz bir konuma bağlanamaz: yok sayılır.
            if (intent.hasExtra(EXTRA_SEEK_TO_MS)) {
                pendingSeekMs = Math.max(0L, intent.getLongExtra(EXTRA_SEEK_TO_MS, 0L));
                episodePosMs = pendingSeekMs; // K9
            }
            broadcastState();
            return true;
        }
        long target = intent.hasExtra(EXTRA_SEEK_TO_MS)
                ? intent.getLongExtra(EXTRA_SEEK_TO_MS, 0L)
                : livePositionMs() + intent.getLongExtra(EXTRA_SEEK_DELTA_MS, 0L);
        seekEpisode(target, play);
        return true;
    }

    /**
     * G1: SEEK etkin bir bölüme uygulanamadı. Canlı oturum sürüyorsa yok sayılır (durum yayını).
     * Oturum yoksa/boştaysa ve bölüm bilgisi (intent'teki show_id/episode_id, yoksa bu servisin son bölümü)
     * ile seek_to_ms varsa bölüm o konumdan başlatılır (play=false gelse de: kullanıcı konum seçti).
     * Hiçbiri yoksa ve oturum boştaysa ön plan bırakılır ve servis kapanır.
     */
    private void handleSeekWithoutSession(Intent intent) {
        checkDayChange();
        boolean idle = STATE_IDLE.equals(playerState) || exoPlayer == null;
        boolean errorEpisode = episodeMode && currentEpisode == null && STATE_ERROR.equals(playerState);
        if (!idle && !errorEpisode) {
            // Canlı yayın (SEEK yok sayılır) ya da bölüm çözülürken göreli atlama.
            broadcastState();
            updateNotification(true);
            return;
        }
        String episodeId = intent.getStringExtra(EXTRA_EPISODE_ID);
        String showId = intent.getStringExtra(EXTRA_SHOW_ID);
        if (episodeId == null || episodeId.isEmpty()) {
            episodeId = currentEpisode != null ? currentEpisode.id : requestedEpisodeId;
            showId = currentShowId;
        }
        if (episodeId != null && !episodeId.isEmpty() && intent.hasExtra(EXTRA_SEEK_TO_MS)) {
            handlePlayEpisode(showId, episodeId, Math.max(0L, intent.getLongExtra(EXTRA_SEEK_TO_MS, 0L)));
        } else if (idle) {
            handleStop(); // idle yayını + stopForeground + stopSelf
        } else {
            broadcastState();
            updateNotification(true);
        }
    }

    /**
     * Etkin bölümde atlama; {@code play} true ise ardından çalar (K7). COMPLETED'de play=true ⇒ "Tekrar dinle"
     * ile aynı kurallar: yeni oturum (RESTART gibi). Player boşta ya da hatadaysa o konumdan yeniden hazırlar.
     */
    private void seekEpisode(long target, boolean play) {
        if (exoPlayer == null || currentEpisode == null) return;
        long dur = durationMs();
        if (dur > 0) target = Math.min(target, dur);
        target = Math.max(0L, target);
        boolean completed = STATE_COMPLETED.equals(playerState);
        // P1: sayılmış oturumdan sonra "tekrar dinle" (SEEK_TO_MS=0 vb.) yeni oturum başlatır.
        // K7: tamamlanmış bölüm o konumdan yeniden çalınırsa her durumda yeni oturum (RESTART ile aynı).
        if (sessionEvaluated || (completed && play)) newSession();
        if (play && (inError || exoPlayer.getPlaybackState() == Player.STATE_IDLE)) {
            prepareEpisodeAt(target); // hatadan/boştan: o konumdan yeniden hazırla ve çal
            return;
        }
        exoPlayer.seekTo(target);
        episodePosMs = target;
        tracker.resync(target);
        saveEpisodeProgress();
        if (play) {
            exoPlayer.setPlayWhenReady(true);
            deriveState();
        }
        broadcastState();
        updateNotification(true);
    }

    /** SET_SPEED: canlı modda false (yok sayılır). Perde korunur (PlaybackParameters(speed)). */
    private boolean handleSetSpeed(float requested) {
        if (!episodeMode || exoPlayer == null) return false;
        speed = EpisodeProgressMath.normalizeSpeed(requested);
        prefs.setPodcastSpeed(speed);
        exoPlayer.setPlaybackParameters(new PlaybackParameters(speed));
        broadcastState();
        updateNotification(true);
        return true;
    }

    /** Canlı moda dönerken: konumu kaydet, hızı 1'e döndür, canlı sayacın referansını tazele. */
    private void leaveEpisodeMode() {
        captureEpisodePosition();
        saveEpisodeProgress();
        episodeMode = false;
        episodeLoadToken++;
        currentEpisode = null;
        currentEpisodeUri = null;
        currentShowId = null;
        requestedEpisodeId = null;
        pendingSeekMs = -1L; // K8c
        speed = 1f;
        if (exoPlayer != null) exoPlayer.setPlaybackParameters(PlaybackParameters.DEFAULT);
        // Bölüm modunda PLAYING iken canlıya geçişte eski referansla süre eklenmesin.
        lastAccountedElapsed = SystemClock.elapsedRealtime();
    }

    private void newSession() {
        sessionStart = System.currentTimeMillis();
        sessionEvaluated = false;
        coverage = new EpisodeProgressMath.Coverage();
        tracker = new EpisodeProgressMath.Tracker(coverage);
    }

    /**
     * Saniyelik izleme: çalarken kapsamı günceller ve tamamlanmayı denetler; 10 sn'de bir konumu kaydeder.
     * {@code closing} true ise (PLAYING'den çıkış) yalnız son parça eklenir, kayıt setState'te yapılır.
     */
    private void onEpisodeTick(boolean closing) {
        if (exoPlayer == null || currentEpisode == null || isSwitchingSource) return;
        long pos = exoPlayer.getCurrentPosition();
        episodePosMs = pos;
        if (STATE_PLAYING.equals(playerState)) {
            tracker.onTick(pos, speed);
            if (EpisodeProgressMath.isComplete(coverage.coveredMs(), durationMs(), pos, false)) {
                evaluateCompletion(false);
            }
        } else {
            tracker.resync(pos);
        }
        if (!closing && SystemClock.elapsedRealtime() - lastEpisodeSaveElapsed >= EPISODE_SAVE_INTERVAL_MS) {
            saveEpisodeProgress();
        }
    }

    /** Exo STATE_ENDED (STATE_COMPLETED). */
    private void onEpisodeEnded() {
        if (currentEpisode == null) return;
        long dur = durationMs();
        if (dur > 0) {
            tracker.onTick(dur, speed); // son tick ile bitiş arasındaki parça
            episodePosMs = dur;
        }
        evaluateCompletion(true);
        saveEpisodeProgress(); // konum = süre ⇒ bir sonraki açılış baştan başlar
    }

    /**
     * Eşik sağlandıysa oturum bir kez değerlendirilir. Kredi, tamamlanma kaydı ile AYNI diskIO görevinde
     * Room'a yazılır (§2); aynı completionId ikinci kez sayılmaz, günde 2 sınırı uygulanır.
     */
    private void evaluateCompletion(boolean ended) {
        if (sessionEvaluated || currentEpisode == null) return;
        long dur = durationMs();
        if (!EpisodeProgressMath.isComplete(coverage.coveredMs(), dur, episodePosMs, ended)) return;
        sessionEvaluated = true;
        checkDayChange();
        final long credit = EpisodeProgressMath.creditFor(playerDurationMs(), currentEpisode.durationMs);
        final String day = currentDayKey;
        final long goal = prefs.getGoalFor(day);
        final String guid = currentEpisode.id;
        final String completionId = guid + "@" + sessionStart;
        final long pos = episodePosMs;
        saveUnsaved(); // bekleyen canlı süre önce yazılsın (tek thread'li executor, sıra korunur)
        final Context app = getApplicationContext();
        lastSaveFuture = AppExecutors.diskIO().submit(() -> {
            PodcastStore.StateData st = PodcastStore.state(app);
            PodcastStore.EpisodeRecord r = st.getOrCreate(guid);
            r.positionMs = pos;
            r.lastPlayedAt = System.currentTimeMillis();
            if (dur > 0) r.durationMs = dur;
            long granted = 0L;
            boolean limited = false;
            if (!st.hasCompletion(completionId)) {
                if (credit > 0 && EpisodeProgressMath.creditAllowed(r.creditsOn(day))) {
                    ListeningDao dao = AppDatabase.getInstance(app).listeningDao();
                    ListeningLog existing = dao.getLogByDate(day);
                    long value = (existing != null ? existing.durationMillis : 0L) + credit;
                    boolean reached = (existing != null && existing.isGoalReached) || value >= goal;
                    dao.insertOrUpdate(new ListeningLog(day, value, reached));
                    r.addCredit(day);
                    granted = credit;
                } else {
                    limited = credit > 0;
                }
                st.addCompletion(completionId);
                r.everCompleted = true;
            }
            r.closeSession();
            PodcastStore.commitState(app);
            final long g = granted;
            final boolean lim = limited;
            final String cDay = r.creditDay;
            final int cCount = r.creditCount;
            handler.post(() -> onCreditResult(guid, completionId, day, g, lim, cDay, cCount));
        });
    }

    private void onCreditResult(String guid, String completionId, String day, long granted, boolean limited,
                                @Nullable String cDay, int cCount) {
        if (destroyed) return;
        if (currentEpisode != null && currentEpisode.id.equals(guid)) {
            creditDay = cDay;
            creditCount = cCount;
        }
        if (granted > 0) {
            lastCreditId = completionId;
            lastCreditMs = granted;
            if (day.equals(currentDayKey)) {
                if (isLoaded) {
                    timePlayedToday += granted; // DB'ye kredi görevinde yazıldı; dirty yapılmaz
                } else {
                    loadInitialProgress(currentDayKey); // yükleme kredi görevinden sonra sıraya girer
                }
                maybeCelebrate();
            }
        } else if (limited) {
            Log.d(TAG, "Kredi verilmedi: günlük sınır (" + guid + ")");
        }
        broadcastState();
        updateNotification(true);
    }

    /** Kaldığın yer + açık oturumun kapsamı; diskIO'da yazılır. */
    @Nullable
    private Future<?> saveEpisodeProgress() {
        if (currentEpisode == null) return null;
        lastEpisodeSaveElapsed = SystemClock.elapsedRealtime();
        final String guid = currentEpisode.id;
        final long pos = episodePosMs;
        final long dur = durationMs();
        final long session = sessionEvaluated ? 0L : sessionStart;
        final long[] cov = sessionEvaluated ? new long[0] : coverage.toArray();
        final Context app = getApplicationContext();
        return lastSaveFuture = AppExecutors.diskIO().submit(() -> {
            PodcastStore.EpisodeRecord r = PodcastStore.state(app).getOrCreate(guid);
            r.positionMs = pos;
            r.lastPlayedAt = System.currentTimeMillis();
            if (dur > 0) r.durationMs = dur;
            r.sessionStart = session;
            r.coverage = cov;
            PodcastStore.commitState(app);
        });
    }

    /** Player hazırken konumu alana alır (geçişte/hazırlanırken dokunmaz). */
    private void captureEpisodePosition() {
        if (exoPlayer == null || currentEpisode == null || isSwitchingSource) return;
        if (exoPlayer.getPlaybackState() == Player.STATE_IDLE) return;
        episodePosMs = exoPlayer.getCurrentPosition();
    }

    private long livePositionMs() {
        if (exoPlayer != null && currentEpisode != null && !isSwitchingSource
                && exoPlayer.getPlaybackState() != Player.STATE_IDLE) {
            return exoPlayer.getCurrentPosition();
        }
        return episodePosMs;
    }

    /** Player'ın bildirdiği süre (ms); bilinmiyorsa 0. */
    private long playerDurationMs() {
        if (exoPlayer == null || currentEpisode == null || isSwitchingSource) return 0L;
        long d = exoPlayer.getDuration();
        return d == C.TIME_UNSET || d <= 0 ? 0L : d;
    }

    /** İçerik süresi: player biliyorsa o, değilse feed süresi; ikisi de yoksa 0. */
    private long durationMs() {
        if (currentEpisode == null) return 0L;
        return EpisodeProgressMath.creditFor(playerDurationMs(), currentEpisode.durationMs);
    }

    private int creditsToday() {
        return currentDayKey != null && currentDayKey.equals(creditDay) ? creditCount : 0;
    }

    private long pendingCreditMs() {
        if (!episodeMode || currentEpisode == null || sessionEvaluated) return 0L;
        if (!EpisodeProgressMath.creditAllowed(creditsToday())) return 0L;
        return EpisodeProgressMath.creditFor(playerDurationMs(), currentEpisode.durationMs);
    }

    private String creditBlocked() {
        if (!episodeMode || currentEpisode == null) return CREDIT_BLOCKED_NONE;
        return EpisodeProgressMath.creditAllowed(creditsToday()) ? CREDIT_BLOCKED_NONE : CREDIT_BLOCKED_LIMIT;
    }
}
