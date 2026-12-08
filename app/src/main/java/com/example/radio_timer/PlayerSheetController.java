package com.example.radio_timer;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.BackEventCompat;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.snackbar.BaseTransientBottomBar;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;
import java.util.Objects;

/**
 * Faz B1 (S1–S9) + B2 (S13–S21): ana ekran ve bölüm listesindeki sürüklenebilir oynatıcı sayfası
 * ({@code view_player_sheet.xml}). {@link MiniPlayerController}'ı sarar (peek alanı); tam görünüm ortak üst şerit
 * (⌄, duruma göre başlık, ⋮; tek sürükleme bölgesi) + içerik kabı: radyo ({@code view_player_full_radio.xml})
 * ya da podcast ({@link PodcastPlayerController}, {@code view_player_podcast.xml}). Fragment yok.
 * <ul>
 *   <li>Görünürlük yalnız sayfa durumuyla: Main'de mini her zaman (hideable yalnız daraltılmış + etkin oturumda),
 *       bölüm listesinde boşta HIDDEN.</li>
 *   <li>Podcast'te gösterilen bölüm servisin bölümüdür; liste/Devam et dokunuşundan ilk yayına kadar iyimser köprü.</li>
 *   <li>S19: kaydırarak kapatma / ✕ / ⋮ → Oynatmayı kapat = ertelenmiş STOP + "Geri al".</li>
 * </ul>
 */
final class PlayerSheetController {

    /** Ekran sahibinin sağladığı eylemler. */
    interface Host {
        /** Boştaki mini'ye dokunma: son istasyonu çal ve sayfayı aç (A4-77; yalnız ana ekran). */
        void onPlayLastStation();

        /** ⋮ → Diziye git. */
        void onOpenShow(@NonNull String showId);
    }

    /** Sayfanın kapladığı alt alan değişti (liste dolgusu, Snackbar). */
    interface LayoutListener {
        void onPlayerSheetLayoutChanged();
    }

    private static final long SLEEP_FADE_MS = 30_000L;
    /** S19/S20: ertelenmiş STOP süresi ve "Geri al" Snackbar'ı (Snackbar her zaman süre içinde biter). */
    private static final long STOP_GRACE_MS = 5000L;
    private static final int UNDO_SNACKBAR_MS = 4000;
    /** S14: iyimser bölüm köprüsünün en uzun süresi. */
    private static final long PENDING_EPISODE_MS = 5000L;
    private static final long PENDING_AUTOPLAY_EXTRA_MS = 1500L;

    private static final int MENU_SHOW = 201;
    private static final int MENU_SETTINGS = 202;
    private static final int MENU_CALENDAR = 203;
    private static final int MENU_CLOSE = 204;

    private final AppCompatActivity activity;
    private final MiniPlayerController mini;
    private final PodcastPlayerController podcast;
    private final View sheet;
    private final View miniRoot;
    private final View full;
    private final View radioView;
    private final View podcastView;
    private final NestedScrollView radioScroll;
    private final NestedScrollView podcastScroll;
    private final View navAnchor;
    private final PlayerSheetBehavior<View> behavior;
    private final boolean hideWhenIdle;
    private final boolean expandable;
    private final PreferenceHelper prefs;
    private final OnBackPressedCallback backCallback;
    private final int colorCollapsed;
    private final int colorExpanded;
    private final ArgbEvaluator argb = new ArgbEvaluator();

    // Üst şerit
    private final View topBar;
    private final TextView sheetTitle;
    private final MaterialButton moreButton;

    // Radyo tam görünümü
    private final TextView badge;
    private final View identity;
    private final TextView stationName;
    private final TextView stationMeta;
    private final TextView status;
    private final TextView nowPlaying;
    private final View errorStrip;
    private final TextView errorText;
    private final View goalCard;
    private final CircularProgressIndicator goalRing;
    private final TextView goalRingText;
    private final TextView todayText;
    private final TextView goalRemaining;
    private final TextView streakText;
    private final TextView counterNote;
    private final MaterialButton prevButton;
    private final MaterialButton nextButton;
    private final MaterialButton playButton;
    private final CircularProgressIndicator playProgress;
    private final MaterialButton sleepButton;
    private final MaterialButton closeButton;
    private final View buttonsRow;

    @Nullable private Host host;
    @Nullable private LayoutListener layoutListener;
    private int navInset = 0;
    private int lastSettledState;
    private int lastAppliedState = -1;
    /** Podcast çalarken istasyona dokunuldu: canlı yayın gelince sayfa açılır (kullanıcı eylemi). */
    private boolean expandWhenLive = false;

    // Mod ve bölüm köprüsü
    private boolean podcastMode = false;
    /** C6: podcast görünümü boştaki son bölümü gösteriyor (oturum yok; başlık "Son dinlenen"). */
    private boolean podcastIdle = false;
    @Nullable private String pendingEpisodeId;
    private long pendingUntil = 0L;

    // S19: kaydırarak kapatma
    /** Kullanıcı kapattı, Snackbar sürüyor: yayınlar sayfa durumunu değiştirmez. */
    private boolean userDismissed = false;
    /** Program kaynaklı HIDDEN (bölüm listesinde boşta): STOP gönderilmez. */
    private boolean programmaticHide = false;
    @Nullable private Snackbar undoSnackbar;
    private int miniDismissActionId = 0;
    private boolean selectionActive = false;
    @Nullable private PopupMenu moreMenu;

    // Radyo verisi
    @Nullable private String currentUrl;
    @NonNull private String playerState = RadioService.STATE_IDLE;
    private boolean isPlaying = false;
    @Nullable private String shownStatus;
    @Nullable private String goalDescription;
    @Nullable private CharSequence streak;
    private boolean counterRunning = false;
    private boolean stopPending = false;
    /** Geri al'dan sonra servisin yanıtına kadar bayat stop_pending yayınları boşta sayılmaz. */
    private long ignoreStopPendingUntil = 0L;

