package com.example.radio_timer;

import androidx.annotation.StringRes;

/** Sabit podcast dizisi (docs/tur4-kararlar.md §3.3, docs/tur4c-kararlar.md §3.1). Değişmez. */
public final class PodcastShow {
    // BBC (Paket B dahil)
    public static final String ID_6ME = "6me";
    public static final String ID_TEWS = "tews";
    public static final String ID_WORK = "work";
    // Genel RSS, VTT/SRT metinli (Paket C)
    public static final String ID_SEND = "send";
    public static final String ID_EASY = "easy";
    public static final String ID_QUIET = "quiet";
    public static final String ID_DTBE = "dtbe";
    // NPR (Paket D)
    public static final String ID_SW = "sw";
    public static final String ID_PM = "pm";
    public static final String ID_UF = "uf";

    /** Seviye grupları (liste başlıkları): Başlangıç (A2–B1) / Orta (B1–B2) / İleri (B2–C1). */
    public static final int LEVEL_BEGINNER = 0;
    public static final int LEVEL_INTERMEDIATE = 1;
    public static final int LEVEL_ADVANCED = 2;

    /** BBC Learning English: vpid'li ses + BBC bölüm sayfasından metin. */
    public static final String SOURCE_BBC = "bbc";
    /** Genel RSS: enclosure ses + {@code <podcast:transcript>} (VTT/SRT). */
    public static final String SOURCE_RSS = "rss";
    /** NPR: enclosure ses + npr.org/transcripts sayfası. */
    public static final String SOURCE_NPR = "npr";

    /** {@code ID_*}. */
    public final String id;
    /** Özel ad; çevrilmez. */
    public final String title;
    /** HTTPS RSS adresi. */
    public final String feedUrl;
    @StringRes public final int descRes;
    @StringRes public final int levelRes;
    @StringRes public final int lengthRes;
    /** {@code LEVEL_*}. */
    public final int levelGroup;
    /** {@code SOURCE_*}. */
    public final String source;
    /** Aksan rozeti: "UK" | "US". */
    public final String badge;
    /** VTT/SRT zaman damgalı metin ⇒ "Senkron metin" rozeti. */
    public final boolean syncedTranscript;

    PodcastShow(String id, String title, String feedUrl, @StringRes int descRes, @StringRes int levelRes,
                @StringRes int lengthRes, int levelGroup, String source, String badge, boolean syncedTranscript) {
        this.id = id;
        this.title = title;
        this.feedUrl = feedUrl;
        this.descRes = descRes;
        this.levelRes = levelRes;
        this.lengthRes = lengthRes;
        this.levelGroup = levelGroup;
        this.source = source;
        this.badge = badge;
        this.syncedTranscript = syncedTranscript;
    }
}
