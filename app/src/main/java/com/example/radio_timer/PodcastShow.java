package com.example.radio_timer;

import androidx.annotation.StringRes;

/** Sabit podcast dizisi (docs/tur4-kararlar.md §3.3). Değişmez. */
public final class PodcastShow {
    public static final String ID_6ME = "6me";
    public static final String ID_TEWS = "tews";

    /** "6me" | "tews". */
    public final String id;
    /** Özel ad; çevrilmez. */
    public final String title;
    @StringRes public final int descRes;
    @StringRes public final int levelRes;
    @StringRes public final int lengthRes;
    /** HTTPS RSS adresi. */
    public final String feedUrl;

    PodcastShow(String id, String title, @StringRes int descRes, @StringRes int levelRes,
                @StringRes int lengthRes, String feedUrl) {
        this.id = id;
        this.title = title;
        this.descRes = descRes;
        this.levelRes = levelRes;
        this.lengthRes = lengthRes;
        this.feedUrl = feedUrl;
    }
}
