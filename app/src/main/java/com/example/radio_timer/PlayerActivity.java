package com.example.radio_timer;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Layout;
import android.text.Spannable;
import android.text.Spanned;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Lifecycle;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.slider.Slider;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Tur 4: bölüm oynatıcısı + transkript. Metin tam ekran ve kaydırılabilir; kontroller altta sabit.
 * Bu ekran servisle yalnız {@code RadioService} sözleşmesi (§3.1/§3.2) üzerinden konuşur.
 */
public class PlayerActivity extends AppCompatActivity {

    public static final String EXTRA_SHOW_ID = "player_show_id";
    public static final String EXTRA_EPISODE_ID = "player_episode_id";
    /** true: ekran açılınca bölüm (zaten çalmıyorsa) başlatılır. */
    public static final String EXTRA_AUTOPLAY = "player_autoplay";

    // §3.2 değerleri (servis sabitlerine kısa adlar)
    static final String CREDIT_BLOCKED_LIMIT = RadioService.CREDIT_BLOCKED_LIMIT;

    private static final long SEEK_STEP_MS = 10_000L;
    private static final long AUTOPLAY_WAIT_MS = 700L;
    private static final int TEXT_SP_MIN = 14;
    private static final int TEXT_SP_MAX = 24;
    private static final int TEXT_SP_STEP = 2;
    private static final int MAX_CREDITS_PER_DAY = 2;
    /** K11: ilerleme satırı yalnız bu süreden uzun bölümlerde. */
    private static final long PROGRESS_MIN_DURATION_MS = 10 * 60_000L;
    /** K6: programatik kaydırmanın en uzun süresi (smoothScrollTo ~250 ms); sonra bayrak kendiliğinden düşer. */
    private static final long AUTO_SCROLL_GUARD_MS = 800L;
    /** K6: düzen değişiminden (şerit, yazı boyu, metin) doğan kaydırma olayları bu süre boyunca sayılmaz. */
    private static final long LAYOUT_SCROLL_GUARD_MS = 400L;
    /** G2: ekran yüksekliği bundan azsa (yatay telefon) ipuçları gizlenir ve kontroller tek satıra iner. */
    private static final int COMPACT_HEIGHT_DP = 500;
    /** G9: devre dışı ⟲10/⟳10 görünürlüğü. */
    private static final float DISABLED_ALPHA = 0.38f;
    private static final String STATE_FOLLOWING = "player_following";
    private static final String STATE_AUTO_NOTE_EXPANDED = "player_auto_note_expanded";
    private static final float[] SPEEDS = {0.75f, 0.9f, 1f, 1.25f};
    private static final int[] SPEED_BUTTON_IDS = {R.id.speed075, R.id.speed09, R.id.speed1, R.id.speed125};

    private PreferenceHelper preferenceHelper;
    private String showId;
    private String episodeId;
    @Nullable private Episode episode;

    private TextView titleBar;
    private TextView todayText;
    private MaterialButton transcriptToggle;
    private View autoNoteIcon;
    private View tipBanner;
    private NestedScrollView transcriptScroll;
    private TextView transcriptText;
    private LinearLayout transcriptState;
    private CircularProgressIndicator transcriptProgress;
    private TextView transcriptStateText;
    private MaterialButton transcriptStateButton;
    private TextView playerStatus;
    private TextView positionText;
    private TextView durationText;
    private Slider seekSlider;
    private MaterialButton btnReplay;
    private MaterialButton btnForward;
    private MaterialButton btnPlay;
    /** Adım 1: ThemeHelper.apply'ın uyguladığı palet; onResume'da değiştiyse recreate. */
    @Nullable private String appliedPalette;
    private boolean listenersRegistered = false;
    private MaterialButtonToggleGroup speedGroup;
    private TranscriptSelectionCallback selectionCallback;

    // ===== Tur 4c §3.3: senkron metin =====
    private MaterialButton btnFollow;
    private View transcriptInfoBar;
    private View syncHint;
    private TextView syncHintText;
    private TextView autoNote;
    /** K2: otomatik metin notu açık mı (yalnız oturumda). */
    private boolean autoNoteExpanded = false;
    private TextView episodeProgressText;
    /** K11: servisten gelen kapsam (benzersiz dinlenen içerik). */
    private long coveredMs = 0L;
    @Nullable private TranscriptFormatter.Result formatted;
    /** Vurgulanan paragraf; -1 = yok. */
    private int highlightedIndex = -1;
    /** true: vurgulanan paragraf görünür alana kaydırılır. Elle kaydırınca false olur. */
    private boolean following = true;
    @Nullable private Object highlightBgSpan;
    /**
     * K8: paragrafa dokunulduğunda (bölüm bağlanırken ya da etkin değilken) vurgunun tutulacağı hedef konum;
     * servis bölümü hazırlayıp oynatmaya geçince (ya da hata / başka medya) temizlenir. -1 = yok.
     * Atlamanın kendisi servistedir (PLAY_EPISODE + seek_to_ms ya da bekleyen SEEK); UI yalnız vurguyu tutar.
     */
    private long highlightTargetMs = -1L;
    /** highlightTargetMs kurulduktan sonra bu bölüm servis tarafında etkin görüldü mü. */
    private boolean targetSeenCurrent = false;
    /** K8: "bölüm yükleniyor" Snackbar'ı bu bağlanma sırasında gösterildi mi. */
    private boolean seekPendingSnackShown = false;
    /** K6: programatik kaydırmanın hedefi (-1 = yok); bu sürerken gelen kaydırma olayları takibi bırakmaz. */
    private int autoScrollTarget = -1;
    private long ignoreScrollUntil = 0L;
    private final Runnable clearAutoScroll = () -> autoScrollTarget = -1;
    /**
     * V5-11: Activity yeniden kurulunca NestedScrollView eski konumu geri yükler; bu olay elle kaydırma
     * sayılmamalı. İlk programatik kaydırmaya (ya da en geç {@link #RESTORE_GUARD_MS}) kadar kaydırma yok sayılır.
     */
    private boolean restoreGuard = false;
    private static final long RESTORE_GUARD_MS = 5000L;
    private final Runnable clearRestoreGuard = () -> restoreGuard = false;
    /** K12: eklenen erişilebilirlik eylemlerinin kimlikleri (0 = yok). */
    private int a11yCurrentId = 0;
    private int a11yPrevId = 0;
    private int a11yNextId = 0;
    /** G2: alçak ekran (yatay telefon): tipBanner ve syncHint gizli, kontroller tek satır. */
    private boolean compactHeight = false;
    @Nullable private AccessibilityManager accessibilityManager;
    /** G5: TalkBack açılıp kapanınca ipucu metni ve dokun-atla (G4) anında güncellenir. */
    private final AccessibilityManager.TouchExplorationStateChangeListener touchExplorationListener =
            enabled -> renderSyncNotes();
    /** Dokunuş başladığında metinde seçim var mıydı (varsa dokunuş seçimi kapatır, atlamaz). */
    private boolean touchHadSelection = false;
    /** Metin yayımlanmamış (NPR, aynı gün): tekrar denenebilir. */
    private boolean transcriptNotReady = false;

    @Nullable private Transcript transcript;
    private boolean transcriptLoading = false;
    private boolean transcriptFailed = false;
    /** Metin ağ hatası yüzünden alınamadı (tekrar denenebilir); false ⇒ bölümün metni yok. */
    private boolean transcriptNetworkError = false;
    /** Bu oturumda (ekran açıkken) bu bölüm için verilen son kredi; tamamlanma sayfasında gösterilir. */
    private long sessionCreditMs = 0L;

    // Servisten gelen son durum
    private boolean isCurrent = false;
    private boolean isPlaying = false;
    @Nullable private String playerState;
    private boolean otherMediaPlaying = false;
    private long positionMs = 0L;
    private long durationMs = 0L;
    private long pendingCreditMs = -1L;
    private boolean creditBlocked = false;
    @Nullable private String lastStatusText;

