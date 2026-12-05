package com.example.radio_timer;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Build;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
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
import androidx.core.view.ViewCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;
import java.util.Objects;

/**
 * Faz B1 (S1–S9): ana ekran ve bölüm listesindeki sürüklenebilir oynatıcı sayfası ({@code view_player_sheet.xml}).
 * {@link MiniPlayerController}'ı sarar (peek alanı) ve radyo tam görünümünü ({@code view_player_full_radio.xml})
 * snapshot'tan bağlar. Fragment yok (B2'de gerekir).
 * <ul>
 *   <li>Görünürlük yalnız sayfa durumuyla: Main'de hideable=false (mini her zaman), bölüm listesinde boşta HIDDEN.</li>
 *   <li>peek = ölçülen mini yüksekliği + nav bar payı; liste dolgusu {@link #collapsedHeight()}'ten.</li>
 *   <li>Açıkken geri = küçült (predictive back; hideable geçici kapatılır, aksi halde sayfa gizlenir).</li>
 *   <li>B1'de podcast oturumunda ve bölüm listesinde sayfa kilitli mini (S7).</li>
 * </ul>
 */
final class PlayerSheetController {

    /** Ekran sahibinin sağladığı eylemler (yalnız genişleyebilen sayfada). */
    interface Host {
        /** Boştaki mini'ye dokunma: son istasyonu çal ve sayfayı aç (A4-77). */
        void onPlayLastStation();
    }

    /** Sayfanın kapladığı alt alan değişti (liste dolgusu, Snackbar). */
    interface LayoutListener {
        void onPlayerSheetLayoutChanged();
    }

    private static final long SLEEP_FADE_MS = 30_000L;

    private final AppCompatActivity activity;
    private final MiniPlayerController mini;
    private final View sheet;
    private final View miniRoot;
    private final View full;
    private final PlayerSheetBehavior<View> behavior;
    private final boolean hideWhenIdle;
    private final boolean expandable;
    private final PreferenceHelper prefs;
    private final OnBackPressedCallback backCallback;
    private final int colorCollapsed;
    private final int colorExpanded;
    private final ArgbEvaluator argb = new ArgbEvaluator();

    // Tam görünüm
    private final View topBar;
    private final TextView sheetTitle;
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
    /** Son yerleşik durum (EXPANDED/COLLAPSED/HIDDEN); odak taşıma yalnız gerçek geçişte. */
    private int lastSettledState;
    /** Son uygulanan durum (restore sonrası callback'siz değişimi yakalamak için). */
    private int lastAppliedState = -1;
    private boolean showClosedSnackbarOnCollapse = false;
    /** Podcast çalarken istasyona dokunuldu: canlı yayın gelince sayfa açılır (kullanıcı eylemi). */
    private boolean expandWhenLive = false;

    // Tam görünüm verisi
    @Nullable private String currentUrl;
    @NonNull private String playerState = RadioService.STATE_IDLE;
    private boolean isPlaying = false;
    private boolean episodeMode = false;
    @Nullable private String shownStatus;
    @Nullable private String goalDescription;
    @Nullable private CharSequence streak;
    private boolean counterRunning = false;

