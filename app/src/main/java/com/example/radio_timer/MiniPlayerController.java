package com.example.radio_timer;

import android.content.Intent;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.Locale;

/**
 * Adım 1 A10: ana ekran ve bölüm listesindeki ortak mini oynatıcı şeridi ({@code view_mini_player.xml}).
 * Servisin {@link RadioService#ACTION_STATE_UPDATE} yayınından beslenir; ▶/❚❚ = TOGGLE, ☾ = uyku zamanlayıcı
 * diyaloğu, gövde = podcast'te PlayerActivity (radyoda ekran sahibinin seçtiği davranış).
 * Faz B'de bu görünüm BottomSheetBehavior'lı sayfanın daraltılmış hâli olur; Tur 5'te veri kaynağı
 * MediaController'a geçer, görünüm bağlama kodu aynı kalır.
 */
final class MiniPlayerController {

    /** Radyo modunda gövdeye dokunma. */
    interface RadioBodyAction {
        void onRadioBodyClick();
    }

    /** Şerit görünür/gizli olduğunda ya da yüksekliği değiştiğinde (liste alt dolgusu için). */
    interface LayoutListener {
        void onMiniPlayerLayoutChanged();
    }

    /** Uyku zamanlayıcı seçenekleri (dakika). */
    private static final int[] SLEEP_OPTIONS = {15, 30, 45, 60};

    private final AppCompatActivity activity;
    private final View root;
    private final TextView badge;
    private final TextView title;
    private final TextView subtitle;
    private final TextView sleepText;
    private final MaterialButton sleepButton;
    private final MaterialButton toggle;
    private final LinearProgressIndicator progress;
    private final boolean hideWhenIdle;
    private final int basePaddingBottom;
    private final int basePaddingLeft;
    private final int basePaddingRight;

    @Nullable private RadioBodyAction radioBodyAction;
    @Nullable private LayoutListener layoutListener;

    private boolean episodeMode = false;
    @Nullable private String showId;
    @Nullable private String episodeId;
    @NonNull private String playerState = RadioService.STATE_IDLE;
    private long sleepRemainingMs = 0L;

