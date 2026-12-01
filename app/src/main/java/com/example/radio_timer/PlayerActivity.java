package com.example.radio_timer;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.Spannable;
import android.text.Spanned;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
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
    static final String MEDIA_TYPE_EPISODE = RadioService.MEDIA_EPISODE;
    static final String CREDIT_BLOCKED_LIMIT = RadioService.CREDIT_BLOCKED_LIMIT;

    private static final long SEEK_STEP_MS = 10_000L;
    private static final long RESUME_TAIL_MS = 30_000L;
    private static final long AUTOPLAY_WAIT_MS = 700L;
    private static final int TEXT_SP_MIN = 14;
    private static final int TEXT_SP_MAX = 24;
    private static final int TEXT_SP_STEP = 2;
    private static final int MAX_CREDITS_PER_DAY = 2;
    private static final float[] SPEEDS = {0.75f, 0.9f, 1f, 1.25f};
    private static final int[] SPEED_BUTTON_IDS = {R.id.speed075, R.id.speed09, R.id.speed1, R.id.speed125};

    private static final String UI_PREFS = "ui_state";
    private static final String KEY_LAST_CREDIT_SHOWN = "last_credit_shown";

    private PreferenceHelper preferenceHelper;
    private String showId;
    private String episodeId;
    @Nullable private Episode episode;

    private TextView titleBar;
    private TextView todayText;
    private ImageButton transcriptToggle;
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
    private FloatingActionButton btnPlay;
    private MaterialButtonToggleGroup speedGroup;
    private TranscriptSelectionCallback selectionCallback;

    // ===== Tur 4c §3.3: senkron metin =====
    private MaterialButton btnFollow;
    private View syncHint;
    private View autoNote;
    @Nullable private TranscriptFormatter.Result formatted;
    /** Vurgulanan paragraf; -1 = yok. */
    private int highlightedIndex = -1;
    /** true: vurgulanan paragraf görünür alana kaydırılır. Elle kaydırınca false olur. */
    private boolean following = true;
    @Nullable private Object highlightBgSpan;
    /** Paragrafa dokunuldu ama bölüm etkin değildi: başlayınca bu konuma atlanır (-1 = yok). */
    private long pendingSeekMs = -1L;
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

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoplayTimeout = this::resolveAutoplay;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (RadioService.ACTION_STATE_UPDATE.equals(intent.getAction())) onState(intent);
        }
    };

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
     * EXTRA_LAST_CREDIT_ID her yayında taşınır; aynı kimlik uygulama genelinde yalnız bir kez gösterilir.
     * @return gösterilmesi gereken yeni bir kredi varsa true (ve "gösterildi" olarak işaretler).
     */
    static boolean takeNewCredit(@NonNull Context c, @NonNull Intent stateIntent) {
        String id = stateIntent.getStringExtra(RadioService.EXTRA_LAST_CREDIT_ID);
        if (id == null || id.isEmpty()) return false;
        if (stateIntent.getLongExtra(RadioService.EXTRA_LAST_CREDIT_MS, 0L) <= 0L) return false;
        SharedPreferences prefs = c.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE);
        if (id.equals(prefs.getString(KEY_LAST_CREDIT_SHOWN, null))) return false;
        prefs.edit().putString(KEY_LAST_CREDIT_SHOWN, id).apply();
        return true;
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
        Intent i = new Intent(c, RadioService.class)
                .setAction(RadioService.ACTION_PLAY_EPISODE)
                .putExtra(RadioService.EXTRA_SHOW_ID, showId)
                .putExtra(RadioService.EXTRA_EPISODE_ID, episodeId);
        startForegroundCompat(c, i);
    }

    static void toggle(@NonNull Context c) {
        startForegroundCompat(c, new Intent(c, RadioService.class).setAction(RadioService.ACTION_TOGGLE));
    }

    // ===== Yaşam döngüsü =====

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.playerRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        preferenceHelper = new PreferenceHelper(this);
        showId = getIntent().getStringExtra(EXTRA_SHOW_ID);
        episodeId = getIntent().getStringExtra(EXTRA_EPISODE_ID);
        if (showId == null || episodeId == null) {
            finish();
            return;
        }
        autoplayPending = savedInstanceState == null && getIntent().getBooleanExtra(EXTRA_AUTOPLAY, false);

        titleBar = findViewById(R.id.episodeTitleBar);
        todayText = findViewById(R.id.todayText);
        transcriptToggle = findViewById(R.id.btnTranscriptToggle);
        tipBanner = findViewById(R.id.tipBanner);
        transcriptScroll = findViewById(R.id.transcriptScroll);
        transcriptText = findViewById(R.id.transcriptText);
        btnFollow = findViewById(R.id.btnFollow);
        syncHint = findViewById(R.id.syncHint);
        autoNote = findViewById(R.id.autoNote);
        findViewById(R.id.syncHintDismiss).setOnClickListener(v -> {
            preferenceHelper.setSyncHintDismissed();
            syncHint.setVisibility(View.GONE);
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

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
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

        tipBanner.setVisibility(preferenceHelper.wasTranscriptTipShown() ? View.GONE : View.VISIBLE);
        renderTranscriptArea();
        renderControls();
        loadEpisode();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ContextCompat.registerReceiver(this, stateReceiver,
                new IntentFilter(RadioService.ACTION_STATE_UPDATE), ContextCompat.RECEIVER_NOT_EXPORTED);
        receivedState = false;
        startServiceSafe(this, new Intent(this, RadioService.class).setAction(RadioService.ACTION_REQUEST_STATE));
        if (autoplayPending) handler.postDelayed(autoplayTimeout, AUTOPLAY_WAIT_MS);
        loadStates();
    }

    @Override
    protected void onPause() {
        super.onPause();
        unregisterReceiver(stateReceiver);
        handler.removeCallbacks(autoplayTimeout);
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
                transcriptText.setText(result.text, TextView.BufferType.SPANNABLE);
                syncHint.setVisibility(data.isSynced() && !preferenceHelper.isSyncHintDismissed()
                        ? View.VISIBLE : View.GONE);
                autoNote.setVisibility(data.isSynced() && data.autoGenerated ? View.VISIBLE : View.GONE);
                // Senkron metinde ekran açılır açılmaz çalan (ya da kaldığın) paragraf gösterilir.
                transcriptText.post(() -> updateHighlight(true));
            } else {
                transcriptFailed = true;
                transcriptNetworkError = PodcastRepository.ERROR_NETWORK.equals(error);
                transcriptNotReady = PodcastRepository.ERROR_NOT_READY.equals(error);
            }
            renderTranscriptArea();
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

    private void onState(@NonNull Intent intent) {
        boolean first = !receivedState;
        receivedState = true;

        long played = intent.getLongExtra(RadioService.EXTRA_MILLIS_PLAYED, 0L);
        long goal = intent.getLongExtra(RadioService.EXTRA_DAILY_GOAL, 0L);
        if (goal <= 0) goal = preferenceHelper.getGoalFor(DateKeys.today());
        todayText.setText(getString(R.string.player_today,
                TimeFormatter.formatShort(played), TimeFormatter.formatGoal(goal)));

        String mediaType = intent.getStringExtra(RadioService.EXTRA_MEDIA_TYPE);
        String epId = intent.getStringExtra(RadioService.EXTRA_EPISODE_ID);
        String state = intent.getStringExtra(RadioService.EXTRA_PLAYER_STATE);
        boolean playing = intent.getBooleanExtra(RadioService.EXTRA_IS_PLAYING, false);

        String previousState = isCurrent ? playerState : null;
        isCurrent = MEDIA_TYPE_EPISODE.equals(mediaType) && episodeId.equals(epId);
        otherMediaPlaying = !isCurrent && playing;
        if (isCurrent) {
            isPlaying = playing;
            playerState = state;
            positionMs = intent.getLongExtra(RadioService.EXTRA_POSITION_MS, 0L);
            long d = intent.getLongExtra(RadioService.EXTRA_DURATION_MS, 0L);
            if (d > 0) durationMs = d;
            pendingCreditMs = intent.getLongExtra(RadioService.EXTRA_PENDING_CREDIT_MS, -1L);
            creditBlocked = CREDIT_BLOCKED_LIMIT.equals(intent.getStringExtra(RadioService.EXTRA_CREDIT_BLOCKED));
            float speed = intent.getFloatExtra(RadioService.EXTRA_SPEED, preferenceHelper.getPodcastSpeed());
            selectSpeed(speed);
        } else {
            isPlaying = false;
            playerState = null;
        }

        if (takeNewCredit(this, intent)) {
            long creditMs = intent.getLongExtra(RadioService.EXTRA_LAST_CREDIT_MS, 0L);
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
        if (isCurrent && pendingSeekMs >= 0 && (RadioService.STATE_PLAYING.equals(playerState)
                || RadioService.STATE_BUFFERING.equals(playerState)
                || RadioService.STATE_PAUSED.equals(playerState))) {
            long target = pendingSeekMs;
            pendingSeekMs = -1L;
            seekTo(target);
        }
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
        if (otherMediaPlaying) {
            Snackbar.make(playerStatus, R.string.stopped_radio, Snackbar.LENGTH_SHORT).show();
        }
        playEpisode(this, showId, episodeId);
    }

    private long currentPositionMs() {
        return isCurrent ? positionMs : savedPositionMs;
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
        if (!isCurrent && dur > 0 && pos >= dur - RESUME_TAIL_MS) pos = 0L; // açılışta baştan başlar (§2)

        // Slider
        boolean canSeek = isCurrent && dur > 0;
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

        btnReplay.setEnabled(isCurrent);
        btnForward.setEnabled(isCurrent);
        btnPlay.setEnabled(episode != null);
        btnPlay.setImageResource(isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        btnPlay.setContentDescription(getString(isPlaying ? R.string.cd_pause : R.string.cd_play));

        renderStatus(dur);
    }

    private void renderStatus(long dur) {
        StringBuilder sb = new StringBuilder();
        if (isCurrent && playerState != null && !RadioService.STATE_IDLE.equals(playerState)) {
            sb.append(getString(stateLabel(playerState)));
            if (RadioService.STATE_ERROR.equals(playerState)) {
                sb.append(' ').append(getString(R.string.error_episode_hint));
            }
            sb.append('\n');
        }
        String credit = creditLine(dur);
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

    // ===== Tur 4c §3.3: senkron metin =====

    /**
     * Tek dokunuş paragrafa atlar ({@link GestureDetector#onSingleTapConfirmed}); dokunuş olayı tüketilmez,
     * böylece uzun basma / çift dokunma ile metin seçimi (Kopyala, Çevir) TextView'da aynen çalışır.
     * Elle kaydırma (NestedScrollView sürüklemeyi devraldığında) takibi durdurur.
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
            // Kaydırma görünümüne yalnız sürükleme devralındıktan sonra hareket olayı gelir.
            if (ev.getActionMasked() == MotionEvent.ACTION_MOVE && isSynced() && following) {
                setFollowing(false);
            }
            return false;
        });
        btnFollow.setOnClickListener(v -> {
            setFollowing(true);
            if (highlightedIndex >= 0) scrollToParagraph(highlightedIndex);
        });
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
        Layout layout = transcriptText.getLayout();
        if (layout == null) return;
        float textY = y - transcriptText.getTotalPaddingTop();
        if (textY < 0 || textY > layout.getHeight()) return; // metnin altındaki boşluk
        int offset = transcriptText.getOffsetForPosition(x, y);
        int index = formatted.paragraphIndexAt(offset);
        if (index < 0 || index >= transcript.paragraphs.size()) return;
        long startMs = transcript.paragraphs.get(index).startMs;
        if (startMs < 0) return;

        applyHighlight(index);
        setFollowing(true);
        if (isCurrent) {
            seekTo(startMs);
            // "Tekrar dinle" ile aynı sıra: önce konum, çalmıyorsa ardından TOGGLE.
            if (!isPlaying) toggle(this);
        } else {
            pendingSeekMs = startMs;
            startEpisode();
        }
    }

    /**
     * Çalan paragrafı vurgular; vurgu yalnız paragraf değişince yenilenir.
     * @param forceScroll true ⇒ paragraf değişmese de (ilk gösterim) takip açıksa kaydırılır.
     */
    private void updateHighlight(boolean forceScroll) {
        if (!isSynced()) return;
        long pos = isCurrent ? positionMs : savedPositionMs;
        int index = transcript.indexAt(pos);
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
        if (index < 0 || index >= formatted.paragraphCount()) return;
        int start = Math.min(formatted.paragraphStart(index), text.length());
        int end = Math.min(formatted.paragraphEnd(index), text.length());
        if (start >= end) return;
        highlightBgSpan = new TranscriptFormatter.ParagraphHighlightSpan(this);
        text.setSpan(highlightBgSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Paragrafın ilk satırını görünür alanın üst üçte birine yumuşak kaydırır. */
    private void scrollToParagraph(int index) {
        if (formatted == null || transcriptScroll.getVisibility() != View.VISIBLE) return;
        transcriptText.post(() -> {
            Layout layout = transcriptText.getLayout();
            if (layout == null || formatted == null || index >= formatted.paragraphCount()) return;
            int offset = Math.min(formatted.paragraphStart(index), transcriptText.getText().length());
            int line = layout.getLineForOffset(offset);
            int y = transcriptText.getTop() + transcriptText.getTotalPaddingTop() + layout.getLineTop(line);
            int target = Math.max(0, y - transcriptScroll.getHeight() / 6);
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
        relisten.setOnClickListener(v -> {
            dialog.dismiss();
            if (hidden) setTranscriptVisible(true);
            transcriptScroll.scrollTo(0, 0);
            setFollowing(true);
            relistenFromStart();
        });
        next.setVisibility(View.GONE);
        findNextEpisode(nextEp -> {
            if (nextEp == null) return;
            next.setVisibility(View.VISIBLE);
            next.setOnClickListener(v -> {
                dialog.dismiss();
                startActivity(intent(this, showId, nextEp.id, true));
                finish();
            });
        });
        dialog.setContentView(content);
        dialog.show();
    }

    /** P1: önce başa sar (SEEK_TO 0), çalmıyorsa ardından TOGGLE. Bölüm etkin değilse baştan başlatır. */
    private void relistenFromStart() {
        if (!isCurrent) {
            startEpisode();
            return;
        }
        seekTo(0L);
        if (!isPlaying) toggle(this);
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