    PlayerSheetController(@NonNull AppCompatActivity activity, boolean hideWhenIdle, boolean expandable) {
        this.activity = activity;
        this.hideWhenIdle = hideWhenIdle;
        this.expandable = expandable;
        prefs = new PreferenceHelper(activity);
        mini = new MiniPlayerController(activity, hideWhenIdle);
        sheet = activity.findViewById(R.id.playerSheet);
        miniRoot = sheet.findViewById(R.id.miniPlayer);
        full = sheet.findViewById(R.id.playerFull);
        radioView = full.findViewById(R.id.playerFullRadio);
        podcastView = full.findViewById(R.id.podRoot);
        radioScroll = full.findViewById(R.id.playerScroll);
        podcastScroll = full.findViewById(R.id.podScroll);

        topBar = full.findViewById(R.id.playerTopBar);
        sheetTitle = full.findViewById(R.id.playerSheetTitle);
        moreButton = full.findViewById(R.id.playerMore);
        badge = full.findViewById(R.id.playerBadge);
        identity = full.findViewById(R.id.playerIdentity);
        stationName = full.findViewById(R.id.playerStationName);
        stationMeta = full.findViewById(R.id.playerStationMeta);
        status = full.findViewById(R.id.playerStatus);
        nowPlaying = full.findViewById(R.id.playerNowPlaying);
        errorStrip = full.findViewById(R.id.playerErrorStrip);
        errorText = full.findViewById(R.id.playerErrorText);
        goalCard = full.findViewById(R.id.playerGoalCard);
        goalRing = full.findViewById(R.id.playerGoalRing);
        goalRingText = full.findViewById(R.id.playerGoalRingText);
        todayText = full.findViewById(R.id.playerToday);
        goalRemaining = full.findViewById(R.id.playerGoalRemaining);
        streakText = full.findViewById(R.id.playerStreak);
        counterNote = full.findViewById(R.id.playerCounterNote);
        prevButton = full.findViewById(R.id.playerPrev);
        nextButton = full.findViewById(R.id.playerNext);
        playButton = full.findViewById(R.id.playerPlay);
        playProgress = full.findViewById(R.id.playerPlayProgress);
        sleepButton = full.findViewById(R.id.playerSleep);
        closeButton = full.findViewById(R.id.playerClose);
        buttonsRow = full.findViewById(R.id.playerButtons);

        // Çapasız Snackbar için ekranın altındaki (nav bar üstü) görünmez çapa (S19)
        navAnchor = new View(activity);
        navAnchor.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        CoordinatorLayout.LayoutParams anchorLp = new CoordinatorLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0);
        anchorLp.gravity = Gravity.BOTTOM;
        ((ViewGroup) sheet.getParent()).addView(navAnchor, 0, anchorLp);

        colorCollapsed = MaterialColors.getColor(sheet, com.google.android.material.R.attr.colorSurfaceContainerHigh);
        colorExpanded = MaterialColors.getColor(sheet, com.google.android.material.R.attr.colorSurface);

        podcast = new PodcastPlayerController(activity, podcastView, new PodcastPlayerController.Host() {
            @Override
            public void onEpisodeMissing() {
                clearPending();
                collapse();
                showSnackbar(activity.getString(R.string.episode_not_found));
            }

            @Override
            public boolean isPlayerVisible() {
                return podcastMode && isExpanded();
            }

            @Override
            public void onSelectionModeChanged(boolean active) {
                selectionActive = active;
                updateBackEnabled();
            }
        });

