package com.example.radio_timer;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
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
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.core.widget.NestedScrollView;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.slider.Slider;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Faz B2 S13–S16: podcast oynatıcısı (senkron metin + kontroller), {@code view_player_podcast.xml} üzerinde.
 * Oynatıcı sayfası ({@link PlayerSheetController}) barındırır (Faz B3 C9: PlayerActivity artık trampolin). Bütün bağlamalar {@code root.findViewById} ile (kimlikler "pod" önekli, A5-92).
 * <ul>
 *   <li>Durumu kendisi gözlemez: host kendi {@link PlaybackStateStore} gözlemcisinden {@link #bind} çağırır.</li>
 *   <li>Gösterilen bölüm değişkendir: {@link #setEpisode} tam sıfırlar, {@code episodeToken} bayat geri
 *       çağrıları atar (A5-93/94).</li>
 *   <li>Kredi Snackbar'ını yalnız host gösterir; tamamlanma başlığındaki kredi {@code lastCreditId}
 *       farkından hesaplanır (A5-97).</li>
 *   <li>Yaşam döngüsü host'un {@link DefaultLifecycleObserver}'ı; döndürme/süreç ölümü SavedStateRegistry ile.</li>
 * </ul>
 */
final class PodcastPlayerController implements DefaultLifecycleObserver {

    /** Ekran sahibinin sağladıkları. */
    interface Host {
        /** Bölüm akışta da bulunamadı (sayfa: küçült + Snackbar). */
        void onEpisodeMissing();

        /** Oynatıcı şu an kullanıcıya görünür mü (tamamlanma sayfası yalnız görünürken açılır). */
        boolean isPlayerVisible();

        /** Metin seçimi (ActionMode) açıldı/kapandı (A5-103). */
        void onSelectionModeChanged(boolean active);
    }

    static final int MENU_TEXT_BIGGER = 101;
    static final int MENU_TEXT_SMALLER = 102;
    static final int MENU_TRANSCRIPT = 103;
    static final int MENU_WEB = 104;
    static final int MENU_NOTEBOOK = 105;
    static final int MENU_INBOX = 106;

    private static final String SAVED_KEY = "podcast_player";
    private static final String STATE_FOLLOWING = "following";
    private static final String STATE_AUTO_NOTE_EXPANDED = "auto_note_expanded";
    private static final String STATE_SHOW_ID = "show_id";
    private static final String STATE_EPISODE_ID = "episode_id";

    private static final long SEEK_STEP_MS = 10_000L;
    private static final long AUTOPLAY_WAIT_MS = 700L;
    private static final int TEXT_SP_MIN = 14;
    private static final int TEXT_SP_MAX = 24;
    private static final int TEXT_SP_STEP = 2;
    private static final int MAX_CREDITS_PER_DAY = 2;
    private static final long PROGRESS_MIN_DURATION_MS = 10 * 60_000L;
    private static final long AUTO_SCROLL_GUARD_MS = 800L;
    private static final long LAYOUT_SCROLL_GUARD_MS = 400L;
    private static final int COMPACT_HEIGHT_DP = 500;
    private static final float DISABLED_ALPHA = 0.38f;
    private static final long RESTORE_GUARD_MS = 5000L;
    private static final float[] SPEEDS = {0.75f, 0.9f, 1f, 1.25f};
    private static final int[] SPEED_LABELS = {R.string.speed_0_75, R.string.speed_0_9, R.string.speed_1,
            R.string.speed_1_25};

    private final AppCompatActivity activity;
    private final View root;
    private final Host host;
    private final PreferenceHelper preferenceHelper;
    private final Handler handler = new Handler(Looper.getMainLooper());

    // Görünümler
    private final View header;
    private final TextView titleText;
    private final TextView todayText;
    private final View tipBanner;
    private final View transcriptInfoBar;
    private final View syncHint;
    private final TextView syncHintText;
    private final View autoNoteIcon;
    private final TextView autoNote;
    private final NestedScrollView transcriptScroll;
    private final TextView transcriptText;
    private final MaterialButton btnFollow;
    private final LinearLayout transcriptState;
    private final CircularProgressIndicator transcriptProgress;
    private final TextView transcriptStateText;
    private final MaterialButton transcriptStateButton;
    private final View controlsPanel;
    private final TextView playerStatus;
    private final TextView episodeProgressText;
    private final TextView positionText;
    private final TextView durationText;
    private final Slider seekSlider;
    private final MaterialButton btnSpeed;
    private final MaterialButton btnReplay;
    private final MaterialButton btnPlay;
    private final MaterialButton btnForward;
    private final MaterialButton btnSleep;
    private final TranscriptSelectionCallback selectionCallback;
    @Nullable private final AccessibilityManager accessibilityManager;

    // Bölüm
    @Nullable private String showId;
    @Nullable private String episodeId;
    @Nullable private Episode episode;
    /** A5-94: her setEpisode'da artar; geri çağrılar yakaladıkları değerle karşılaştırır. */
    private int episodeToken = 0;
    private boolean destroyed = false;

    // Metin
    @Nullable private Transcript transcript;
    @Nullable private TranscriptFormatter.Result formatted;
    private boolean transcriptLoading = false;
    private boolean transcriptFailed = false;
    private boolean transcriptNetworkError = false;
    private boolean transcriptNotReady = false;
    private boolean autoNoteExpanded = false;
    private int highlightedIndex = -1;
    private boolean following = true;
    @Nullable private Object highlightBgSpan;
    private long highlightTargetMs = -1L;
    private boolean targetSeenCurrent = false;
    private boolean seekPendingSnackShown = false;
    private int autoScrollTarget = -1;
    private long ignoreScrollUntil = 0L;
    private final Runnable clearAutoScroll = this::onAutoScrollGuardEnd;
    /** V7-05: yarıda kesilen otomatik kaydırma için tek seferlik yerleşme denetimi yapıldı mı. */
    private boolean settleRetried = false;
    private boolean restoreGuard = false;
    private final Runnable clearRestoreGuard = () -> restoreGuard = false;
    private int a11yCurrentId = 0;
    private int a11yPrevId = 0;
    private int a11yNextId = 0;
    private boolean compactHeight = false;
    private boolean touchHadSelection = false;
    private boolean selectionActive = false;
    private final AccessibilityManager.TouchExplorationStateChangeListener touchExplorationListener =
            enabled -> renderSyncNotes();
    private boolean listenersRegistered = false;

    // Kredi / tamamlanma
    private long sessionCreditMs = 0L;
    /** A5-97: bölüm etkin ve tamamlanmamışken görülen son kredi kimliği (tüketmeden karşılaştırılır). */
    @Nullable private String creditIdAtStart;
    @Nullable private BottomSheetDialog doneDialog;
    @Nullable private TextView doneTitle;
    @Nullable private PopupMenu speedMenu;

    // Servisten gelen son durum
    private boolean isCurrent = false;
    private boolean isPlaying = false;
    @Nullable private String playerState;
    private boolean otherMediaPlaying = false;
    private long positionMs = 0L;
    private long durationMs = 0L;
    private long pendingCreditMs = -1L;
    private boolean creditBlocked = false;
    private long coveredMs = 0L;
    private long sleepRemainingMs = 0L;
    private float currentSpeed = 1f;
    @Nullable private String lastStatusText;
    @Nullable private String retryText;

    // Kayıtlı durum
    private long savedPositionMs = 0L;
    private int creditsToday = 0;

    private boolean userSeeking = false;
    private boolean updatingSlider = false;
    private boolean autoplayPending = false;
    /** V7-05: dokun-atla hedefinin kurulduğu an; hedef konum yetişmezse bu süreden sonra bırakılır. */
    private long highlightTargetSetAt = 0L;
    private static final long HIGHLIGHT_TARGET_TOLERANCE_MS = 1_500L;
    private static final long HIGHLIGHT_TARGET_TIMEOUT_MS = 4_000L;
    private boolean receivedState = false;
    private final Runnable autoplayTimeout = this::resolveAutoplay;

    PodcastPlayerController(@NonNull AppCompatActivity activity, @NonNull View root, @NonNull Host host) {
        this.activity = activity;
        this.root = root;
        this.host = host;
        preferenceHelper = new PreferenceHelper(activity);

        header = root.findViewById(R.id.podHeader);
        titleText = root.findViewById(R.id.podEpisodeTitle);
        todayText = root.findViewById(R.id.podToday);
        tipBanner = root.findViewById(R.id.podTipBanner);
        transcriptInfoBar = root.findViewById(R.id.podInfoBar);
        syncHint = root.findViewById(R.id.podSyncHint);
        syncHintText = root.findViewById(R.id.podSyncHintText);
        autoNoteIcon = root.findViewById(R.id.podAutoNoteIcon);
        autoNote = root.findViewById(R.id.podAutoNote);
        transcriptScroll = root.findViewById(R.id.podScroll);
        transcriptText = root.findViewById(R.id.podTranscriptText);
        btnFollow = root.findViewById(R.id.podFollow);
        transcriptState = root.findViewById(R.id.podTranscriptState);
        transcriptProgress = root.findViewById(R.id.podTranscriptProgress);
        transcriptStateText = root.findViewById(R.id.podTranscriptStateText);
        transcriptStateButton = root.findViewById(R.id.podTranscriptStateButton);
        controlsPanel = root.findViewById(R.id.podControls);
        playerStatus = root.findViewById(R.id.podStatus);
        episodeProgressText = root.findViewById(R.id.podProgressText);
        positionText = root.findViewById(R.id.podPosition);
        durationText = root.findViewById(R.id.podDuration);
        seekSlider = root.findViewById(R.id.podSeek);
        btnSpeed = root.findViewById(R.id.podSpeed);
        btnReplay = root.findViewById(R.id.podReplay);
        btnPlay = root.findViewById(R.id.podPlay);
        btnForward = root.findViewById(R.id.podForward);
        btnSleep = root.findViewById(R.id.podSleep);
        accessibilityManager = (AccessibilityManager) activity.getSystemService(Context.ACCESSIBILITY_SERVICE);

        root.findViewById(R.id.podSyncHintDismiss).setOnClickListener(v -> {
            preferenceHelper.setSyncHintDismissed();
            renderSyncNotes();
        });
        autoNote.setOnClickListener(v -> toggleAutoNote());
        autoNoteIcon.setOnClickListener(v -> toggleAutoNote());
        root.findViewById(R.id.podTipDismiss).setOnClickListener(v -> dismissTip());
        root.findViewById(R.id.podTipHideText).setOnClickListener(v -> setTranscriptVisible(false));

        selectionCallback = new TranscriptSelectionCallback(transcriptText, this::currentPositionMs);
        selectionCallback.setModeListener(active -> {
            selectionActive = active;
            host.onSelectionModeChanged(active);
        });
        selectionCallback.setListener(this::onAddWord);
        transcriptText.setCustomSelectionActionModeCallback(selectionCallback);
        transcriptText.setContentDescription(null);
        ViewCompat.setAccessibilityHeading(titleText, true);

        applyLayoutForConfiguration();
        applyTextSize();
        setupSyncedTranscript();

        btnPlay.setOnClickListener(v -> onPlayClicked());
        btnReplay.setOnClickListener(v -> seekBy(-SEEK_STEP_MS));
        btnForward.setOnClickListener(v -> seekBy(SEEK_STEP_MS));
        btnSpeed.setOnClickListener(this::showSpeedMenu);
        btnSleep.setOnClickListener(v -> MiniPlayerController.showSleepDialog(activity,
                isCurrent && playerState != null ? playerState : RadioService.STATE_IDLE, sleepRemainingMs, true));
        setupSlider();
        renderSpeed(preferenceHelper.getPodcastSpeed());
        renderSleep();

        // Döndürme / süreç ölümü: takip ve gösterilen bölüm (A5-95)
        Bundle saved = activity.getSavedStateRegistry().consumeRestoredStateForKey(SAVED_KEY);
        activity.getSavedStateRegistry().registerSavedStateProvider(SAVED_KEY, this::saveState);
        if (saved != null) {
            following = saved.getBoolean(STATE_FOLLOWING, true);
            autoNoteExpanded = saved.getBoolean(STATE_AUTO_NOTE_EXPANDED, false);
            if (following) {
                restoreGuard = true;
                handler.postDelayed(clearRestoreGuard, RESTORE_GUARD_MS);
            }
            String s = saved.getString(STATE_SHOW_ID);
            String e = saved.getString(STATE_EPISODE_ID);
            if (s != null && e != null) applyEpisode(s, e, false, true);
        }

        renderTranscriptArea();
        renderControls();
        activity.getLifecycle().addObserver(this);
    }

    @NonNull
    private Bundle saveState() {
        Bundle b = new Bundle();
        b.putBoolean(STATE_FOLLOWING, following);
        b.putBoolean(STATE_AUTO_NOTE_EXPANDED, autoNoteExpanded);
        if (showId != null && episodeId != null) {
            b.putString(STATE_SHOW_ID, showId);
            b.putString(STATE_EPISODE_ID, episodeId);
        }
        return b;
    }

    // ===== Dış arayüz =====

    @Nullable
    String getShowId() {
        return showId;
    }

    @Nullable
    String getEpisodeId() {
        return episodeId;
    }

    /** Snackbar çapası: kontrol panelinin üstü. */
    @NonNull
    View snackbarAnchor() {
        return controlsPanel;
    }

    /** TalkBack'in açılışta odaklanacağı yer. */
    @NonNull
    View getHeader() {
        return header;
    }

    boolean isSelectionActive() {
        return selectionActive;
    }

    /**
     * Faz B3 C2 (V6-08): bildirimden / OPEN ile açılışta takip açık gelir ve çalan paragrafa programatik
     * kaydırılır (kullanıcının önceki kaydırması bu açılışı bağlamaz).
     */
    void resumeFollowing() {
        if (!following) setFollowing(true);
        if (highlightedIndex >= 0) {
            scrollToParagraph(highlightedIndex);
        } else {
            updateHighlight(true);
        }
    }

    void toggleTranscript() {
        setTranscriptVisible(!preferenceHelper.isTranscriptVisible());
    }

    /** S8 / A5-98: sayfa daraltılmışken durum satırı canlı bölge olmasın (mini ile iki kez okunmasın). */
    void setLiveRegionActive(boolean active) {
        ViewCompat.setAccessibilityLiveRegion(playerStatus, active
                ? ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE : ViewCompat.ACCESSIBILITY_LIVE_REGION_NONE);
    }

    /** Açık açılır menüleri kapatır (sayfa küçülünce / mod değişince). */
    void dismissPopups() {
        if (speedMenu != null) {
            speedMenu.dismiss();
            speedMenu = null;
        }
    }

    /**
     * Gösterilen bölümü değiştirir (A5-93). Aynı bölümse yalnız autoplay işlenir; değilse bütün durum
     * sıfırlanır ve bölüm/metin yeniden yüklenir. null ⇒ bekleyen geri çağrılar geçersiz kalır.
     * @param autoplay true: ilk taze yayında bölüm etkin değilse başlatılır, duraklatılmışsa devam ettirilir
     *                 (A5-96 soğuk açılış kuralı; yalnız yeni açılışta).
     */
    void setEpisode(@Nullable String showId, @Nullable String episodeId, boolean autoplay) {
        applyEpisode(showId, episodeId, autoplay, false);
    }

    private void applyEpisode(@Nullable String newShow, @Nullable String newEpisode, boolean autoplay,
                              boolean restoring) {
        boolean same = Objects.equals(newEpisode, episodeId) && Objects.equals(newShow, showId);
        if (!same) {
            resetForEpisode(restoring);
            showId = newShow;
            episodeId = newEpisode;
            if (newShow != null && newEpisode != null) {
                loadEpisode();
                loadStates();
            }
            renderTranscriptArea();
            renderControls();
            renderHeader();
        }
        if (autoplay && newEpisode != null) {
            autoplayPending = true;
            handler.removeCallbacks(autoplayTimeout);
            if (activity.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
                handler.postDelayed(autoplayTimeout, AUTOPLAY_WAIT_MS);
            }
        }
    }

    /** A5-93: setEpisode tam sıfırlaması. */
    private void resetForEpisode(boolean restoring) {
        episodeToken++;
        dismissDoneDialog();
        dismissPopups();
        removeA11yActions();
        handler.removeCallbacks(autoplayTimeout);
        autoplayPending = false;
        episode = null;
        transcript = null;
        formatted = null;
        transcriptLoading = false;
        transcriptFailed = false;
        transcriptNetworkError = false;
        transcriptNotReady = false;
        highlightedIndex = -1;
        highlightBgSpan = null;
        highlightTargetMs = -1L;
        targetSeenCurrent = false;
        seekPendingSnackShown = false;
        selectionCallback.setResult(null);
        guardLayoutScroll();
        transcriptText.setText("");
        if (!restoring) {
            transcriptScroll.scrollTo(0, 0);
            following = true;
            autoNoteExpanded = false;
        }
        isCurrent = false;
        isPlaying = false;
        playerState = null;
        otherMediaPlaying = false;
        positionMs = 0L;
        durationMs = 0L;
        pendingCreditMs = -1L;
        creditBlocked = false;
        coveredMs = 0L;
        sessionCreditMs = 0L;
        creditIdAtStart = null;
        savedPositionMs = 0L;
        creditsToday = 0;
        lastStatusText = null;
        retryText = null;
        titleText.setText("");
        tipBanner.setVisibility(View.GONE);
        btnFollow.setVisibility(View.GONE);
    }

    // ===== Yaşam döngüsü =====

    @Override
    public void onResume(@NonNull LifecycleOwner owner) {
        listenersRegistered = true;
        receivedState = false;
        if (autoplayPending) handler.postDelayed(autoplayTimeout, AUTOPLAY_WAIT_MS);
        if (accessibilityManager != null) {
            accessibilityManager.addTouchExplorationStateChangeListener(touchExplorationListener);
        }
        renderSyncNotes();
        if (episodeId != null) loadStates();
    }

    @Override
    public void onPause(@NonNull LifecycleOwner owner) {
        if (!listenersRegistered) return;
        listenersRegistered = false;
        if (accessibilityManager != null) {
            accessibilityManager.removeTouchExplorationStateChangeListener(touchExplorationListener);
        }
        handler.removeCallbacks(autoplayTimeout);
    }

    @Override
    public void onDestroy(@NonNull LifecycleOwner owner) {
        destroyed = true;
        handler.removeCallbacksAndMessages(null);
        removeA11yActions();
        dismissDoneDialog();
        dismissPopups();
        if (accessibilityManager != null) {
            accessibilityManager.removeTouchExplorationStateChangeListener(touchExplorationListener);
        }
    }

    // ===== Veri =====

    private boolean stale(int token) {
        return destroyed || token != episodeToken;
    }

    private void loadEpisode() {
        if (episodeId == null) return;
        Episode cached = PodcastRepository.get(activity).findCached(episodeId);
        if (cached != null) {
            bindEpisode(cached);
            return;
        }
        loadEpisodeFromFeed(false);
    }

    private void loadEpisodeFromFeed(boolean force) {
        final String show = showId;
        final String id = episodeId;
        if (show == null || id == null) return;
        final int token = episodeToken;
        PodcastRepository.get(activity).loadEpisodes(show, force, (data, fromCache, error) -> {
            if (stale(token) || episode != null) return;
            Episode found = findIn(data, id);
            if (found != null) {
                bindEpisode(found);
            } else if (fromCache && error == null) {
                if (!force) loadEpisodeFromFeed(true);
            } else {
                host.onEpisodeMissing();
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
        if (durationMs <= 0) durationMs = e.durationMs;
        // G2: alçak ekranda tek seferlik ipucu gösterilmez.
        tipBanner.setVisibility(preferenceHelper.wasTranscriptTipShown() || compactHeight ? View.GONE : View.VISIBLE);
        renderHeader();
        loadTranscript();
        renderControls();
    }

    private void renderHeader() {
        String title = episode != null ? episode.title : "";
        if (!title.contentEquals(titleText.getText())) titleText.setText(title);
        header.setContentDescription(activity.getString(R.string.cd_pod_header, title, todayText.getText()));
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
        final int token = episodeToken;
        PodcastRepository.get(activity).loadTranscript(episode, (data, fromCache, error) -> {
            if (stale(token)) return;
            transcriptLoading = false;
            if (data != null && data.paragraphs != null && !data.paragraphs.isEmpty()) {
                transcript = data;
                // Renkler palet temasından: her zaman Activity context'i (CLAUDE.md, A5-98)
                TranscriptFormatter.Result result = TranscriptFormatter.format(activity, data);
                formatted = result;
                highlightedIndex = -1;
                highlightBgSpan = null;
                selectionCallback.setResult(result);
                guardLayoutScroll();
                transcriptText.setText(result.text, TextView.BufferType.SPANNABLE);
                transcriptText.post(() -> {
                    if (!stale(token)) updateHighlight(true);
                });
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
        final String id = episodeId;
        if (id == null) return;
        final int token = episodeToken;
        PodcastRepository.get(activity).loadStates((data, fromCache, error) -> {
            if (stale(token) || data == null) return;
            EpisodeState st = data.get(id);
            if (st != null) {
                savedPositionMs = st.positionMs;
                creditsToday = st.creditsToday;
                if (durationMs <= 0 && st.durationMs > 0) durationMs = st.durationMs;
            }
            renderControls();
        });
    }

    // ===== Servis durumu =====

    /** Host'un gözlemcisinden: servis anlık görüntüsü. */
    void bind(@NonNull PlaybackSnapshot snapshot) {
        if (!snapshot.hasServiceState()) return;
        boolean resumedNow = activity.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED);
        boolean first = resumedNow && !receivedState;
        if (resumedNow) receivedState = true;

        long played = snapshot.getMillisPlayed();
        long goal = snapshot.getDailyGoal();
        if (goal <= 0) goal = preferenceHelper.getGoalFor(DateKeys.today());
        String today = activity.getString(R.string.player_today,
                TimeFormatter.formatShort(played), TimeFormatter.formatGoal(goal));
        if (!today.contentEquals(todayText.getText())) {
            todayText.setText(today);
            renderHeader();
        }
        if (episodeId == null) return;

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
                // K9 telafisi: bağlanırken anlık position_ms=0 yayını konumu zıplatmasın.
                pos = previousState != null ? positionMs
                        : EpisodeProgressMath.resumePosition(savedPositionMs, durationMs);
            }
            positionMs = pos;
            long d = snapshot.getDurationMs();
            if (d > 0) durationMs = d;
            pendingCreditMs = snapshot.getPendingCreditMs();
            coveredMs = snapshot.getCoveredMs();
            creditBlocked = RadioService.CREDIT_BLOCKED_LIMIT.equals(snapshot.getCreditBlocked());
            float speed = snapshot.getSpeed();
            renderSpeed(speed > 0f ? speed : preferenceHelper.getPodcastSpeed());
            retryText = PlaybackLabels.retryLabel(activity, snapshot);
            sleepRemainingMs = Math.max(0L, snapshot.getSleepRemainingMs());
        } else {
            isPlaying = false;
            playerState = null;
            coveredMs = 0L;
            retryText = null;
            sleepRemainingMs = 0L;
        }
        updateHighlightTarget();

        // A5-97 / V6-02: oturum kredisi tüketmeden. Başlangıç kimliği yalnız oturum başında (bölüm etkin olunca
        // ya da tamamlanmış bölüm yeniden başlayınca) yakalanır; oturum içinde gelen kredi (son 30 sn'de, bitmeden
        // de gelebilir) tamamlanma başlığında gösterilir.
        String creditId = snapshot.getLastCreditId();
        boolean sessionStart = isCurrent && (previousState == null
                || (RadioService.STATE_COMPLETED.equals(previousState)
                && !RadioService.STATE_COMPLETED.equals(playerState)));
        if (sessionStart) {
            creditIdAtStart = creditId;
            sessionCreditMs = 0L;
        } else if (isCurrent && creditId != null && !creditId.equals(creditIdAtStart)
                && creditId.startsWith(episodeId) && snapshot.getLastCreditMs() > 0) {
            sessionCreditMs = snapshot.getLastCreditMs();
            creditIdAtStart = creditId;
            loadStates();
            if (doneDialog != null && doneDialog.isShowing() && doneTitle != null) {
                doneTitle.setText(activity.getString(R.string.credit_added,
                        TimeFormatter.formatShort(sessionCreditMs)));
            }
        }

        // P1: tamamlanma sayfası yalnız bu bölüm COMPLETED'e geçtiğinde (oynatıcı görünürken).
        if (isCurrent && RadioService.STATE_COMPLETED.equals(playerState)
                && previousState != null && !RadioService.STATE_COMPLETED.equals(previousState)) {
            if (host.isPlayerVisible()) showDoneSheet(played, goal);
        }

        if (first && autoplayPending) resolveAutoplay();
        renderSleep();
        renderControls();
        updateHighlight(false);
    }

    /**
     * Autoplay: bu bölüm çalıyorsa dokunma; değilse her zaman kimlikli PLAY_EPISODE (V6-01). TOGGLE gönderilmez:
     * bayat bir "duraklatıldı" görüntüsünde oturumsuz servis TOGGLE'ı son istasyonla çalıyordu. Servis aynı
     * bölümde PLAY_EPISODE'u "duraklatılmışsa devam, çalıyorsa dokunma" olarak işler; oturum yoksa kaldığı
     * yerden başlatır.
     */
    private void resolveAutoplay() {
        handler.removeCallbacks(autoplayTimeout);
        if (!autoplayPending || episodeId == null) return;
        autoplayPending = false;
        if (isCurrent && isPlaying) return;
        startEpisodeAt(-1L);
    }

    private void startEpisodeAt(long seekToMs) {
        if (showId == null || episodeId == null) return;
        if (otherMediaPlaying) {
            snack(activity.getString(R.string.stopped_radio), Snackbar.LENGTH_SHORT);
        }
        PlaybackCommands.playEpisode(activity, showId, episodeId, seekToMs);
    }

    private void snack(@NonNull CharSequence text, int duration) {
        Snackbar bar = Snackbar.make(controlsPanel, text, duration);
        bar.setAnchorView(controlsPanel);
        bar.show();
    }

    private long currentPositionMs() {
        if (isCurrent) return positionMs;
        long dur = durationMs > 0 ? durationMs : (episode != null ? episode.durationMs : 0L);
        return EpisodeProgressMath.resumePosition(savedPositionMs, dur);
    }

    private boolean isSessionAlive() {
        return isCurrent && playerState != null && !RadioService.STATE_IDLE.equals(playerState);
    }

    /**
     * V7-01: sayfa bölümü boşta gösterirken (kapatma Snackbar'ı bitti, servis STOP süresini dolduruyor) eski
     * "çalıyor/duraklatıldı" durumu kalmasın; ▶ kimlikli PLAY_EPISODE göndersin (oturumsuz TOGGLE son istasyonu
     * çalıyordu). Konum korunur.
     */
    void markIdle() {
        handler.removeCallbacks(autoplayTimeout);
        autoplayPending = false;
        isCurrent = false;
        isPlaying = false;
        playerState = null;
        otherMediaPlaying = false;
        retryText = null;
        sleepRemainingMs = 0L;
        if (positionMs > 0) savedPositionMs = positionMs;
        renderSleep();
        renderControls();
        updateHighlight(false);
    }

    // ===== Kontroller =====

    private void onPlayClicked() {
        // V6-10: idle yayını da bölüm kimliğini taşır; oturumsuz serviste TOGGLE son istasyonu çalar.
        if (isSessionAlive()) {
            PlaybackCommands.toggle(activity);
        } else {
            startEpisodeAt(-1L);
        }
    }

    private void seekBy(long deltaMs) {
        if (!isCurrent) return;
        PlaybackCommands.startServiceSafe(activity, new Intent(activity, RadioService.class)
                .setAction(RadioService.ACTION_SEEK)
                .putExtra(RadioService.EXTRA_SEEK_DELTA_MS, deltaMs));
    }

    private void seekTo(long ms) {
        if (!isCurrent) return;
        // V7-21: kaydırıcı izin ucunun sağındaki dokunuş tam süreye sıkışıyordu ⇒ son 5 sn'ye sınırla.
        long dur = durationMs > 0 ? durationMs : (episode != null ? episode.durationMs : 0L);
        ms = EpisodeProgressMath.clampSeekTarget(ms, dur);
        PlaybackCommands.startServiceSafe(activity, new Intent(activity, RadioService.class)
                .setAction(RadioService.ACTION_SEEK)
                .putExtra(RadioService.EXTRA_SEEK_TO_MS, ms));
    }

    /** K7: tek komutla "atla + çal" (SEEK + play=true); oturum yoksa PLAY_EPISODE(seek_to_ms) (G1). */
    private void seekAndPlay(long ms) {
        if (showId == null || episodeId == null) return;
        if (!isSessionAlive()) {
            startEpisodeAt(ms);
            return;
        }
        PlaybackCommands.startForegroundCompat(activity, new Intent(activity, RadioService.class)
                .setAction(RadioService.ACTION_SEEK)
                .putExtra(RadioService.EXTRA_SHOW_ID, showId)
                .putExtra(RadioService.EXTRA_EPISODE_ID, episodeId)
                .putExtra(RadioService.EXTRA_SEEK_TO_MS, ms)
                .putExtra(RadioService.EXTRA_PLAY, true));
    }

    private long lastSliderSeekMs = -1L;
    private long lastSliderSeekAt;
    private boolean sliderTouching;
    private boolean touchSeekPending;

    @SuppressLint("ClickableViewAccessibility") // dinleyici yalnız gözler (false döner), tıklama Slider'da
    private void setupSlider() {
        seekSlider.setLabelFormatter(value -> TimeFormatter.formatMinSec((long) (value * 1000L)));
        seekSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (updatingSlider || !fromUser) return;
            positionText.setText(TimeFormatter.formatMinSec((long) (value * 1000L)));
            // v1.7.1: dokunuş sürerken (iniş anı dahil) atlanmaz; parmak kalkınca tek SEEK gider.
            if (sliderTouching || userSeeking) {
                touchSeekPending = true;
                return;
            }
            seekFromSlider((long) (value * 1000L));
        });
        seekSlider.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                sliderTouching = true;
                touchSeekPending = false;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                // Slider kendi UP işlemesini (değer + onStopTrackingTouch) bu dinleyiciden sonra yapar.
                v.post(() -> {
                    sliderTouching = false;
                    if (touchSeekPending) {
                        touchSeekPending = false;
                        seekFromSlider((long) (seekSlider.getValue() * 1000L));
                    }
                });
            }
            return false;
        });
        seekSlider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider slider) {
                userSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider slider) {
                userSeeking = false;
                if (sliderTouching) {
                    touchSeekPending = true;
                } else {
                    seekFromSlider((long) (slider.getValue() * 1000L));
                }
            }
        });
    }

    /**
     * v1.7.1: kaydırıcı aynı dokunuş için hem onChange hem onStopTrackingTouch ile atlayabiliyordu (çift SEEK).
     * Aynı hedef 1 sn içinde ikinci kez gönderilmez; klavye/TalkBack adımları farklı hedef olduğu için geçer.
     */
    private void seekFromSlider(long ms) {
        long now = SystemClock.elapsedRealtime();
        if (ms == lastSliderSeekMs && now - lastSliderSeekAt < 1000L) return;
        lastSliderSeekMs = ms;
        lastSliderSeekAt = now;
        seekTo(ms);
    }

    private static int speedIndex(float speed) {
        int best = 2;
        for (int i = 0; i < SPEEDS.length; i++) {
            if (Math.abs(SPEEDS[i] - speed) < Math.abs(SPEEDS[best] - speed)) best = i;
        }
        return best;
    }

    /** S16: hız tek düğme "1× ▾". */
    private void renderSpeed(float speed) {
        int index = speedIndex(speed);
        if (currentSpeed == SPEEDS[index] && btnSpeed.getText().length() > 0) return;
        currentSpeed = SPEEDS[index];
        String label = activity.getString(SPEED_LABELS[index]);
        btnSpeed.setText(label);
        btnSpeed.setContentDescription(activity.getString(R.string.cd_speed_change, label));
    }

    private void showSpeedMenu(@NonNull View anchor) {
        dismissPopups();
        PopupMenu menu = new PopupMenu(activity, anchor);
        int checked = speedIndex(currentSpeed);
        for (int i = 0; i < SPEEDS.length; i++) {
            menu.getMenu().add(1, i, i, SPEED_LABELS[i]).setCheckable(true).setChecked(i == checked);
        }
        menu.getMenu().setGroupCheckable(1, true, true);
        menu.setOnMenuItemClickListener(item -> {
            int i = item.getItemId();
            if (i < 0 || i >= SPEEDS.length) return false;
            float speed = SPEEDS[i];
            preferenceHelper.setPodcastSpeed(speed);
            renderSpeed(speed);
            if (isCurrent) {
                PlaybackCommands.startServiceSafe(activity, new Intent(activity, RadioService.class)
                        .setAction(RadioService.ACTION_SET_SPEED)
                        .putExtra(RadioService.EXTRA_SPEED, speed));
            }
            return true;
        });
        menu.setOnDismissListener(m -> {
            if (speedMenu == m) speedMenu = null;
        });
        speedMenu = menu;
        menu.show();
    }

    /** S16: ☾ boşken yalnız simge, etkinken kalan süre. */
    private void renderSleep() {
        boolean session = isSessionAlive() && !RadioService.STATE_COMPLETED.equals(playerState);
        btnSleep.setEnabled(session);
        btnSleep.setAlpha(session ? 1f : DISABLED_ALPHA);
        if (session && sleepRemainingMs > 0) {
            String remaining = TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(sleepRemainingMs));
            if (!remaining.contentEquals(btnSleep.getText())) btnSleep.setText(remaining);
            btnSleep.setIconPadding(Math.round(4 * activity.getResources().getDisplayMetrics().density));
            btnSleep.setContentDescription(activity.getString(R.string.cd_sleep_remaining, remaining));
        } else {
            if (btnSleep.getText().length() > 0) btnSleep.setText("");
            btnSleep.setIconPadding(0);
            btnSleep.setContentDescription(activity.getString(R.string.cd_sleep_timer));
        }
    }

    private void renderControls() {
        long dur = durationMs > 0 ? durationMs : (episode != null ? episode.durationMs : 0L);
        long pos = currentPositionMs();

        boolean canSeek = isCurrent && dur > 0 && !RadioService.STATE_CONNECTING.equals(playerState);
        if (!userSeeking) {
            updatingSlider = true;
            float to = dur > 0 ? dur / 1000f : 1f;
            float value = Math.max(0f, Math.min(pos / 1000f, to));
            if (seekSlider.getValue() > to) seekSlider.setValue(0f);
            if (seekSlider.getValueTo() != to) seekSlider.setValueTo(to);
            seekSlider.setValue(value);
            updatingSlider = false;
            positionText.setText(TimeFormatter.formatMinSec(pos));
        }
        seekSlider.setEnabled(canSeek);
        ViewUpdates.setText(durationText, dur > 0 ? TimeFormatter.formatMinSec(dur) : "–:––");
        seekSlider.setContentDescription(activity.getString(R.string.cd_seek));
        ViewCompat.setStateDescription(seekSlider, activity.getString(R.string.seek_state,
                TimeFormatter.formatMinSec(pos), dur > 0 ? TimeFormatter.formatMinSec(dur) : "?"));

        btnReplay.setEnabled(canSeek);
        btnForward.setEnabled(canSeek);
        btnReplay.setAlpha(canSeek ? 1f : DISABLED_ALPHA);
        btnForward.setAlpha(canSeek ? 1f : DISABLED_ALPHA);
        btnPlay.setEnabled(episode != null);
        ViewUpdates.setIcon(btnPlay, isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        ViewUpdates.setContentDescription(btnPlay,
                activity.getString(isPlaying ? R.string.cd_pause : R.string.cd_play));

        String progress = progressLine(dur);
        renderStatus(dur, progress != null);
        renderProgress(progress);
    }

    @Nullable
    private String progressLine(long dur) {
        if (!isCurrent || dur <= PROGRESS_MIN_DURATION_MS) return null;
        if (RadioService.STATE_CONNECTING.equals(playerState)) return null;
        int pct = EpisodeProgressMath.progressPercentStep5(coveredMs, dur);
        if (creditBlocked || RadioService.STATE_COMPLETED.equals(playerState)) {
            return activity.getString(R.string.episode_progress_only, pct);
        }
        if (!EpisodeProgressMath.canStillComplete(coveredMs, dur, positionMs)) {
            return activity.getString(R.string.episode_progress_gap, pct);
        }
        long credit = pendingCreditMs > 0 ? pendingCreditMs : dur;
        return activity.getString(R.string.episode_progress, pct, TimeFormatter.formatShort(credit));
    }

    private void renderProgress(@Nullable String text) {
        if (text == null) {
            episodeProgressText.setVisibility(View.GONE);
            return;
        }
        if (!text.contentEquals(episodeProgressText.getText())) episodeProgressText.setText(text);
        episodeProgressText.setVisibility(View.VISIBLE);
    }

    private void renderStatus(long dur, boolean progressShown) {
        StringBuilder sb = new StringBuilder();
        if (isCurrent && playerState != null && !RadioService.STATE_IDLE.equals(playerState)) {
            sb.append(retryText != null ? retryText : activity.getString(PlaybackLabels.stateLabel(playerState)));
            if (RadioService.STATE_ERROR.equals(playerState)) {
                sb.append(' ').append(activity.getString(R.string.error_episode_hint));
            }
            sb.append('\n');
        }
        boolean pendingInProgress = progressShown && !creditBlocked
                && !RadioService.STATE_COMPLETED.equals(playerState);
        String credit = pendingInProgress || episodeId == null ? null : creditLine(dur);
        if (credit != null) sb.append(credit);
        String text = sb.toString().trim();
        if (!text.equals(lastStatusText)) {
            lastStatusText = text;
            playerStatus.setText(text);
        }
        playerStatus.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    @Nullable
    private String creditLine(long dur) {
        if (isCurrent) {
            if (creditBlocked) return activity.getString(R.string.credit_limit);
            if (RadioService.STATE_COMPLETED.equals(playerState)) {
                return pendingCreditMs > 0
                        ? activity.getString(R.string.credit_not_enough, TimeFormatter.formatShort(pendingCreditMs))
                        : null;
            }
            if (pendingCreditMs > 0) {
                return activity.getString(R.string.credit_pending, TimeFormatter.formatShort(pendingCreditMs));
            }
            if (pendingCreditMs == 0) return null;
        } else if (creditsToday >= MAX_CREDITS_PER_DAY) {
            return activity.getString(R.string.credit_limit);
        } else {
            // V7-04: oturumsuz, yarım kalmış bölümde "eklenecek" yerine kaldığın yer (mini ile tutarlı).
            long resume = EpisodeProgressMath.resumePosition(savedPositionMs, dur);
            if (resume > 0) {
                return activity.getString(R.string.episode_resume, TimeFormatter.formatMinSec(resume));
            }
        }
        if (dur > 0) return activity.getString(R.string.credit_pending, TimeFormatter.formatShort(dur));
        return activity.getString(R.string.credit_pending_unknown);
    }

    // ===== ⋮ menüsü (podcast maddeleri) =====

    /** S18: Yazı boyutu (A+/A−), Metni gizle/göster, Web'de aç (yalnız https). */
    void populateMenu(@NonNull Menu menu) {
        boolean visible = preferenceHelper.isTranscriptVisible();
        int current = clampTextSp(preferenceHelper.getTranscriptTextSp());
        if (visible) {
            menu.add(0, MENU_TEXT_BIGGER, 0, R.string.menu_text_bigger).setEnabled(current < TEXT_SP_MAX);
            menu.add(0, MENU_TEXT_SMALLER, 1, R.string.menu_text_smaller).setEnabled(current > TEXT_SP_MIN);
        }
        menu.add(0, MENU_TRANSCRIPT, 2, visible ? R.string.cd_transcript_hide : R.string.cd_transcript_show);
        String page = episode != null ? episode.pageUrl : null;
        if (page != null && page.startsWith("https://")) menu.add(0, MENU_WEB, 3, R.string.open_web);
        // Tur 6: kelime ekranları (yeni düğme yerine menü)
        menu.add(0, MENU_INBOX, 4, R.string.menu_inbox);
        menu.add(0, MENU_NOTEBOOK, 5, R.string.menu_notebook);
    }

    /** @param token menü açıldığındaki {@link #menuToken()}; bölüm değiştiyse madde yok sayılır. */
    boolean onMenuItem(int itemId, int token) {
        if (token != episodeToken) return true;
        switch (itemId) {
            case MENU_TEXT_BIGGER:
                changeTextSize(TEXT_SP_STEP);
                return true;
            case MENU_TEXT_SMALLER:
                changeTextSize(-TEXT_SP_STEP);
                return true;
            case MENU_TRANSCRIPT:
                toggleTranscript();
                return true;
            case MENU_WEB:
                if (episode != null && episode.pageUrl != null) openWeb(episode.pageUrl);
                return true;
            case MENU_INBOX:
                activity.startActivity(new android.content.Intent(activity, InboxActivity.class));
                return true;
            case MENU_NOTEBOOK:
                activity.startActivity(new android.content.Intent(activity, NotebookActivity.class));
                return true;
            default:
                return false;
        }
    }

    int menuToken() {
        return episodeToken;
    }

    // ===== Transkript =====

    private void toggleAutoNote() {
        autoNoteExpanded = !autoNoteExpanded;
        renderSyncNotes();
    }

    private void setTranscriptVisible(boolean visible) {
        preferenceHelper.setTranscriptVisible(visible);
        if (!visible) dismissTip();
        renderTranscriptArea();
    }

    private void dismissTip() {
        if (!preferenceHelper.wasTranscriptTipShown()) preferenceHelper.setTranscriptTipShown();
        tipBanner.setVisibility(View.GONE);
        renderSyncNotes();
    }

    private void renderSyncNotes() {
        boolean area = transcript != null && preferenceHelper.isTranscriptVisible()
                && transcriptScroll.getVisibility() == View.VISIBLE;
        boolean hint = area && !compactHeight && isSynced() && !preferenceHelper.isSyncHintDismissed()
                && tipBanner.getVisibility() != View.VISIBLE;
        boolean auto = area && transcript.autoGenerated;

        boolean changed = false;
        if (hint) {
            syncHintText.setText(isTouchExplorationOn() ? R.string.sync_hint_a11y : R.string.transcript_sync_hint_short);
            syncHintText.setContentDescription(isTouchExplorationOn() ? null
                    : activity.getString(R.string.transcript_sync_hint));
        }
        if (auto) {
            int maxLines = autoNoteExpanded ? Integer.MAX_VALUE : 1;
            if (autoNote.getMaxLines() != maxLines) changed = true;
            autoNote.setText(autoNoteExpanded ? R.string.transcript_auto_note : R.string.transcript_auto_short);
            autoNote.setContentDescription(PlaybackLabels.spoken(activity, autoNote.getText())); // V7-03
            autoNote.setMaxLines(maxLines);
            ViewCompat.replaceAccessibilityAction(autoNote,
                    AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                    activity.getString(autoNoteExpanded ? R.string.a11y_hide_detail : R.string.a11y_show_detail), null);
        }
        boolean noteAsIcon = hint && auto;
        changed |= setVisibility(syncHint, hint ? View.VISIBLE : View.GONE);
        changed |= setVisibility(autoNoteIcon, noteAsIcon ? View.VISIBLE : View.GONE);
        if (noteAsIcon) {
            autoNoteIcon.setContentDescription(activity.getString(R.string.transcript_auto_short) + ". "
                    + activity.getString(autoNoteExpanded ? R.string.a11y_hide_detail : R.string.a11y_show_detail));
        }
        changed |= setVisibility(autoNote, auto && (!noteAsIcon || autoNoteExpanded) ? View.VISIBLE : View.GONE);
        changed |= setVisibility(transcriptInfoBar, hint || auto ? View.VISIBLE : View.GONE);
        if (changed) {
            guardLayoutScroll();
            transcriptScroll.post(() -> {
                if (canAutoScroll()) updateHighlight(true);
            });
        }
    }

    /**
     * G2 + A4-96: alçak ekranda ipuçları gizlenir; yatayda metin solda, kontroller sağda (iki sütun),
     * başlık tek satır.
     */
    private void applyLayoutForConfiguration() {
        Configuration c = activity.getResources().getConfiguration();
        compactHeight = c.screenHeightDp < COMPACT_HEIGHT_DP;
        if (compactHeight) autoNote.setMinHeight(dp(32));
        if (c.orientation != Configuration.ORIENTATION_LANDSCAPE) return;
        titleText.setMaxLines(1);
        LinearLayout body = root.findViewById(R.id.podBody);
        body.setOrientation(LinearLayout.HORIZONTAL);
        View textColumn = root.findViewById(R.id.podTextColumn);
        textColumn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 3f));
        controlsPanel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 2f));
        // C4 (V6-25): kontrol sütunu üstten başlar (radyo görünümüyle tutarlı).
        if (controlsPanel instanceof LinearLayout) ((LinearLayout) controlsPanel).setGravity(Gravity.TOP);
        // C1 (V6-22): dar sağ sütunda hız ve uyku düğmelerine yer: orta grup sıkılaşır.
        setSize(btnPlay, 56, 4);
        setSize(btnReplay, 48, 0);
        setSize(btnForward, 48, 0);
        // V7-20: yatayda ▾ simgesi "×"i kesiyordu ve ☾ 48dp'nin altına sıkışıyordu: hız düğmesi simgesiz,
        // ☾ ile ⟳10 arasında boşluk.
        btnSpeed.setIcon(null);
        btnSpeed.setMinWidth(dp(64));
        btnSpeed.setMinimumWidth(dp(64));
        btnSpeed.setPaddingRelative(dp(12), btnSpeed.getPaddingTop(), dp(12), btnSpeed.getPaddingBottom());
        ViewGroup.MarginLayoutParams sleepLp = (ViewGroup.MarginLayoutParams) btnSleep.getLayoutParams();
        sleepLp.setMarginStart(dp(8));
        btnSleep.setLayoutParams(sleepLp);
        // V7-26: dar sütunda durum ile ilerleme yan yana kelimeyi harf ortasından bölüyordu ("Duraklatıld/ı"): alt alta.
        LinearLayout statusRow = root.findViewById(R.id.podStatusRow);
        statusRow.setOrientation(LinearLayout.VERTICAL);
        statusRow.setGravity(Gravity.CENTER_HORIZONTAL);
        playerStatus.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams progressLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        episodeProgressText.setLayoutParams(progressLp);
        episodeProgressText.setMaxWidth(Integer.MAX_VALUE);
        episodeProgressText.setGravity(Gravity.CENTER_HORIZONTAL);
    }

    private void setSize(@NonNull View v, int sizeDp, int marginHorizontalDp) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        lp.width = dp(sizeDp);
        lp.height = dp(sizeDp);
        lp.leftMargin = dp(marginHorizontalDp);
        lp.rightMargin = dp(marginHorizontalDp);
        lp.setMarginStart(dp(marginHorizontalDp));
        lp.setMarginEnd(dp(marginHorizontalDp));
        v.setLayoutParams(lp);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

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
        if (!visible) {
            showTranscriptState(false, activity.getString(R.string.transcript_hidden), R.string.transcript_show,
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
            showTranscriptState(true, activity.getString(R.string.transcript_loading), 0, null);
            return;
        }
        if (transcriptNetworkError) {
            showTranscriptState(false, activity.getString(R.string.transcript_load_error), R.string.feed_retry,
                    v -> loadTranscript());
            return;
        }
        if (transcriptNotReady) {
            showTranscriptState(false, activity.getString(R.string.transcript_not_ready), R.string.feed_retry,
                    v -> loadTranscript());
            return;
        }
        String page = episode != null ? episode.pageUrl : null;
        showTranscriptState(false, activity.getString(R.string.transcript_missing),
                page != null ? R.string.open_web : 0, page != null ? v -> openWeb(page) : null);
    }

    private void showTranscriptState(boolean loading, @NonNull String message, @StringRes int buttonRes,
                                     @Nullable View.OnClickListener onClick) {
        transcriptScroll.setVisibility(View.GONE);
        btnFollow.setVisibility(View.GONE);
        renderSyncNotes();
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

    private void openWeb(@NonNull String url) {
        if (!url.startsWith("https://")) return;
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException ignored) {
            // Tarayıcı yok.
        }
    }

    // ===== Senkron metin =====

    @SuppressLint("ClickableViewAccessibility")
    private void setupSyncedTranscript() {
        GestureDetector detector = new GestureDetector(activity, new GestureDetector.SimpleOnGestureListener() {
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
            if (ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                endAutoScroll();
                if (isSynced() && following) setFollowing(false);
            }
            return false;
        });
        transcriptScroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener)
                (v, scrollX, scrollY, oldScrollX, oldScrollY) -> onTranscriptScrolled(scrollY));
        // C2 (V6-08/24): boyut değişimi (sayfa açılışı, döndürme, yazı boyutu, ipucu şeridi) takibi bırakmaz;
        // takip açıksa vurgulu paragraf yeni yüksekliğe göre yeniden konumlanır.
        transcriptScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t == ob - ot && r - l == or - ol) return;
            guardLayoutScroll();
            if (canAutoScroll() && highlightedIndex >= 0) scrollToParagraph(highlightedIndex);
        });
        transcriptText.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t == ob - ot) return;
            guardLayoutScroll();
            if (canAutoScroll() && highlightedIndex >= 0) scrollToParagraph(highlightedIndex);
        });
        btnFollow.setOnClickListener(v -> {
            setFollowing(true);
            if (highlightedIndex >= 0) scrollToParagraph(highlightedIndex);
        });
    }

    private void onTranscriptScrolled(int scrollY) {
        if (autoScrollTarget >= 0) {
            if (scrollY == autoScrollTarget) endAutoScroll();
            return;
        }
        if (restoreGuard) return;
        // C2 (V6-08): yerleşim sırasında NestedScrollView'un kendi kaydırması (sınırlama, kayıtlı konumun geri
        // yüklenmesi) kullanıcı kaydırması değildir.
        if (transcriptScroll.isInLayout()) return;
        if (SystemClock.uptimeMillis() < ignoreScrollUntil) return;
        // V7-02: sayfa tam açık değilken (küçük, sürükleniyor, yerleşiyor) kullanıcı metni kaydıramaz;
        // metin yüklenip yerleşirken gelen kaydırmalar takibi bırakmaz.
        if (!host.isPlayerVisible()) return;
        if (isSynced() && following) setFollowing(false);
    }

    private void endAutoScroll() {
        autoScrollTarget = -1;
        settleRetried = false;
        handler.removeCallbacks(clearAutoScroll);
    }

    /**
     * V7-05: otomatik kaydırmanın koruma süresi bitti. Hedefe varılamadıysa (ör. metin seçilebilir olduğu için
     * ilk dokunuşta imleci görünür yapan sistem kaydırması animasyonu kesti) takip açıkken bir kez daha kaydırır.
     */
    private void onAutoScrollGuardEnd() {
        int target = autoScrollTarget;
        autoScrollTarget = -1;
        boolean missed = target >= 0
                && Math.abs(transcriptScroll.getScrollY() - target) > transcriptText.getLineHeight() / 2;
        if (missed && !settleRetried && following && highlightedIndex >= 0 && canAutoScroll()) {
            settleRetried = true;
            scrollToParagraph(highlightedIndex);
        } else {
            settleRetried = false;
        }
    }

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
        if (isTouchExplorationOn()) return;
        Layout layout = transcriptText.getLayout();
        if (layout == null) return;
        float textY = y - transcriptText.getTotalPaddingTop();
        if (textY < 0 || textY > layout.getHeight()) return;
        int offset = transcriptText.getOffsetForPosition(x, y);
        int index = formatted.paragraphIndexAt(offset);
        playFromParagraph(index, false);
        // C2 (V6-24): dokunulan paragrafın başı üst kenarın altında kaldıysa bir satır payla görünür yap.
        if (paragraphTopHidden(index)) scrollToParagraph(index);
    }

    /** Paragrafın ilk satırı görünür alanın üstünden (bir satır pay dahil) taşıyor mu. */
    private boolean paragraphTopHidden(int index) {
        Layout layout = transcriptText.getLayout();
        if (layout == null || formatted == null || index < 0 || index >= formatted.paragraphCount()) return false;
        int offset = Math.min(formatted.paragraphStart(index), transcriptText.getText().length());
        int line = layout.getLineForOffset(offset);
        int y = transcriptText.getTop() + transcriptText.getTotalPaddingTop() + layout.getLineTop(line);
        return y < transcriptScroll.getScrollY() + transcriptText.getLineHeight();
    }

    private void playFromParagraph(int index, boolean scroll) {
        if (!isSynced() || index < 0 || index >= transcript.paragraphs.size()) return;
        long startMs = transcript.paragraphs.get(index).startMs;
        if (startMs < 0) return;

        applyHighlight(index);
        setFollowing(true);
        autoplayPending = false;
        handler.removeCallbacks(autoplayTimeout);
        // V7-05: hedef her dokunuşta kurulur; dokunuştan sonra gelen bayat yayın (eski konum) vurguyu ve
        // kaydırmayı eski paragrafa geri çekmesin. Konum hedefe yetişince temizlenir.
        setHighlightTarget(startMs);
        if (isSessionAlive()) {
            if (RadioService.STATE_CONNECTING.equals(playerState)) {
                if (!seekPendingSnackShown) {
                    seekPendingSnackShown = true;
                    snack(activity.getString(R.string.seek_pending), Snackbar.LENGTH_LONG);
                }
            }
            seekAndPlay(startMs);
        } else {
            startEpisodeAt(startMs);
        }
        if (scroll) scrollToParagraph(index);
    }

    private void setHighlightTarget(long ms) {
        highlightTargetMs = ms;
        highlightTargetSetAt = SystemClock.uptimeMillis();
        targetSeenCurrent = isCurrent;
    }

    private void updateHighlightTarget() {
        boolean connecting = isCurrent && RadioService.STATE_CONNECTING.equals(playerState);
        if (!connecting) seekPendingSnackShown = false;
        if (highlightTargetMs < 0) return;
        if (isCurrent) {
            targetSeenCurrent = true;
            boolean idle = playerState == null || RadioService.STATE_IDLE.equals(playerState);
            // V7-05: oynatma sürerken hedef ancak konum ona yetişince ya da süre dolunca bırakılır.
            boolean reached = Math.abs(positionMs - highlightTargetMs) <= HIGHLIGHT_TARGET_TOLERANCE_MS;
            boolean expired = SystemClock.uptimeMillis() - highlightTargetSetAt > HIGHLIGHT_TARGET_TIMEOUT_MS;
            if (!connecting && !idle && (reached || expired)) highlightTargetMs = -1L;
        } else if (targetSeenCurrent) {
            highlightTargetMs = -1L;
        }
    }

    private long highlightPositionMs() {
        if (highlightTargetMs >= 0) return highlightTargetMs;
        return currentPositionMs();
    }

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

    private boolean canAutoScroll() {
        return following && !transcriptText.hasSelection();
    }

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
        highlightBgSpan = new TranscriptFormatter.ParagraphHighlightSpan(activity);
        text.setSpan(highlightBgSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void updateA11yActions() {
        removeA11yActions();
        if (!isSynced() || destroyed) return;
        int count = transcript.paragraphs.size();
        if (count == 0) return;
        final int ref = highlightedIndex >= 0 && highlightedIndex < count ? highlightedIndex : 0;
        a11yCurrentId = ViewCompat.addAccessibilityAction(transcriptText,
                activity.getString(R.string.a11y_play_current), (view, args) -> {
                    playFromParagraph(ref, true);
                    return true;
                });
        if (ref > 0) {
            a11yPrevId = ViewCompat.addAccessibilityAction(transcriptText,
                    activity.getString(R.string.a11y_play_prev), (view, args) -> {
                        playFromParagraph(ref - 1, true);
                        return true;
                    });
        }
        if (ref < count - 1) {
            a11yNextId = ViewCompat.addAccessibilityAction(transcriptText,
                    activity.getString(R.string.a11y_play_next), (view, args) -> {
                        playFromParagraph(ref + 1, true);
                        return true;
                    });
        }
    }

    private void removeA11yActions() {
        if (a11yCurrentId != 0) ViewCompat.removeAccessibilityAction(transcriptText, a11yCurrentId);
        if (a11yPrevId != 0) ViewCompat.removeAccessibilityAction(transcriptText, a11yPrevId);
        if (a11yNextId != 0) ViewCompat.removeAccessibilityAction(transcriptText, a11yNextId);
        a11yCurrentId = 0;
        a11yPrevId = 0;
        a11yNextId = 0;
    }

    private void scrollToParagraph(int index) {
        if (formatted == null || transcriptScroll.getVisibility() != View.VISIBLE) return;
        final int token = episodeToken;
        transcriptText.post(() -> {
            if (stale(token)) return;
            Layout layout = transcriptText.getLayout();
            if (layout == null || formatted == null || index >= formatted.paragraphCount()) return;
            int offset = Math.min(formatted.paragraphStart(index), transcriptText.getText().length());
            int line = layout.getLineForOffset(offset);
            int y = transcriptText.getTop() + transcriptText.getTotalPaddingTop() + layout.getLineTop(line);
            // C2 (V6-24): üstte en az bir satır pay (ilk satır kesilmesin; vurgu çubuğu paragraf aralığına taşar).
            int margin = Math.max(transcriptText.getLineHeight(), transcriptScroll.getHeight() / 6);
            int target = Math.max(0, y - margin);
            View child = transcriptScroll.getChildAt(0);
            int maxScroll = child == null ? 0 : Math.max(0, child.getHeight()
                    - (transcriptScroll.getHeight() - transcriptScroll.getPaddingTop() - transcriptScroll.getPaddingBottom()));
            target = Math.min(target, maxScroll);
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

    // ===== Tamamlandı (S15) =====

    private void dismissDoneDialog() {
        if (doneDialog != null) {
            if (doneDialog.isShowing()) doneDialog.dismiss();
            doneDialog = null;
            doneTitle = null;
        }
    }

    private void showDoneSheet(long played, long goal) {
        if (destroyed || activity.isFinishing()) return;
        dismissDoneDialog();
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        View content = activity.getLayoutInflater().inflate(R.layout.sheet_episode_done,
                new android.widget.FrameLayout(activity), false);
        TextView title = content.findViewById(R.id.doneTitle);
        TextView today = content.findViewById(R.id.doneToday);
        MaterialButton relisten = content.findViewById(R.id.doneRelisten);
        MaterialButton next = content.findViewById(R.id.doneNext);
        MaterialButton relistenAlt = content.findViewById(R.id.doneRelistenAlt);

        if (sessionCreditMs > 0) {
            title.setText(activity.getString(R.string.credit_added, TimeFormatter.formatShort(sessionCreditMs)));
        } else if (creditBlocked) {
            title.setText(activity.getString(R.string.two_lines, activity.getString(R.string.state_completed),
                    activity.getString(R.string.credit_limit)));
        } else if (pendingCreditMs > 0) {
            title.setText(activity.getString(R.string.two_lines, activity.getString(R.string.state_completed),
                    activity.getString(R.string.credit_not_enough, TimeFormatter.formatShort(pendingCreditMs))));
        } else {
            title.setText(R.string.state_completed);
        }
        today.setText(activity.getString(R.string.player_today,
                TimeFormatter.formatShort(played), TimeFormatter.formatGoal(goal)));
        final boolean hidden = !preferenceHelper.isTranscriptVisible();
        relisten.setText(hidden ? R.string.relisten_with_text : R.string.relisten);
        relistenAlt.setText(hidden ? R.string.relisten_with_text : R.string.relisten);
        final int token = episodeToken;
        View.OnClickListener onRelisten = v -> {
            dialog.dismiss();
            if (stale(token)) return;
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
            if (nextEp == null || stale(token)) return;
            next.setVisibility(View.VISIBLE);
            relisten.setVisibility(View.GONE);
            relistenAlt.setVisibility(View.VISIBLE);
            next.setOnClickListener(v -> {
                dialog.dismiss();
                // A5-97 / S15: sayfadan (ekrandan) çıkmadan sonraki bölüm
                String show = showId;
                if (show == null || stale(token)) return;
                PlaybackCommands.playEpisode(activity, show, nextEp.id);
                setEpisode(show, nextEp.id, false);
            });
        });
        final String wordsEpisode = episodeId;
        final androidx.lifecycle.Observer<Integer> wordsObserver = n -> renderDoneWords(content, wordsEpisode, dialog);
        if (wordsEpisode != null) WordStore.changes().observe(activity, wordsObserver);
        dialog.setOnDismissListener(d -> {
            WordStore.changes().removeObserver(wordsObserver);
            if (doneDialog == dialog) {
                doneDialog = null;
                doneTitle = null;
            }
        });
        dialog.setContentView(content);
        doneDialog = dialog;
        doneTitle = title;
        dialog.show();
        matchNavigationBar(dialog);
    }

    /** Tur 6: tamamlanma sayfasındaki kelime satırı (iş durumu diskIO'da okunur). */
    private void renderDoneWords(@NonNull View content, @Nullable String epId, @NonNull BottomSheetDialog dialog) {
        if (epId == null) return;
        final android.content.Context app = activity.getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            WordStore.EpisodeWords w = WordStore.episodeWords(app, epId);
            activity.runOnUiThread(() -> {
                if (destroyed || !dialog.isShowing()) return;
                View row = content.findViewById(R.id.doneWords);
                TextView title = content.findViewById(R.id.doneWordsTitle);
                TextView sub = content.findViewById(R.id.doneWordsSub);
                View review = content.findViewById(R.id.doneWordsReview);
                review.setOnClickListener(v -> {
                    dialog.dismiss();
                    activity.startActivity(new android.content.Intent(activity, InboxActivity.class));
                });
                row.setVisibility(View.VISIBLE);
                review.setVisibility(View.GONE);
                switch (w.status) {
                    case WordStore.EpisodeWords.PREPARING:
                        title.setText(R.string.done_words_preparing);
                        sub.setText(R.string.done_words_preparing_sub);
                        break;
                    case WordStore.EpisodeWords.NEEDS_KEY:
                        title.setText(R.string.done_words_need_key);
                        sub.setText(R.string.done_words_need_key_sub);
                        break;
                    case WordStore.EpisodeWords.READY:
                        if (w.count == 0) {
                            row.setVisibility(View.GONE);
                            break;
                        }
                        title.setText(activity.getResources().getQuantityString(R.plurals.done_words_ready,
                                w.count, w.count));
                        sub.setText(android.text.TextUtils.join(" · ", w.words));
                        review.setVisibility(View.VISIBLE);
                        break;
                    case WordStore.EpisodeWords.FAILED:
                        title.setText(R.string.done_words_failed);
                        sub.setText(null);
                        break;
                    default:
                        row.setVisibility(View.GONE);
                }
                sub.setVisibility(sub.getText().length() == 0 ? View.GONE : View.VISIBLE);
            });
        });
    }

    // ===== Tur 6: metin seçiminden kelime kartı

    private void onAddWord(@NonNull TranscriptSelectionCallback.WordSelection sel) {
        final String show = showId;
        final String ep = episodeId;
        final String title = episode != null ? episode.title : null;
        long start = -1L;
        if (transcript != null && transcript.isSynced() && sel.paragraphIndex >= 0
                && sel.paragraphIndex < transcript.paragraphs.size()) {
            start = transcript.paragraphs.get(sel.paragraphIndex).startMs;
        }
        final long startMs = start;
        final android.content.Context app = activity.getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            WordStore.AddResult r = WordStore.addManual(app, sel.word, CardJson.stripSpeaker(sel.sentence),
                    show, ep, title, startMs);
            if (r == null) return;
            if (!r.existed) WordJobRunner.kick(app);
            final boolean hasKey = ApiKeyStore.hasKey(app);
            final boolean enabled = preferenceHelper.isAiCardsEnabled();
            activity.runOnUiThread(() -> {
                if (destroyed) return;
                String text;
                if (r.existed) text = activity.getString(R.string.word_already, r.display);
                else if (!hasKey || !enabled) text = activity.getString(R.string.word_preparing_no_key, r.display);
                else text = activity.getString(R.string.word_preparing, r.display);
                Snackbar bar = Snackbar.make(controlsPanel, text, Snackbar.LENGTH_LONG);
                bar.setAnchorView(controlsPanel);
                if (!r.existed) {
                    bar.setAction(R.string.action_undo, v -> AppExecutors.diskIO().execute(
                            () -> WordStore.deleteCard(app, r.cardId)));
                } else {
                    bar.setAction(R.string.word_open, v -> activity.startActivity(CardActivity.intent(activity, r.cardId)));
                }
                bar.show();
            });
        });
    }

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
            window.setNavigationBarColor(MaterialColors.getColor(decor,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
        }
    }

    private void relistenFromStart() {
        if (!isSessionAlive()) {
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
        final String show = showId;
        final String id = episodeId;
        if (show == null || id == null) {
            consumer.accept(null);
            return;
        }
        final int token = episodeToken;
        PodcastRepository.get(activity).loadEpisodes(show, false, (data, fromCache, error) -> {
            if (stale(token) || data == null) {
                consumer.accept(null);
                return;
            }
            List<Episode> sorted = new ArrayList<>(data);
            Collections.sort(sorted, (a, b) -> Long.compare(b.pubDateMillis, a.pubDateMillis));
            int self = -1;
            for (int i = 0; i < sorted.size(); i++) {
                if (Objects.equals(sorted.get(i).id, id)) {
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