    // Kayıtlı durum (servis bu bölümü çalmıyorken)
    private long savedPositionMs = 0L;
    private int creditsToday = 0;

    private boolean userSeeking = false;
    private boolean updatingSlider = false;
    private boolean updatingSpeed = false;
    private boolean autoplayPending = false;
    private boolean receivedState = false;
    /** T8: yeniden bağlanma / ağ bekleme metni (bu bölüm etkinken); yoksa null. */
    @Nullable private String retryText;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoplayTimeout = this::resolveAutoplay;

    // ===== Ortak yardımcılar (MainActivity / EpisodeListActivity de kullanır) =====

    @NonNull
    public static Intent intent(@NonNull Context c, @NonNull String showId, @NonNull String episodeId, boolean autoplay) {
        return new Intent(c, PlayerActivity.class)
                .putExtra(EXTRA_SHOW_ID, showId)
                .putExtra(EXTRA_EPISODE_ID, episodeId)
                .putExtra(EXTRA_AUTOPLAY, autoplay);
    }

    /** Liste ve satırlar için yuvarlanmış süre ("6 dk"; en az 1 dk). */
    @NonNull
    static String formatEpisodeLength(long ms) {
        long minutes = Math.max(1L, Math.round(ms / 60_000.0));
        return TimeFormatter.formatGoal(minutes * 60_000L);
    }

    @StringRes
    static int stateLabel(@Nullable String state) {
        if (RadioService.STATE_CONNECTING.equals(state)) return R.string.state_connecting;
        if (RadioService.STATE_BUFFERING.equals(state)) return R.string.state_buffering;
        if (RadioService.STATE_PLAYING.equals(state)) return R.string.state_playing;
        if (RadioService.STATE_PAUSED.equals(state)) return R.string.state_paused;
        if (RadioService.STATE_INTERRUPTED.equals(state)) return R.string.state_interrupted;
        if (RadioService.STATE_COMPLETED.equals(state)) return R.string.state_completed;
        if (RadioService.STATE_ERROR.equals(state)) return R.string.error_episode;
        return R.string.state_idle;
    }

    /**
     * last_credit_id her yayında taşınır; aynı kimlik uygulama genelinde yalnız bir kez gösterilir
     * (Tur 5 T11: "bir kez" kuralı {@link PlaybackStateStore#consumeCredit(String)}'te).
     * @return gösterilmesi gereken yeni bir kredi varsa true (ve "gösterildi" olarak işaretler).
     */
    static boolean takeNewCredit(@NonNull Context c, @NonNull PlaybackSnapshot snapshot) {
        // hasCredit (id dolu, süre > 0) + aynı depo/anahtarla kalıcı "gösterildi" işareti.
        return PlaybackStateStore.get(c).consumeCredit(snapshot);
    }

    /**
     * Tur 5 T8: servis yeniden bağlanmayı denerken (player_state = connecting) durum metni.
     * Ağ yoksa "İnternet yok · bağlantı gelince devam edecek", deneme sürerken
     * "Bağlantı koptu · yeniden bağlanıyor (2/5)"; hata/boşta ya da deneme yokken null (denemeler bitince
     * mevcut hata ipucu gösterilir). Canlı bölge (TalkBack) metni olduğu için saniyelik geri sayım içermez.
     */
    @Nullable
    static String retryLabel(@NonNull Context c, @NonNull PlaybackSnapshot snapshot) {
        String state = snapshot.getPlayerState();
        if (RadioService.STATE_IDLE.equals(state) || RadioService.STATE_ERROR.equals(state)) return null;
        if (snapshot.isWaitingNetwork()) return c.getString(R.string.status_waiting_network);
        if (!snapshot.isRetrying()) return null;
        int attempt = Math.max(1, snapshot.getRetryAttempt());
        int max = Math.max(attempt, snapshot.getRetryMax());
        return c.getString(R.string.status_retrying, attempt, max);
    }

