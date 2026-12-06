package com.example.radio_timer;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

/**
 * Faz B2 S13: oynatma durumunun ortak arayüz metinleri (eskiden PlayerActivity'deki statikler).
 * Mini oynatıcı, oynatıcı sayfası, podcast denetleyicisi ve listeler kullanır.
 */
final class PlaybackLabels {

    private PlaybackLabels() {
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
     * ({@link PlaybackStateStore#consumeCredit(PlaybackSnapshot)}). B2 (A5-97): yalnız ekran sahibi (host) çağırır.
     * @return gösterilmesi gereken yeni bir kredi varsa true (ve "gösterildi" olarak işaretler).
     */
    static boolean takeNewCredit(@NonNull Context c, @NonNull PlaybackSnapshot snapshot) {
        return PlaybackStateStore.get(c).consumeCredit(snapshot);
    }

    /**
     * Tur 5 T8: servis yeniden bağlanmayı denerken durum metni ("İnternet yok · …" / "Bağlantı koptu ·
     * yeniden bağlanıyor (2/5)"); hata/boşta ya da deneme yokken null.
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
}
