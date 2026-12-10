package com.example.radio_timer;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.KeyEvent;

import androidx.annotation.NonNull;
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
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.session.CommandButton;
import androidx.media3.session.LibraryResult;
import androidx.media3.session.MediaLibraryService;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaStyleNotificationHelper;
import androidx.media3.session.SessionCommand;
import androidx.media3.session.SessionCommands;
import androidx.media3.session.SessionError;
import androidx.media3.session.SessionResult;

import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Radyo oynatma servisi: ExoPlayer, saniyelik sayaç, Room kaydı, bildirimler, uyku zamanlayıcı.
 * Sözleşme: docs/tur1-kararlar.md §2, §8.2, docs/tur2-kararlar.md §3, docs/tur3-kararlar.md §3 ve
 * docs/tur4-kararlar.md §2–§3 (bölüm modu: podcast çalma, kapsam ölçümü, tamamlanınca kredi).
 * Tur 5 (docs/tur5-kararlar.md): içinde Media3 MediaSession (MediaSessionService YOK); dış komutlar
 * {@link AppForwardingPlayer} üzerinden bu sınıfın yollarına gelir. Bildirim ve ön plan yönetimi burada kalır;
 * broadcast sözleşmesi ekranların tek kaynağıdır. Ayrıca otomatik yeniden bağlanma (T8), 10 dk sonra ön
 * plandan çıkma (T7) ve uyku zamanlayıcının yedek alarmı (T9).
 */
@OptIn(markerClass = UnstableApi.class)
public class RadioService extends MediaLibraryService implements AppForwardingPlayer.Commands {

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
    /**
     * Tur 5 T8 (otomatik yeniden bağlanma; her yayında bulunur). int: bekleyen/süren denemenin sırası (1..max),
     * deneme yoksa 0. Deneme sırasında {@code player_state} = {@code connecting} kalır, sayaç ilerlemez.
     */
    public static final String EXTRA_RETRY_ATTEMPT = "retry_attempt";
    /** int: en çok deneme sayısı (ReconnectPolicy; şu an 5). */
    public static final String EXTRA_RETRY_MAX = "retry_max";
    /** long: bir sonraki denemeye kalan ms; deneme beklenmiyorsa (ya da ağ bekleniyorsa) 0. */
    public static final String EXTRA_RETRY_IN_MS = "retry_in_ms";
    /** boolean: yeniden bağlanma ağın gelmesini bekliyor (deneme harcanmaz). */
    public static final String EXTRA_WAITING_NETWORK = "waiting_network";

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
    /** Tur 5 T9: uyku zamanlayıcının yedek alarmı (yalnız AlarmManager; idempotent). */
    public static final String ACTION_SLEEP_EXPIRE = "com.example.radio_timer.action.SLEEP_EXPIRE";
    /**
     * Tur 5 T4: canlı modda bölge filtresine göre sonraki/önceki istasyon (bildirim eylemleri ve session).
     * startForegroundService. Bölüm modunda ⟳10/⟲10 gibi davranır.
     */
    public static final String ACTION_NEXT_STATION = "com.example.radio_timer.action.NEXT_STATION";
    public static final String ACTION_PREV_STATION = "com.example.radio_timer.action.PREV_STATION";
    /**
     * Faz B2 S20: {@link #ACTION_STOP} ile isteğe bağlı long. &gt; 0 ⇒ ertelenmiş STOP: servis duraklatır,
     * {@link #EXTRA_STOP_PENDING}=true yayınlar ({@code player_state} paused kalır), süre sonunda oturumu kapatır
     * ("Devam et" bildirimi bırakılmaz). Yok/0 ⇒ anında STOP.
     */
    public static final String EXTRA_STOP_GRACE_MS = "stop_grace_ms";
    /**
     * Faz B2 S20: bekleyen ertelenmiş STOP'u iptal eder; STOP öncesi çalıyorsa devam ettirir (startService).
     * Bekleyen STOP yoksa {@link #ACTION_REQUEST_STATE} gibi davranır.
     */
    public static final String ACTION_UNDO_STOP = "com.example.radio_timer.action.UNDO_STOP";
    /** Faz B2 S20: boolean, her yayında; ertelenmiş STOP bekliyor mu. */
    public static final String EXTRA_STOP_PENDING = "stop_pending";

    // Faz B2 S17: MainActivity.EXTRA_OPEN_SHOW_ID / EXTRA_OPEN_EPISODE_ID / EXTRA_OPEN_AUTOPLAY ile AYNI değerler
    // (UI ajanı MainActivity'de tanımlar; paralel derleme sırası bozulmasın diye burada yerel kopya).
    private static final String OPEN_SHOW_ID = "open_show_id";
    private static final String OPEN_EPISODE_ID = "open_episode_id";
    private static final String OPEN_AUTOPLAY = "open_autoplay";

    // ---- Bildirim ----
    private static final int NOTIFICATION_ID_PLAYBACK = 1;
    private static final int NOTIFICATION_ID_GOAL = 2;
    private static final int REQUEST_CODE_TOGGLE = 1;
    private static final int REQUEST_CODE_STOP = 2;
    private static final int REQUEST_CODE_REPLAY = 3;
    private static final int REQUEST_CODE_OPEN_PLAYER = 4;
    private static final int REQUEST_CODE_FORWARD = 5;
    private static final int REQUEST_CODE_NEXT_STATION = 6;
    private static final int REQUEST_CODE_PREV_STATION = 7;
    private static final int REQUEST_CODE_PLAY_EPISODE = 8;
    private static final int REQUEST_CODE_DISMISS = 9;
    private static final int REQUEST_CODE_SLEEP_EXPIRE = 10;
    /**
     * Faz B1 S10: getActivity request code'ları. Kutlama bildirimi rc 0 (oynatıcıyı açmaz), ReminderReceiver 10/11;
     * extra'lar filterEquals'a girmediği için oynatıcıyı açan PendingIntent'ler ayrı kodla üretilir.
     */
    private static final int REQUEST_CODE_OPEN_MAIN_PLAYER = 12;
    private static final int REQUEST_CODE_RESUME_MAIN = 13;
    private static final int REQUEST_CODE_RESUME_EPISODE = 14;
    private static final long REPLAY_MS = 10_000L;
    /** T6: bildirim kaydırılınca gelen STOP (getService; ön plana geçilmez). */
    private static final String EXTRA_DISMISSED = "dismissed";
    /** Tur 7: medya tuşuyla açılan servis bu sürede çalmaya başlamadıysa kapanır. */
    private static final long MEDIA_BUTTON_IDLE_STOP_MS = 4_000L;