    static void startForegroundCompat(@NonNull Context c, @NonNull Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            c.startForegroundService(intent);
        } else {
            c.startService(intent);
        }
    }

    /** startService + try/catch (arka plan kısıtında sessizce yok sayılır). */
    static void startServiceSafe(@NonNull Context c, @NonNull Intent intent) {
        try {
            c.startService(intent);
        } catch (IllegalStateException ignored) {
            // Servis arka planda başlatılamıyor; bir sonraki yayında durum düzelir.
        }
    }

    static void playEpisode(@NonNull Context c, @NonNull String showId, @NonNull String episodeId) {
        playEpisode(c, showId, episodeId, -1L);
    }

    /** Tur 4d K8: seekToMs ≥ 0 ⇒ servis kaldığın yer yerine o konumdan başlar (EXTRA_SEEK_TO_MS). */
    static void playEpisode(@NonNull Context c, @NonNull String showId, @NonNull String episodeId, long seekToMs) {
        Intent i = new Intent(c, RadioService.class)
                .setAction(RadioService.ACTION_PLAY_EPISODE)
                .putExtra(RadioService.EXTRA_SHOW_ID, showId)
                .putExtra(RadioService.EXTRA_EPISODE_ID, episodeId);
        if (seekToMs >= 0) i.putExtra(RadioService.EXTRA_SEEK_TO_MS, seekToMs);
        startForegroundCompat(c, i);
    }

    static void toggle(@NonNull Context c) {
        startForegroundCompat(c, new Intent(c, RadioService.class).setAction(RadioService.ACTION_TOGGLE));
    }

    // ===== Yaşam döngüsü =====

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Bildirimden doğrudan açılabilen giriş noktası: gece modu + palet super.onCreate'ten önce (§6.3).
        ThemeHelper.applyNightMode(this);
        appliedPalette = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_player);
        // A8: üst çubuk status bar payını, alt kontrol paneli nav bar payını alır (zemin çubuğun altına uzar).
        final View appBar = findViewById(R.id.playerAppBar);
        final View controlsPanel = findViewById(R.id.controlsPanel);
        final int panelBaseBottom = controlsPanel.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.playerRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            appBar.setPadding(0, bars.top, 0, 0);
            v.setPadding(bars.left, 0, bars.right, 0);
            controlsPanel.setPadding(controlsPanel.getPaddingLeft(), controlsPanel.getPaddingTop(),
                    controlsPanel.getPaddingRight(), panelBaseBottom + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        preferenceHelper = new PreferenceHelper(this);
        showId = getIntent().getStringExtra(EXTRA_SHOW_ID);
        episodeId = getIntent().getStringExtra(EXTRA_EPISODE_ID);
        if (showId == null || episodeId == null) {
            finish();
            return;
        }
        autoplayPending = savedInstanceState == null && getIntent().getBooleanExtra(EXTRA_AUTOPLAY, false);
        if (savedInstanceState != null) {
            // K5: takip durumu döndürmede korunur (bekleyen atlama serviste tutulur).
            following = savedInstanceState.getBoolean(STATE_FOLLOWING, true);
            autoNoteExpanded = savedInstanceState.getBoolean(STATE_AUTO_NOTE_EXPANDED, false);
            if (following) {
                restoreGuard = true;
                handler.postDelayed(clearRestoreGuard, RESTORE_GUARD_MS);
            }
        }

        titleBar = findViewById(R.id.episodeTitleBar);
        todayText = findViewById(R.id.todayText);
        transcriptToggle = findViewById(R.id.btnTranscriptToggle);
        tipBanner = findViewById(R.id.tipBanner);
        transcriptScroll = findViewById(R.id.transcriptScroll);
        transcriptText = findViewById(R.id.transcriptText);
        btnFollow = findViewById(R.id.btnFollow);
        transcriptInfoBar = findViewById(R.id.transcriptInfoBar);
        syncHint = findViewById(R.id.syncHint);
        syncHintText = findViewById(R.id.syncHintText);
        autoNote = findViewById(R.id.autoNote);
        episodeProgressText = findViewById(R.id.episodeProgressText);
        findViewById(R.id.syncHintDismiss).setOnClickListener(v -> {
            preferenceHelper.setSyncHintDismissed();
            renderSyncNotes();
        });
        autoNote.setOnClickListener(v -> {
            autoNoteExpanded = !autoNoteExpanded;
            renderSyncNotes();
        });
        // Faz A-c: ipucu satırındaki ⓘ aynı notu açar/kapatır
        autoNoteIcon = findViewById(R.id.autoNoteIcon);
        autoNoteIcon.setOnClickListener(v -> {
            autoNoteExpanded = !autoNoteExpanded;
            renderSyncNotes();
        });
        transcriptState = findViewById(R.id.transcriptState);
        transcriptProgress = findViewById(R.id.transcriptProgress);
        transcriptStateText = findViewById(R.id.transcriptStateText);
        transcriptStateButton = findViewById(R.id.transcriptStateButton);
        playerStatus = findViewById(R.id.playerStatus);
        positionText = findViewById(R.id.positionText);
        durationText = findViewById(R.id.durationText);
        seekSlider = findViewById(R.id.seekSlider);
        btnReplay = findViewById(R.id.btnReplay);
        btnForward = findViewById(R.id.btnForward);
        btnPlay = findViewById(R.id.btnPlay);
        speedGroup = findViewById(R.id.speedGroup);
        accessibilityManager = (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
        applyCompactLayout();

        MaterialToolbar toolbar = findViewById(R.id.playerToolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        transcriptToggle.setOnClickListener(v -> setTranscriptVisible(!preferenceHelper.isTranscriptVisible()));
        findViewById(R.id.btnMore).setOnClickListener(this::showMoreMenu);
        findViewById(R.id.tipDismiss).setOnClickListener(v -> dismissTip());
        findViewById(R.id.tipHideText).setOnClickListener(v -> setTranscriptVisible(false));

        selectionCallback = new TranscriptSelectionCallback(transcriptText, this::currentPositionMs);
        transcriptText.setCustomSelectionActionModeCallback(selectionCallback);
        transcriptText.setContentDescription(null);
        applyTextSize();
        setupSyncedTranscript();

        btnPlay.setOnClickListener(v -> onPlayClicked());
        btnReplay.setOnClickListener(v -> seekBy(-SEEK_STEP_MS));
        btnForward.setOnClickListener(v -> seekBy(SEEK_STEP_MS));
        setupSlider();
        setupSpeedGroup();

        // G2: alçak ekranda tek seferlik ipucu gösterilmez (kapatılmış sayılmaz; dikeyde yine çıkar).
        tipBanner.setVisibility(preferenceHelper.wasTranscriptTipShown() || compactHeight ? View.GONE : View.VISIBLE);
        renderTranscriptArea();
        renderControls();
        loadEpisode();
        // T11: tek uygulama düzeyi alıcı (PlaybackStateStore); STARTED değilken teslim yok.
        PlaybackStateStore.get(this).state().observe(this, this::onState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ThemeHelper.needsRecreate(this, appliedPalette)) {
            recreate();
            return;
        }
        listenersRegistered = true;
        // T11: durum LiveData'dan gelir (onCreate'te gözlemci). Önceki ekrandan kalan (yapışkan) değer
        // autoplay kararı için sayılmaz; ilk taze yanıt bu isteğe gelendir.
        receivedState = false;
        PlaybackStateStore.get(this).requestRefresh(this);
        if (autoplayPending) handler.postDelayed(autoplayTimeout, AUTOPLAY_WAIT_MS);
        if (accessibilityManager != null) {
            accessibilityManager.addTouchExplorationStateChangeListener(touchExplorationListener);
        }
        renderSyncNotes(); // G5: arka plandayken TalkBack durumu değişmiş olabilir
        loadStates();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (!listenersRegistered) return;
        listenersRegistered = false;
        if (accessibilityManager != null) {
            accessibilityManager.removeTouchExplorationStateChangeListener(touchExplorationListener);
        }
        handler.removeCallbacks(autoplayTimeout);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_FOLLOWING, following);
        outState.putBoolean(STATE_AUTO_NOTE_EXPANDED, autoNoteExpanded);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(clearAutoScroll);
        handler.removeCallbacks(clearRestoreGuard);
        super.onDestroy();
    }

    // ===== Veri =====

    private void loadEpisode() {
        PodcastRepository repo = PodcastRepository.get(this);
        Episode cached = repo.findCached(episodeId);
        if (cached != null) {
            bindEpisode(cached);
            return;
        }
        loadEpisodeFromFeed(false);
    }

    /** Önbellekte yoksa bir kez zorla yeniler; ağ yanıtında da yoksa ekran kapanır. */
    private void loadEpisodeFromFeed(boolean force) {
        PodcastRepository.get(this).loadEpisodes(showId, force, (data, fromCache, error) -> {
            if (isFinishing() || episode != null) return;
            Episode found = findIn(data, episodeId);
            if (found != null) {
                bindEpisode(found);
            } else if (fromCache && error == null) {
                // Önbellek taze olsa da bölüm yok: ağdan bir kez daha dene (ikinci yanıt gelirse yok sayılır).
                if (!force) loadEpisodeFromFeed(true);
            } else {
                Toast.makeText(this, R.string.episode_not_found, Toast.LENGTH_SHORT).show();
                finish();
            }
        });
    }

    @Nullable
    private static Episode findIn(@Nullable List<Episode> list, @NonNull String id) {
        if (list == null) return null;
        for (Episode e : list) if (id.equals(e.id)) return e;
        return null;
    }

    private void bindEpisode(@NonNull Episode e) {
        episode = e;
        titleBar.setText(e.title);
        if (durationMs <= 0) durationMs = e.durationMs;
        loadTranscript();
        renderControls();
    }

    private void loadTranscript() {
        if (episode == null || transcript != null || transcriptLoading) return;
        if (!episode.hasTranscript()) {
            transcriptFailed = true;
            renderTranscriptArea();
            return;
        }
        transcriptLoading = true;
        transcriptFailed = false;
        transcriptNetworkError = false;
        transcriptNotReady = false;
        renderTranscriptArea();
        PodcastRepository.get(this).loadTranscript(episode, (data, fromCache, error) -> {
            if (isFinishing()) return;
            transcriptLoading = false;
            if (data != null && data.paragraphs != null && !data.paragraphs.isEmpty()) {
                transcript = data;
                TranscriptFormatter.Result result = TranscriptFormatter.format(this, data);
                formatted = result;
                highlightedIndex = -1;
                highlightBgSpan = null;
                selectionCallback.setResult(result);
                guardLayoutScroll();
                transcriptText.setText(result.text, TextView.BufferType.SPANNABLE);
                // Senkron metinde ekran açılır açılmaz çalan (ya da kaldığın) paragraf gösterilir.
                transcriptText.post(() -> updateHighlight(true));
            } else {
                transcriptFailed = true;
                transcriptNetworkError = PodcastRepository.ERROR_NETWORK.equals(error);
                transcriptNotReady = PodcastRepository.ERROR_NOT_READY.equals(error);
            }
            renderTranscriptArea();
            updateA11yActions();
        });
    }

    private void loadStates() {
        PodcastRepository.get(this).loadStates((data, fromCache, error) -> {
            if (isFinishing() || data == null) return;
            EpisodeState st = data.get(episodeId);
            if (st != null) {
                savedPositionMs = st.positionMs;
                creditsToday = st.creditsToday;
                if (durationMs <= 0 && st.durationMs > 0) durationMs = st.durationMs;
            }
            renderControls();
        });
    }

    // ===== Servis durumu =====

    private void onState(@NonNull PlaybackSnapshot snapshot) {
        // T11: EMPTY = servisten henüz yayın yok (eski alıcı bu durumda hiçbir şey almazdı).
        if (!snapshot.hasServiceState()) return;
        // T11: LiveData onStart'ta son değeri (onResume'daki tazeleme isteğinden önce) yeniden verir; eski
        // alıcı yalnız onResume–onPause arasında dinlediği için autoplay'in "ilk yanıt"ı yalnız RESUMED'da sayılır.
        boolean resumedNow = getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED);
        boolean first = resumedNow && !receivedState;
        if (resumedNow) receivedState = true;

        long played = snapshot.getMillisPlayed();
        long goal = snapshot.getDailyGoal();
        if (goal <= 0) goal = preferenceHelper.getGoalFor(DateKeys.today());
        todayText.setText(getString(R.string.player_today,
                TimeFormatter.formatShort(played), TimeFormatter.formatGoal(goal)));

        String epId = snapshot.getEpisodeId();
        String state = snapshot.getPlayerState();
        boolean playing = snapshot.isPlaying();

        String previousState = isCurrent ? playerState : null;
        isCurrent = snapshot.isEpisode() && episodeId.equals(epId);
        otherMediaPlaying = !isCurrent && playing;
        if (isCurrent) {
            isPlaying = playing;
            playerState = state;
            long pos = snapshot.getPositionMs();
            if (pos <= 0 && RadioService.STATE_CONNECTING.equals(state)) {
                // K9 telafisi: bağlanırken anlık position_ms=0 yayını konum/vurgu/slider'ı zıplatmasın;
                // son bilinen konum (bu bölüm zaten etkindiyse) ya da kaldığın yer korunur.
                pos = previousState != null ? positionMs
                        : EpisodeProgressMath.resumePosition(savedPositionMs, durationMs);
            }
            positionMs = pos;
            long d = snapshot.getDurationMs();
            if (d > 0) durationMs = d;
            pendingCreditMs = snapshot.getPendingCreditMs();
            coveredMs = snapshot.getCoveredMs();
            creditBlocked = CREDIT_BLOCKED_LIMIT.equals(snapshot.getCreditBlocked());
            float speed = snapshot.getSpeed();
            selectSpeed(speed > 0f ? speed : preferenceHelper.getPodcastSpeed());
            retryText = retryLabel(this, snapshot);
        } else {
            isPlaying = false;
            playerState = null;
            coveredMs = 0L;
            retryText = null;
        }
        updateHighlightTarget();

        if (takeNewCredit(this, snapshot)) {
            long creditMs = snapshot.getLastCreditMs();
            if (isCurrent) sessionCreditMs = creditMs;
            Snackbar.make(playerStatus, getString(R.string.credit_added,
                    TimeFormatter.formatShort(creditMs)), Snackbar.LENGTH_LONG).show();
            loadStates();
        }

        // P1: tamamlanma sayfası yalnız bu bölüm STATE_COMPLETED'e geçtiğinde (ekran açıkken) açılır.
        if (isCurrent && RadioService.STATE_COMPLETED.equals(playerState)
                && previousState != null && !RadioService.STATE_COMPLETED.equals(previousState)) {
            showDoneSheet(played, goal);
            sessionCreditMs = 0L;
        }

        if (first && autoplayPending) resolveAutoplay();
        renderControls();
        updateHighlight(false);
    }

    /** Autoplay: bu bölüm zaten etkinse dokunma; değilse başlat. */
    private void resolveAutoplay() {
        handler.removeCallbacks(autoplayTimeout);
        if (!autoplayPending) return;
        autoplayPending = false;
        if (isCurrent) {
            boolean paused = RadioService.STATE_PAUSED.equals(playerState)
                    || RadioService.STATE_INTERRUPTED.equals(playerState);
            if (!isPlaying && paused) toggle(this);
            return;
        }
        startEpisode();
    }

    private void startEpisode() {
        startEpisodeAt(-1L);
    }

    /** K8: seekToMs ≥ 0 ⇒ servis kaldığın yer yerine o konumdan başlar (PLAY_EPISODE + seek_to_ms). */
    private void startEpisodeAt(long seekToMs) {
        if (otherMediaPlaying) {
            Snackbar.make(playerStatus, R.string.stopped_radio, Snackbar.LENGTH_SHORT).show();
        }
        playEpisode(this, showId, episodeId, seekToMs);
    }

    /**
     * G11: ekranda gösterilen konum (slider, konum metni, vurgu, seçim menüsü). Etkin olmayan bölümde servisin
     * başlayacağı yer: kayıtlı konum, son 30 sn içindeyse 0 (EpisodeProgressMath.resumePosition).
     */
    private long currentPositionMs() {
        if (isCurrent) return positionMs;
        long dur = durationMs > 0 ? durationMs : (episode != null ? episode.durationMs : 0L);
        return EpisodeProgressMath.resumePosition(savedPositionMs, dur);
    }

    /** Servis tarafında bu bölümün canlı bir oturumu var mı (idle değil). */
    private boolean isSessionAlive() {
        return isCurrent && playerState != null && !RadioService.STATE_IDLE.equals(playerState);
    }

    // ===== Kontroller =====

    private void onPlayClicked() {
        if (isCurrent) {
            toggle(this);
        } else {
            startEpisode();
        }
    }

    private void seekBy(long deltaMs) {
        if (!isCurrent) return;
        Intent i = new Intent(this, RadioService.class)
                .setAction(RadioService.ACTION_SEEK)
                .putExtra(RadioService.EXTRA_SEEK_DELTA_MS, deltaMs);
        startServiceSafe(this, i);
    }

    private void seekTo(long ms) {
        if (!isCurrent) return;
        Intent i = new Intent(this, RadioService.class)
                .setAction(RadioService.ACTION_SEEK)
                .putExtra(RadioService.EXTRA_SEEK_TO_MS, ms);
        startServiceSafe(this, i);
    }

    /**
     * K7: tek komutla "atla + çal" (SEEK + play=true). Duraklatılmış, hata ya da tamamlanmış durumda da
     * o konumdan çalar; ayrı TOGGLE gönderilmez. Bölüm çözülürken servis hedefi bekletir (K8b).
     * startForegroundService: TOGGLE gibi duraklatılmış servisi yeniden çalmaya geçirebilir.
     */
    private void seekAndPlay(long ms) {
        if (!isSessionAlive()) {
            // G1: oturum yoksa (idle / etkin değil) SEEK değil, PLAY_EPISODE(seek_to_ms).
            startEpisodeAt(ms);
            return;
        }
        // G1: servis bu arada ölmüşse bölümü bu kimliklerden bulup o konumdan başlatır.
        Intent i = new Intent(this, RadioService.class)
                .setAction(RadioService.ACTION_SEEK)
                .putExtra(RadioService.EXTRA_SHOW_ID, showId)
                .putExtra(RadioService.EXTRA_EPISODE_ID, episodeId)
                .putExtra(RadioService.EXTRA_SEEK_TO_MS, ms)
                .putExtra(RadioService.EXTRA_PLAY, true);
        startForegroundCompat(this, i);
    }

    private void setupSlider() {
        seekSlider.setLabelFormatter(value -> TimeFormatter.formatMinSec((long) (value * 1000L)));
        seekSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (updatingSlider || !fromUser) return;
            positionText.setText(TimeFormatter.formatMinSec((long) (value * 1000L)));
            // TalkBack / klavye ayarı dokunma olmadan gelir: hemen uygula.
            if (!userSeeking) seekTo((long) (value * 1000L));
        });
        seekSlider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider slider) {
                userSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider slider) {
                userSeeking = false;
                seekTo((long) (slider.getValue() * 1000L));
            }
        });
    }

    private void setupSpeedGroup() {
        selectSpeed(preferenceHelper.getPodcastSpeed());
        speedGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked || updatingSpeed) return;
            float speed = 1f;
            for (int i = 0; i < SPEED_BUTTON_IDS.length; i++) {
                if (SPEED_BUTTON_IDS[i] == checkedId) speed = SPEEDS[i];
            }
            preferenceHelper.setPodcastSpeed(speed);
            if (isCurrent) {
                Intent intent = new Intent(this, RadioService.class)
                        .setAction(RadioService.ACTION_SET_SPEED)
                        .putExtra(RadioService.EXTRA_SPEED, speed);
                startServiceSafe(this, intent);
            }
            group.setContentDescription(getString(R.string.cd_speed, TimeFormatter.formatSpeed(speed)));
        });
    }

    private void selectSpeed(float speed) {
        int best = 2;
        for (int i = 0; i < SPEEDS.length; i++) {
            if (Math.abs(SPEEDS[i] - speed) < Math.abs(SPEEDS[best] - speed)) best = i;
        }
        if (speedGroup.getCheckedButtonId() == SPEED_BUTTON_IDS[best]) return;
        updatingSpeed = true;
        speedGroup.check(SPEED_BUTTON_IDS[best]);
        updatingSpeed = false;
        speedGroup.setContentDescription(getString(R.string.cd_speed, TimeFormatter.formatSpeed(SPEEDS[best])));
    }

    private void renderControls() {
        long dur = durationMs > 0 ? durationMs : (episode != null ? episode.durationMs : 0L);
        long pos = currentPositionMs();

        // Slider ve ⟲10/⟳10 (K10: aynı koşul — süre biliniyor ve bağlanmıyor)
        boolean canSeek = isCurrent && dur > 0 && !RadioService.STATE_CONNECTING.equals(playerState);
        if (!userSeeking) {
            updatingSlider = true;
            float to = dur > 0 ? dur / 1000f : 1f;
            float value = Math.max(0f, Math.min(pos / 1000f, to));
            if (seekSlider.getValue() > to) seekSlider.setValue(0f);
            seekSlider.setValueTo(to);
            seekSlider.setValue(value);
            updatingSlider = false;
            positionText.setText(TimeFormatter.formatMinSec(pos));
        }
        seekSlider.setEnabled(canSeek);
        durationText.setText(dur > 0 ? TimeFormatter.formatMinSec(dur) : "–:––");
        seekSlider.setContentDescription(getString(R.string.cd_seek));
        ViewCompat.setStateDescription(seekSlider, getString(R.string.seek_state, TimeFormatter.formatMinSec(pos),
                dur > 0 ? TimeFormatter.formatMinSec(dur) : "?"));

        btnReplay.setEnabled(canSeek);
        btnForward.setEnabled(canSeek);
        btnReplay.setAlpha(canSeek ? 1f : DISABLED_ALPHA);
        btnForward.setAlpha(canSeek ? 1f : DISABLED_ALPHA);
        btnPlay.setEnabled(episode != null);
        btnPlay.setIconResource(isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        btnPlay.setContentDescription(getString(isPlaying ? R.string.cd_pause : R.string.cd_play));

        String progress = progressLine(dur);
        renderStatus(dur, progress != null);
        renderProgress(progress);
    }

    /**
     * K11: uzun bölümde kapsam satırı ("%60 dinlendi · bitince +25 dk"); kısa bölümde ya da bölüm etkin
     * değilken null. Yüzde %5'lik adımlarla aşağı yuvarlanır (kredi verilmeden %90 görünmez).
     */
    @Nullable
    private String progressLine(long dur) {
        if (!isCurrent || dur <= PROGRESS_MIN_DURATION_MS) return null;
        // G3: bağlanırken kapsam henüz yüklenmedi (0 gelir); satır gizli, "Bitince +X" görünür.
        if (RadioService.STATE_CONNECTING.equals(playerState)) return null;
        int pct = EpisodeProgressMath.progressPercentStep5(coveredMs, dur);
        if (creditBlocked || RadioService.STATE_COMPLETED.equals(playerState)) {
            return getString(R.string.episode_progress_only, pct);
        }
        // Parametre sırası EpisodeProgressMath'teki gibi: (kapsam, süre, konum).
        if (!EpisodeProgressMath.canStillComplete(coveredMs, dur, positionMs)) {
            return getString(R.string.episode_progress_gap, pct);
        }
        long credit = pendingCreditMs > 0 ? pendingCreditMs : dur;
        return getString(R.string.episode_progress, pct, TimeFormatter.formatShort(credit));
    }

    private void renderProgress(@Nullable String text) {
        if (text == null) {
            episodeProgressText.setVisibility(View.GONE);
            return;
        }
        if (!text.contentEquals(episodeProgressText.getText())) episodeProgressText.setText(text);
        episodeProgressText.setVisibility(View.VISIBLE);
    }

    /** @param progressShown true ⇒ "Bitince +X eklenecek" ilerleme satırında yazdığı için burada tekrarlanmaz. */
    private void renderStatus(long dur, boolean progressShown) {
        StringBuilder sb = new StringBuilder();
        if (isCurrent && playerState != null && !RadioService.STATE_IDLE.equals(playerState)) {
            // T8: yeniden bağlanırken "Bağlanıyor" yerine deneme / ağ bekleme metni
            sb.append(retryText != null ? retryText : getString(stateLabel(playerState)));
            if (RadioService.STATE_ERROR.equals(playerState)) {
                sb.append(' ').append(getString(R.string.error_episode_hint));
            }
            sb.append('\n');
        }
        // İlerleme satırı "bitince +X"i zaten söylüyor; sınır ve "atlandı" metinleri burada kalır.
        boolean pendingInProgress = progressShown && !creditBlocked
                && !RadioService.STATE_COMPLETED.equals(playerState);
        String credit = pendingInProgress ? null : creditLine(dur);
        if (credit != null) sb.append(credit);
        String text = sb.toString().trim();
        if (!text.equals(lastStatusText)) {
            lastStatusText = text;
            playerStatus.setText(text);
        }
        playerStatus.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** "Bitince +6 dk eklenecek" / sınır metni; tamamlandı durumunda ve bilinmeyen durumda uygun metin. */
    @Nullable
    private String creditLine(long dur) {
        if (isCurrent) {
            if (creditBlocked) return getString(R.string.credit_limit);
            if (RadioService.STATE_COMPLETED.equals(playerState)) {
                return pendingCreditMs > 0
                        ? getString(R.string.credit_not_enough, TimeFormatter.formatShort(pendingCreditMs))
                        : null;
            }
            if (pendingCreditMs > 0) {
                return getString(R.string.credit_pending, TimeFormatter.formatShort(pendingCreditMs));
            }
            if (pendingCreditMs == 0) return null;
        } else if (creditsToday >= MAX_CREDITS_PER_DAY) {
            return getString(R.string.credit_limit);
        }
        if (dur > 0) return getString(R.string.credit_pending, TimeFormatter.formatShort(dur));
        return getString(R.string.credit_pending_unknown);
    }

    // ===== Transkript =====

    private void setTranscriptVisible(boolean visible) {
        preferenceHelper.setTranscriptVisible(visible);
        if (!visible) dismissTip();
        renderTranscriptArea();
    }

    private void dismissTip() {
        if (!preferenceHelper.wasTranscriptTipShown()) preferenceHelper.setTranscriptTipShown();
        tipBanner.setVisibility(View.GONE);
        renderSyncNotes(); // K3: tipBanner kapanınca sıra syncHint'te
    }

    /**
     * K1–K3: metnin üstündeki sabit şerit; yalnız metin görünür ve yüklenmişken görünür.
     * syncHint (kapatılabilir) yalnız senkron metinde ve tipBanner kapatıldıktan sonra; autoNote (kapatılamaz,
     * tek satır) otomatik metinde her zaman. Şerit yüksekliği değişirse takip açıksa çalan paragrafa yeniden kaydırılır.
     */
    private void renderSyncNotes() {
        boolean area = transcript != null && preferenceHelper.isTranscriptVisible()
                && transcriptScroll.getVisibility() == View.VISIBLE;
        boolean hint = area && !compactHeight && isSynced() && !preferenceHelper.isSyncHintDismissed()
                && tipBanner.getVisibility() != View.VISIBLE;
        boolean auto = area && transcript.autoGenerated;

        boolean changed = false;
        if (hint) {
            syncHintText.setText(isTouchExplorationOn() ? R.string.sync_hint_a11y : R.string.transcript_sync_hint_short);
            // Kısa görünür metin; ekran okuyucuya tam cümle
            syncHintText.setContentDescription(isTouchExplorationOn() ? null : getString(R.string.transcript_sync_hint));
        }
        if (auto) {
            int maxLines = autoNoteExpanded ? Integer.MAX_VALUE : 1;
            if (autoNote.getMaxLines() != maxLines) changed = true;
            autoNote.setText(autoNoteExpanded ? R.string.transcript_auto_note : R.string.transcript_auto_short);
            autoNote.setMaxLines(maxLines);
            ViewCompat.replaceAccessibilityAction(autoNote,
                    AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                    getString(autoNoteExpanded ? R.string.a11y_hide_detail : R.string.a11y_show_detail), null);
        }
        // Faz A-c: ipucu varken not ayrı satır kaplamaz; ipucu satırında ⓘ olarak durur, açılınca tam metin altta.
        boolean noteAsIcon = hint && auto;
        changed |= setVisibility(syncHint, hint ? View.VISIBLE : View.GONE);
        changed |= setVisibility(autoNoteIcon, noteAsIcon ? View.VISIBLE : View.GONE);
        if (noteAsIcon) {
            autoNoteIcon.setContentDescription(getString(R.string.transcript_auto_short) + ". "
                    + getString(autoNoteExpanded ? R.string.a11y_hide_detail : R.string.a11y_show_detail));
        }
        changed |= setVisibility(autoNote, auto && (!noteAsIcon || autoNoteExpanded) ? View.VISIBLE : View.GONE);
        changed |= setVisibility(transcriptInfoBar, hint || auto ? View.VISIBLE : View.GONE);
        if (changed) {
            // Görünür alan değişti: "üst 1/6" hedefi korunsun (K1); düzen kaynaklı kaydırma takibi bırakmasın (K6).
            guardLayoutScroll();
            transcriptScroll.post(() -> {
                if (canAutoScroll()) updateHighlight(true);
            });
        }
    }

    /**
     * G2: alçak ekranda (yatay telefon) düğme satırı ile hız satırı yan yana dizilir, autoNote 32dp'ye iner;
     * tipBanner ve syncHint gösterilmez. Böylece metin alanı ~96dp'nin üstünde kalır, kontroller kesilmez.
     */
    private void applyCompactLayout() {
        compactHeight = getResources().getConfiguration().screenHeightDp < COMPACT_HEIGHT_DP;
        if (!compactHeight) return;
        LinearLayout controls = findViewById(R.id.controlsRow);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        View speedScroll = findViewById(R.id.speedScroll);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) speedScroll.getLayoutParams();
        lp.topMargin = 0;
        lp.setMarginStart(dp(16));
        lp.gravity = Gravity.CENTER_VERTICAL;
        speedScroll.setLayoutParams(lp);
        autoNote.setMinHeight(dp(32));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** @return görünürlük değiştiyse true. */
    private static boolean setVisibility(@NonNull View v, int visibility) {
        if (v.getVisibility() == visibility) return false;
        v.setVisibility(visibility);
        return true;
    }

    private boolean isTouchExplorationOn() {
        AccessibilityManager am = accessibilityManager;
        return am != null && am.isEnabled() && am.isTouchExplorationEnabled();
    }

    private void renderTranscriptArea() {
        boolean visible = preferenceHelper.isTranscriptVisible();
        transcriptToggle.setContentDescription(getString(visible ? R.string.cd_transcript_hide : R.string.cd_transcript_show));
        transcriptToggle.setAlpha(visible ? 1f : 0.6f);

        if (!visible) {
            showTranscriptState(false, getString(R.string.transcript_hidden), R.string.transcript_show,
                    v -> setTranscriptVisible(true));
            return;
        }
        if (transcript != null) {
            transcriptScroll.setVisibility(View.VISIBLE);
            transcriptState.setVisibility(View.GONE);
            renderFollowButton();
            renderSyncNotes();
            return;
        }
        if (transcriptLoading || (episode == null && !transcriptFailed)) {
            showTranscriptState(true, getString(R.string.transcript_loading), 0, null);
            return;
        }
        if (transcriptNetworkError) {
            showTranscriptState(false, getString(R.string.transcript_load_error), R.string.feed_retry,
                    v -> loadTranscript());
            return;
        }
        if (transcriptNotReady) {
            showTranscriptState(false, getString(R.string.transcript_not_ready), R.string.feed_retry,
                    v -> loadTranscript());
            return;
        }
        String page = episode != null ? episode.pageUrl : null;
        showTranscriptState(false, getString(R.string.transcript_missing),
                page != null ? R.string.open_web : 0, page != null ? v -> openWeb(page) : null);
    }

    private void showTranscriptState(boolean loading, @NonNull String message, @StringRes int buttonRes,
                                     @Nullable View.OnClickListener onClick) {
        transcriptScroll.setVisibility(View.GONE);
        btnFollow.setVisibility(View.GONE);
        renderSyncNotes(); // K1: metin gizli / yükleniyor / yok / hata ⇒ şerit gizli
        transcriptState.setVisibility(View.VISIBLE);
        transcriptProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
        transcriptStateText.setText(message);
        if (buttonRes != 0 && onClick != null) {
            transcriptStateButton.setText(buttonRes);
            transcriptStateButton.setOnClickListener(onClick);
            transcriptStateButton.setVisibility(View.VISIBLE);
        } else {
            transcriptStateButton.setVisibility(View.GONE);
        }
    }

    private void applyTextSize() {
        int sp = clampTextSp(preferenceHelper.getTranscriptTextSp());
        guardLayoutScroll();
        transcriptText.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
    }

    private static int clampTextSp(int sp) {
        return Math.max(TEXT_SP_MIN, Math.min(TEXT_SP_MAX, sp));
    }

    private void changeTextSize(int delta) {
        int sp = clampTextSp(preferenceHelper.getTranscriptTextSp() + delta);
        preferenceHelper.setTranscriptTextSp(sp);
        applyTextSize();
    }

    private void showMoreMenu(@NonNull View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        int current = clampTextSp(preferenceHelper.getTranscriptTextSp());
        menu.getMenu().add(0, 1, 0, R.string.menu_text_bigger).setEnabled(current < TEXT_SP_MAX);
        menu.getMenu().add(0, 2, 1, R.string.menu_text_smaller).setEnabled(current > TEXT_SP_MIN);
        final String page = episode != null ? episode.pageUrl : null;
        if (page != null) menu.getMenu().add(0, 3, 2, R.string.open_web);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    changeTextSize(TEXT_SP_STEP);
                    return true;
                case 2:
                    changeTextSize(-TEXT_SP_STEP);
                    return true;
                case 3:
                    if (page != null) openWeb(page);
                    return true;
                default:
                    return false;
            }
        });
        menu.show();
    }

    private void openWeb(@NonNull String url) {
        if (!url.startsWith("https://")) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException ignored) {
            // Tarayıcı yok.
        }
    }

    // ===== Tur 4c §3.3 / Tur 4d: senkron metin =====

    /**
     * Tek dokunuş paragrafa atlar ({@link GestureDetector#onSingleTapConfirmed}); dokunuş olayı tüketilmez,
     * böylece uzun basma / çift dokunma ile metin seçimi (Kopyala, Çevir) TextView'da aynen çalışır.
     * K6: programatik olmayan her kaydırma (dokunma, TalkBack, klavye, fare) takibi bırakır.
     */
    @SuppressLint("ClickableViewAccessibility")
    private void setupSyncedTranscript() {
        GestureDetector detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                onTranscriptTap(e.getX(), e.getY());
                return true;
            }
        });
        transcriptText.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                touchHadSelection = transcriptText.hasSelection();
            }
            detector.onTouchEvent(ev);
            return false;
        });
        transcriptScroll.setOnTouchListener((v, ev) -> {
            // Sürükleme devralındı: kullanıcı kaydırıyor (sürmekte olan programatik kaydırma iptal olur).
            if (ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                endAutoScroll();
                if (isSynced() && following) setFollowing(false);
            }
            return false;
        });
        transcriptScroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener)
                (v, scrollX, scrollY, oldScrollX, oldScrollY) -> onTranscriptScrolled(scrollY));
        btnFollow.setOnClickListener(v -> {
            setFollowing(true);
            if (highlightedIndex >= 0) scrollToParagraph(highlightedIndex);
        });
    }

    /** K6: programatik kaydırma (hedefe varana kadar) ve düzen değişimi penceresi dışındaki her kaydırma elle sayılır. */
    private void onTranscriptScrolled(int scrollY) {
        if (autoScrollTarget >= 0) {
            if (scrollY == autoScrollTarget) endAutoScroll();
            return;
        }
        if (restoreGuard) return;
        if (SystemClock.uptimeMillis() < ignoreScrollUntil) return;
        if (isSynced() && following) setFollowing(false);
    }

    private void endAutoScroll() {
        autoScrollTarget = -1;
        handler.removeCallbacks(clearAutoScroll);
    }

    /** K6: şerit / yazı boyu / metin değişimi kaydırma konumunu kırpabilir; bu olaylar takibi bırakmamalı. */
    private void guardLayoutScroll() {
        ignoreScrollUntil = SystemClock.uptimeMillis() + LAYOUT_SCROLL_GUARD_MS;
    }

    private boolean isSynced() {
        return transcript != null && transcript.isSynced() && formatted != null;
    }

    private void setFollowing(boolean value) {
        following = value;
        renderFollowButton();
    }

    private void renderFollowButton() {
        boolean show = isSynced() && !following && preferenceHelper.isTranscriptVisible()
                && transcriptScroll.getVisibility() == View.VISIBLE;
        btnFollow.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void onTranscriptTap(float x, float y) {
        if (!isSynced() || touchHadSelection || transcriptText.hasSelection()) return;
        // G4: TalkBack'in çift dokunması sentetik dokunuş üretir; erişim yolu K12 eylemleridir.
        if (isTouchExplorationOn()) return;
        Layout layout = transcriptText.getLayout();
        if (layout == null) return;
        float textY = y - transcriptText.getTotalPaddingTop();
        if (textY < 0 || textY > layout.getHeight()) return; // metnin altındaki boşluk
        int offset = transcriptText.getOffsetForPosition(x, y);
        playFromParagraph(formatted.paragraphIndexAt(offset), false);
    }

    /**
     * Dokun-atla ve TalkBack eylemlerinin ortak yolu (K7/K8/K12): paragrafın başından çalar.
     * Etkin bölümde tek SEEK(play=true) — duraklatılmış / tamamlanmış / hata durumunda da çalar;
     * etkin olmayan bölümde PLAY_EPISODE(seek_to_ms). Vurgu hedef paragrafta kalır.
     */
    private void playFromParagraph(int index, boolean scroll) {
        if (!isSynced() || index < 0 || index >= transcript.paragraphs.size()) return;
        long startMs = transcript.paragraphs.get(index).startMs;
        if (startMs < 0) return;

        applyHighlight(index);
        setFollowing(true);
        // Bekleyen autoplay, hedefsiz ikinci bir PLAY_EPISODE göndermesin.
        autoplayPending = false;
        handler.removeCallbacks(autoplayTimeout);
        if (isSessionAlive()) {
            if (RadioService.STATE_CONNECTING.equals(playerState)) {
                // K8: servis hedefi bekletir; vurgu hazır olana kadar hedefte kalır.
                setHighlightTarget(startMs);
                if (!seekPendingSnackShown) {
                    seekPendingSnackShown = true;
                    Snackbar.make(playerStatus, R.string.seek_pending, Snackbar.LENGTH_LONG).show();
                }
            }
            seekAndPlay(startMs);
        } else {
            setHighlightTarget(startMs);
            startEpisodeAt(startMs);
        }
        if (scroll) scrollToParagraph(index); // dokunuşta metin parmağın altından kaymaz
    }

    private void setHighlightTarget(long ms) {
        highlightTargetMs = ms;
        targetSeenCurrent = isCurrent;
    }

    /**
     * K8: vurgu hedefi, servis bu bölümü hazırlayıp oynatmaya (ya da duraklatmaya / bitirmeye) geçince bırakılır;
     * hata, durma ya da başka medya başlarsa da temizlenir. Bağlanma bitince Snackbar bayrağı sıfırlanır.
     */
    private void updateHighlightTarget() {
        boolean connecting = isCurrent && RadioService.STATE_CONNECTING.equals(playerState);
        if (!connecting) seekPendingSnackShown = false;
        if (highlightTargetMs < 0) return;
        if (isCurrent) {
            targetSeenCurrent = true;
            boolean idle = playerState == null || RadioService.STATE_IDLE.equals(playerState);
            // hazır (çalıyor/arabellek/duraklatıldı/bitti) ya da hata ⇒ vurgu artık servisin konumunu izler
            if (!connecting && !idle) highlightTargetMs = -1L;
        } else if (targetSeenCurrent) {
            highlightTargetMs = -1L; // başka bölüm/istasyon başladı
        }
    }

    /** Vurgu ve TalkBack eylemlerinin referans konumu. */
    private long highlightPositionMs() {
        if (highlightTargetMs >= 0) return highlightTargetMs;
        return currentPositionMs(); // G11: slider ile aynı konum
    }

    /**
     * Çalan paragrafı vurgular; vurgu yalnız paragraf değişince yenilenir.
     * @param forceScroll true ⇒ paragraf değişmese de (ilk gösterim) takip açıksa kaydırılır.
     */
    private void updateHighlight(boolean forceScroll) {
        if (!isSynced()) return;
        int index = transcript.indexAt(highlightPositionMs());
        if (index == highlightedIndex) {
            if (forceScroll && canAutoScroll() && index >= 0) scrollToParagraph(index);
            return;
        }
        applyHighlight(index);
        if (canAutoScroll() && index >= 0) scrollToParagraph(index);
    }

    /** F1: metinde seçim varken otomatik kaydırma yapılmaz (seçim/menü kaymasın); vurgu sürer. */
    private boolean canAutoScroll() {
        return following && !transcriptText.hasSelection();
    }

    /** F2: arka plan + solda dikey çubuk (ParagraphHighlightSpan); vurgu yalnız renge dayanmaz, metni yeniden dizmez. */
    private void applyHighlight(int index) {
        if (index == highlightedIndex || formatted == null) return;
        CharSequence cs = transcriptText.getText();
        if (!(cs instanceof Spannable)) return;
        Spannable text = (Spannable) cs;
        if (highlightBgSpan != null) text.removeSpan(highlightBgSpan);
        highlightBgSpan = null;
        highlightedIndex = index;
        updateA11yActions();
        if (index < 0 || index >= formatted.paragraphCount()) return;
        int start = Math.min(formatted.paragraphStart(index), text.length());
        int end = Math.min(formatted.paragraphEnd(index), text.length());
        if (start >= end) return;
        highlightBgSpan = new TranscriptFormatter.ParagraphHighlightSpan(this);
        text.setSpan(highlightBgSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /**
     * K12: senkron metinde TalkBack "Eylemler" menüsüne üç eylem; referans çalan (vurgulu) paragraftır,
     * vurgu yoksa ilk paragraf. İlk/son paragrafta önceki/sonraki eklenmez. Senkron değilse hepsi kaldırılır.
     */
    private void updateA11yActions() {
        removeA11yActions();
        if (!isSynced()) return;
        int count = transcript.paragraphs.size();
        if (count == 0) return;
        final int ref = highlightedIndex >= 0 && highlightedIndex < count ? highlightedIndex : 0;
        a11yCurrentId = ViewCompat.addAccessibilityAction(transcriptText, getString(R.string.a11y_play_current),
                (view, args) -> {
                    playFromParagraph(ref, true);
                    return true;
                });
        if (ref > 0) {
            a11yPrevId = ViewCompat.addAccessibilityAction(transcriptText, getString(R.string.a11y_play_prev),
                    (view, args) -> {
                        playFromParagraph(ref - 1, true);
                        return true;
                    });
        }
        if (ref < count - 1) {
            a11yNextId = ViewCompat.addAccessibilityAction(transcriptText, getString(R.string.a11y_play_next),
                    (view, args) -> {
                        playFromParagraph(ref + 1, true);
                        return true;
                    });
        }
    }

    private void removeA11yActions() {
        // addAccessibilityAction 0 dönebilir (kimlik havuzu dolu); 0 kaldırılmaz.
        if (a11yCurrentId != 0) ViewCompat.removeAccessibilityAction(transcriptText, a11yCurrentId);
        if (a11yPrevId != 0) ViewCompat.removeAccessibilityAction(transcriptText, a11yPrevId);
        if (a11yNextId != 0) ViewCompat.removeAccessibilityAction(transcriptText, a11yNextId);
        a11yCurrentId = 0;
        a11yPrevId = 0;
        a11yNextId = 0;
    }

    /**
     * Paragrafın ilk satırını görünür alanın üstten 1/6'sına yumuşak kaydırır (K4: cihazda iyi sonuç verdi).
     * K6: hedef kaydedilir; kaydırma sürerken gelen olaylar takibi bırakmaz.
     */
    private void scrollToParagraph(int index) {
        if (formatted == null || transcriptScroll.getVisibility() != View.VISIBLE) return;
        transcriptText.post(() -> {
            Layout layout = transcriptText.getLayout();
            if (layout == null || formatted == null || index >= formatted.paragraphCount()) return;
            int offset = Math.min(formatted.paragraphStart(index), transcriptText.getText().length());
            int line = layout.getLineForOffset(offset);
            int y = transcriptText.getTop() + transcriptText.getTotalPaddingTop() + layout.getLineTop(line);
            int target = Math.max(0, y - transcriptScroll.getHeight() / 6);
            View child = transcriptScroll.getChildAt(0);
            int maxScroll = child == null ? 0 : Math.max(0, child.getHeight()
                    - (transcriptScroll.getHeight() - transcriptScroll.getPaddingTop() - transcriptScroll.getPaddingBottom()));
            target = Math.min(target, maxScroll);
            // V5-11: ilk programatik kaydırmadan sonra geri yükleme koruması kalkar.
            if (restoreGuard) {
                restoreGuard = false;
                handler.removeCallbacks(clearRestoreGuard);
                guardLayoutScroll();
            }
            if (target == transcriptScroll.getScrollY()) return;
            autoScrollTarget = target;
            handler.removeCallbacks(clearAutoScroll);
            handler.postDelayed(clearAutoScroll, AUTO_SCROLL_GUARD_MS);
            transcriptScroll.smoothScrollTo(0, target);
        });
    }

    // ===== Tamamlandı =====

    private void showDoneSheet(long played, long goal) {
        if (isFinishing()) return;
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View content = getLayoutInflater().inflate(R.layout.sheet_episode_done, new android.widget.FrameLayout(this), false);
        TextView title = content.findViewById(R.id.doneTitle);
        TextView today = content.findViewById(R.id.doneToday);
        MaterialButton relisten = content.findViewById(R.id.doneRelisten);
        MaterialButton next = content.findViewById(R.id.doneNext);
        MaterialButton relistenAlt = content.findViewById(R.id.doneRelistenAlt);

        // Başlık: kredi verildiyse "+X eklendi", sınır doluysa sınır metni, kapsam yetmediyse Q1 metni.
        if (sessionCreditMs > 0) {
            title.setText(getString(R.string.credit_added, TimeFormatter.formatShort(sessionCreditMs)));
        } else if (creditBlocked) {
            title.setText(getString(R.string.two_lines, getString(R.string.state_completed),
                    getString(R.string.credit_limit)));
        } else if (pendingCreditMs > 0) {
            title.setText(getString(R.string.two_lines, getString(R.string.state_completed),
                    getString(R.string.credit_not_enough, TimeFormatter.formatShort(pendingCreditMs))));
        } else {
            title.setText(R.string.state_completed);
        }
        today.setText(getString(R.string.player_today,
                TimeFormatter.formatShort(played), TimeFormatter.formatGoal(goal)));
        final boolean hidden = !preferenceHelper.isTranscriptVisible();
        relisten.setText(hidden ? R.string.relisten_with_text : R.string.relisten);
        relistenAlt.setText(hidden ? R.string.relisten_with_text : R.string.relisten);
        View.OnClickListener onRelisten = v -> {
            dialog.dismiss();
            if (hidden) setTranscriptVisible(true);
            guardLayoutScroll();
            transcriptScroll.scrollTo(0, 0);
            setFollowing(true);
            relistenFromStart();
        };
        relisten.setOnClickListener(onRelisten);
        relistenAlt.setOnClickListener(onRelisten);
        next.setVisibility(View.GONE);
        findNextEpisode(nextEp -> {
            if (nextEp == null) return;
            // B8: ileri gitmek olağan adım → "Sonraki bölüm" dolgu, "Tekrar dinle" çerçeveli
            next.setVisibility(View.VISIBLE);
            relisten.setVisibility(View.GONE);
            relistenAlt.setVisibility(View.VISIBLE);
            next.setOnClickListener(v -> {
                dialog.dismiss();
                startActivity(intent(this, showId, nextEp.id, true));
                finish();
            });
        });
        dialog.setContentView(content);
        dialog.show();
        matchNavigationBar(dialog);
    }

    /**
     * B16: koyu modda sayfanın altındaki gezinme çubuğu açık gri kalmasın; sayfa yüzeyinin rengini ve
     * ona uygun ikon rengini alır.
     */
    private static void matchNavigationBar(@NonNull BottomSheetDialog dialog) {
        android.view.Window window = dialog.getWindow();
        if (window == null) return;
        View decor = window.getDecorView();
        int color = MaterialColors.getColor(decor, com.google.android.material.R.attr.colorSurfaceContainerLow);
        window.setNavigationBarColor(color);
        boolean lightBar = MaterialColors.isColorLight(color);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O || !lightBar) {
            WindowCompat.getInsetsController(window, decor).setAppearanceLightNavigationBars(lightBar);
        } else {
            // API 24–25 açık gezinme çubuğu ikonlarını desteklemez: açık zeminde beyaz ikon okunmaz.
            window.setNavigationBarColor(MaterialColors.getColor(decor, com.google.android.material.R.attr.colorOnSurfaceVariant));
        }
    }

    /**
     * K7: tek SEEK(0, play=true); tamamlanmış bölümde servis yeni oturum açar (kredi kuralları "Tekrar dinle"
     * ile aynı). Bölüm etkin değilse PLAY_EPISODE(seek_to_ms=0) ile baştan başlatır.
     */
    private void relistenFromStart() {
        if (!isSessionAlive()) { // G1
            startEpisodeAt(0L);
            return;
        }
        seekAndPlay(0L);
    }

    private interface EpisodeConsumer {
        void accept(@Nullable Episode e);
    }

    /** Listede (yeniden eskiye) bu bölümden sonraki ilk metinli bölüm. */
    private void findNextEpisode(@NonNull EpisodeConsumer consumer) {
        PodcastRepository.get(this).loadEpisodes(showId, false, (data, fromCache, error) -> {
            if (isFinishing() || data == null) {
                consumer.accept(null);
                return;
            }
            List<Episode> sorted = new ArrayList<>(data);
            Collections.sort(sorted, (a, b) -> Long.compare(b.pubDateMillis, a.pubDateMillis));
            int self = -1;
            for (int i = 0; i < sorted.size(); i++) {
                if (Objects.equals(sorted.get(i).id, episodeId)) {
                    self = i;
                    break;
                }
            }
            if (self >= 0) {
                for (int i = self + 1; i < sorted.size(); i++) {
                    if (sorted.get(i).hasTranscript()) {
                        consumer.accept(sorted.get(i));
                        return;
                    }
                }
            }
            consumer.accept(null);
        });
    }
}