    /**
     * @param hideWhenIdle true: oturum yokken şerit gizlenir (bölüm listesi). false: her zaman görünür,
     *                     boşta son istasyonu gösterir ve ▶ onu başlatır (ana ekran).
     */
    MiniPlayerController(@NonNull AppCompatActivity activity, boolean hideWhenIdle) {
        this.activity = activity;
        this.hideWhenIdle = hideWhenIdle;
        root = activity.findViewById(R.id.miniPlayer);
        badge = activity.findViewById(R.id.miniPlayerBadge);
        title = activity.findViewById(R.id.miniPlayerTitle);
        subtitle = activity.findViewById(R.id.miniPlayerSubtitle);
        sleepText = activity.findViewById(R.id.miniPlayerSleepText);
        sleepButton = activity.findViewById(R.id.miniPlayerSleep);
        toggle = activity.findViewById(R.id.miniPlayerToggle);
        progress = activity.findViewById(R.id.miniPlayerProgress);
        basePaddingBottom = root.getPaddingBottom();
        basePaddingLeft = root.getPaddingLeft();
        basePaddingRight = root.getPaddingRight();

        toggle.setOnClickListener(v -> PlayerActivity.toggle(activity));
        sleepButton.setOnClickListener(v -> showSleepTimerDialog());
        activity.findViewById(R.id.miniPlayerBody).setOnClickListener(v -> onBodyClick());
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) notifyLayout();
        });
        root.setVisibility(hideWhenIdle ? View.GONE : View.VISIBLE);
    }

    void setRadioBodyAction(@Nullable RadioBodyAction action) {
        radioBodyAction = action;
    }

    void setLayoutListener(@Nullable LayoutListener listener) {
        layoutListener = listener;
    }

    /** Sistem çubuğu payları: alt (navigation bar) şeridin zemini altına uzar, içerik üstte kalır. */
    void setSystemInsets(int left, int right, int bottom) {
        root.setPadding(basePaddingLeft + left, root.getPaddingTop(), basePaddingRight + right,
                basePaddingBottom + bottom);
    }

    @NonNull
    View getView() {
        return root;
    }

    boolean isShown() {
        return root.getVisibility() == View.VISIBLE;
    }

    /** Görünürken şeridin yüksekliği (nav bar payı dahil); gizliyse 0. */
    int visibleHeight() {
        return isShown() ? root.getHeight() : 0;
    }

    boolean isEpisodeMode() {
        return episodeMode;
    }

    @NonNull
    String getPlayerState() {
        return playerState;
    }

    long getSleepRemainingMs() {
        return sleepRemainingMs;
    }

    /** Servis yayını gelmeden önceki boş durum: son istasyon (ana ekran). */
    void showIdle(@NonNull Station lastStation) {
        episodeMode = false;
        showId = null;
        episodeId = null;
        playerState = RadioService.STATE_IDLE;
        if (hideWhenIdle) {
            setShown(false);
            return;
        }
        badge.setText(lastStation.getBadge());
        title.setText(lastStation.getName());
        setSubtitle(activity.getString(R.string.mini_idle_last), false);
        progress.setVisibility(View.GONE);
        renderToggle(false);
        renderSleep(0L);
        updateDescription();
        setShown(true);
    }

    /** {@link RadioService#ACTION_STATE_UPDATE} yayınını şeride uygular. */
    void bind(@NonNull Intent intent) {
        String state = intent.getStringExtra(RadioService.EXTRA_PLAYER_STATE);
        playerState = state != null ? state : RadioService.STATE_IDLE;
        boolean playing = intent.getBooleanExtra(RadioService.EXTRA_IS_PLAYING, false);
        episodeMode = PlayerActivity.MEDIA_TYPE_EPISODE.equals(intent.getStringExtra(RadioService.EXTRA_MEDIA_TYPE));
        showId = intent.getStringExtra(RadioService.EXTRA_SHOW_ID);
        episodeId = intent.getStringExtra(RadioService.EXTRA_EPISODE_ID);

        if (hideWhenIdle && RadioService.STATE_IDLE.equals(playerState)) {
            setShown(false);
            sleepRemainingMs = 0L;
            return;
        }

        boolean error = RadioService.STATE_ERROR.equals(playerState);
        if (episodeMode) {
            PodcastShow show = showId != null ? PodcastCatalog.find(showId) : null;
            badge.setText(show != null ? show.id.toUpperCase(Locale.ROOT) : "");
            title.setText(intent.getStringExtra(RadioService.EXTRA_EPISODE_TITLE));
            if (error) {
                setSubtitle(activity.getString(R.string.error_with_hint,
                        activity.getString(R.string.error_episode),
                        activity.getString(R.string.error_episode_hint)), true);
            } else {
                float speed = intent.getFloatExtra(RadioService.EXTRA_SPEED, 1f);
                setSubtitle(activity.getString(R.string.mini_status_now_playing,
                        activity.getString(PlayerActivity.stateLabel(playerState)),
                        TimeFormatter.formatSpeed(speed)), false);
            }
            long pos = intent.getLongExtra(RadioService.EXTRA_POSITION_MS, 0L);
            long dur = intent.getLongExtra(RadioService.EXTRA_DURATION_MS, 0L);
            if (dur > 0) {
                progress.setProgress((int) Math.max(0, Math.min(1000, pos * 1000 / dur)));
                progress.setVisibility(View.VISIBLE);
            } else {
                progress.setVisibility(View.GONE);
            }
        } else {
            String url = intent.getStringExtra(RadioService.EXTRA_STATION_URL);
            Station station = StationRepository.findByUrl(url);
            String name = intent.getStringExtra(RadioService.EXTRA_STATION_NAME);
            if (name == null && station != null) name = station.getName();
            if (name != null) title.setText(name);
            badge.setText(station != null ? station.getBadge() : "");
            progress.setVisibility(View.GONE);
            if (error) {
                String code = intent.getStringExtra(RadioService.EXTRA_ERROR_CODE);
                int msg = RadioService.ERROR_NETWORK.equals(code) ? R.string.error_network
                        : RadioService.ERROR_SOURCE.equals(code) ? R.string.error_source : R.string.error_unknown;
                // K2: hata + tekrar deneme ipucu (▶ ya da şeride dokunmak TOGGLE ⇒ yeniden prepare)
                setSubtitle(activity.getString(R.string.error_with_hint, activity.getString(msg),
                        activity.getString(R.string.error_retry_hint)), true);
            } else if (isIdle()) {
                // B4: boşta son istasyon "seçili" gibi görünmesin
                setSubtitle(activity.getString(R.string.mini_idle_last), false);
            } else {
                String status = activity.getString(radioStateLabel(playerState));
                String nowPlaying = intent.getStringExtra(RadioService.EXTRA_NOW_PLAYING);
                String np = nowPlaying != null ? nowPlaying.trim() : "";
                // §2.2: canlı yayında ICY/ID3 başlığı varsa durumla birlikte "Çalıyor · ♪ Başlık"
                setSubtitle(np.isEmpty() ? status : activity.getString(R.string.mini_status_now_playing,
                        status, activity.getString(R.string.now_playing_line, np)), false);
            }
        }
        renderToggle(playing);
        renderSleep(intent.getLongExtra(RadioService.EXTRA_SLEEP_REMAINING_MS, 0L));
        updateDescription();
        setShown(true);
    }

    /** Radyo durum etiketi (boşta "Dinlemeye başlamak için dokun"). */
    private static int radioStateLabel(@NonNull String state) {
        if (RadioService.STATE_COMPLETED.equals(state)) return R.string.state_idle;
        return PlayerActivity.stateLabel(state);
    }

    private void setSubtitle(@NonNull CharSequence text, boolean error) {
        subtitle.setText(text);
        subtitle.setTextColor(ContextCompat.getColor(subtitle.getContext(),
                error ? R.color.error : R.color.text_secondary));
    }

    private void renderToggle(boolean playing) {
        toggle.setIconResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        toggle.setContentDescription(activity.getString(playing ? R.string.cd_pause : R.string.cd_play));
    }

    /** Oturum yok: idle ya da canlı modda bitmiş (completed yalnız bölümde anlamlı). */
    private boolean isIdle() {
        return RadioService.STATE_IDLE.equals(playerState)
                || (!episodeMode && RadioService.STATE_COMPLETED.equals(playerState));
    }

    private void renderSleep(long remainingMs) {
        sleepRemainingMs = Math.max(0L, remainingMs);
        // B4: boşta uyku düğmesi gizli (işlevsiz soluk ikon yerine)
        boolean enabled = !RadioService.STATE_IDLE.equals(playerState);
        sleepButton.setVisibility(enabled ? View.VISIBLE : View.GONE);
        sleepButton.setEnabled(enabled);
        if (enabled && sleepRemainingMs > 0) {
            // C5: yalnız süre ("14 dk"); ekran okuyucu için tam cümle.
            String remaining = TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(sleepRemainingMs));
            sleepText.setText(remaining);
            sleepText.setVisibility(View.VISIBLE);
            sleepButton.setContentDescription(activity.getString(R.string.cd_sleep_remaining, remaining));
        } else {
            sleepText.setVisibility(View.GONE);
            sleepButton.setContentDescription(activity.getString(R.string.cd_sleep_timer));
        }
        sleepText.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** TalkBack: gövde tek odak — "Şimdi çalıyor: X, durum. Podcast'te oynatıcıyı açar." */
    private void updateDescription() {
        View body = activity.findViewById(R.id.miniPlayerBody);
        String desc = !episodeMode && isIdle()
                ? activity.getString(R.string.cd_mini_player_idle, title.getText())
                : activity.getString(R.string.cd_mini_player, title.getText(), subtitle.getText());
        body.setContentDescription(desc);
        androidx.core.view.ViewCompat.replaceAccessibilityAction(body,
                androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                activity.getString(episodeMode ? R.string.a11y_open_player
                        : radioBodyAction != null ? R.string.cd_play_pause : R.string.a11y_open_radio), null);
    }

    private void setShown(boolean shown) {
        int v = shown ? View.VISIBLE : View.GONE;
        if (root.getVisibility() == v) return;
        root.setVisibility(v);
        notifyLayout();
    }

    private void notifyLayout() {
        if (layoutListener != null) layoutListener.onMiniPlayerLayoutChanged();
    }

    private void onBodyClick() {
        if (episodeMode && showId != null && episodeId != null) {
            activity.startActivity(PlayerActivity.intent(activity, showId, episodeId, false));
        } else if (radioBodyAction != null) {
            radioBodyAction.onRadioBodyClick();
        } else {
            activity.startActivity(new Intent(activity, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
    }

    // ===== Uyku zamanlayıcı (B3) =====

    private void showSleepTimerDialog() {
        if (RadioService.STATE_IDLE.equals(playerState)) return;
        final boolean active = sleepRemainingMs > 0;
        String[] items = new String[SLEEP_OPTIONS.length + (active ? 1 : 0)];
        for (int i = 0; i < SLEEP_OPTIONS.length; i++) {
            items[i] = activity.getString(R.string.sleep_option_minutes, SLEEP_OPTIONS[i]);
        }
        if (active) items[SLEEP_OPTIONS.length] = activity.getString(R.string.sleep_cancel);

        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.sleep_dialog_title)
                .setSingleChoiceItems(items, -1, (dialog, which) -> {
                    dialog.dismiss();
                    int minutes = which < SLEEP_OPTIONS.length ? SLEEP_OPTIONS[which] : 0;
                    sendSleepTimer(minutes);
                })
                .show();
    }

    /** @param minutes 15/30/45/60; 0 = iptal. Yalnız startService ve yalnız idle değilken. */
    private void sendSleepTimer(int minutes) {
        if (RadioService.STATE_IDLE.equals(playerState)) return;
        Intent intent = new Intent(activity, RadioService.class);
        intent.setAction(RadioService.ACTION_SLEEP_TIMER);
        intent.putExtra(RadioService.EXTRA_SLEEP_MINUTES, minutes);
        try {
            activity.startService(intent);
        } catch (IllegalStateException e) {
            return;
        }
        if (minutes > 0) {
            Toast.makeText(activity, activity.getString(episodeMode ? R.string.sleep_set_toast_episode
                    : R.string.sleep_set_toast, minutes), Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(activity, R.string.sleep_cancelled_toast, Toast.LENGTH_SHORT).show();
        }
    }
}
