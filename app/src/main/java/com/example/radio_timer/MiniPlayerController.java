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
 * Ekran sahibinin {@link PlaybackStateStore} gözlemcisinden {@link #bind(PlaybackSnapshot)} ile beslenir
 * (Tur 5 T11; şeridin kendi alıcısı yok). ▶/❚❚ = TOGGLE, gövde = ekran sahibinin eylemi (Faz B2: her modda sayfayı açar).
 * Faz B1: oynatıcı sayfasının ({@link PlayerSheetController}) daraltılmış hâli. Kök görünürlüğü değişmez;
 * "gösterilsin mi" bilgisi {@link #isShown()} + {@link LayoutListener} ile sayfaya iletilir (sayfa durumu).
 * S6: ☾ düğmesi kalktı; uyku diyaloğu ({@link #showSleepTimerDialog()}) sayfadan açılır, şeritte gösterge kalır.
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
    private final MaterialButton toggle;
    private final LinearProgressIndicator progress;
    private final boolean hideWhenIdle;
    /** Şerit gösterilmeli mi (bölüm listesinde boşta false ⇒ sayfa gizlenir). */
    private boolean shown;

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
        toggle = activity.findViewById(R.id.miniPlayerToggle);
        progress = activity.findViewById(R.id.miniPlayerProgress);

        // S6: ▶/❚❚ yalnız oynat/duraklat (sayfayı açmaz)
        toggle.setOnClickListener(v -> onToggleClick());
        activity.findViewById(R.id.miniPlayerBody).setOnClickListener(v -> onBodyClick());
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) notifyLayout();
        });
        shown = !hideWhenIdle;
    }

    /** V6-20: oturumsuz bölüm görünümünde ▶ kimlikli PLAY_EPISODE gönderir (TOGGLE son istasyonu çalardı). */
    private void onToggleClick() {
        if (episodeMode && RadioService.STATE_IDLE.equals(playerState)
                && showId != null && episodeId != null) {
            PlaybackCommands.playEpisode(activity, showId, episodeId);
        } else {
            PlaybackCommands.toggle(activity);
        }
    }

    void setRadioBodyAction(@Nullable RadioBodyAction action) {
        radioBodyAction = action;
    }

    void setLayoutListener(@Nullable LayoutListener listener) {
        layoutListener = listener;
    }

    @NonNull
    View getView() {
        return root;
    }

    /** Şerit gösterilmeli mi (sayfa gizli değil). Kökün görünürlüğü değil, sayfa kuralı (S1). */
    boolean isShown() {
        return shown;
    }

    /** Şeridin kendi yüksekliği (nav bar payı hariç; peek = bu + nav bar). */
    int measuredHeight() {
        return root.getHeight() > 0 ? root.getHeight() : root.getMeasuredHeight();
    }

    /** S8: yalnız görünen taraf canlı bölge olsun (TalkBack aynı durumu iki kez okumasın). */
    void setLiveRegionActive(boolean active) {
        androidx.core.view.ViewCompat.setAccessibilityLiveRegion(subtitle, active
                ? androidx.core.view.ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE
                : androidx.core.view.ViewCompat.ACCESSIBILITY_LIVE_REGION_NONE);
    }

    /** Gövde (TalkBack odağının döneceği yer). */
    @NonNull
    View getBody() {
        return activity.findViewById(R.id.miniPlayerBody);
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

    /** Servis durumu gelmeden önceki boş durum: son istasyon (ana ekran). */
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

    /**
     * Faz B3 C6: boşta son ortam bir bölümse (servis anlık görüntüsü ya da süreç ölümü sonrası kalıcı tercih):
     * dizi rozeti + bölüm adı, "Son dinlenen" alt satırı. ▶ kimlikli PLAY_EPISODE (V6-20), gövde sayfayı
     * podcast boşta görünümünde açar ({@link PlayerSheetController}).
     * @param episodeTitle bölüm adı (bilinmiyorsa dizi adı)
     */
    void showIdleEpisode(@NonNull String showId, @NonNull String episodeId, @NonNull String episodeTitle) {
        episodeMode = true;
        this.showId = showId;
        this.episodeId = episodeId;
        playerState = RadioService.STATE_IDLE;
        if (hideWhenIdle) {
            setShown(false);
            return;
        }
        PodcastShow show = PodcastCatalog.find(showId);
        badge.setText(show != null ? show.id.toUpperCase(Locale.ROOT) : "");
        title.setText(episodeTitle);
        setSubtitle(activity.getString(R.string.mini_idle_last_episode), false);
        progress.setVisibility(View.GONE);
        renderToggle(false);
        renderSleep(0L);
        updateDescription();
        setShown(true);
    }

    /** Tur 5 T11: {@link PlaybackStateStore} anlık görüntüsünü şeride uygular. */
    void bind(@NonNull PlaybackSnapshot snapshot) {
        String state = snapshot.getPlayerState();
        playerState = state != null ? state : RadioService.STATE_IDLE;
        boolean playing = snapshot.isPlaying();
        episodeMode = snapshot.isEpisode();
        showId = snapshot.getShowId();
        episodeId = snapshot.getEpisodeId();

        if (hideWhenIdle && RadioService.STATE_IDLE.equals(playerState)) {
            setShown(false);
            sleepRemainingMs = 0L;
            return;
        }

        boolean error = RadioService.STATE_ERROR.equals(playerState);
        // T8: yeniden bağlanma / ağ bekleme metni (yalnız hata ve boşta değilken; denemeler bitince hata ipucu)
        String retry = PlaybackLabels.retryLabel(activity, snapshot);
        if (episodeMode) {
            PodcastShow show = showId != null ? PodcastCatalog.find(showId) : null;
            badge.setText(show != null ? show.id.toUpperCase(Locale.ROOT) : "");
            title.setText(snapshot.getEpisodeTitle());
            if (error) {
                setSubtitle(activity.getString(R.string.error_with_hint,
                        activity.getString(R.string.error_episode),
                        activity.getString(R.string.error_episode_hint)), true);
            } else if (isIdle()) {
                // V6-21: oturum kapalıyken "Şimdi çalıyor" denmesin; C6: gövde oynatıcıyı açar (çalmaz)
                setSubtitle(activity.getString(R.string.mini_idle_last_episode), false);
            } else if (retry != null) {
                setSubtitle(retry, false);
            } else {
                float speed = snapshot.getSpeed();
                setSubtitle(activity.getString(R.string.mini_status_now_playing,
                        activity.getString(PlaybackLabels.stateLabel(playerState)),
                        TimeFormatter.formatSpeed(speed)), false);
            }
            long pos = snapshot.getPositionMs();
            long dur = snapshot.getDurationMs();
            if (dur > 0) {
                progress.setProgress((int) Math.max(0, Math.min(1000, pos * 1000 / dur)));
                progress.setVisibility(View.VISIBLE);
            } else {
                progress.setVisibility(View.GONE);
            }
        } else {
            String url = snapshot.getStationUrl();
            Station station = StationRepository.findByUrl(url);
            String name = snapshot.getStationName();
            if (name == null && station != null) name = station.getName();
            if (name != null) title.setText(name);
            badge.setText(station != null ? station.getBadge() : "");
            progress.setVisibility(View.GONE);
            if (error) {
                String code = snapshot.getErrorCode();
                int msg = RadioService.ERROR_NETWORK.equals(code) ? R.string.error_network
                        : RadioService.ERROR_SOURCE.equals(code) ? R.string.error_source : R.string.error_unknown;
                // K2: hata + tekrar deneme ipucu (▶ ya da şeride dokunmak TOGGLE ⇒ yeniden prepare)
                setSubtitle(activity.getString(R.string.error_with_hint, activity.getString(msg),
                        activity.getString(R.string.error_retry_hint)), true);
            } else if (isIdle()) {
                // B4: boşta son istasyon "seçili" gibi görünmesin
                setSubtitle(activity.getString(R.string.mini_idle_last), false);
            } else if (retry != null) {
                setSubtitle(retry, false);
            } else {
                String status = activity.getString(radioStateLabel(playerState));
                String nowPlaying = snapshot.getNowPlaying();
                String np = nowPlaying != null ? nowPlaying.trim() : "";
                // §2.2: canlı yayında ICY/ID3 başlığı varsa durumla birlikte "Çalıyor · ♪ Başlık"
                setSubtitle(np.isEmpty() ? status : activity.getString(R.string.mini_status_now_playing,
                        status, activity.getString(R.string.now_playing_line, np)), false);
            }
        }
        renderToggle(playing);
        renderSleep(snapshot.getSleepRemainingMs());
        updateDescription();
        setShown(true);
    }

    /** Radyo durum etiketi (boşta "Dinlemeye başlamak için dokun"). */
    private static int radioStateLabel(@NonNull String state) {
        if (RadioService.STATE_COMPLETED.equals(state)) return R.string.state_idle;
        return PlaybackLabels.stateLabel(state);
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
        boolean enabled = !RadioService.STATE_IDLE.equals(playerState);
        if (enabled && sleepRemainingMs > 0) {
            // C5 + S6: yalnız gösterge ("☾ 14 dk"); ekran okuyucu için gövde açıklamasına eklenir.
            sleepText.setText(activity.getString(R.string.mini_sleep_indicator, sleepRemainingText()));
            sleepText.setVisibility(View.VISIBLE);
        } else {
            sleepText.setVisibility(View.GONE);
        }
    }

    /** Uyku kalan süresi ("14 dk", yukarı yuvarlanmış; mini ve sayfa aynı). */
    @NonNull
    String sleepRemainingText() {
        return TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(sleepRemainingMs));
    }

    /** TalkBack: gövde tek odak — "Şimdi çalıyor: X, durum. Podcast'te oynatıcıyı açar." */
    private void updateDescription() {
        View body = activity.findViewById(R.id.miniPlayerBody);
        String desc = isIdle()
                ? activity.getString(episodeMode ? R.string.cd_mini_player_idle_episode : R.string.cd_mini_player_idle,
                        title.getText())
                : activity.getString(R.string.cd_mini_player, title.getText(),
                        PlaybackLabels.spoken(activity, subtitle.getText()));
        if (sleepText.getVisibility() == View.VISIBLE) {
            desc = PlaybackLabels.joinSentence(desc,
                    activity.getString(R.string.cd_sleep_remaining, sleepRemainingText()));
        }
        body.setContentDescription(PlaybackLabels.spoken(activity, desc)); // V7-24
        // Faz B2: gövde her modda oynatıcı sayfasını açar.
        androidx.core.view.ViewCompat.replaceAccessibilityAction(body,
                androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                activity.getString(R.string.a11y_open_player), null);
    }

    /** S1/S2: kök GONE yapılmaz (Behavior bozulur); sayfa durumu bu bayrağa göre değişir. */
    private void setShown(boolean shown) {
        if (this.shown == shown) return;
        this.shown = shown;
        notifyLayout();
    }

    private void notifyLayout() {
        if (layoutListener != null) layoutListener.onMiniPlayerLayoutChanged();
    }

    /** Faz B2: gövde her modda ekran sahibinin eylemi (sayfayı açar / boştaysa son ortamı çalar). */
    private void onBodyClick() {
        if (radioBodyAction != null) radioBodyAction.onRadioBodyClick();
    }

    @Nullable
    String getShowId() {
        return showId;
    }

    @Nullable
    String getEpisodeId() {
        return episodeId;
    }

    // ===== Uyku zamanlayıcı (B3) =====

    /** Uyku diyaloğu (S6: tam görünümdeki Uyku düğmesinden açılır). */
    void showSleepTimerDialog() {
        showSleepDialog(activity, playerState, sleepRemainingMs, episodeMode);
    }

    /** Faz B2 S16: radyo ve podcast görünümlerinin ortak uyku diyaloğu (yalnız idle değilken). */
    static void showSleepDialog(@NonNull AppCompatActivity activity, @NonNull String playerState,
                                long sleepRemainingMs, boolean episodeMode) {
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
                    sendSleepTimer(activity, minutes, episodeMode);
                })
                .show();
    }

    /** @param minutes 15/30/45/60; 0 = iptal. Yalnız startService. */
    private static void sendSleepTimer(@NonNull AppCompatActivity activity, int minutes, boolean episodeMode) {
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
