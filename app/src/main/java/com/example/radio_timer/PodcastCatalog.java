package com.example.radio_timer;

import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Sabit dizi listesi (tek kaynak). */
public final class PodcastCatalog {
    private static final List<PodcastShow> SHOWS = Collections.unmodifiableList(Arrays.asList(
            new PodcastShow(PodcastShow.ID_6ME, "6 Minute English",
                    R.string.show_6me_desc, R.string.show_6me_level, R.string.show_6me_length,
                    "https://podcasts.files.bbci.co.uk/p02pc9tn.rss"),
            new PodcastShow(PodcastShow.ID_TEWS, "The English We Speak",
                    R.string.show_tews_desc, R.string.show_tews_level, R.string.show_tews_length,
                    "https://podcasts.files.bbci.co.uk/p02pc9zn.rss")
    ));

    private PodcastCatalog() {}

    public static List<PodcastShow> all() {
        return SHOWS;
    }

    @Nullable
    public static PodcastShow find(@Nullable String id) {
        if (id == null) return null;
        for (PodcastShow s : SHOWS) {
            if (s.id.equals(id)) return s;
        }
        return null;
    }
}
