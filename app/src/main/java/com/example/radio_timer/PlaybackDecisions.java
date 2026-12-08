package com.example.radio_timer;

import androidx.media3.common.Player;

/**
 * Oynatma durum makinesinin saf karar fonksiyonları (Android Context yok, birim testli).
 * Kurallar: docs/tur2-kararlar.md §3.1 / §3.2.
 */
public final class PlaybackDecisions {

    /** Bu süreden uzun kullanıcı duraklatmasından sonra canlı yayın yeniden hazırlanır. */
    public static final long STALE_PAUSE_MS = 30_000L;

    /** RESTART yalnız bölüm modunda (tamamlanmış bölüm baştan başlar). */
    public enum ToggleAction { PAUSE, RESUME, REPREPARE, RESTART }

    private PlaybackDecisions() {}

    /** Oynatma geçici olarak bastırılmış mı (ör. kısa süreli audio focus kaybı). */
    public static boolean isSuppressed(int playbackSuppressionReason) {
        return playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE;
    }

    /**
     * §3.1 öncelik listesine göre durum. {@code RadioService.STATE_*} değerlerinden birini döndürür, asla null.
     */
    public static String resolveState(boolean hasMedia, boolean hasError, boolean switchingSource,
                                      boolean playWhenReady, int playbackSuppressionReason,
                                      int exoPlaybackState, boolean readySincePrepare) {
        return resolveState(hasMedia, hasError, switchingSource, playWhenReady, playbackSuppressionReason,
                exoPlaybackState, readySincePrepare, false);
    }

    /**
     * Bölüm modu farkındalıklı sürüm (docs/tur4-kararlar.md §3.2): bölüm modunda Exo STATE_ENDED
     * hata değil {@code STATE_COMPLETED}'tir. Canlı modda ({@code episodeMode=false}) eski davranış.
     */
    public static String resolveState(boolean hasMedia, boolean hasError, boolean switchingSource,
                                      boolean playWhenReady, int playbackSuppressionReason,
                                      int exoPlaybackState, boolean readySincePrepare, boolean episodeMode) {
        if (!hasMedia) return RadioService.STATE_IDLE;
        if (hasError) return RadioService.STATE_ERROR;
        if (switchingSource) return RadioService.STATE_CONNECTING;
        if (episodeMode && exoPlaybackState == Player.STATE_ENDED) return RadioService.STATE_COMPLETED;
        if (!playWhenReady) return RadioService.STATE_PAUSED;
        if (exoPlaybackState == Player.STATE_ENDED) return RadioService.STATE_ERROR;
        if (isSuppressed(playbackSuppressionReason)) return RadioService.STATE_INTERRUPTED;
        if (exoPlaybackState == Player.STATE_READY) return RadioService.STATE_PLAYING;
        // STATE_BUFFERING veya STATE_IDLE (prepare bekleniyor)
        return readySincePrepare ? RadioService.STATE_BUFFERING : RadioService.STATE_CONNECTING;
    }

    /**
     * Toggle kararı. ERROR/IDLE ⇒ REPREPARE; playWhenReady ⇒ PAUSE;
     * kullanıcı STALE_PAUSE_MS'ten uzun duraklattıysa ⇒ REPREPARE; aksi ⇒ RESUME.
     */
    public static ToggleAction decideToggle(String playerState, boolean playWhenReady,
                                            long pausedAtElapsed, long nowElapsed) {
        if (RadioService.STATE_ERROR.equals(playerState) || RadioService.STATE_IDLE.equals(playerState)) {
            return ToggleAction.REPREPARE;
        }
        if (playWhenReady) return ToggleAction.PAUSE;
        if (pausedAtElapsed > 0 && nowElapsed - pausedAtElapsed > STALE_PAUSE_MS) {
            return ToggleAction.REPREPARE;
        }
        return ToggleAction.RESUME;
    }

    /** Sayaç yalnız STATE_PLAYING'de ilerler. */
    public static boolean counterShouldRun(String playerState) {
        return RadioService.STATE_PLAYING.equals(playerState);
    }

    /** Bölüm modunda canlı sayaç hiç çalışmaz (kredi yalnız tamamlanınca eklenir, §2). */
    public static boolean counterShouldRun(String playerState, boolean episodeMode) {
        return !episodeMode && counterShouldRun(playerState);
    }

    /**
     * Bölüm modu toggle kararı. ERROR/IDLE ⇒ REPREPARE (kaldığı yerden); COMPLETED ⇒ RESTART (baştan,
     * yeni oturum); playWhenReady ⇒ PAUSE; aksi ⇒ RESUME (canlıdaki "bayat duraklatma" kuralı yok).
     */
    public static ToggleAction decideEpisodeToggle(String playerState, boolean playWhenReady) {
        if (RadioService.STATE_ERROR.equals(playerState) || RadioService.STATE_IDLE.equals(playerState)) {
            return ToggleAction.REPREPARE;
        }
        if (RadioService.STATE_COMPLETED.equals(playerState)) return ToggleAction.RESTART;
        if (playWhenReady) return ToggleAction.PAUSE;
        return ToggleAction.RESUME;
    }

    /**
     * Faz B2 S20: bu komut bekleyen ertelenmiş STOP'u iptal eder mi? Oynatma başlatan komutlar (TOGGLE,
     * PLAY_STATION, PLAY_EPISODE, SEEK+play, canlıda NEXT/PREV) iptal eder; REQUEST_STATE, SLEEP_TIMER, SET_SPEED,
     * STOP, UNDO_STOP (kendi yolu) ve yalnız atlama etmez. Bölüm modunda NEXT/PREV ⟳10/⟲10'dur (çalmaz) ⇒ etmez.
     * Session ▶ ({@code onExternalPlay}) servis içinde doğrudan iptal eder.
     */
    public static boolean cancelsPendingStop(String action, boolean seekPlay, boolean episodeMode) {
        if (action == null) return false;
        switch (action) {
            case RadioService.ACTION_TOGGLE:
            case RadioService.ACTION_PLAY_STATION:
            case RadioService.ACTION_PLAY_EPISODE:
                return true;
            case RadioService.ACTION_SEEK:
                return seekPlay;
            case RadioService.ACTION_NEXT_STATION:
            case RadioService.ACTION_PREV_STATION:
                return !episodeMode;
            default:
                return false;
        }
    }

    /** Kısa biçim: SEEK'te play=false, canlı mod varsayılır. */
    public static boolean cancelsPendingStop(String action) {
        return cancelsPendingStop(action, false, false);
    }
}
