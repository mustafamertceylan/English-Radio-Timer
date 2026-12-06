package com.example.radio_timer;

import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.annotation.NonNull;

/**
 * Faz B2 S13: UI → {@link RadioService} komutlarının tek yeri (eskiden PlayerActivity statikleri). Sayfa
 * ({@code PodcastPlayerController}), PlayerActivity, mini oynatıcı ve listeler aynı yardımcıları kullanır.
 */
public final class PlaybackCommands {

    private PlaybackCommands() {
    }

    /** API 26+ startForegroundService, altında startService. */
    public static void startForegroundCompat(@NonNull Context c, @NonNull Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            c.startForegroundService(intent);
        } else {
            c.startService(intent);
        }
    }

    /** startService + try/catch (arka plan kısıtında sessizce yok sayılır). */
    public static void startServiceSafe(@NonNull Context c, @NonNull Intent intent) {
        try {
            c.startService(intent);
        } catch (IllegalStateException ignored) {
            // Servis arka planda başlatılamıyor; bir sonraki yayında durum düzelir.
        }
    }

    public static void playEpisode(@NonNull Context c, @NonNull String showId, @NonNull String episodeId) {
        playEpisode(c, showId, episodeId, -1L);
    }

    /** Tur 4d K8: seekToMs ≥ 0 ⇒ servis kaldığın yer yerine o konumdan başlar (EXTRA_SEEK_TO_MS). */
    public static void playEpisode(@NonNull Context c, @NonNull String showId, @NonNull String episodeId,
                                   long seekToMs) {
        Intent i = new Intent(c, RadioService.class)
                .setAction(RadioService.ACTION_PLAY_EPISODE)
                .putExtra(RadioService.EXTRA_SHOW_ID, showId)
                .putExtra(RadioService.EXTRA_EPISODE_ID, episodeId);
        if (seekToMs >= 0) i.putExtra(RadioService.EXTRA_SEEK_TO_MS, seekToMs);
        startForegroundCompat(c, i);
    }

    public static void toggle(@NonNull Context c) {
        startForegroundCompat(c, new Intent(c, RadioService.class).setAction(RadioService.ACTION_TOGGLE));
    }

    /**
     * Faz B2 S19/S20: oynatmayı kapatır (startService, try/catch). {@code graceMs} &gt; 0 ⇒ ertelenmiş STOP: servis
     * duraklatır, {@code stop_pending} yayınlar ve süre sonunda kapanır; bu sürede {@link #undoStop(Context)} geri
     * alır. 0 ⇒ anında STOP.
     */
    public static void stop(@NonNull Context c, long graceMs) {
        Intent i = new Intent(c, RadioService.class).setAction(RadioService.ACTION_STOP);
        if (graceMs > 0) i.putExtra(RadioService.EXTRA_STOP_GRACE_MS, graceMs);
        try {
            c.startService(i);
        } catch (IllegalStateException | SecurityException ignored) {
            // Arka plan kısıtı: servis zaten ön planda değilse kapatılacak oturum da yoktur.
        }
    }

    /** Faz B2 S20: "Geri al" — bekleyen ertelenmiş STOP'u iptal eder (yoksa servis yalnız durum yayınlar). */
    public static void undoStop(@NonNull Context c) {
        startServiceSafe(c, new Intent(c, RadioService.class).setAction(RadioService.ACTION_UNDO_STOP));
    }
}
