package com.example.radio_timer;

import androidx.annotation.Nullable;

/** Bir podcast bölümü (feed'den). Değişmez. */
public final class Episode {
    /** guid (birincil anahtar). */
    public final String id;
    public final String showId;
    public final String title;
    /** BBC Learning English bölüm sayfası (transkript kaynağı); yoksa null. */
    @Nullable public final String pageUrl;
    /** BBC medya kimliği; ses URL'si {@link BbcAudioUrl#fromVpid} ile kurulur. */
    public final String vpid;
    public final long pubDateMillis;
    /** Feed'deki süre (ms); bilinmiyorsa 0. */
    public final long durationMs;

    public Episode(String id, String showId, String title, @Nullable String pageUrl, String vpid,
                   long pubDateMillis, long durationMs) {
        this.id = id;
        this.showId = showId;
        this.title = title;
        this.pageUrl = pageUrl;
        this.vpid = vpid;
        this.pubDateMillis = pubDateMillis;
        this.durationMs = Math.max(0L, durationMs);
    }

    public boolean hasTranscriptPage() {
        return pageUrl != null;
    }
}
