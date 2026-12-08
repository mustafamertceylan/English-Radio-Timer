package com.example.radio_timer;

/** Bir bölümün kalıcı durumu (UI için özet). Değişmez. */
public final class EpisodeState {
    /** Kaldığın yer (ms). */
    public final long positionMs;
    /** Bilinen süre (ms); bilinmiyorsa 0. */
    public final long durationMs;
    /** Bugün bu bölümden alınan kredi sayısı (0..2). */
    public final int creditsToday;
    /** Bölüm en az bir kez tamamlandı mı. */
    public final boolean everCompleted;
    /** Konumun son kaydedildiği an (epoch ms); bilinmiyorsa (Tur 4c öncesi kayıt) 0. "Devam et" seçimi için. */
    public final long lastPlayedAt;

    public EpisodeState(long positionMs, long durationMs, int creditsToday, boolean everCompleted) {
        this(positionMs, durationMs, creditsToday, everCompleted, 0L);
    }

    public EpisodeState(long positionMs, long durationMs, int creditsToday, boolean everCompleted,
                        long lastPlayedAt) {
        this.positionMs = positionMs;
        this.durationMs = durationMs;
        this.creditsToday = creditsToday;
        this.everCompleted = everCompleted;
        this.lastPlayedAt = Math.max(0L, lastPlayedAt);
    }
}