        @SuppressWarnings("unchecked")
        PlayerSheetBehavior<View> b = (PlayerSheetBehavior<View>) BottomSheetBehavior.from(sheet);
        behavior = b;
        behavior.setFitToContents(true);
        behavior.setSkipCollapsed(false);
        behavior.setHideable(hideWhenIdle);
        behavior.setGestureInsetBottomIgnored(true);
        behavior.setUpdateImportantForAccessibilityOnSiblings(expandable);
        behavior.setDragRegion(topBar);
        behavior.setLocked(!expandable);
        behavior.setDismissGate(this::isSessionDismissable);
        if (hideWhenIdle) {
            programmaticHide = true;
            behavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        }
        lastSettledState = behavior.getState();
        behavior.addBottomSheetCallback(new BottomSheetBehavior.BottomSheetCallback() {
            @Override
            public void onStateChanged(@NonNull View bottomSheet, int newState) {
                applyState(newState, true);
            }

            @Override
            public void onSlide(@NonNull View bottomSheet, float slideOffset) {
                applySlide(slideOffset);
            }
        });
        sheet.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            //noinspection WrongConstant
            if (behavior.getState() != lastAppliedState) applyState(behavior.getState(), false);
        });

        backCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackStarted(@NonNull BackEventCompat backEvent) {
                behavior.startBackProgress(backEvent);
            }

            @Override
            public void handleOnBackProgressed(@NonNull BackEventCompat backEvent) {
                behavior.updateBackProgress(backEvent);
            }

            @Override
            public void handleOnBackPressed() {
                // S3 (A5-75): handleBackInvoked hideable iken sayfayı GİZLER; geçici olarak kapat.
                boolean h = behavior.isHideable();
                behavior.setHideable(false);
                behavior.handleBackInvoked();
                behavior.setHideable(h);
            }

            @Override
            public void handleOnBackCancelled() {
                behavior.cancelBackProgress();
            }
        };
        if (expandable) activity.getOnBackPressedDispatcher().addCallback(activity, backCallback);

        mini.setLayoutListener(this::onMiniLayoutChanged);
        mini.setRadioBodyAction(expandable ? this::onBodyClick : null);

        ViewCompat.setAccessibilityPaneTitle(sheet, activity.getString(R.string.player_sheet_pane));
        ViewCompat.setAccessibilityHeading(sheetTitle, true);

        full.findViewById(R.id.playerCollapse).setOnClickListener(v -> collapse());
        moreButton.setOnClickListener(this::showMoreMenu);
        prevButton.setOnClickListener(v -> sendStep(RadioService.ACTION_PREV_STATION));
        nextButton.setOnClickListener(v -> sendStep(RadioService.ACTION_NEXT_STATION));
        playButton.setOnClickListener(v -> PlaybackCommands.toggle(activity));
        full.findViewById(R.id.playerRetry).setOnClickListener(v -> PlaybackCommands.toggle(activity));
        sleepButton.setOnClickListener(v -> mini.showSleepTimerDialog());
        closeButton.setOnClickListener(v -> onUserDismiss(false));

        applyConfiguration();
        // Döndürme / süreç geri yüklemesi: denetleyici kayıtlı bölümü geri getirdiyse podcast görünümü
        if (podcast.getEpisodeId() != null) {
            setPending(podcast.getEpisodeId(), PENDING_EPISODE_MS);
            setMode(true);
        } else {
            setMode(false);
        }
        applyState(behavior.getState(), false);
    }

    void setHost(@Nullable Host host) {
        this.host = host;
    }

    void setLayoutListener(@Nullable LayoutListener listener) {
        layoutListener = listener;
    }

    // ===== Durum =====

    boolean isExpanded() {
        return behavior.getState() == BottomSheetBehavior.STATE_EXPANDED;
    }

    boolean isPodcastMode() {
        return podcastMode;
    }

    /** Podcast modunda gösterilen dizi/bölüm (palet restart intent'i, V5-77); değilse null. */
    @Nullable
    String shownShowId() {
        return podcastMode ? podcast.getShowId() : null;
    }

    @Nullable
    String shownEpisodeId() {
        return podcastMode ? podcast.getEpisodeId() : null;
    }

    /** Sayfanın daraltılmışken kapladığı alt yükseklik (nav bar dahil); gizliyse 0. */
    int collapsedHeight() {
        return mini.isShown() ? behavior.getPeekHeight() : 0;
    }

    boolean isShown() {
        return mini.isShown();
    }

    /** Snackbar çapası: açıkken kontroller, daraltılmışken mini, gizliyse ekranın altı (nav bar üstü). */
    @NonNull
    View snackbarAnchor() {
        if (isExpanded()) return podcastMode ? podcast.snackbarAnchor() : buttonsRow;
        if (mini.isShown() && behavior.getState() != BottomSheetBehavior.STATE_HIDDEN) return miniRoot;
        return navAnchor;
    }

    /** Sayfayı açar. Kilitliyse ya da gösterilecek bir şey yoksa yok sayılır. */
    void expand() {
        if (!expandable) return;
        if (!mini.isShown() && !pendingActive()) return;
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    /** İstasyona dokunma (S6): podcast oturumundan geçiliyorsa canlı yayın ilk geldiğinde açar. */
    void expandForStation() {
        if (podcastMode) {
            expandWhenLive = expandable;
        } else {
            expand();
        }
    }

    void collapse() {
        int state = behavior.getState();
        if (state == BottomSheetBehavior.STATE_HIDDEN || state == BottomSheetBehavior.STATE_COLLAPSED) return;
        behavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
    }

    /** Sistem çubuğu payları: alt/yan pay sayfa köküne, üst pay tam görünüme. */
    void setSystemInsets(int left, int top, int right, int bottom) {
        sheet.setPadding(left, 0, right, bottom);
        full.setPadding(0, top, 0, 0);
        navInset = bottom;
        ViewGroup.LayoutParams lp = navAnchor.getLayoutParams();
        if (lp.height != bottom) {
            lp.height = bottom;
            navAnchor.setLayoutParams(lp);
        }
        updatePeek();
    }

    private void onMiniLayoutChanged() {
        updatePeek();
        if (hideWhenIdle && !userDismissed) {
            int state = behavior.getState();
            if (!mini.isShown()) {
                if (state != BottomSheetBehavior.STATE_HIDDEN && !pendingActive()) {
                    programmaticHide = true;
                    behavior.setState(BottomSheetBehavior.STATE_HIDDEN);
                }
            } else if (state == BottomSheetBehavior.STATE_HIDDEN) {
                behavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
            }
        }
        notifyLayout();
    }

    private void updatePeek() {
        int h = mini.measuredHeight();
        if (h <= 0) return;
        int peek = h + navInset;
        if (behavior.getPeekHeight() != peek) behavior.setPeekHeight(peek);
        notifyLayout();
    }

    private void notifyLayout() {
        if (layoutListener != null) layoutListener.onPlayerSheetLayoutChanged();
    }

    private void applyState(int state, boolean fromCallback) {
        lastAppliedState = state;
        boolean expanded = state == BottomSheetBehavior.STATE_EXPANDED;
        boolean settled = expanded || state == BottomSheetBehavior.STATE_COLLAPSED
                || state == BottomSheetBehavior.STATE_HIDDEN;
        if (settled) {
            miniRoot.setVisibility(expanded ? View.INVISIBLE : View.VISIBLE);
            full.setVisibility(expanded ? View.VISIBLE : View.INVISIBLE);
            miniRoot.setAlpha(expanded ? 0f : 1f);
            full.setAlpha(expanded ? 1f : 0f);
            badge.setScaleX(1f);
            badge.setScaleY(1f);
            sheet.setBackgroundColor(expanded ? colorExpanded : colorCollapsed);
            // S8: karşılıklı gizleme + tek canlı bölge
            miniRoot.setImportantForAccessibility(expanded ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            full.setImportantForAccessibility(expanded ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                    : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            mini.setLiveRegionActive(!expanded);
            ViewCompat.setAccessibilityLiveRegion(status, expanded
                    ? ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE : ViewCompat.ACCESSIBILITY_LIVE_REGION_NONE);
            podcast.setLiveRegionActive(expanded);
            ViewCompat.setStateDescription(sheet, activity.getString(expanded
                    ? R.string.state_sheet_expanded : R.string.state_sheet_collapsed));
            // A5-102: daraltılmışken görünmez kaydırıcılar dokunuşu yutmasın; hedef yenilensin.
            if (radioScroll.isNestedScrollingEnabled() != expanded) {
                radioScroll.setNestedScrollingEnabled(expanded);
                podcastScroll.setNestedScrollingEnabled(expanded);
                sheet.requestLayout();
            }
            if (!expanded) dismissMoreMenu();
            updateBackEnabled();
            if (fromCallback && state != lastSettledState) {
                if (expanded) {
                    sheetTitle.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                } else if (state == BottomSheetBehavior.STATE_COLLAPSED) {
                    mini.getBody().performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                }
            }
            if (state == BottomSheetBehavior.STATE_HIDDEN) onHidden(fromCallback);
            lastSettledState = state;
            updateHideable();
            notifyLayout();
        } else if (state == BottomSheetBehavior.STATE_DRAGGING || state == BottomSheetBehavior.STATE_SETTLING) {
            miniRoot.setVisibility(View.VISIBLE);
            full.setVisibility(View.VISIBLE);
        }
    }

    private void updateBackEnabled() {
        // A5-103: metin seçimi açıkken geri önce seçimi kapatsın (sayfa geri çağrısı devre dışı)
        backCallback.setEnabled(isExpanded() && !selectionActive);
    }

    /** HIDDEN'a gelindi: kullanıcı kaydırması mı (STOP + Geri al), program mı, geri yükleme mi. */
    private void onHidden(boolean fromCallback) {
        if (programmaticHide) {
            programmaticHide = false;
            return;
        }
        if (userDismissed) return;
        if (fromCallback && isSessionDismissable()) {
            onUserDismiss(true);
            return;
        }
        // Main'de mini her zaman görünür (geri yükleme / oturum kapatılırken bitti): daraltılmışa dön.
        if (!hideWhenIdle) {
            sheet.post(() -> {
                if (!userDismissed && behavior.getState() == BottomSheetBehavior.STATE_HIDDEN) {
                    behavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
                }
            });
        }
    }

    /** S5: mini solar / tam belirir, rozet büyür; ▶ uçmaz. Azaltılmış harekette eşikli. */
    private void applySlide(float slideOffset) {
        float o = Math.max(0f, Math.min(1f, slideOffset));
        if (!animationsEnabled()) o = o >= 0.5f ? 1f : 0f;
        float fullAlpha = Math.max(0f, (o - 0.2f) / 0.8f);
        miniRoot.setAlpha(slideOffset < 0f ? 1f + slideOffset : 1f - Math.min(1f, o * 3f));
        full.setAlpha(fullAlpha);
        float scale = 0.6f + 0.4f * fullAlpha;
        badge.setScaleX(scale);
        badge.setScaleY(scale);
        sheet.setBackgroundColor((Integer) argb.evaluate(o, colorCollapsed, colorExpanded));
    }

    private boolean animationsEnabled() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) return ValueAnimator.areAnimatorsEnabled();
        return Settings.Global.getFloat(activity.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f;
    }

    /** Rozet boyutu ve yatayda iki sütun (S4). Tutamaç C3'ten beri her yönde başlık satırına bindirilmiş. */
    private void applyConfiguration() {
        Configuration c = activity.getResources().getConfiguration();
        boolean land = c.orientation == Configuration.ORIENTATION_LANDSCAPE;
        int sizeDp = land ? 72 : (c.fontScale >= 1.3f || c.screenHeightDp < 640) ? 88 : 112;
        int px = Math.round(sizeDp * activity.getResources().getDisplayMetrics().density);
        ViewGroup.LayoutParams lp = badge.getLayoutParams();
        lp.width = px;
        lp.height = px;
        badge.setLayoutParams(lp);
        if (land) {
            LinearLayout columns = full.findViewById(R.id.playerColumns);
            columns.setOrientation(LinearLayout.HORIZONTAL);
            columns.setGravity(Gravity.TOP);
            int gap = Math.round(24 * activity.getResources().getDisplayMetrics().density);
            setColumn(full.findViewById(R.id.playerIdentityColumn), 0);
            setColumn(full.findViewById(R.id.playerControlsColumn), gap);
        }
    }

    private static void setColumn(@NonNull View column, int marginStart) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(marginStart);
        column.setLayoutParams(lp);
    }

    // ===== Mod (radyo | podcast) =====

    private void setMode(boolean podcastNow) {
        boolean changed = podcastMode != podcastNow || radioView.getVisibility() == podcastView.getVisibility();
        podcastMode = podcastNow;
        if (changed) {
            radioView.setVisibility(podcastNow ? View.GONE : View.VISIBLE);
            podcastView.setVisibility(podcastNow ? View.VISIBLE : View.GONE);
            dismissMoreMenu();
            podcast.dismissPopups();
            // A5-101: BottomSheetBehavior ilk görünür nested kaydırıcıyı izler; referans yenilensin.
            sheet.requestLayout();
        }
        renderTitle();
    }

    /** V5-72: başlık ortamı söyler (durum alt satırlarda). */
    private void renderTitle() {
        int title;
        if (podcastMode) {
            title = podcastIdle && !pendingActive() ? R.string.player_title_last : R.string.player_title_podcast;
        } else if (RadioService.STATE_IDLE.equals(playerState) || RadioService.STATE_COMPLETED.equals(playerState)) {
            title = R.string.player_title_last;
        } else {
            title = R.string.player_title_radio;
        }
        String text = activity.getString(title);
        if (!text.contentEquals(sheetTitle.getText())) sheetTitle.setText(text);
    }

    private void setPending(@Nullable String episodeId, long durationMs) {
        pendingEpisodeId = episodeId;
        pendingUntil = SystemClock.uptimeMillis() + durationMs;
    }

    private void clearPending() {
        pendingEpisodeId = null;
        pendingUntil = 0L;
    }

    private boolean pendingActive() {
        return pendingEpisodeId != null && SystemClock.uptimeMillis() < pendingUntil;
    }

    // ===== Bölüm giriş noktaları (S14, S17, A5-96) =====

    /**
     * Bildirim / Devam et / palet restart (Main + OPEN_PLAYER + kimlikler): bölümü iyimser gösterir ve açar.
     * @param autoplay true: soğuk açılış kuralı (ilk taze yayında etkin değilse başlat, duraklatılmışsa devam).
     */
    void openEpisode(@NonNull String showId, @NonNull String episodeId, boolean autoplay) {
        cancelDismissal();
        podcast.setEpisode(showId, episodeId, autoplay);
        setPending(episodeId, PENDING_EPISODE_MS + (autoplay ? PENDING_AUTOPLAY_EXTRA_MS : 0L));
        podcastIdle = false;
        setMode(true);
        podcast.resumeFollowing(); // C2: OPEN ile açılışta takip açık + çalan paragrafa kaydırma
        expandWhenLive = false;
        expand();
    }

    /**
     * Liste satırı / podcast sekmesi "Devam et": aynı bölüm etkinse yalnız açar (duraklatılmışsa devam
     * ettirir); değilse başlatır + iyimser gösterir + açar.
     */
    void playEpisode(@NonNull String showId, @NonNull String episodeId) {
        cancelDismissal();
        PlaybackSnapshot cur = PlaybackStateStore.get(activity).current();
        String state = cur.getPlayerState();
        boolean sameActive = cur.hasServiceState() && cur.isEpisode() && episodeId.equals(cur.getEpisodeId())
                && !RadioService.STATE_IDLE.equals(state) && !cur.isStopPending();
        expandWhenLive = false;
        if (sameActive) {
            boolean paused = RadioService.STATE_PAUSED.equals(state) || RadioService.STATE_INTERRUPTED.equals(state);
            // V6-01: TOGGLE değil kimlikli PLAY_EPISODE (servis aynı bölümde duraklatılmışsa devam ettirir;
            // bayat görüntüde oturum yoksa da doğru bölümü başlatır).
            if (!cur.isPlaying() && paused) PlaybackCommands.playEpisode(activity, showId, episodeId);
            podcast.setEpisode(showId, episodeId, false);
            podcastIdle = false;
            setMode(true);
            expand();
            return;
        }
        boolean radioPlaying = cur.hasServiceState() && !cur.isEpisode() && cur.isPlayingIntent()
                && !cur.isStopPending();
        PlaybackCommands.playEpisode(activity, showId, episodeId);
        podcast.setEpisode(showId, episodeId, false);
        setPending(episodeId, PENDING_EPISODE_MS);
        podcastIdle = false;
        setMode(true);
        expand();
        if (radioPlaying) {
            // V5-71'in tersi: Snackbar açılış animasyonundan sonra (kontrolleri örtmesin)
            sheet.postDelayed(() -> {
                if (!activity.isFinishing() && !activity.isDestroyed()) {
                    showSnackbar(activity.getString(R.string.stopped_radio));
                }
            }, 450);
        }
    }

    // ===== Dokunma =====

    private void onBodyClick() {
        String state = mini.getPlayerState();
        boolean episode = mini.isEpisodeMode();
        boolean idle = RadioService.STATE_IDLE.equals(state) || (!episode && RadioService.STATE_COMPLETED.equals(state));
        if (idle) {
            String show = mini.getShowId();
            String ep = mini.getEpisodeId();
            if (episode && show != null && ep != null) {
                // C6: son ortam bölüm ⇒ sayfa podcast boşta görünümünde açılır (çalmaz; ▶ kaldığı yerden çalar).
                cancelDismissal();
                expandWhenLive = false;
                podcast.setEpisode(show, ep, false);
                podcastIdle = true;
                setMode(true);
                expand();
            } else if (host != null) {
                host.onPlayLastStation();
            }
        } else {
            expand();
        }
    }

    /** ⏮/⏭: servis bölge filtresi sırasıyla adım atar (StationCycle; kilit ekranıyla aynı). */
    private void sendStep(@NonNull String action) {
        if (!SheetStateRules.isSessionActive(playerState)) return;
        PlaybackCommands.startForegroundCompat(activity, new Intent(activity, RadioService.class).setAction(action));
    }

    // ===== ⋮ menüsü (S18) =====

    private void showMoreMenu(@NonNull View anchor) {
        dismissMoreMenu();
        PopupMenu menu = new PopupMenu(activity, anchor);
        Menu m = menu.getMenu();
        final boolean modeAtOpen = podcastMode;
        final int token = podcast.menuToken();
        if (podcastMode) {
            podcast.populateMenu(m);
            if (podcast.getShowId() != null) m.add(1, MENU_SHOW, 10, R.string.menu_go_to_show);
        } else {
            m.add(1, MENU_CALENDAR, 10, R.string.menu_calendar);
        }
        m.add(1, MENU_SETTINGS, 11, R.string.menu_settings);
        if (isSessionDismissable()) m.add(2, MENU_CLOSE, 12, R.string.menu_close_playback);
        menu.setOnMenuItemClickListener(item -> {
            if (modeAtOpen != podcastMode) return true; // mod değişti: bayat madde
            int id = item.getItemId();
            if (id == MENU_SHOW) {
                String show = podcast.getShowId();
                if (show != null && host != null) host.onOpenShow(show);
                return true;
            } else if (id == MENU_SETTINGS) {
                activity.startActivity(new Intent(activity, SettingsActivity.class));
                return true;
            } else if (id == MENU_CALENDAR) {
                activity.startActivity(new Intent(activity, CalendarActivity.class));
                return true;
            } else if (id == MENU_CLOSE) {
                onUserDismiss(false);
                return true;
            }
            return podcast.onMenuItem(id, token);
        });
        menu.setOnDismissListener(pm -> {
            if (moreMenu == pm) moreMenu = null;
        });
        moreMenu = menu;
        menu.show();
    }

    private void dismissMoreMenu() {
        if (moreMenu != null) {
            moreMenu.dismiss();
            moreMenu = null;
        }
    }

    // ===== S19: kaydırarak kapatma + Geri al =====

    /** Kapatılacak (kaydırılabilir) etkin bir oturum var mı. */
    private boolean isSessionDismissable() {
        return !userDismissed && !stopPending && SheetStateRules.isSessionClosable(mini.getPlayerState()); // V7-22
    }

    /** Main'de hideable yalnız daraltılmış + etkin oturumda; bölüm listesinde her zaman (boşta gizleme). */
    private void updateHideable() {
        int st = behavior.getState();
        if (st != BottomSheetBehavior.STATE_COLLAPSED && st != BottomSheetBehavior.STATE_EXPANDED) return;
        boolean want = hideWhenIdle || behavior.canDismissNow();
        if (behavior.isHideable() != want) behavior.setHideable(want);
        // Behavior erişilebilirlik eylemlerini geri çağrılardan sonra yeniler: etiket bir kare sonra
        sheet.post(this::relabelDismissAction);
        updateMiniDismissAction();
    }

    /** a11y: Behavior'ın "kapat" eylemi "Oynatmayı kapat" olarak ve aynı yoldan (A5-107). */
    private void relabelDismissAction() {
        if (behavior.getState() == BottomSheetBehavior.STATE_HIDDEN) return;
        if (!behavior.isHideable() || !behavior.isHideableWhenDragging()) return;
        ViewCompat.replaceAccessibilityAction(sheet,
                AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_DISMISS,
                activity.getString(R.string.menu_close_playback), (v, args) -> {
                    onUserDismiss(false);
                    return true;
                });
    }

    /** WCAG 2.5.7: mini gövdesinde "Oynatmayı kapat" eylemi (kaydırmanın tek dokunuş karşılığı). */
    private void updateMiniDismissAction() {
        View body = mini.getBody();
        boolean want = isSessionDismissable() && behavior.getState() == BottomSheetBehavior.STATE_COLLAPSED;
        if (want && miniDismissActionId == 0) {
            miniDismissActionId = ViewCompat.addAccessibilityAction(body,
                    activity.getString(R.string.menu_close_playback), (v, args) -> {
                        onUserDismiss(false);
                        return true;
                    });
        } else if (!want && miniDismissActionId != 0) {
            ViewCompat.removeAccessibilityAction(body, miniDismissActionId);
            miniDismissActionId = 0;
        }
    }

    /**
     * ✕ Kapat, ⋮ → Oynatmayı kapat, a11y eylemi ve kaydırma: ertelenmiş STOP + "Oynatma kapatıldı · Geri al".
     * @param alreadyHidden sayfa kullanıcı sürüklemesiyle zaten gizlendi
     */
    private void onUserDismiss(boolean alreadyHidden) {
        if (!isSessionDismissable()) {
            if (alreadyHidden && !hideWhenIdle) behavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
            return;
        }
        boolean offerUndo = SheetStateRules.offerUndo(true, stopPending);
        userDismissed = true;
        PlaybackCommands.stop(activity, STOP_GRACE_MS);
        dismissMoreMenu();
        podcast.dismissPopups();
        updateMiniDismissAction();
        if (!alreadyHidden) {
            behavior.setHideable(true);
            behavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        }
        Snackbar bar = Snackbar.make((View) sheet.getParent(), R.string.snackbar_playback_closed,
                Snackbar.LENGTH_LONG);
        bar.setDuration(UNDO_SNACKBAR_MS);
        bar.setAnchorView(navAnchor);
        if (offerUndo) bar.setAction(R.string.action_undo, v -> undoDismiss());
        bar.addCallback(new BaseTransientBottomBar.BaseCallback<Snackbar>() {
            @Override
            public void onDismissed(Snackbar transientBottomBar, int event) {
                if (undoSnackbar == transientBottomBar) undoSnackbar = null;
                if (event != DISMISS_EVENT_ACTION) finishDismiss();
            }
        });
        undoSnackbar = bar;
        bar.show();
    }

    /** Geri al: bekleyen STOP iptal (önceki durum, uyku ve kapsam aynen); sayfa daraltılmış döner. */
    private void undoDismiss() {
        if (!userDismissed) return;
        userDismissed = false;
        stopPending = false;
        ignoreStopPendingUntil = SystemClock.uptimeMillis() + 1500L;
        PlaybackCommands.undoStop(activity);
        behavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
    }

    /** Snackbar bitti (Geri al'sız): Main'de boş "Son dinlenen" mini, bölüm listesinde gizli kalır. */
    private void finishDismiss() {
        if (!userDismissed) return;
        userDismissed = false;
        stopPending = true; // servis yayını gelene kadar boşta say
        showIdleLast(PlaybackStateStore.get(activity).current()); // C6: son ortam (istasyon ya da bölüm)
        if (!hideWhenIdle) {
            behavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
        }
        notifyLayout();
    }

    /** Kapatma sürerken başka bir oynatma başlatıldı (istasyon/bölüm dokunuşu): Snackbar sessizce kalkar. */
    private void cancelDismissal() {
        if (!userDismissed) return;
        userDismissed = false;
        if (undoSnackbar != null) {
            Snackbar bar = undoSnackbar;
            undoSnackbar = null;
            bar.dismiss();
        }
        if (behavior.getState() == BottomSheetBehavior.STATE_HIDDEN) {
            behavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
        }
    }

    @NonNull
    private Station lastStation() {
        Station s = StationRepository.findByUrl(prefs.getLastStationUrl());
        return s != null ? s : StationRepository.getDefault();
    }

    private void showSnackbar(@NonNull String text) {
        Snackbar bar = Snackbar.make((View) sheet.getParent(), text, Snackbar.LENGTH_SHORT);
        bar.setAnchorView(snackbarAnchor());
        bar.show();
    }

    // ===== Bağlama =====

    /** Servis anlık görüntüsü: mini + (canlıda) radyo ya da (bölümde) podcast tam görünümü. */
    void bind(@NonNull PlaybackSnapshot snapshot) {
        stopPending = snapshot.isStopPending() && SystemClock.uptimeMillis() >= ignoreStopPendingUntil;
        String state = snapshot.getPlayerState();
        if (stopPending && !userDismissed) {
            // Kapatma Snackbar'ı bitti, servis süreyi dolduruyor: boşta göster (C6: son ortam).
            showIdleLast(snapshot);
            return;
        }
        mini.bind(snapshot);
        if (userDismissed) {
            renderTitle();
            return;
        }
        behavior.setLocked(!expandable);

        boolean episodeActive = snapshot.isEpisode() && !RadioService.STATE_IDLE.equals(state);
        if (pendingEpisodeId != null) {
            boolean arrived = snapshot.isEpisode() && pendingEpisodeId.equals(snapshot.getEpisodeId())
                    && !RadioService.STATE_IDLE.equals(state);
            boolean failed = snapshot.isEpisode() && RadioService.STATE_ERROR.equals(state);
            if (arrived || failed || !pendingActive()) clearPending();
        }
        if (pendingEpisodeId != null) {
            setMode(true);
            podcast.bind(snapshot);
        } else if (episodeActive && snapshot.getShowId() != null && snapshot.getEpisodeId() != null) {
            podcast.setEpisode(snapshot.getShowId(), snapshot.getEpisodeId(), false);
            podcastIdle = false;
            setMode(true);
            podcast.bind(snapshot);
        } else if (RadioService.STATE_IDLE.equals(state) && lastEpisode(snapshot) != null) {
            // V6-04 + C6: oturum yok ve son ortam bölüm (uyku bitti, 10 dk kapanış, kapatma, süreç ölümü):
            // sayfa açık da kapalı da olsa bölüm boşta görünümü (▶ kimlikli PLAY_EPISODE, V6-10/V6-20).
            String[] last = lastEpisode(snapshot);
            showIdleEpisode(last[0], last[1], snapshot, false);
        } else {
            if (podcastMode) podcast.setEpisode(null, null, false);
            podcastIdle = false;
            String url = snapshot.getStationUrl();
            Station station = StationRepository.findByUrl(url);
            String name = snapshot.getStationName();
            if (station == null && snapshot.isEpisode()) station = lastStation();
            if (name == null && station != null) name = station.getName();
            renderRadio(station, name, snapshot.isEpisode() ? RadioService.STATE_IDLE : state,
                    !snapshot.isEpisode() && snapshot.isPlaying(), snapshot.isEpisode() ? null : snapshot);
            setMode(false);
            if (expandWhenLive && !snapshot.isEpisode()) {
                expandWhenLive = false;
                expand();
            }
        }
        updateHideable();
    }

    /**
     * Servis durumu yokken (ana ekran; süreç ölümü sonrası açılış dahil): son ortam + ▶ (S9, C6). Son ortam
     * kalıcı tercihten: bölümse bölüm boşta görünümü, değilse verilen son istasyon. Bekleyen bölüm köprüsü
     * varsa podcast kalır.
     */
    void showIdle(@NonNull Station lastStation) {
        if (pendingActive()) {
            mini.showIdle(lastStation);
            return;
        }
        String[] last = lastEpisode(null);
        if (last != null) {
            showIdleEpisode(last[0], last[1], null, true);
        } else {
            showIdleInternal(lastStation);
        }
    }

    /** C6: boşta son ortam — anlık görüntüdeki bölüm, yoksa kalıcı tercih; ikisi de değilse son istasyon. */
    private void showIdleLast(@Nullable PlaybackSnapshot snapshot) {
        String[] last = lastEpisode(snapshot);
        if (last != null) {
            showIdleEpisode(last[0], last[1], snapshot, true);
        } else {
            showIdleInternal(lastStation());
        }
    }

    /**
     * C6: son dinlenen bölüm {show, episode}. Önce servis anlık görüntüsü (bölüm modundaysa), sonra kalıcı tercih
     * ({@link PreferenceHelper#getLastMediaType()}; servis her oturum başında yazar, süreç ölümünden sağ çıkar).
     * Son ortam canlı radyoysa null.
     */
    @Nullable
    private String[] lastEpisode(@Nullable PlaybackSnapshot snapshot) {
        if (snapshot != null && snapshot.hasServiceState() && snapshot.isEpisode()
                && snapshot.getShowId() != null && snapshot.getEpisodeId() != null) {
            return new String[]{snapshot.getShowId(), snapshot.getEpisodeId()};
        }
        if (!PreferenceHelper.MEDIA_EPISODE.equals(prefs.getLastMediaType())) return null;
        String show = prefs.getLastShowId();
        String ep = prefs.getLastEpisodeId();
        if (show == null || ep == null || PodcastCatalog.find(show) == null) return null;
        return new String[]{show, ep};
    }

    /**
     * C6: bölüm boşta görünümü (mini + podcast tam görünümü), oturum yok.
     * @param forceIdle true: anlık görüntü henüz oturumu (duraklatılmış / STOP bekliyor) gösterse de boşta çiz
     *                  (kapatma Snackbar'ı bitti); false: idle yayını, mini zaten {@code bind} edildi.
     */
    private void showIdleEpisode(@NonNull String showId, @NonNull String episodeId,
                                 @Nullable PlaybackSnapshot snapshot, boolean forceIdle) {
        boolean fromSnapshot = snapshot != null && snapshot.hasServiceState() && snapshot.isEpisode()
                && episodeId.equals(snapshot.getEpisodeId());
        if (forceIdle || !fromSnapshot) {
            mini.showIdleEpisode(showId, episodeId, episodeTitle(showId, episodeId,
                    fromSnapshot ? snapshot.getEpisodeTitle() : null));
        }
        expandWhenLive = false;
        clearPending();
        if (!userDismissed) behavior.setLocked(!expandable);
        podcast.setEpisode(showId, episodeId, false);
        podcastIdle = true;
        setMode(true);
        if (forceIdle) {
            podcast.markIdle(); // V7-01: aynı bölümde setEpisode no-op; bayat çalıyor/duraklat görüntüsü kalmasın
        } else if (snapshot != null && snapshot.hasServiceState()) {
            podcast.bind(snapshot);
        }
        updateHideable();
    }

    @NonNull
    private String episodeTitle(@NonNull String showId, @NonNull String episodeId, @Nullable String known) {
        if (known != null && !known.trim().isEmpty()) return known;
        Episode e = PodcastRepository.get(activity).findCached(episodeId);
        if (e != null && e.title != null && !e.title.isEmpty()) return e.title;
        PodcastShow show = PodcastCatalog.find(showId);
        return show != null ? show.title : "";
    }

    private void showIdleInternal(@NonNull Station lastStation) {
        mini.showIdle(lastStation);
        expandWhenLive = false;
        clearPending();
        if (!userDismissed) behavior.setLocked(!expandable);
        podcast.setEpisode(null, null, false);
        podcastIdle = false;
        renderRadio(lastStation, lastStation.getName(), RadioService.STATE_IDLE, false, null);
        setMode(false);
        updateHideable();
    }

    /** İyimser: PLAY_STATION gönderildi, yayın gelene kadar ad/rozet + "Bağlanıyor…". */
    void showPending(@NonNull Station station) {
        cancelDismissal();
        stopPending = false;
        if (podcastMode && !pendingActive()) return; // podcast oturumu: canlı yayın gelince geçilir
        clearPending();
        podcast.setEpisode(null, null, false);
        podcastIdle = false;
        renderRadio(station, station.getName(), RadioService.STATE_CONNECTING, true, null);
        setMode(false);
    }

    private void renderRadio(@Nullable Station station, @Nullable String name, @NonNull String state,
                             boolean playing, @Nullable PlaybackSnapshot snapshot) {
        currentUrl = station != null ? station.getUrl() : null;
        playerState = state;
        isPlaying = playing;
        boolean idle = RadioService.STATE_IDLE.equals(state) || RadioService.STATE_COMPLETED.equals(state);
        boolean error = RadioService.STATE_ERROR.equals(state);

        badge.setText(station != null ? station.getBadge() : "");
        if (name != null) setIfChanged(stationName, name);
        String meta = station != null ? StationAdapter.fullMetaLine(activity, station) : "";
        setIfChanged(stationMeta, meta);
        stationMeta.setVisibility(meta.isEmpty() ? View.GONE : View.VISIBLE);
        identity.setContentDescription(meta.isEmpty() ? stationName.getText()
                : activity.getString(R.string.cd_player_identity, stationName.getText(), spokenMeta(meta)));

        long sleepMs = snapshot != null ? snapshot.getSleepRemainingMs() : 0L;
        boolean fading = !idle && !error && playing && sleepMs > 0 && sleepMs <= SLEEP_FADE_MS;
        String retry = snapshot != null ? PlaybackLabels.retryLabel(activity, snapshot) : null;
        String statusText;
        if (idle) {
            statusText = activity.getString(R.string.mini_idle_last);
        } else if (error) {
            statusText = activity.getString(R.string.status_error_station);
        } else if (retry != null) {
            statusText = retry;
        } else if (RadioService.STATE_INTERRUPTED.equals(state)) {
            statusText = activity.getString(R.string.status_interrupted);
        } else {
            statusText = activity.getString(PlaybackLabels.stateLabel(state));
            if (fading) statusText = activity.getString(R.string.status_fading, statusText);
        }
        boolean live = !idle && !error;
        String key = (live ? "L" : "") + (RadioService.STATE_PLAYING.equals(state) ? "P" : "") + statusText;
        if (!key.equals(shownStatus)) {
            shownStatus = key;
            if (live) {
                String liveLabel = activity.getString(R.string.player_live);
                SpannableStringBuilder sb = new SpannableStringBuilder(
                        activity.getString(R.string.player_status_live, liveLabel, statusText));
                int dot = MaterialColors.getColor(status, RadioService.STATE_PLAYING.equals(state)
                        ? androidx.appcompat.R.attr.colorPrimary : com.google.android.material.R.attr.colorOutline);
                sb.setSpan(new ForegroundColorSpan(dot), 0, liveLabel.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                status.setText(sb);
                status.setContentDescription(activity.getString(R.string.cd_player_live_state, statusText));
            } else {
                status.setText(statusText);
                status.setContentDescription(null);
            }
        }

        if (error && snapshot != null) {
            String code = snapshot.getErrorCode();
            int msg = RadioService.ERROR_NETWORK.equals(code) ? R.string.error_network
                    : RadioService.ERROR_SOURCE.equals(code) ? R.string.error_source : R.string.error_unknown;
            errorText.setText(msg);
            errorStrip.setVisibility(View.VISIBLE);
        } else {
            errorStrip.setVisibility(View.GONE);
        }

        String np = snapshot != null ? snapshot.getNowPlaying().trim() : "";
        if (live && !np.isEmpty()) {
            setIfChanged(nowPlaying, activity.getString(R.string.now_playing_line, np));
            nowPlaying.setContentDescription(activity.getString(R.string.cd_now_playing_full, np));
            nowPlaying.setVisibility(View.VISIBLE);
        } else {
            nowPlaying.setVisibility(View.GONE);
        }

        ViewUpdates.setIcon(playButton, playing ? R.drawable.ic_pause : R.drawable.ic_play);
        ViewUpdates.setContentDescription(playButton, activity.getString(error ? R.string.player_retry
                : playing ? R.string.cd_pause
                : RadioService.STATE_PAUSED.equals(state) ? R.string.cd_resume : R.string.cd_play));
        boolean waitingNetwork = snapshot != null && snapshot.isWaitingNetwork();
        boolean loading = (RadioService.STATE_CONNECTING.equals(state) || RadioService.STATE_BUFFERING.equals(state))
                && !waitingNetwork;
        playProgress.setVisibility(loading ? View.VISIBLE : View.INVISIBLE);

        boolean session = !idle;
        prevButton.setEnabled(session);
        nextButton.setEnabled(session);
        prevButton.setAlpha(session ? 1f : 0.38f);
        nextButton.setAlpha(session ? 1f : 0.38f);
        List<Station> cycle = StationRepository.byFilter(prefs.getStationRegion());
        if (cycle.isEmpty()) cycle = StationRepository.getStations();
        Station prev = StationCycle.previous(cycle, currentUrl);
        Station next = StationCycle.next(cycle, currentUrl);
        prevButton.setContentDescription(prev != null
                ? activity.getString(R.string.cd_prev_station, prev.getName())
                : activity.getString(R.string.cd_prev_station_plain));
        nextButton.setContentDescription(next != null
                ? activity.getString(R.string.cd_next_station, next.getName())
                : activity.getString(R.string.cd_next_station_plain));

        sleepButton.setEnabled(session);
        closeButton.setEnabled(session);
        if (session && sleepMs > 0) {
            String remaining = mini.sleepRemainingText();
            sleepButton.setText(fading ? activity.getString(R.string.player_sleep_fading) : remaining);
            sleepButton.setContentDescription(activity.getString(R.string.cd_sleep_remaining, remaining));
        } else {
            sleepButton.setText(R.string.player_sleep);
            sleepButton.setContentDescription(activity.getString(R.string.cd_sleep_timer));
        }

        counterRunning = RadioService.STATE_PLAYING.equals(state);
        counterNote.setVisibility(counterRunning ? View.GONE : View.VISIBLE);
        renderTitle();
    }

    @NonNull
    private String spokenMeta(@NonNull String meta) {
        return PlaybackLabels.spoken(activity, meta); // C7
    }

    // ===== Hedef bloğu =====

    /**
     * S4: "Bugün X / Y" saniyeli; kalan / tuttu / fazla; hafta sonu eki. Dokunulamaz; TalkBack açıklaması
     * dakika hassasiyetinde.
     */
    void showProgress(long played, long goal, boolean goalReached, boolean weekend) {
        boolean reached = goalReached || played >= goal;
        int percent = StatsHelper.progressPercent(played, goal);
        int ringValue = reached ? 100 : percent;
        if (goalRing.getProgress() != ringValue) goalRing.setProgressCompat(ringValue, false);
        goalRingText.setText(reached ? activity.getString(R.string.today_ring_done)
                : activity.getString(R.string.today_ring_percent, percent));
        setIfChanged(todayText, activity.getString(R.string.player_today,
                TimeFormatter.formatShort(played), TimeFormatter.formatGoal(goal)));

        String remaining;
        String remainingSpoken;
        if (reached) {
            long over = played - goal;
            remaining = over >= 60_000L
                    ? activity.getString(R.string.player_goal_over, TimeFormatter.formatGoal(over))
                    : activity.getString(R.string.player_goal_done);
            remainingSpoken = remaining;
        } else {
            remaining = activity.getString(R.string.goal_remaining, TimeFormatter.formatShort(goal - played));
            remainingSpoken = activity.getString(R.string.goal_remaining,
                    TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(goal - played)));
        }
        if (weekend) {
            remaining = activity.getString(R.string.player_weekend_suffix, remaining);
            remainingSpoken = activity.getString(R.string.player_weekend_suffix, remainingSpoken);
        }
        setIfChanged(goalRemaining, remaining);

        String playedSpoken = played > 0 && played < 60_000L
                ? activity.getString(R.string.today_less_than_minute) : TimeFormatter.formatGoal(played);
        StringBuilder cd = new StringBuilder(activity.getString(R.string.cd_player_goal,
                playedSpoken, TimeFormatter.formatGoal(goal), percent));
        cd.append(' ').append(remainingSpoken).append('.');
        if (streak != null) cd.append(' ').append(streak).append('.');
        if (!counterRunning) cd.append(' ').append(activity.getString(R.string.player_counter_note)).append('.');
        String desc = PlaybackLabels.spoken(activity, cd); // V7-24: "✓", "·" okunmasın
        if (!desc.equals(goalDescription)) {
            goalDescription = desc;
            goalCard.setContentDescription(desc);
        }
    }

    /** Ana karttaki seri metniyle aynı (DB'ye ikinci kez gidilmez). */
    void setStreakText(@Nullable CharSequence text) {
        streak = text;
        if (text == null || text.length() == 0) {
            streakText.setVisibility(View.GONE);
        } else {
            setIfChanged(streakText, text);
            streakText.setVisibility(View.VISIBLE);
        }
    }

    private static void setIfChanged(@NonNull TextView view, @NonNull CharSequence text) {
        if (!Objects.equals(view.getText().toString(), text.toString())) view.setText(text);
    }
}