    // ---- Tur 5: MediaSession özel komutları (T3, T6, T13). SessionCommand örnekleri statik değil: JVM birim
    // testlerinde Bundle.EMPTY null olduğundan sınıf yüklenirken çökmesin. ----
    static final String CMD_STOP = "rt.STOP";
    static final String CMD_SLEEP = "rt.SLEEP";
    static final String CMD_SPEED = "rt.SPEED";
    static final String CMD_REWIND = "rt.REW10";
    static final String CMD_FORWARD = "rt.FWD10";
    private final SessionCommand stopCommand = new SessionCommand(CMD_STOP, Bundle.EMPTY);
    private final SessionCommand sleepCommand = new SessionCommand(CMD_SLEEP, Bundle.EMPTY);
    private final SessionCommand speedCommand = new SessionCommand(CMD_SPEED, Bundle.EMPTY);
    private final SessionCommand rewindCommand = new SessionCommand(CMD_REWIND, Bundle.EMPTY);
    private final SessionCommand forwardCommand = new SessionCommand(CMD_FORWARD, Bundle.EMPTY);
    /** rt.SLEEP döngüsü (dk): kapalı → 15 → 30 → 45 → 60 → kapalı. */
    static final int[] SLEEP_CYCLE_MINUTES = {15, 30, 45, 60};
    /** T4: art arda önceki/sonraki basışları birleştirilir; son hedef çalınır. */
    static final long STATION_STEP_DEBOUNCE_MS = 600L;
    /** T7 (R2): duraklatma/hata/tamamlanmadan bu süre sonra oturum kapanır; kaydırılabilir "Devam et" bildirimi kalır. */
    static final long FOREGROUND_DETACH_DELAY_MS = 10 * 60_000L;
    /** T8 katman 1: ExoPlayer'ın kendi yükleme yeniden denemesi. */
    private static final int LOAD_ERROR_MIN_RETRIES = 6;
    /** T5: kapak bitmap'i kenar uzunluğu (px; düz renk + iki harf, PNG birkaç KB). */
    private static final int ARTWORK_SIZE_PX = 320;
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
     * Tur 5 T1: Media3 1.9.4'e geçildi ama metin BİLEREK değiştirilmedi (istasyonlar bu UA ile doğrulandı).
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
            onSleepTimerEnd("handler");
        }
    };
    /** rt.SLEEP döngüsünün bildiği son süre (dk); zamanlayıcı yoksa 0. */
    private int sleepMinutesSet = 0;

    private ExoPlayer exoPlayer;
    // ---- Tur 5: MediaSession (T2) ----
    /** Tur 7: MediaLibraryService'in oturumu (Android Auto, Bluetooth/sistem "devam et" de buna bağlanır). */
    @Nullable private MediaLibraryService.MediaLibrarySession mediaSession;
    @Nullable private AppForwardingPlayer sessionPlayer;
    /** Tur 7: tarayıcı ağacı (ilk tarayıcı bağlantısında kurulur). */
    @Nullable private MediaLibraryTree libraryTree;
    @Nullable private String lastSessionMetadataKey;
    private MediaMetadata sessionMetadata = MediaMetadata.EMPTY;
    @Nullable private String lastSessionButtonsKey;
    private ImmutableList<CommandButton> sessionButtons = ImmutableList.of();
    @Nullable private PendingIntent lastSessionActivity;
    private boolean lastSessionEpisodeMode = false;
    /** Rozet|renk ⇒ PNG; istasyon/dizi başına bir kez üretilir. */
    private final Map<String, byte[]> artworkCache = new LinkedHashMap<String, byte[]>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
            return size() > 32;
        }
    };
    /** Arka planda üretilmekte olan kapak anahtarları (aynı kapak iki kez üretilmesin). */
    private final java.util.Set<String> artworkPending = new java.util.HashSet<>();
    @Nullable private String paletteColorsKey;
    @Nullable private int[] paletteColorsCache;
    @Nullable private String largeIconKey;
    @Nullable private Bitmap largeIcon;
    // ---- T4: önceki/sonraki istasyon ----
    @Nullable private Station pendingStepStation;
    private final Runnable stationStepRunnable = this::playPendingStepStation;
    // ---- T7: ön plan yaşam döngüsü ----
    private final Runnable detachRunnable = this::detachFromForeground;
    // ---- Faz B2 S20: ertelenmiş STOP ----
    /** Ertelenmiş STOP bekliyor (oturum duraklatıldı, süre sonunda handleStop). */
    private boolean stopPending = false;
    /** Ertelenmiş STOP geldiğinde oynatma niyeti vardı mı (Geri al'da devam ettirilir). */
    private boolean playingBeforeStop = false;
    private final Runnable pendingStopRunnable = this::onPendingStopExpired;
    // ---- T8: otomatik yeniden bağlanma ----
    private final ReconnectPolicy reconnectPolicy = new ReconnectPolicy();
    /** Yeniden bağlanma dizisi içindeyiz (bekleme, ağ bekleme ya da süren deneme). */
    private boolean retrying = false;
    /** Planlanan denemenin elapsedRealtime anı; bekleme yoksa 0. */
    private long retryDueElapsed = 0L;
    private final Runnable retryRunnable = this::runRetry;
    @Nullable private ConnectivityManager.NetworkCallback networkCallback;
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
    private boolean notificationUpdatePosted = false;
    private boolean notificationForcePending = false;
    private final Runnable notificationUpdateRunnable = this::runNotificationUpdate;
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
        if (Intent.ACTION_MEDIA_BUTTON.equals(action)) {
            // Tur 7: MediaButtonReceiver (oturum yokken Bluetooth/kulaklık ▶): Media3 olayı oturuma verir.
            boolean wasForeground = isForeground;
            if (!prepareMediaButton()) return START_NOT_STICKY;
            super.onStartCommand(intent, flags, startId);
            if (!wasForeground) scheduleMediaButtonIdleStop();
            return START_NOT_STICKY;
        }
        // T6: kaydırılan bildirimin STOP'u ve uyku alarmı getService ile gelir; ön plana geçilmez.
        boolean dismissed = ACTION_STOP.equals(action) && intent.getBooleanExtra(EXTRA_DISMISSED, false);
        boolean background = dismissed || ACTION_SLEEP_EXPIRE.equals(action);
        if (isSleepTimerExpired()) {
            if (ACTION_PLAY_STATION.equals(action) || ACTION_TOGGLE.equals(action)
                    || ACTION_SLEEP_TIMER.equals(action) || ACTION_PLAY_EPISODE.equals(action)
                    || ACTION_NEXT_STATION.equals(action) || ACTION_PREV_STATION.equals(action)
                    || (ACTION_SEEK.equals(action) && intent.getBooleanExtra(EXTRA_PLAY, false))) {
                // V1: kullanıcı yeni bir şey istedi; gecikmiş zamanlayıcıyı iptal et, komutu uygula.
                Log.d(TAG, "Uyku zamanlayıcı süresi geçmiş, iptal edildi; komut uygulanıyor");
                cancelSleepTimer();
            } else {
                // D2: derin uykuda gecikmiş uyku zamanlayıcı (REQUEST_STATE/STOP/SLEEP_EXPIRE vb.): oturumu kapat.
                if (ACTION_SLEEP_EXPIRE.equals(action)) {
                    onSleepTimerEnd("alarm");
                } else {
                    Log.d(TAG, "Uyku zamanlayıcı süresi geçmiş, durduruluyor");
                    handleStop(!background);
                }
                return START_NOT_STICKY;
            }
        }
        if (ACTION_SLEEP_EXPIRE.equals(action)) {
            // T9: yedek alarm; zamanlayıcı yoksa ya da süresi gelmediyse (Handler zaten durdurdu) yok sayılır.
            if (!hasLiveSession()) stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        // Faz B2 S20: oynatma başlatan komutlar bekleyen ertelenmiş STOP'u iptal eder (komut sonra normal uygulanır).
        if (stopPending && PlaybackDecisions.cancelsPendingStop(action,
                intent.getBooleanExtra(EXTRA_PLAY, false), episodeMode)) {
            clearPendingStop();
        }
        if (ACTION_UNDO_STOP.equals(action)) {
            handleUndoStop(startId);
            return START_NOT_STICKY;
        }
        if (ACTION_PLAY_STATION.equals(action)) {
            if (!startForegroundCompat()) return START_NOT_STICKY;
            // Tur 7: servis artık dışa açık (Auto/sistem bağlanır); yalnız katalogdaki istasyonlar çalınır.
            Station known = StationRepository.findByUrl(intent.getStringExtra(EXTRA_STATION_URL));
            handlePlayStation(known != null ? known.getUrl() : null, known != null ? known.getName() : null);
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
        } else if (ACTION_NEXT_STATION.equals(action) || ACTION_PREV_STATION.equals(action)) {
            // T4: bildirim eylemi (startForegroundService). Canlıda istasyon, bölümde ⟳10/⟲10.
            if (!startForegroundCompat()) return START_NOT_STICKY;
            ensurePlayer();
            checkDayChange();
            stepOrSeek(ACTION_NEXT_STATION.equals(action) ? +1 : -1);
        } else if (ACTION_SET_SPEED.equals(action)) {
            if (!handleSetSpeed(intent.getFloatExtra(EXTRA_SPEED, 1f))) handleRequestState(startId);
        } else if (ACTION_STOP.equals(action)) {
            long graceMs = dismissed ? 0L : intent.getLongExtra(EXTRA_STOP_GRACE_MS, 0L);
            if (graceMs > 0 && hasLiveSession() && !STATE_IDLE.equals(playerState)) {
                handleDeferredStop(graceMs);
            } else {
                handleStop(!dismissed);
            }
        } else if (ACTION_REQUEST_STATE.equals(action)) {
            handleRequestState(startId);
        } else if (ACTION_SLEEP_TIMER.equals(action)) {
            handleSleepTimer(intent.getIntExtra(EXTRA_SLEEP_MINUTES, 0), startId);
        } else if (!hasLiveSession()) {
            stopSelfResult(startId);
        }
        return START_NOT_STICKY;
    }

    /**
     * Tur 7: MediaButtonReceiver (oturum yokken Bluetooth/kulaklık ▶) servisi startForegroundService ile başlatır:
     * 5 sn kuralı için önce ön plana geçilir, olay Media3'e verilir (▶ → oturum yoksa son dinlenen,
     * {@link SessionCallback#onPlaybackResumption}). Kısa süre sonra hâlâ bir şey çalmıyorsa servis kapanır.
     */
    private boolean prepareMediaButton() {
        if (!isForeground && !startForegroundCompat()) return false;
        ensurePlayer();
        if (isSleepTimerExpired()) cancelSleepTimer();
        return true;
    }

    private void scheduleMediaButtonIdleStop() {
        handler.postDelayed(() -> {
            if (!destroyed && STATE_IDLE.equals(playerState) && !isPlayingIntent()) {
                Log.d(TAG, "Medya tuşu bir şey başlatmadı; servis kapanıyor");
                handleStop(false);
            }
        }, MEDIA_BUTTON_IDLE_STOP_MS);
    }

    /**
     * Oynatma oturumu sürüyor mu (servis ön planda). Durum istekleri bu durumda servisi kapatmaz.
     * Tur 5-b R2: ön plandan çıkmış ama çalışan oturum artık yok (10 dk sonra kontrollü kapanış).
     */
    private boolean hasLiveSession() {
        return isForeground;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // T2: uygulama son kullanılanlardan kaldırıldığında kaydedilmemiş süreyi hemen yaz.
        // Servis çalışmaya devam edebileceği için yükleme bitmediyse yazılmaz (yükleme sonrası kaydedilir).
        accountPlayTime();
        awaitQuietly(saveIfDirty()); // D4
        // Tur 7: super (MediaSessionService) ÇAĞRILMAZ: kendi ön plan bilgisine bakıp çalmayı durdururdu; bizim
        // ön planımızı bilmez. Service'in varsayılanı zaten boş.
    }

    @Override
    public void onDestroy() {
        stopTick();
        sleepHandler.removeCallbacksAndMessages(null);
        cancelSleepAlarm();
        stopRetrying();
        if (episodeMode) {
            captureEpisodePosition();
            saveEpisodeProgress();
        }
        saveUnsaved(); // yazma varsa lastSaveFuture güncellenir
        Future<?> pendingSave = lastSaveFuture; // V6: handleStop'taki kayıt dahil son kayıt
        // R2 (V5-51): handleStop'suz kapanış (sistem durdurdu): oturum vardıysa yetim/ölü token'lı bildirim yerine
        // kaydırılabilir "Devam et" bildirimi bırakılır ve ekranlar bayat durum görmesin diye idle yayınlanır.
        Notification resume = null;
        boolean wasStopPending = stopPending;
        clearPendingStop(); // Faz B2 S20
        if (!STATE_IDLE.equals(playerState)) {
            resume = wasStopPending ? null : buildResumeNotification();
            playerState = STATE_IDLE;
            sessionActive = false;
            broadcastState();
        }
        if (isForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            isForeground = false;
        }
        if (resume != null) postResumeNotification(resume);
        destroyed = true;
        sessionActive = false;
        handler.removeCallbacksAndMessages(null);
        releaseSession(); // R3: önce session, sonra player
        if (exoPlayer != null) {
            exoPlayer.release();
            exoPlayer = null;
        }
        awaitQuietly(pendingSave); // D4
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        // Tur 7: MediaController/MediaBrowser (Android Auto, sistem arayüzü, Bluetooth) bağlanır.
        return super.onBind(intent);
    }

    /**
     * Tur 7: dış denetleyici (Auto, sistem "devam et", MediaButtonReceiver) oturum istedi. Oynatıcı yoksa kurulur
     * (oynatma başlamaz); servis yok edildiyse reddedilir.
     */
    @Nullable
    @Override
    public MediaLibraryService.MediaLibrarySession onGetSession(@NonNull MediaSession.ControllerInfo controllerInfo) {
        if (destroyed) return null;
        ensurePlayer();
        return mediaSession;
    }

    /**
     * Tur 7: Media3'ün kendi bildirimi ve ön plan yönetimi KULLANILMAZ (10 dk bekleme, Devam et bildirimi, ertelenmiş
     * STOP, uyku bizde). Bildirimi {@link #updateNotification} ve {@link #startForegroundCompat} yönetir.
     */
    @Override
    public void onUpdateNotification(@NonNull MediaSession session, boolean startInForegroundRequired) {
        // bilinçli olarak boş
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
                .setDataSourceFactory(new DefaultDataSource.Factory(this, httpFactory))
                // T8 katman 1: kısa kopmalar hata yüzeye çıkmadan ExoPlayer içinde yeniden denenir.
                .setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(LOAD_ERROR_MIN_RETRIES));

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
                // T3: ⟲10/⟳10 standart COMMAND_SEEK_BACK/FORWARD (session dışında servis bunları kullanmaz).
                .setSeekBackIncrementMs(AppForwardingPlayer.SEEK_INCREMENT_MS)
                .setSeekForwardIncrementMs(AppForwardingPlayer.SEEK_INCREMENT_MS)
                .build();

        // Servisin dinleyicisi session'ınkinden ÖNCE eklenir: bir olayda (ör. hata) servis durumu önce günceller,
        // session getter'ları (AppForwardingPlayer) güncel değerle okur.
        exoPlayer.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY) {
                    isPlayerReady = true;
                    if (retrying) finishRetry(); // T8: bağlantı geri geldi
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
        createSession();
    }

    // ------------------------------------------------------------------ MediaSession (Tur 5 T2/T3)

    /** Player kurulduktan hemen sonra; bildirim session'a bağlansın diye ardından zorla güncellenir. */
    @OptIn(markerClass = UnstableApi.class)
    private void createSession() {
        if (exoPlayer == null || mediaSession != null) return;
        sessionPlayer = new AppForwardingPlayer(exoPlayer, this);
        lastSessionEpisodeMode = episodeMode;
        lastSessionActivity = contentIntentForMode();
        refreshSessionButtons(false);
        try {
            mediaSession = new MediaLibraryService.MediaLibrarySession.Builder(this, sessionPlayer, new SessionCallback())
                    .setId("radio_timer")
                    .setSessionActivity(lastSessionActivity)
                    .setMediaButtonPreferences(sessionButtons)
                    // interrupted (kısa odak kaybı) bizde "çalıyor gibi": kartta ▶ değil ❚❚ görünsün.
                    .setShowPlayButtonIfPlaybackIsSuppressed(false)
                    .build();
        } catch (RuntimeException e) {
            // Session kurulamazsa oynatma yine çalışır (yalnız kilit ekranı/BT kontrolleri olmaz).
            Log.e(TAG, "MediaSession kurulamadı", e);
            mediaSession = null;
            sessionPlayer = null;
            return;
        }
        lastSessionMetadataKey = null;
        // Tur 7: servise ekle. Media3'ün bildirim denetleyicisi böylece bağlanır (rt.* özel eylemleri platforma
        // taşır; Tur 5-b R1'deki elle bağlanan denetleyicinin yerini aldı). Bildirimi ve ön planı yine biz
        // yönetiriz: onUpdateNotification boş.
        addSession(mediaSession);
        updateNotification(true);
    }

    /** R3: player serbest bırakılmadan ÖNCE çağrılır (denetleyici session'dan önce bırakılır). */
    private void releaseSession() {
        handler.removeCallbacks(stationStepRunnable);
        pendingStepStation = null;
        if (mediaSession != null) {
            try {
                // Tur 7: önce servisten çıkar (aynı kimlikle yeni oturum eklenebilsin; bildirim denetleyicisi kapanır).
                if (isSessionAdded(mediaSession)) removeSession(mediaSession);
            } catch (RuntimeException e) {
                Log.w(TAG, "Oturum servisten çıkarılırken", e);
            }
            try {
                mediaSession.release();
            } catch (RuntimeException e) {
                Log.w(TAG, "MediaSession kapatılırken", e);
            }
            mediaSession = null;
        }
        sessionPlayer = null;
        lastSessionMetadataKey = null;
        lastSessionButtonsKey = null;
        lastSessionActivity = null;
    }

    /**
     * Session'ın metadata'sı, düğmeleri, açılış etkinliği ve komut kümesi; değişmedikçe dokunmaz.
     * updateNotification'dan çağrılır (durum değişimi, ICY, saniyelik tick ⇒ dakikalık metin değişimi).
     */
    @OptIn(markerClass = UnstableApi.class)
    private void syncSession() {
        if (mediaSession == null || sessionPlayer == null) return;
        if (lastSessionEpisodeMode != episodeMode) {
            lastSessionEpisodeMode = episodeMode;
            sessionPlayer.invalidateCommands();
        }
        PendingIntent activity = contentIntentForMode();
        if (activity != lastSessionActivity) {
            lastSessionActivity = activity;
            mediaSession.setSessionActivity(activity);
        }
        if (refreshSessionButtons(true)) mediaSession.setMediaButtonPreferences(sessionButtons);
        if (refreshSessionMetadata()) sessionPlayer.invalidateMetadata();
    }

    /** T5: session metadata'sını hesaplar; değiştiyse true. */
    private boolean refreshSessionMetadata() {
        String title = notificationTitle();
        String subtitle = sessionSubtitle();
        String badge = currentBadge();
        long dur = episodeMode ? durationMs() : 0L;
        String key = episodeMode + "|" + title + "|" + subtitle + "|" + badge + "|" + dur + "|" + prefs.getPalette();
        if (key.equals(lastSessionMetadataKey)) return false;
        lastSessionMetadataKey = key;
        MediaMetadata.Builder b = new MediaMetadata.Builder()
                .setTitle(title)
                .setDisplayTitle(title)
                // Medya kartı/kilit ekranı ikinci satırı artist'ten okur; ICY başlığı istasyon adını ezmesin diye
                // title her zaman istasyon/bölüm adıdır (ExoPlayer'ın ICY birleştirmesi kullanılmaz).
                .setArtist(subtitle)
                .setSubtitle(subtitle)
                .setIsPlayable(true)
                .setMediaType(episodeMode ? MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE
                        : MediaMetadata.MEDIA_TYPE_RADIO_STATION);
        if (episodeMode) {
            PodcastShow show = PodcastCatalog.find(currentShowId);
            if (show != null) b.setAlbumTitle(show.title);
            if (dur > 0) b.setDurationMs(dur);
        } else {
            b.setStation(currentStationName);
        }
        byte[] art = artworkFor(badge);
        if (art != null) b.setArtworkData(art, MediaMetadata.PICTURE_TYPE_FRONT_COVER);
        sessionMetadata = b.build();
        return true;
    }

    /**
     * T5 alt başlık. Canlı: "♪ şu an çalan", yoksa "Bugün X / Y". Bölüm: "Dizi adı · hız".
     * Yalnız güvenli bilgi (A4-68): metin notu/transkript yok.
     */
    private String sessionSubtitle() {
        if (episodeMode) {
            PodcastShow show = PodcastCatalog.find(currentShowId);
            return getString(R.string.svc_episode_sub, show != null ? show.title : "",
                    TimeFormatter.formatSpeed(speed));
        }
        if (!nowPlaying.isEmpty()) return getString(R.string.svc_now_playing, nowPlaying);
        return todayProgressText();
    }

    /** "Bugün X / Y" (dakika çözünürlüğü: formatGoal). */
    private String todayProgressText() {
        return getString(R.string.svc_today_progress, TimeFormatter.formatGoal(timePlayedToday),
                TimeFormatter.formatGoal(prefs.getGoalFor(currentDayKey)));
    }

    /** Mini oynatıcıdaki harflerle aynı (A4-65): istasyon rozeti, bölümde dizi kimliği büyük harf. */
    private String currentBadge() {
        if (episodeMode) {
            PodcastShow show = PodcastCatalog.find(currentShowId);
            return show != null ? show.id.toUpperCase(java.util.Locale.ROOT) : "";
        }
        Station target = pendingStepStation;
        Station station = target != null ? target : StationRepository.findByUrl(currentStationUrl);
        return station != null ? station.getBadge() : "";
    }

    /**
     * T5 kapak: etkin paletin primaryContainer zemini üzerinde onPrimaryContainer renkli rozet (PNG baytları).
     * Rozet ve renk başına önbelleklenir; hata olursa null (kapaksız).
     */
    @Nullable
    private byte[] artworkFor(String badge) {
        if (badge == null || badge.isEmpty()) return null;
        int[] colors = paletteColors();
        String key = badge + '|' + colors[0] + '|' + colors[1];
        byte[] cached = artworkCache.get(key);
        if (cached != null) return cached;
        // v1.7.1: PNG sıkıştırması ana thread'i (ilk PLAY anı) bekletmesin; ilk metadata kapaksız gider,
        // kapak hazır olunca metadata yeniden kurulur.
        if (artworkPending.add(key)) {
            final int bg = colors[0];
            final int fg = colors[1];
            AppExecutors.diskIO().execute(() -> {
                byte[] data = null;
                try {
                    Bitmap bmp = badgeBitmap(badge, bg, fg, ARTWORK_SIZE_PX);
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
                    bmp.recycle();
                    data = out.toByteArray();
                } catch (RuntimeException e) {
                    Log.w(TAG, "Kapak üretilemedi", e);
                }
                final byte[] result = data;
                handler.post(() -> {
                    artworkPending.remove(key);
                    if (result == null) return;
                    artworkCache.put(key, result);
                    lastSessionMetadataKey = null;
                    syncSession();
                });
            });
        }
        return null;
    }

    /** Bildirimin büyük ikonu (Android 12 ve altı şablon); kapakla aynı görünüm, daha küçük. */
    @Nullable
    private Bitmap notificationLargeIcon() {
        String badge = currentBadge();
        if (badge.isEmpty()) return null;
        int[] colors = paletteColors();
        String key = badge + '|' + colors[0] + '|' + colors[1];
        if (!key.equals(largeIconKey) || largeIcon == null) {
            try {
                largeIcon = badgeBitmap(badge, colors[0], colors[1], 192);
                largeIconKey = key;
            } catch (RuntimeException e) {
                Log.w(TAG, "Büyük ikon üretilemedi", e);
                largeIcon = null;
                largeIconKey = null;
            }
        }
        return largeIcon;
    }

    /** {primaryContainer, onPrimaryContainer}: ThemeHelper paletinin teması üzerinden çözülür. */
    private int[] paletteColors() {
        // v1.7.1: her bildirimde ContextThemeWrapper kurulmasın; palet ve gece modu değişince yeniden çözülür.
        String key = prefs.getPalette() + '|'
                + (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK);
        if (key.equals(paletteColorsKey) && paletteColorsCache != null) return paletteColorsCache;
        int[] colors = resolvePaletteColors();
        paletteColorsKey = key;
        paletteColorsCache = colors;
        return colors;
    }

    private int[] resolvePaletteColors() {
        int bg = 0xFFCCE8E0;
        int fg = 0xFF00201A;
        try {
            Context themed = new ContextThemeWrapper(this, ThemeHelper.styleFor(prefs.getPalette()));
            TypedArray a = themed.obtainStyledAttributes(new int[]{
                    com.google.android.material.R.attr.colorPrimaryContainer,
                    com.google.android.material.R.attr.colorOnPrimaryContainer});
            bg = a.getColor(0, bg);
            fg = a.getColor(1, fg);
            a.recycle();
        } catch (RuntimeException e) {
            Log.w(TAG, "Palet renkleri çözülemedi", e);
        }
        return new int[]{bg, fg};
    }

    static Bitmap badgeBitmap(String badge, int bg, int fg, int size) {
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(bg);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(fg);
        paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        float textSize = size * (badge.length() <= 2 ? 0.40f : badge.length() == 3 ? 0.32f : 0.26f);
        paint.setTextSize(textSize);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float y = size / 2f - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(badge, size / 2f, y, paint);
        return bmp;
    }

    /**
     * T3/T6/T13: medya kartı düğmeleri. Canlı: ⏮/⏭ standart komutlardan; taşma: Uyku döngüsü, Kapat.
     * Bölüm: ⟲10 (geri yuvası), ⟳10 (ileri yuvası), taşma: Hız döngüsü, Kapat. Değiştiyse true.
     */
    @OptIn(markerClass = UnstableApi.class)
    private boolean refreshSessionButtons(boolean onlyIfChanged) {
        String sleepLabel = sleepMinutesSet > 0 && sleepEndElapsed > 0
                ? getString(R.string.svc_cmd_sleep_on,
                TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(sleepRemainingMs())))
                : getString(R.string.svc_cmd_sleep_off);
        String speedLabel = getString(R.string.svc_cmd_speed, TimeFormatter.formatSpeed(speed));
        String key = episodeMode + "|" + (episodeMode ? speedLabel : sleepLabel);
        if (onlyIfChanged && key.equals(lastSessionButtonsKey)) return false;
        lastSessionButtonsKey = key;
        CommandButton stop = new CommandButton.Builder(CommandButton.ICON_STOP)
                .setSessionCommand(stopCommand)
                .setDisplayName(getString(R.string.notif_action_stop))
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .build();
        if (episodeMode) {
            sessionButtons = ImmutableList.of(
                    new CommandButton.Builder(CommandButton.ICON_SKIP_BACK_10)
                            .setSessionCommand(rewindCommand)
                            .setDisplayName(getString(R.string.notif_action_replay10))
                            .setSlots(CommandButton.SLOT_BACK)
                            .build(),
                    new CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_10)
                            .setSessionCommand(forwardCommand)
                            .setDisplayName(getString(R.string.svc_action_forward10))
                            .setSlots(CommandButton.SLOT_FORWARD)
                            .build(),
                    new CommandButton.Builder(CommandButton.ICON_PLAYBACK_SPEED)
                            .setSessionCommand(speedCommand)
                            .setDisplayName(speedLabel)
                            .setSlots(CommandButton.SLOT_OVERFLOW)
                            .build(),
                    stop);
        } else {
            sessionButtons = ImmutableList.of(
                    new CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                            .setCustomIconResId(R.drawable.ic_sleep)
                            .setSessionCommand(sleepCommand)
                            .setDisplayName(sleepLabel)
                            .setSlots(CommandButton.SLOT_OVERFLOW)
                            .build(),
                    stop);
        }
        return true;
    }

    /** Session geri çağrıları: özel komutlar ve medya tuşu yönlendirmesi (T3, T4). */
    @OptIn(markerClass = UnstableApi.class)
    private final class SessionCallback implements MediaLibraryService.MediaLibrarySession.Callback {
        @NonNull
        @Override
        public MediaSession.ConnectionResult onConnect(@NonNull MediaSession session,
                                                       @NonNull MediaSession.ControllerInfo controller) {
            // Tur 7: kitaplık komutları da (Auto/tarayıcılar onGetChildren vb. için).
            SessionCommands commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                    .add(stopCommand).add(sleepCommand).add(speedCommand)
                    .add(rewindCommand).add(forwardCommand)
                    .build();
            // Oyuncu komutları: varsayılan (hepsi) ∩ AppForwardingPlayer'ın mod filtresi.
            return new MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(commands)
                    .setMediaButtonPreferences(sessionButtons)
                    .build();
        }

        @NonNull
        @Override
        public ListenableFuture<SessionResult> onCustomCommand(@NonNull MediaSession session,
                                                               @NonNull MediaSession.ControllerInfo controller,
                                                               @NonNull SessionCommand customCommand,
                                                               @NonNull Bundle args) {
            switch (customCommand.customAction) {
                case CMD_STOP:
                    onExternalStop();
                    break;
                case CMD_SLEEP:
                    cycleSleepTimer();
                    break;
                case CMD_SPEED:
                    cycleSpeed();
                    break;
                case CMD_REWIND:
                    onExternalSeekBy(-AppForwardingPlayer.SEEK_INCREMENT_MS);
                    break;
                case CMD_FORWARD:
                    onExternalSeekBy(AppForwardingPlayer.SEEK_INCREMENT_MS);
                    break;
                default:
                    return Futures.immediateFuture(new SessionResult(SessionError.ERROR_NOT_SUPPORTED));
            }
            return Futures.immediateFuture(new SessionResult(SessionResult.RESULT_SUCCESS));
        }

        // ---------------------------------------------------------- Tur 7: kitaplık (Android Auto, tarayıcılar)

        @NonNull
        @Override
        public ListenableFuture<LibraryResult<MediaItem>> onGetLibraryRoot(
                @NonNull MediaLibraryService.MediaLibrarySession session, @NonNull MediaSession.ControllerInfo browser,
                @Nullable MediaLibraryService.LibraryParams params) {
            MediaLibraryService.LibraryParams out = new MediaLibraryService.LibraryParams.Builder()
                    .setExtras(MediaLibraryTree.rootExtras())
                    .build();
            return Futures.immediateFuture(LibraryResult.ofItem(tree().root(), out));
        }

        @NonNull
        @Override
        public ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> onGetChildren(
                @NonNull MediaLibraryService.MediaLibrarySession session, @NonNull MediaSession.ControllerInfo browser,
                @NonNull String parentId, int page, int pageSize, @Nullable MediaLibraryService.LibraryParams params) {
            ListenableFuture<List<MediaItem>> children = tree().children(parentId);
            if (children == null) {
                return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE));
            }
            return Futures.transform(children,
                    list -> LibraryResult.ofItemList(ImmutableList.copyOf(MediaIds.page(list, page, pageSize)), params),
                    com.google.common.util.concurrent.MoreExecutors.directExecutor());
        }

        @NonNull
        @Override
        public ListenableFuture<LibraryResult<MediaItem>> onGetItem(
                @NonNull MediaLibraryService.MediaLibrarySession session, @NonNull MediaSession.ControllerInfo browser,
                @NonNull String mediaId) {
            return Futures.transform(tree().item(mediaId),
                    item -> item != null ? LibraryResult.ofItem(item, null)
                            : LibraryResult.<MediaItem>ofError(SessionError.ERROR_BAD_VALUE),
                    com.google.common.util.concurrent.MoreExecutors.directExecutor());
        }

        /**
         * Tur 7: Auto'da öğeye dokunma / sesli arama. Kimlikli öğe olduğu gibi döner (AppForwardingPlayer.setMediaItem
         * → {@link #onExternalSetMediaItem}); kimliksiz sesli aramada istasyon adı eşlenir, yoksa son dinlenen.
         */
        @NonNull
        @Override
        public ListenableFuture<List<MediaItem>> onAddMediaItems(@NonNull MediaSession mediaSession,
                                                                 @NonNull MediaSession.ControllerInfo controller,
                                                                 @NonNull List<MediaItem> mediaItems) {
            List<MediaItem> out = new ArrayList<>();
            for (MediaItem item : mediaItems) {
                if (MediaIds.isPlayable(item.mediaId)) {
                    out.add(item);
                    continue;
                }
                CharSequence query = item.requestMetadata.searchQuery;
                Station match = query != null ? matchStation(query.toString()) : null;
                if (match != null) {
                    out.add(new MediaItem.Builder().setMediaId(MediaIds.station(match.getUrl())).build());
                }
            }
            if (out.isEmpty()) {
                // Kimliksiz "çal" (ör. "radyo zamanlayıcıyı çal"): son dinlenen.
                return Futures.transform(tree().lastMedia(), r -> (List<MediaItem>) r.mediaItems,
                        com.google.common.util.concurrent.MoreExecutors.directExecutor());
            }
            return Futures.immediateFuture(out);
        }

        /** Tur 7: oynatıcıda öğe yokken ▶ (Bluetooth, sistem medya kartı "devam et"): son dinlenen. */
        @NonNull
        @Override
        public ListenableFuture<MediaSession.MediaItemsWithStartPosition> onPlaybackResumption(
                @NonNull MediaSession mediaSession, @NonNull MediaSession.ControllerInfo controller,
                boolean isForPlayback) {
            return tree().lastMedia();
        }

        /**
         * T4: önceki/sonraki (ve ileri/geri sar) tuşları komut kümesinden bağımsız burada yakalanır: canlıda
         * istasyon değişir, bölümde ⟳10/⟲10. Oynat/duraklat tuşları Media3'ün varsayılan yoluna (play/pause →
         * AppForwardingPlayer → servis) bırakılır; kulaklık çift tıkı da (sonraki) oradan gelir.
         */
        @Override
        @SuppressWarnings("deprecation")
        public boolean onMediaButtonEvent(@NonNull MediaSession session,
                                          @NonNull MediaSession.ControllerInfo controllerInfo,
                                          @NonNull Intent intent) {
            KeyEvent event = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
            if (event == null) return false;
            int dir;
            boolean liveToo;
            switch (event.getKeyCode()) {
                case KeyEvent.KEYCODE_MEDIA_NEXT:
                case KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD:
                    dir = +1;
                    liveToo = true;
                    break;
                case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                case KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD:
                    dir = -1;
                    liveToo = true;
                    break;
                case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                    dir = +1;
                    liveToo = false;
                    break;
                case KeyEvent.KEYCODE_MEDIA_REWIND:
                    dir = -1;
                    liveToo = false;
                    break;
                default:
                    return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                    && (liveToo || episodeMode)) {
                if (dir > 0) {
                    onExternalNext();
                } else {
                    onExternalPrevious();
                }
            }
            return true; // DOWN ve UP tüketilir (varsayılan yol yinelemesin)
        }
    }

    /** Tur 7: tarayıcı ağacı; palet her istekte güncellenir. */
    private MediaLibraryTree tree() {
        if (libraryTree == null) {
            libraryTree = new MediaLibraryTree(this, paletteColors());
        } else {
            libraryTree.setColors(paletteColors());
        }
        return libraryTree;
    }

    @Nullable
    private static Station matchStation(@NonNull String query) {
        List<Station> all = StationRepository.getStations();
        List<String> names = new ArrayList<>();
        for (Station st : all) names.add(st.getName());
        int i = MediaIds.bestMatch(names, query);
        return i >= 0 ? all.get(i) : null;
    }

    // ------------------------------------------------------------------ AppForwardingPlayer.Commands

    @Override
    public boolean isEpisodeMode() {
        return episodeMode;
    }

    @Override
    public boolean isRetrying() {
        return retrying;
    }

    @Override
    public boolean isInError() {
        return STATE_ERROR.equals(playerState);
    }

    @NonNull
    @Override
    public MediaMetadata sessionMetadata() {
        return sessionMetadata;
    }

    /** Session ▶: çalıyorsa (interrupted dahil) no-op; ön planda değilse önce ön plana geçer (T7). */
    @Override
    public void onExternalPlay() {
        if (destroyed || exoPlayer == null || isPlayingIntent()) return;
        if (isSleepTimerExpired()) cancelSleepTimer(); // V1: kullanıcı yeni bir şey istedi
        if (!startForegroundForSession()) return;
        if (stopPending) clearPendingStop(); // Faz B2 S20: session ▶ bekleyen STOP'u iptal eder
        checkDayChange();
        if (!episodeMode && !hasMedia && STATE_IDLE.equals(playerState)
                && PreferenceHelper.MEDIA_EPISODE.equals(prefs.getLastMediaType()) && prefs.getLastEpisodeId() != null) {
            // Tur 7 (V6-01'in servis tarafı): yeni açılan serviste ▶ son dinlenen bölümü sürdürür, son istasyonu değil.
            handlePlayEpisode(prefs.getLastShowId(), prefs.getLastEpisodeId(), -1L);
            return;
        }
        toggle();
    }

    /**
     * Tur 7: tarayıcıdan (Auto) ya da "devam et"ten gelen öğe. İstasyon canlı başlar (aynı istasyon çalıyorsa
     * dokunulmaz); bölüm verilen konumdan, konum yoksa kaldığı yerden.
     */
    @Override
    public void onExternalSetMediaItem(@NonNull MediaItem item, long startPositionMs) {
        if (destroyed) return;
        String url = MediaIds.stationUrl(item.mediaId);
        String[] ep = MediaIds.episodeParts(item.mediaId);
        Station station = url != null ? StationRepository.findByUrl(url) : null;
        if (station == null && ep == null) {
            Log.w(TAG, "Tanınmayan medya kimliği yok sayıldı");
            return;
        }
        if (isSleepTimerExpired()) cancelSleepTimer();
        if (!startForegroundForSession()) return;
        if (stopPending) clearPendingStop();
        if (station != null) {
            if (!episodeMode && station.getUrl().equals(currentStationUrl) && isPlayingIntent()) {
                broadcastState();
                updateNotification(true);
                return;
            }
            handlePlayStation(station.getUrl(), station.getName());
        } else {
            long seek = startPositionMs > 0 && startPositionMs != C.TIME_UNSET ? startPositionMs : -1L;
            handlePlayEpisode(ep[0], ep[1], seek);
        }
    }

    @Override
    public void onExternalPause() {
        if (destroyed || exoPlayer == null || !isPlayingIntent()) return;
        toggle();
    }

    @Override
    public void onExternalStop() {
        handler.post(() -> {
            if (!destroyed) handleStop(false);
        });
    }

    @Override
    public void onExternalSeekTo(long positionMs) {
        if (destroyed || !episodeMode || exoPlayer == null || currentEpisode == null) return;
        seekEpisode(Math.max(0L, positionMs), false);
    }

    @Override
    public void onExternalSeekBy(long deltaMs) {
        if (destroyed || !episodeMode || exoPlayer == null || currentEpisode == null) return;
        seekEpisode(livePositionMs() + deltaMs, false);
    }

    @Override
    public void onExternalSpeed(float requested) {
        if (destroyed) return;
        handleSetSpeed(requested);
    }

    @Override
    public void onExternalNext() {
        if (destroyed || exoPlayer == null) return;
        if (stopPending && PlaybackDecisions.cancelsPendingStop(ACTION_NEXT_STATION, false, episodeMode)) {
            clearPendingStop();
        }
        stepOrSeek(+1);
    }

    @Override
    public void onExternalPrevious() {
        if (destroyed || exoPlayer == null) return;
        if (stopPending && PlaybackDecisions.cancelsPendingStop(ACTION_PREV_STATION, false, episodeMode)) {
            clearPendingStop();
        }
        stepOrSeek(-1);
    }

    /** Canlı: önceki/sonraki istasyon (T4); bölüm: ⟳10/⟲10. */
    private void stepOrSeek(int dir) {
        if (episodeMode) {
            onExternalSeekBy(dir * AppForwardingPlayer.SEEK_INCREMENT_MS);
        } else {
            stepStation(dir);
        }
    }

    /**
     * T4: kayıtlı bölge filtresine göre döngüsel sıra; art arda basışlar {@link #STATION_STEP_DEBOUNCE_MS}
     * içinde birleştirilir (yalnız son hedef çalınır). Bekleme sırasında bildirim başlığı yeni istasyonu gösterir.
     */
    private void stepStation(int dir) {
        List<Station> list = StationRepository.byFilter(prefs.getStationRegion());
        if (list.isEmpty()) list = StationRepository.getStations();
        String from = pendingStepStation != null ? pendingStepStation.getUrl() : currentStationUrl;
        Station target = dir > 0 ? StationCycle.next(list, from) : StationCycle.previous(list, from);
        if (target == null) return;
        pendingStepStation = target;
        handler.removeCallbacks(stationStepRunnable);
        handler.postDelayed(stationStepRunnable, STATION_STEP_DEBOUNCE_MS);
        updateNotification(true);
    }

    private void playPendingStepStation() {
        Station s = pendingStepStation;
        pendingStepStation = null;
        if (destroyed || s == null || exoPlayer == null || episodeMode) return;
        // T7: ön plandan çıkmış oturumda BT ⏭ çalmaya başlatır; önce ön plana (başarısızsa çalınmaz).
        if (!startForegroundForSession()) {
            updateNotification(true);
            return;
        }
        handlePlayStation(s.getUrl(), s.getName());
    }

    /** rt.SLEEP: kapalı → 15 → 30 → 45 → 60 → kapalı (A4-51). */
    private void cycleSleepTimer() {
        if (destroyed || !hasLiveSession() || STATE_IDLE.equals(playerState)) return;
        int next = 0;
        for (int m : SLEEP_CYCLE_MINUTES) {
            if (m > sleepMinutesSet) {
                next = m;
                break;
            }
        }
        if (sleepEndElapsed <= 0) next = SLEEP_CYCLE_MINUTES[0];
        if (next == 0) {
            cancelSleepTimer();
        } else {
            scheduleSleepTimer(next * 60_000L);
            sleepMinutesSet = next;
        }
        updateNotification(true);
        broadcastState();
    }

    /** rt.SPEED: 0,75 → 0,9 → 1 → 1,25 → 0,75 (T13). */
    private void cycleSpeed() {
        if (destroyed || !episodeMode) return;
        float[] speeds = EpisodeProgressMath.SPEEDS;
        float current = EpisodeProgressMath.normalizeSpeed(speed);
        int idx = 0;
        for (int i = 0; i < speeds.length; i++) {
            if (Math.abs(speeds[i] - current) < 0.001f) {
                idx = i;
                break;
            }
        }
        handleSetSpeed(speeds[(idx + 1) % speeds.length]);
    }

    // ------------------------------------------------------------------ komutlar

    private void handlePlayStation(@Nullable String url, @Nullable String name) {
        checkDayChange();
        if (url == null || url.isEmpty() || name == null || name.isEmpty()) {
            // T9: eksik istek. Aktif oturum yoksa tamamen kapan, varsa yok say.
            Log.w(TAG, "PLAY_STATION: station_url veya station_name eksik, istek yok sayıldı");
            if (STATE_IDLE.equals(playerState)) {
                handleStop(true);
            } else {
                broadcastState();
                updateNotification(true);
            }
            return;
        }
        ensurePlayer();
        restoreVolume();
        cancelRetry(); // T8: kullanıcı eylemi
        handler.removeCallbacks(stationStepRunnable);
        pendingStepStation = null;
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
        cancelRetry(); // T8: kullanıcı eylemi (duraklat ⇒ denemeler iptal, paused)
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
            prefs.setLastMedia(PreferenceHelper.MEDIA_LIVE, null, null); // C6: canlı oturum başı (apply)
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

    /**
     * Oturumu tamamen kapatır. {@code viaForegroundStart}: istek startForegroundService ile gelmiş olabilir
     * (bildirim eylemi); ön planda değilsek 5 sn kuralı için önce startForeground. Servis içi çağrılar, kaydırılan
     * bildirim ve uyku alarmı false geçer (arka plandan ön plana geçilmez).
     */
    private void handleStop(boolean viaForegroundStart) {
        if (!isForeground && viaForegroundStart) {
            // Bildirim aksiyonundan getForegroundService ile gelmiş olabilir; zaman aşımı crash'ini önle.
            startForegroundCompat();
        }
        clearPendingStop(); // Faz B2 S20: bekleyen ertelenmiş STOP (varsa) bu kapanışla tamamlanır
        cancelRetry();
        cancelSleepTimer();
        accountPlayTime();
        pendingSeekMs = -1L; // K8c
        if (episodeMode) {
            captureEpisodePosition();
            saveEpisodeProgress();
        }
        releaseSession(); // R3: önce session, sonra player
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

    /**
     * Faz B2 S20: ertelenmiş STOP. Oturumu duraklatır (uyku zamanlayıcı, kapsam ve konum korunur), {@code stop_pending}
     * yayınlar, {@code graceMs} sonunda {@link #handleStop} ("Devam et" bildirimi yok). Zaten bekliyorsa yalnız süre
     * yenilenir; ilk STOP öncesi oynatma niyeti korunur.
     */
    private void handleDeferredStop(long graceMs) {
        handler.removeCallbacks(pendingStopRunnable);
        if (!stopPending) {
            playingBeforeStop = isPlayingIntent();
            stopPending = true;
        }
        handler.removeCallbacks(stationStepRunnable); // bekleyen istasyon adımı çalmayı yeniden başlatmasın
        pendingStepStation = null;
        if (isPlayingIntent()) {
            cancelRetry();
            if (exoPlayer != null) {
                isSwitchingSource = false;
                exoPlayer.setPlayWhenReady(false); // pausedAtElapsed / bölüm konumu listener'da
            }
            deriveState();
        }
        handler.postDelayed(pendingStopRunnable, graceMs);
        broadcastState();
        updateNotification(true);
    }

    /** Faz B2 S20: Geri al. Bekleyen STOP yoksa REQUEST_STATE gibi. */
    private void handleUndoStop(int startId) {
        if (!stopPending) {
            handleRequestState(startId);
            return;
        }
        boolean resume = playingBeforeStop;
        clearPendingStop();
        if (resume && exoPlayer != null) {
            checkDayChange();
            toggle(); // radyo: decideToggle RESUME (STALE_PAUSE_MS içinde); bölüm: decideEpisodeToggle RESUME
        } else {
            broadcastState();
            updateNotification(true);
        }
    }

    /** Bekleyen ertelenmiş STOP'u iptal eder (yayın yapmaz; çağıran komut zaten yayınlar). */
    private void clearPendingStop() {
        handler.removeCallbacks(pendingStopRunnable);
        stopPending = false;
        playingBeforeStop = false;
    }

    private void onPendingStopExpired() {
        if (destroyed || !stopPending) return;
        Log.d(TAG, "Ertelenmiş STOP süresi doldu; oturum kapatılıyor");
        handleStop(false); // clearPendingStop dahil; Devam et bildirimi bırakılmaz
    }

    private void handleRequestState(int startId) {
        checkDayChange();
        if (hasLiveSession()) {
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
        if (!hasLiveSession() || STATE_IDLE.equals(playerState)) {
            // Aktif oturum yok: yok say, REQUEST_STATE gibi davran (startForeground yok).
            handleRequestState(startId);
            return;
        }
        if (minutes <= 0) {
            cancelSleepTimer();
        } else {
            int clamped = Math.max(SLEEP_MIN_MINUTES, Math.min(SLEEP_MAX_MINUTES, minutes));
            scheduleSleepTimer(clamped * 60_000L);
            sleepMinutesSet = clamped;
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
        scheduleSleepAlarm(sleepEndElapsed);
    }

    private void cancelSleepTimer() {
        sleepHandler.removeCallbacksAndMessages(null);
        cancelSleepAlarm();
        sleepEndElapsed = 0L;
        sleepMinutesSet = 0;
        restoreVolume();
    }

    /** Uyku zamanlayıcının bitişi (Handler ya da T9 yedek alarmı); idempotent: zamanlayıcı yoksa no-op. */
    private void onSleepTimerEnd(String source) {
        if (destroyed || sleepEndElapsed <= 0) return;
        // D2 ölçümü: bitiş anına göre gecikme (cihazda logcat ile bakılır).
        Log.d(TAG, "Uyku zamanlayıcı bitti (" + source + "), gecikme "
                + (SystemClock.elapsedRealtime() - sleepEndElapsed) + " ms");
        cancelSleepTimer();
        handleStop(false);
    }

    /**
     * T9 (D2): derin uykuda Handler gecikebilir (özellikle duraklatılmışken wake lock yok). Yedek olarak
     * bitiş anına setAndAllowWhileIdle alarmı; SCHEDULE_EXACT_ALARM gerektirmez. Cihazda pencere ~11 dk ölçüldü
     * (V5-53): yedek en çok ~10–15 dk gecikebilir. Çalarken ExoPlayer wake lock'u sayesinde Handler kesin (2 ms).
     */
    private void scheduleSleepAlarm(long triggerElapsed) {
        AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
        if (am == null) return;
        try {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, sleepAlarmIntent());
        } catch (RuntimeException e) {
            Log.w(TAG, "Uyku alarmı kurulamadı", e);
        }
    }

    private void cancelSleepAlarm() {
        AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
        if (am != null) am.cancel(sleepAlarmIntent());
    }

    private PendingIntent sleepAlarmIntent() {
        Intent i = new Intent(this, RadioService.class).setAction(ACTION_SLEEP_EXPIRE);
        return PendingIntent.getService(this, REQUEST_CODE_SLEEP_EXPIRE, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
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
            if (tryScheduleRetry(ERROR_SOURCE)) {
                // T8: sunucu yayını kapattı; bekleme boyunca player IDLE (ENDED kalırsa yine error çözülür).
                exoPlayer.stop();
                isPlayerReady = false;
                next = PlaybackDecisions.resolveState(hasMedia, false, isSwitchingSource,
                        exoPlayer.getPlayWhenReady(), exoPlayer.getPlaybackSuppressionReason(),
                        exoPlayer.getPlaybackState(), false, episodeMode);
                postSessionStateRefresh();
            } else {
                inError = true;
                errorCode = ERROR_SOURCE;
                errorMessage = "STATE_ENDED";
            }
        }
        setState(next);
    }

    private void setState(String next) {
        if (isSleepTimerExpired() && !destroyed) {
            // D2: listener içinden player'ı serbest bırakmamak için bir sonraki döngüde durdur.
            handler.post(() -> {
                if (!destroyed && isSleepTimerExpired()) onSleepTimerEnd("state");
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
        scheduleForegroundDetach(next);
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
        String code = classifyError(error.errorCode);
        if (tryScheduleRetry(code)) {
            // T8: playWhenReady açık kalır, player IDLE ⇒ durum "connecting" (sayaç ilerlemez, is_playing=true).
            inError = false;
            errorCode = null;
            errorMessage = null;
            isPlayerReady = false;
            deriveState();
            broadcastState();
            updateNotification(true);
            postSessionStateRefresh();
            return;
        }
        inError = true;
        errorCode = code;
        errorMessage = error.getErrorCodeName();
        if (exoPlayer != null) exoPlayer.setPlayWhenReady(false);
        deriveState();
        updateNotification(true);
    }

    // ------------------------------------------------------------------ T8: otomatik yeniden bağlanma

    /**
     * Ağ/kaynak hatasında, kullanıcı çalmak istiyorken (playWhenReady) bir sonraki denemeyi planlar.
     * false ⇒ yeniden deneme yok (uygun değil ya da denemeler bitti): mevcut hata yolu uygulanır.
     */
    private boolean tryScheduleRetry(@Nullable String code) {
        if (exoPlayer == null || !exoPlayer.getPlayWhenReady() || !ReconnectPolicy.isRetryable(code)) {
            if (retrying) stopRetrying();
            return false;
        }
        if (episodeMode && (currentEpisode == null || currentEpisodeUri == null)) return false;
        if (!retrying) {
            retrying = true;
            registerNetworkCallback();
        }
        if (!isNetworkAvailable()) reconnectPolicy.onNetworkLost();
        long delay = reconnectPolicy.nextDelayMs();
        if (delay == ReconnectPolicy.DONE) {
            Log.d(TAG, "Yeniden bağlanma: denemeler bitti");
            stopRetrying();
            return false;
        }
        scheduleRetry(delay);
        return true;
    }

    /** delay ≥ 0 ⇒ o kadar sonra dene; {@link ReconnectPolicy#WAITING_NETWORK} ⇒ ağ gelince. */
    private void scheduleRetry(long delay) {
        handler.removeCallbacks(retryRunnable);
        if (delay >= 0) {
            retryDueElapsed = SystemClock.elapsedRealtime() + delay;
            handler.postDelayed(retryRunnable, delay);
            Log.d(TAG, "Yeniden bağlanma " + reconnectPolicy.attempt() + "/" + reconnectPolicy.maxAttempts()
                    + ", " + delay + " ms sonra");
        } else {
            retryDueElapsed = 0L;
            Log.d(TAG, "Yeniden bağlanma: ağ bekleniyor");
        }
    }

    private void runRetry() {
        if (destroyed || !retrying || exoPlayer == null) return;
        reconnectPolicy.onRetryStarted();
        retryDueElapsed = 0L;
        if (episodeMode) {
            if (currentEpisode == null) {
                stopRetrying();
                return;
            }
            prepareEpisodeAt(episodePosMs);
        } else {
            startPlayback(true);
        }
    }

    /** READY: dizi başarıyla bitti. */
    private void finishRetry() {
        Log.d(TAG, "Yeniden bağlanma başarılı");
        stopRetrying();
        postSessionStateRefresh();
    }

    /** Kullanıcı eylemi (TOGGLE, PLAY_*, STOP, seek, uyku bitişi): bekleyen deneme iptal, sayaç sıfır. */
    private void cancelRetry() {
        if (!retrying) return;
        stopRetrying();
        postSessionStateRefresh();
    }

    private void stopRetrying() {
        retrying = false;
        retryDueElapsed = 0L;
        handler.removeCallbacks(retryRunnable);
        reconnectPolicy.reset();
        unregisterNetworkCallback();
    }

    /** Session'ın gördüğü durum/hata tazelensin (AppForwardingPlayer retry sırasında BUFFERING bildirir). */
    private void postSessionStateRefresh() {
        handler.post(() -> {
            if (!destroyed && sessionPlayer != null) sessionPlayer.invalidatePlaybackState();
        });
    }

    private boolean isNetworkAvailable() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm == null) return true;
        try {
            Network network = cm.getActiveNetwork();
            if (network == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (RuntimeException e) {
            return true; // emin değilsek deneme harcansın (sonsuz bekleme olmasın)
        }
    }

    /** Yalnız yeniden bağlanma dizisi boyunca kayıtlı (A5-59). Geri çağrılar ana thread'e taşınır. */
    private void registerNetworkCallback() {
        if (networkCallback != null) return;
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm == null) return;
        ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull Network network) {
                handler.post(() -> onNetworkAvailable());
            }

            @Override
            public void onLost(@NonNull Network network) {
                handler.post(() -> onNetworkLost());
            }
        };
        try {
            cm.registerDefaultNetworkCallback(cb);
            networkCallback = cb;
        } catch (RuntimeException e) {
            Log.w(TAG, "Ağ geri çağrısı kaydedilemedi", e);
        }
    }

    private void unregisterNetworkCallback() {
        ConnectivityManager.NetworkCallback cb = networkCallback;
        networkCallback = null;
        if (cb == null) return;
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm == null) return;
        try {
            cm.unregisterNetworkCallback(cb);
        } catch (RuntimeException e) {
            Log.w(TAG, "Ağ geri çağrısı kaldırılamadı", e);
        }
    }

    private void onNetworkAvailable() {
        if (destroyed || !retrying) return;
        if (reconnectPolicy.onNetworkAvailable()) {
            scheduleRetry(reconnectPolicy.nextDelayMs()); // 0: hemen dene
            broadcastState();
            updateNotification(true);
        }
    }

    private void onNetworkLost() {
        if (destroyed || !retrying) return;
        // Ağ başka bir ağa geçerken de onLost gelebilir; o durumda hemen ardından onAvailable gelir.
        if (reconnectPolicy.onNetworkLost()) {
            handler.removeCallbacks(retryRunnable); // bekleyen deneme iade edildi
            retryDueElapsed = 0L;
        }
        broadcastState();
        updateNotification(true);
    }

    private int retryAttemptForBroadcast() {
        return retrying ? reconnectPolicy.attempt() : 0;
    }

    private long retryInMs() {
        if (!retrying || retryDueElapsed <= 0) return 0L;
        return Math.max(0L, retryDueElapsed - SystemClock.elapsedRealtime());
    }

    private boolean waitingNetwork() {
        return retrying && reconnectPolicy.isWaitingNetwork();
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
            onSleepTimerEnd("tick"); // D2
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
            if (!hasLiveSession()) {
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
        // Tur 5 T8 (her yayında)
        i.putExtra(EXTRA_RETRY_ATTEMPT, retryAttemptForBroadcast());
        i.putExtra(EXTRA_RETRY_MAX, reconnectPolicy.maxAttempts());
        i.putExtra(EXTRA_RETRY_IN_MS, retryInMs());
        i.putExtra(EXTRA_WAITING_NETWORK, waitingNetwork());
        i.putExtra(EXTRA_STOP_PENDING, stopPending); // Faz B2 S20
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
        return startForegroundInternal(true);
    }

    /**
     * A5-55: session yolu (kilit ekranı, BT ▶) — ön planda değilse ön plana geçer. Başarısız olursa
     * (Android 12+ arka plan yasağı) servisi DURDURMAZ: log, durum korunur, çağıran çalmaya geçmez.
     */
    private boolean startForegroundForSession() {
        if (isForeground) return true;
        return startForegroundInternal(false);
    }

    private boolean startForegroundInternal(boolean stopOnFailure) {
        Notification notification = buildPlaybackNotification();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID_PLAYBACK, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID_PLAYBACK, notification);
            }
            isForeground = true;
            lastNotificationKey = null;
            // T7: ön plana etkin olmayan bir durumda dönüldüyse (ör. duraklatılmışken ⟲10) süre yeniden başlar.
            if (!isPlayingIntent()) scheduleForegroundDetach(playerState);
            return true;
        } catch (RuntimeException e) {
            // API 31+: arka plandan foreground başlatma yasağı (ForegroundServiceStartNotAllowedException).
            Log.e(TAG, "startForeground başarısız", e);
            if (stopOnFailure) stopSelf();
            return false;
        }
    }

    private void stopForegroundCompat() {
        handler.removeCallbacks(detachRunnable);
        stopForeground(STOP_FOREGROUND_REMOVE); // minSdk 24
        // Ön plana bağlı olmayan (ör. "Devam et") bildirim de kalmasın.
        if (notificationManager != null) notificationManager.cancel(NOTIFICATION_ID_PLAYBACK);
        isForeground = false;
        lastNotificationKey = null;
    }

    /** T7: PAUSED/ERROR/COMPLETED'e geçişte 10 dk'lık sayaç kurulur, diğer durumlarda iptal edilir. */
    private void scheduleForegroundDetach(String state) {
        handler.removeCallbacks(detachRunnable);
        if (isForeground && (STATE_PAUSED.equals(state) || STATE_ERROR.equals(state)
                || STATE_COMPLETED.equals(state))) {
            handler.postDelayed(detachRunnable, FOREGROUND_DETACH_DELAY_MS);
        }
    }

    /**
     * T7, Tur 5-b R2 (V5-51): uzun süre etkin olmayan oturumda kontrollü kapanış. Ön plan dışı başlatılmış servis
     * Android 8+'da ~1 dk içinde sistemce durdurulduğu için oturum açık bırakılmaz: konum/süre kaydedilir, session ve
     * player bırakılır (handleStop), MediaStyle OLMAYAN kaydırılabilir "Devam et" bildirimi bırakılır (▶: canlıda son
     * istasyon, bölümde PLAY_EPISODE kaldığı yerden), servis kapanır.
     */
    private void detachFromForeground() {
        if (destroyed || !isForeground || isPlayingIntent() || STATE_IDLE.equals(playerState)) return;
        Log.d(TAG, "Oturum kapatılıyor (" + playerState + ", " + FOREGROUND_DETACH_DELAY_MS / 60_000L
                + " dk etkin değil); Devam et bildirimi bırakılıyor");
        if (stopPending) { // Faz B2 S20: kullanıcı kapattı; Devam et bildirimi bırakılmaz
            handleStop(false);
            return;
        }
        Notification resume = buildResumeNotification(); // durum alanları temizlenmeden önce
        handleStop(false); // kayıt + session/player + idle yayını + stopForeground + stopSelf
        postResumeNotification(resume);
    }

    /** R2: düz (MediaStyle değil), kaydırılabilir, sessiz "Devam et" bildirimi; servis çalışmadan da anlamlı. */
    private Notification buildResumeNotification() {
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, NotificationChannels.PLAYBACK)
                .setSmallIcon(smallIconForMode())
                .setContentTitle(notificationTitle())
                .setContentText(getString(R.string.svc_resume_text))
                .setSubText(currentDayKey != null ? todayProgressText() : null)
                .setLargeIcon(notificationLargeIcon())
                .setContentIntent(resumeContentIntent())
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setOngoing(false)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .addAction(android.R.drawable.ic_media_play, getString(R.string.notif_action_play), playIntent())
                // Kapat: yeni servis örneği STOP (dismissed) ile bildirimi kaldırıp kapanır; ön plana geçmez.
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.notif_action_stop),
                        dismissIntent());
        return b.build();
    }

    private void postResumeNotification(Notification n) {
        if (notificationManager == null) return;
        try {
            notificationManager.notify(NOTIFICATION_ID_PLAYBACK, n);
        } catch (RuntimeException e) {
            Log.w(TAG, "Devam et bildirimi gösterilemedi", e);
        }
    }

    /** R4 (V5-56): küçük ikon kartta kapağın üstünde görünür; bölümde radyo dalgası yerine kulaklık. */
    private int smallIconForMode() {
        return episodeMode ? R.drawable.ic_stat_podcast : R.drawable.ic_stat_radio;
    }

    private String currentNotificationText() {
        if (retrying && isPlayingIntent()) {
            // T8 (A4-59)
            if (waitingNetwork()) return getString(R.string.svc_waiting_network);
            return getString(R.string.svc_retrying, Math.max(1, reconnectPolicy.attempt()),
                    reconnectPolicy.maxAttempts());
        }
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
                // §2.2: çalan parça/program; yoksa durum. Günlük hedef alt metinde (T5).
                if (!nowPlaying.isEmpty()) return getString(R.string.svc_now_playing, nowPlaying);
                return getString(R.string.state_playing);
            }
        }
    }

    /**
     * T5: "Bugün X / Y · Hedefe Z kaldı" (tuttuysa "· Hedef tamam"), uyku varsa "· Uyku: N dk", bölümde bekleyen
     * kredi varsa "· Bitince +…". Dakika çözünürlüğünde değişir (bildirim de dakikada bir güncellenir).
     */
    @Nullable
    private String currentNotificationSubText() {
        StringBuilder sb = new StringBuilder();
        if (currentDayKey != null) {
            long goal = prefs.getGoalFor(currentDayKey);
            sb.append(todayProgressText()).append(" · ");
            if (todayFlagReached || timePlayedToday >= goal) {
                sb.append(getString(R.string.svc_goal_done));
            } else {
                // Kalan süreyi dakikaya yukarı yuvarla (30 sn kala "0 dk" görünmesin).
                sb.append(getString(R.string.svc_goal_left,
                        TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(goal - timePlayedToday))));
            }
        }
        long remaining = sleepRemainingMs();
        if (remaining > 0) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(getString(R.string.notif_sleep_sub,
                    TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(remaining))));
        }
        // Q1: bölüm sonunda (kapsam yetersiz olsa da) "Bitince +…" gösterilmez. Q2: ortak biçim formatShort.
        long credit = STATE_COMPLETED.equals(playerState) ? 0L : pendingCreditMs();
        if (credit > 0) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(getString(R.string.notif_episode_pending, TimeFormatter.formatShort(credit)));
        }
        return sb.length() > 0 ? sb.toString() : null;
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
            default:
                // A4-54: "Dizi adı · hız" (konum/süre medya kartının çubuğunda; metin saniyede bir değişmez).
                return sessionSubtitle();
        }
    }

    @Nullable private PendingIntent mainContentIntent;
    @Nullable private PendingIntent episodeContentIntent;
    @Nullable private String episodeContentIntentKey;

    /**
     * Bildirim / session activity dokunuşu. Faz B2 S17 (A5-108): bölüm modunda da MainActivity + OPEN_PLAYER +
     * bölüm kimlikleri (rc 4; sayfa podcast görünümüyle açılır), canlı modda Main + OPEN_PLAYER (rc 12).
     */
    private PendingIntent contentIntentForMode() {
        String showId = currentShowId;
        String episodeId = currentEpisode != null ? currentEpisode.id : requestedEpisodeId;
        if (episodeMode && showId != null && episodeId != null) {
            String key = showId + '|' + episodeId;
            if (episodeContentIntent == null || !key.equals(episodeContentIntentKey)) {
                episodeContentIntent = PendingIntent.getActivity(this, REQUEST_CODE_OPEN_PLAYER,
                        openEpisodeIntent(showId, episodeId, false),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                episodeContentIntentKey = key;
            }
            return episodeContentIntent;
        }
        if (mainContentIntent == null) {
            // Faz B1 S10: radyoda bildirim/kilit ekranı/kart dokunuşu ana ekranı oynatıcı sayfası açık getirir.
            Intent openApp = new Intent(this, MainActivity.class)
                    .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true);
            mainContentIntent = PendingIntent.getActivity(this, REQUEST_CODE_OPEN_MAIN_PLAYER, openApp,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        }
        return mainContentIntent;
    }

    /**
     * Faz B1 S10 (V5-61): "Devam et" bildiriminin içerik dokunuşu; çalma bildiriminin PendingIntent'inden AYRI
     * (yoksa duraklatılmış çalma bildirimine dokunmak da çalmayı başlatırdı). Canlı: Main + AUTO_PLAY (son istasyon)
     * + OPEN_PLAYER. Bölüm (Faz B2 S17): Main + OPEN_PLAYER + kimlikler + {@code open_autoplay} (rc 14; sayfa
     * PLAY_EPISODE ile kaldığı yerden sürdürür). {@code ReminderScheduler.EXTRA_AUTO_PLAY} bölümde KULLANILMAZ
     * (son istasyonu çalardı).
     */
    private PendingIntent resumeContentIntent() {
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        String showId = currentShowId;
        String episodeId = currentEpisode != null ? currentEpisode.id : requestedEpisodeId;
        if (episodeMode && showId != null && episodeId != null) {
            return PendingIntent.getActivity(this, REQUEST_CODE_RESUME_EPISODE,
                    openEpisodeIntent(showId, episodeId, true), flags);
        }
        Intent openApp = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(ReminderScheduler.EXTRA_AUTO_PLAY, true)
                .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true);
        return PendingIntent.getActivity(this, REQUEST_CODE_RESUME_MAIN, openApp, flags);
    }

    /** Faz B2 S17: Main + OPEN_PLAYER + bölüm kimlikleri (+ isteğe bağlı autoplay). */
    private Intent openEpisodeIntent(@NonNull String showId, @NonNull String episodeId, boolean autoplay) {
        Intent i = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
                .putExtra(OPEN_SHOW_ID, showId)
                .putExtra(OPEN_EPISODE_ID, episodeId);
        if (autoplay) i.putExtra(OPEN_AUTOPLAY, true);
        return i;
    }

    private String notificationTitle() {
        if (!episodeMode) {
            // T4: önceki/sonraki bekleme süresinde (600 ms) yeni istasyonun adı hemen görünür.
            return pendingStepStation != null ? pendingStepStation.getName() : currentStationName;
        }
        if (currentEpisode != null) return currentEpisode.title;
        PodcastShow show = PodcastCatalog.find(currentShowId);
        return show != null ? show.title : currentStationName;
    }

    /**
     * T6 eylem sırası (genişletilmiş görünüm): canlı [⏮ önceki istasyon, ⏯, ⏭ sonraki istasyon, ✕ Kapat];
     * bölüm [⟲10, ⏯, ⟳10, ✕ Kapat]. Kompakt görünüm (Android 7–12, MIUI daraltılmış): ⏯, ⏭/⟳10, ✕.
     */
    @OptIn(markerClass = UnstableApi.class)
    private Notification buildPlaybackNotification() {
        if (playbackBuilder == null) {
            playbackBuilder = new NotificationCompat.Builder(this, NotificationChannels.PLAYBACK)
                    .setOnlyAlertOnce(true)
                    .setShowWhen(false)
                    .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                    // T6/T7: kaydırılabilir olduğunda (ön plandan çıkınca) kaydırma = Kapat.
                    .setDeleteIntent(dismissIntent());
        }
        boolean playing = isPlayingIntent();
        playbackBuilder.setContentIntent(contentIntentForMode());
        playbackBuilder.setOngoing(true);
        // T12: uygulamaya özgü tek renkli ikon (R4: bölümde kulaklık); duruma göre değişmez.
        playbackBuilder.setSmallIcon(smallIconForMode());
        playbackBuilder.clearActions();
        if (episodeMode) {
            playbackBuilder.addAction(android.R.drawable.ic_media_rew, getString(R.string.notif_action_replay10),
                    seekIntent(-REPLAY_MS, REQUEST_CODE_REPLAY));
        } else {
            playbackBuilder.addAction(android.R.drawable.ic_media_previous,
                    getString(R.string.svc_action_prev_station),
                    serviceIntent(ACTION_PREV_STATION, REQUEST_CODE_PREV_STATION));
        }
        playbackBuilder.addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                getString(playing ? R.string.notif_action_pause : R.string.notif_action_play),
                playing ? serviceIntent(ACTION_TOGGLE, REQUEST_CODE_TOGGLE) : playIntent());
        if (episodeMode) {
            playbackBuilder.addAction(android.R.drawable.ic_media_ff, getString(R.string.svc_action_forward10),
                    seekIntent(REPLAY_MS, REQUEST_CODE_FORWARD));
        } else {
            playbackBuilder.addAction(android.R.drawable.ic_media_next,
                    getString(R.string.svc_action_next_station),
                    serviceIntent(ACTION_NEXT_STATION, REQUEST_CODE_NEXT_STATION));
        }
        playbackBuilder.addAction(android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.notif_action_stop),
                serviceIntent(ACTION_STOP, REQUEST_CODE_STOP));
        playbackBuilder
                .setContentTitle(notificationTitle())
                .setContentText(currentNotificationText())
                .setSubText(currentNotificationSubText())
                .setLargeIcon(notificationLargeIcon());
        if (mediaSession != null) {
            // T6: session'a bağlı medya bildirimi (Android 13+ medya kartı eylemleri session'dan gelir).
            playbackBuilder.setStyle(new MediaStyleNotificationHelper.MediaStyle(mediaSession)
                    .setShowActionsInCompactView(1, 2, 3));
        } else {
            playbackBuilder.setStyle(null); // session henüz yok (ilk startForeground) ya da kapandı
        }
        return playbackBuilder.build();
    }

    /**
     * ▶ eylemi. T7 / R9: bölüm modunda PLAY_EPISODE (süreç ölse de aynı bölüm kaldığı yerden; tamamlanmışsa
     * baştan), canlıda TOGGLE (yeni süreçte son istasyon).
     */
    private PendingIntent playIntent() {
        String episodeId = currentEpisode != null ? currentEpisode.id : requestedEpisodeId;
        if (episodeMode && currentShowId != null && episodeId != null) {
            Intent intent = new Intent(this, RadioService.class).setAction(ACTION_PLAY_EPISODE)
                    .putExtra(EXTRA_SHOW_ID, currentShowId)
                    .putExtra(EXTRA_EPISODE_ID, episodeId);
            return foregroundServicePendingIntent(intent, REQUEST_CODE_PLAY_EPISODE);
        }
        return serviceIntent(ACTION_TOGGLE, REQUEST_CODE_TOGGLE);
    }

    /** ⟲10/⟳10 (SEEK her zaman önce ön plana geçer; ön plandan çıkılmışken de çalışsın diye getForegroundService). */
    private PendingIntent seekIntent(long deltaMs, int requestCode) {
        Intent intent = new Intent(this, RadioService.class).setAction(ACTION_SEEK)
                .putExtra(EXTRA_SEEK_DELTA_MS, deltaMs);
        return foregroundServicePendingIntent(intent, requestCode);
    }

    /** T6: bildirim kaydırılınca (yalnız ön planda değilken mümkün) STOP; getService, ön plana geçilmez. */
    private PendingIntent dismissIntent() {
        Intent intent = new Intent(this, RadioService.class).setAction(ACTION_STOP)
                .putExtra(EXTRA_DISMISSED, true);
        return PendingIntent.getService(this, REQUEST_CODE_DISMISS, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private PendingIntent serviceIntent(String action, int requestCode) {
        return foregroundServicePendingIntent(new Intent(this, RadioService.class).setAction(action), requestCode);
    }

    private PendingIntent foregroundServicePendingIntent(Intent intent, int requestCode) {
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return PendingIntent.getForegroundService(this, requestCode, intent, flags);
        }
        return PendingIntent.getService(this, requestCode, intent, flags);
    }

    /**
     * Yalnız metin veya durum değiştiğinde notify eder (force ile koşulsuz); yalnız ön plandayken.
     * Session metadata/düğmeleri de buradan eşitlenir.
     */
    /**
     * Aynı döngü turundaki bildirim güncellemelerini tek {@code notify}'a birleştirir (hata-arastirma-anr.md R:
     * bir anda 2 ms içinde 3 bildirim). Zorlama isteği birikir; çalıştırma bir sonraki mesajda.
     */
    private void updateNotification(boolean force) {
        if (destroyed) return;
        notificationForcePending |= force;
        if (notificationUpdatePosted) return;
        notificationUpdatePosted = true;
        handler.post(notificationUpdateRunnable);
    }

    private void runNotificationUpdate() {
        notificationUpdatePosted = false;
        boolean force = notificationForcePending;
        notificationForcePending = false;
        updateNotificationNow(force);
    }

    private void updateNotificationNow(boolean force) {
        if (destroyed) return;
        syncSession();
        if (!hasLiveSession() || notificationManager == null) return;
        String key = playerState + '|' + episodeMode + '|' + notificationTitle() + '|' + currentNotificationText()
                + '|' + currentNotificationSubText() + '|' + (mediaSession != null);
        if (!force && key.equals(lastNotificationKey)) return;
        lastNotificationKey = key;
        try {
            notificationManager.notify(NOTIFICATION_ID_PLAYBACK, buildPlaybackNotification());
        } catch (RuntimeException e) {
            Log.w(TAG, "Oynatma bildirimi güncellenemedi", e);
        }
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
                .setSmallIcon(R.drawable.ic_stat_goal)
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
                handleStop(true);
            } else {
                broadcastState();
                updateNotification(true);
            }
            return;
        }
        ensurePlayer();
        restoreVolume();
        if (episodeMode && currentEpisode != null && currentEpisode.id.equals(episodeId)) {
            // T8: aynı bölümde yeniden bağlanma sürüyorsa (connecting) dokunulmaz; atlama isteği yeni hazırlık başlatır.
            if (seekToMs >= 0) {
                cancelRetry();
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
        cancelRetry(); // T8: başka kaynağa geçiş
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
        prefs.setLastMedia(PreferenceHelper.MEDIA_EPISODE, showId, episodeId); // C6 (apply: bloklamaz)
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
        EpisodeProgressMath.Coverage savedCov = EpisodeProgressMath.Coverage.fromArray(savedCoverage);
        switch (EpisodeProgressMath.resumeAction(savedSession, savedPos, savedCov.coveredMs(), knownDur)) {
            case CONTINUE_SESSION:
                // Kapanıp açılan uygulamada aynı oturum sürer (§2).
            case KEEP_COVERAGE_FROM_START:
                // C8: son 30 sn'de kapanan bölüm başa alınır ama kapsam ve oturum başı korunur.
                restoreSession(savedSession, savedCov);
                break;
            case EVALUATE_THEN_NEW_SESSION:
                // C8: koşul kapanmadan önce sağlanmış ama değerlendirilmemiş: kredi hakkı (aynı bölüm@oturum
                // kimliği, günde 2 sınırı) önce kullanılır, sonra baştan yeni oturum.
                restoreSession(savedSession, savedCov);
                episodePosMs = savedPos;
                evaluateCompletion(false, knownDur, savedDur);
                if (sessionEvaluated) newSession();
                break;
            case NEW_SESSION:
            default:
                newSession();
                break;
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
                // V7-23: değerlendirilmemiş (kredisiz) tamamlanmada dinlenen kapsam korunur.
                if (EpisodeProgressMath.replayStartsNewSession(sessionEvaluated)) newSession();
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
        // T8: "atla + çal" yeni hazırlık başlatır (deneme dizisi biter); yalnız atlama sürmekte olan denemeye
        // dokunmaz (deneme yeni konumdan hazırlar).
        if (intent.getBooleanExtra(EXTRA_PLAY, false)) cancelRetry();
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
            handleStop(true); // idle yayını + stopForeground + stopSelf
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
        long requested = target;
        target = EpisodeProgressMath.clampSeekTarget(target, dur); // V7-21: son karenin dibine atlanmaz
        Log.d(TAG, "Bölüm SEEK: istenen " + requested + " ms, uygulanan " + target + " ms, süre " + dur
                + " ms, play=" + play + ", durum " + playerState);
        // P1: sayılmış oturumdan sonra "tekrar dinle" (SEEK_TO_MS=0 vb.) yeni oturum başlatır.
        // V7-23 (K7'nin yerine): tamamlanmış ama değerlendirilmemiş (kredisiz) oturumda atlama/dokunma aynı oturumu
        // ve kapsamı sürdürür; sona yanlışlıkla atlayan kullanıcı dinlediği kısmı kaybetmez.
        if (EpisodeProgressMath.replayStartsNewSession(sessionEvaluated)) newSession();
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

    /** Kayıtlı, henüz değerlendirilmemiş oturumu geri yükler (§2, C8). */
    private void restoreSession(long savedSessionStart, EpisodeProgressMath.Coverage savedCoverage) {
        sessionStart = savedSessionStart;
        coverage = savedCoverage;
        tracker = new EpisodeProgressMath.Tracker(coverage);
        sessionEvaluated = false;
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
        evaluateCompletion(ended, durationMs(), playerDurationMs());
    }

    /** {@code dur}: değerlendirme süresi; {@code playerDur}: kredi için player süresi (bilinmiyorsa 0 ⇒ feed). */
    private void evaluateCompletion(boolean ended, final long dur, long playerDur) {
        if (sessionEvaluated || currentEpisode == null) return;
        if (!EpisodeProgressMath.isComplete(coverage.coveredMs(), dur, episodePosMs, ended)) return;
        sessionEvaluated = true;
        checkDayChange();
        final long credit = EpisodeProgressMath.creditFor(playerDur, currentEpisode.durationMs);
        final String day = currentDayKey;
        final long goal = prefs.getGoalFor(day);
        final String guid = currentEpisode.id;
        final String completionId = guid + "@" + sessionStart;
        final long pos = episodePosMs;
        final String wordsShowId = currentEpisode.showId;
        final String wordsTitle = currentEpisode.title;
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
                // Tur 6: bölüm bitince kelimeleri çıkar (bölüm başına bir kez; özellik kapalıysa iş açılmaz).
                if (wordsShowId != null && WordStore.enqueueEpisode(app, wordsShowId, guid, wordsTitle)) {
                    WordJobRunner.kick(app);
                }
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
        // V6-03: bu oturum kredilendirildiyse (lastCreditId = bölüm@oturum) sayaç 2 olsa da engel yayınlanmaz.
        boolean sessionCredited = (currentEpisode.id + "@" + sessionStart).equals(lastCreditId);
        return EpisodeProgressMath.creditBlockedByLimit(creditsToday(), sessionCredited)
                ? CREDIT_BLOCKED_LIMIT : CREDIT_BLOCKED_NONE;
    }
}