    PlayerSheetController(@NonNull AppCompatActivity activity, boolean hideWhenIdle, boolean expandable) {
        this.activity = activity;
        this.hideWhenIdle = hideWhenIdle;
        this.expandable = expandable;
        prefs = new PreferenceHelper(activity);
        mini = new MiniPlayerController(activity, hideWhenIdle);
        sheet = activity.findViewById(R.id.playerSheet);
        miniRoot = activity.findViewById(R.id.miniPlayer);
        full = activity.findViewById(R.id.playerFull);

        topBar = activity.findViewById(R.id.playerTopBar);
        sheetTitle = activity.findViewById(R.id.playerSheetTitle);
        badge = activity.findViewById(R.id.playerBadge);
        identity = activity.findViewById(R.id.playerIdentity);
        stationName = activity.findViewById(R.id.playerStationName);
        stationMeta = activity.findViewById(R.id.playerStationMeta);
        status = activity.findViewById(R.id.playerStatus);
        nowPlaying = activity.findViewById(R.id.playerNowPlaying);
        errorStrip = activity.findViewById(R.id.playerErrorStrip);
        errorText = activity.findViewById(R.id.playerErrorText);
        goalCard = activity.findViewById(R.id.playerGoalCard);
        goalRing = activity.findViewById(R.id.playerGoalRing);
        goalRingText = activity.findViewById(R.id.playerGoalRingText);
        todayText = activity.findViewById(R.id.playerToday);
        goalRemaining = activity.findViewById(R.id.playerGoalRemaining);
        streakText = activity.findViewById(R.id.playerStreak);
        counterNote = activity.findViewById(R.id.playerCounterNote);
        prevButton = activity.findViewById(R.id.playerPrev);
        nextButton = activity.findViewById(R.id.playerNext);
        playButton = activity.findViewById(R.id.playerPlay);
        playProgress = activity.findViewById(R.id.playerPlayProgress);
        sleepButton = activity.findViewById(R.id.playerSleep);
        closeButton = activity.findViewById(R.id.playerClose);
        buttonsRow = activity.findViewById(R.id.playerButtons);

        colorCollapsed = MaterialColors.getColor(sheet, com.google.android.material.R.attr.colorSurfaceContainerHigh);
        colorExpanded = MaterialColors.getColor(sheet, com.google.android.material.R.attr.colorSurface);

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
        if (hideWhenIdle) behavior.setState(BottomSheetBehavior.STATE_HIDDEN);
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
        // Restore (döndürme) durumu callback'siz uygular; ilk yerleşimde eşitle.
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
        mini.setRadioBodyAction(expandable ? this::onRadioBodyClick : null);

        ViewCompat.setAccessibilityPaneTitle(sheet, activity.getString(R.string.player_sheet_pane));
        ViewCompat.setAccessibilityHeading(sheetTitle, true);

        activity.findViewById(R.id.playerCollapse).setOnClickListener(v -> collapse());
        prevButton.setOnClickListener(v -> sendStep(RadioService.ACTION_PREV_STATION));
        nextButton.setOnClickListener(v -> sendStep(RadioService.ACTION_NEXT_STATION));
        playButton.setOnClickListener(v -> PlayerActivity.toggle(activity));
        activity.findViewById(R.id.playerRetry).setOnClickListener(v -> PlayerActivity.toggle(activity));
        sleepButton.setOnClickListener(v -> mini.showSleepTimerDialog());
        closeButton.setOnClickListener(v -> closePlayback());

        applyConfiguration();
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

    /** Sayfanın daraltılmışken kapladığı alt yükseklik (nav bar dahil); gizliyse 0. */
    int collapsedHeight() {
        return mini.isShown() ? behavior.getPeekHeight() : 0;
    }

    boolean isShown() {
        return mini.isShown();
    }

    /** Snackbar çapası: açıkken alt düğme satırı, daraltılmışken mini, gizliyse null. */
    @Nullable
    View snackbarAnchor() {
        if (isExpanded()) return buttonsRow;
        return mini.isShown() ? miniRoot : null;
    }

    /** Sayfayı açar (radyo modunda ve şerit görünürken). Kilitliyse yok sayılır. */
    void expand() {
        if (!expandable || episodeMode || !mini.isShown()) return;
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    /** İstasyona dokunma (S6): podcast oturumundan geçiliyorsa canlı yayın ilk geldiğinde açar. */
    void expandForStation() {
        if (episodeMode) {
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

    /** Sistem çubuğu payları: alt/yan pay sayfa köküne, üst pay tam görünüme (sayfa açıkken status bar altı). */
    void setSystemInsets(int left, int top, int right, int bottom) {
        sheet.setPadding(left, 0, right, bottom);
        full.setPadding(0, top, 0, 0);
        navInset = bottom;
        updatePeek();
    }

    private void onMiniLayoutChanged() {
        updatePeek();
        if (hideWhenIdle) {
            int state = behavior.getState();
            if (!mini.isShown()) {
                if (state != BottomSheetBehavior.STATE_HIDDEN) behavior.setState(BottomSheetBehavior.STATE_HIDDEN);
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
            ViewCompat.setStateDescription(sheet, activity.getString(expanded
                    ? R.string.state_sheet_expanded : R.string.state_sheet_collapsed));
            backCallback.setEnabled(expanded);
            if (fromCallback && state != lastSettledState) {
                if (expanded) {
                    sheetTitle.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                } else if (state == BottomSheetBehavior.STATE_COLLAPSED) {
                    mini.getBody().performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                }
            }
            lastSettledState = state;
            if (state == BottomSheetBehavior.STATE_COLLAPSED && showClosedSnackbarOnCollapse) {
                showClosedSnackbarOnCollapse = false;
                showClosedSnackbar();
            }
            notifyLayout();
        } else if (state == BottomSheetBehavior.STATE_DRAGGING || state == BottomSheetBehavior.STATE_SETTLING) {
            miniRoot.setVisibility(View.VISIBLE);
            full.setVisibility(View.VISIBLE);
        }
    }

    /** S5: mini solar / tam belirir, rozet büyür; ▶ uçmaz. Azaltılmış harekette eşikli. */
    private void applySlide(float slideOffset) {
        float o = Math.max(0f, Math.min(1f, slideOffset));
        if (!animationsEnabled()) o = o >= 0.5f ? 1f : 0f;
        float fullAlpha = Math.max(0f, (o - 0.2f) / 0.8f);
        miniRoot.setAlpha(1f - Math.min(1f, o * 3f));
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

    /** Rozet boyutu (büyük yazı / kısa ekran / yatay) ve yatayda iki sütun (S4, A4-82/83). */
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
            LinearLayout columns = activity.findViewById(R.id.playerColumns);
            columns.setOrientation(LinearLayout.HORIZONTAL);
            columns.setGravity(android.view.Gravity.CENTER_VERTICAL);
            int gap = Math.round(24 * activity.getResources().getDisplayMetrics().density);
            setColumn(activity.findViewById(R.id.playerIdentityColumn), 0);
            setColumn(activity.findViewById(R.id.playerControlsColumn), gap);
        }
    }

    private static void setColumn(@NonNull View column, int marginStart) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(marginStart);
        column.setLayoutParams(lp);
    }

    // ===== Dokunma =====

    private void onRadioBodyClick() {
        boolean idle = RadioService.STATE_IDLE.equals(mini.getPlayerState())
                || RadioService.STATE_COMPLETED.equals(mini.getPlayerState());
        if (idle && host != null) {
            host.onPlayLastStation();
        } else {
            expand();
        }
    }

    /** ⏮/⏭: servis bölge filtresi sırasıyla adım atar (StationCycle; kilit ekranıyla aynı). */
    private void sendStep(@NonNull String action) {
        if (!isSessionActive()) return;
        PlayerActivity.startForegroundCompat(activity, new Intent(activity, RadioService.class).setAction(action));
    }

    /** ✕ Kapat: onaysız ACTION_STOP (startService), sayfa küçülür, "Oynatma kapatıldı". */
    private void closePlayback() {
        if (!isSessionActive()) return;
        PlayerActivity.startServiceSafe(activity, new Intent(activity, RadioService.class)
                .setAction(RadioService.ACTION_STOP));
        if (isExpanded() || behavior.getState() == BottomSheetBehavior.STATE_SETTLING) {
            showClosedSnackbarOnCollapse = true;
            collapse();
        } else {
            showClosedSnackbar();
        }
    }

    private void showClosedSnackbar() {
        View root = (View) sheet.getParent();
        Snackbar bar = Snackbar.make(root, R.string.snackbar_playback_closed, Snackbar.LENGTH_SHORT);
        View anchor = snackbarAnchor();
        if (anchor != null) bar.setAnchorView(anchor);
        bar.show();
    }

    private boolean isSessionActive() {
        return !RadioService.STATE_IDLE.equals(playerState) && !RadioService.STATE_COMPLETED.equals(playerState);
    }

    // ===== Bağlama =====

    /** Servis anlık görüntüsü: mini + (canlıda) tam görünüm. */
    void bind(@NonNull PlaybackSnapshot snapshot) {
        mini.bind(snapshot);
        episodeMode = snapshot.isEpisode();
        // S7: podcast oturumunda sayfa mini'de kilitli (mini → PlayerActivity)
        behavior.setLocked(!expandable || episodeMode);
        if (episodeMode) {
            collapse();
            return;
        }
        String url = snapshot.getStationUrl();
        Station station = StationRepository.findByUrl(url);
        String name = snapshot.getStationName();
        if (name == null && station != null) name = station.getName();
        renderRadio(station, name, snapshot.getPlayerState(), snapshot.isPlaying(), snapshot);
        if (expandWhenLive) {
            expandWhenLive = false;
            expand();
        }
    }

    /** Servis durumu yokken (ana ekran): son istasyon + ▶ (S9: süreç ölümünde boş kalmaz). */
    void showIdle(@NonNull Station lastStation) {
        mini.showIdle(lastStation);
        episodeMode = false;
        expandWhenLive = false;
        behavior.setLocked(!expandable);
        renderRadio(lastStation, lastStation.getName(), RadioService.STATE_IDLE, false, null);
    }

    /** İyimser: PLAY_STATION gönderildi, yayın gelene kadar ad/rozet + "Bağlanıyor…". */
    void showPending(@NonNull Station station) {
        if (episodeMode) return;
        renderRadio(station, station.getName(), RadioService.STATE_CONNECTING, true, null);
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

        // Durum satırı (A4-75)
        long sleepMs = snapshot != null ? snapshot.getSleepRemainingMs() : 0L;
        boolean fading = !idle && !error && playing && sleepMs > 0 && sleepMs <= SLEEP_FADE_MS;
        String retry = snapshot != null ? PlayerActivity.retryLabel(activity, snapshot) : null;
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
            statusText = activity.getString(PlayerActivity.stateLabel(state));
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
                // ● CANLI: çalarken colorPrimary (kırmızı değil), değilse soluk outline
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

        // Hata şeridi: mevcut error_code ipuçları + [Yeniden dene]
        if (error && snapshot != null) {
            String code = snapshot.getErrorCode();
            int msg = RadioService.ERROR_NETWORK.equals(code) ? R.string.error_network
                    : RadioService.ERROR_SOURCE.equals(code) ? R.string.error_source : R.string.error_unknown;
            errorText.setText(msg);
            errorStrip.setVisibility(View.VISIBLE);
        } else {
            errorStrip.setVisibility(View.GONE);
        }

        // ♪ şu an çalan (en çok 2 satır; yoksa satır gizli; canlı bölge değil)
        String np = snapshot != null ? snapshot.getNowPlaying().trim() : "";
        if (live && !np.isEmpty()) {
            setIfChanged(nowPlaying, activity.getString(R.string.now_playing_line, np));
            nowPlaying.setContentDescription(activity.getString(R.string.cd_now_playing_full, np));
            nowPlaying.setVisibility(View.VISIBLE);
        } else {
            nowPlaying.setVisibility(View.GONE);
        }

        // ❚❚ / ▶
        playButton.setIconResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        playButton.setContentDescription(activity.getString(error ? R.string.player_retry
                : playing ? R.string.cd_pause
                : RadioService.STATE_PAUSED.equals(state) ? R.string.cd_resume : R.string.cd_play));
        boolean waitingNetwork = snapshot != null && snapshot.isWaitingNetwork();
        boolean loading = (RadioService.STATE_CONNECTING.equals(state) || RadioService.STATE_BUFFERING.equals(state))
                && !waitingNetwork;
        playProgress.setVisibility(loading ? View.VISIBLE : View.INVISIBLE);

        // ⏮ ⏭ (komşu adları açıklamada; oturum yokken kapalı: servis boşken adım atamaz)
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

        // Uyku (kalan süre mini ile aynı yuvarlama) ve Kapat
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

        // "Sayaç yalnız ses çalarken ilerler" (çalmıyorken)
        counterRunning = RadioService.STATE_PLAYING.equals(state);
        counterNote.setVisibility(counterRunning ? View.GONE : View.VISIBLE);
    }

    /** "~B2–C1" ⇒ "yaklaşık B2 ile C1" (TalkBack). */
    @NonNull
    private String spokenMeta(@NonNull String meta) {
        return meta.replace("~", activity.getString(R.string.a11y_about) + " ").replace("–", " – ");
    }

    // ===== Hedef bloğu (Main'in showProgress'i besler) =====

    /**
     * S4: "Bugün X / Y" saniyeli; kalan / tuttu / fazla; hafta sonu eki. Dokunulamaz; TalkBack açıklaması
     * dakika hassasiyetinde (saniyelik metin okunmaz).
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
        String desc = cd.toString();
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
