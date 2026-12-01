package com.example.radio_timer;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Sabit dizi listesi (tek kaynak; docs/tur4c-kararlar.md §7.2). */
public final class PodcastCatalog {
    private static final List<PodcastShow> SHOWS = Collections.unmodifiableList(Arrays.asList(
            new PodcastShow(PodcastShow.ID_6ME, "6 Minute English",
                    "https://podcasts.files.bbci.co.uk/p02pc9tn.rss",
                    R.string.show_6me_desc, R.string.show_6me_level, R.string.show_6me_length,
                    PodcastShow.LEVEL_BEGINNER, PodcastShow.SOURCE_BBC, "UK", false),
            new PodcastShow(PodcastShow.ID_TEWS, "The English We Speak",
                    "https://podcasts.files.bbci.co.uk/p02pc9zn.rss",
                    R.string.show_tews_desc, R.string.show_tews_level, R.string.show_tews_length,
                    PodcastShow.LEVEL_INTERMEDIATE, PodcastShow.SOURCE_BBC, "UK", false),
            new PodcastShow(PodcastShow.ID_WORK, "Learning English For Work",
                    "https://podcasts.files.bbci.co.uk/p0h6ffwg.rss",
                    R.string.show_work_desc, R.string.show_work_level, R.string.show_work_length,
                    PodcastShow.LEVEL_INTERMEDIATE, PodcastShow.SOURCE_BBC, "UK", false),
            new PodcastShow(PodcastShow.ID_SEND, "Simple English News Daily",
                    "https://www.spreaker.com/show/4907677/episodes/feed",
                    R.string.show_send_desc, R.string.show_send_level, R.string.show_send_length,
                    PodcastShow.LEVEL_BEGINNER, PodcastShow.SOURCE_RSS, "UK", true),
            new PodcastShow(PodcastShow.ID_EASY, "Easy English Podcast",
                    "https://anchor.fm/s/282d8df4/podcast/rss",
                    R.string.show_easy_desc, R.string.show_easy_level, R.string.show_easy_length,
                    PodcastShow.LEVEL_BEGINNER, PodcastShow.SOURCE_RSS, "UK", true),
            new PodcastShow(PodcastShow.ID_QUIET, "Quiet English with Jacque",
                    "https://rss.buzzsprout.com/2503220.rss",
                    R.string.show_quiet_desc, R.string.show_quiet_level, R.string.show_quiet_length,
                    PodcastShow.LEVEL_BEGINNER, PodcastShow.SOURCE_RSS, "US", true),
            new PodcastShow(PodcastShow.ID_DTBE, "Down to Business English",
                    "https://downtobusinessenglish.com/rss.xml",
                    R.string.show_dtbe_desc, R.string.show_dtbe_level, R.string.show_dtbe_length,
                    PodcastShow.LEVEL_INTERMEDIATE, PodcastShow.SOURCE_RSS, "US", true),
            new PodcastShow(PodcastShow.ID_SW, "Short Wave (NPR)",
                    "https://feeds.npr.org/510351/podcast.xml",
                    R.string.show_sw_desc, R.string.show_sw_level, R.string.show_sw_length,
                    PodcastShow.LEVEL_ADVANCED, PodcastShow.SOURCE_NPR, "US", false),
            new PodcastShow(PodcastShow.ID_PM, "Planet Money (NPR)",
                    "https://feeds.npr.org/510289/podcast.xml",
                    R.string.show_pm_desc, R.string.show_pm_level, R.string.show_pm_length,
                    PodcastShow.LEVEL_ADVANCED, PodcastShow.SOURCE_NPR, "US", false),
            new PodcastShow(PodcastShow.ID_UF, "Up First (NPR)",
                    "https://feeds.npr.org/510318/podcast.xml",
                    R.string.show_uf_desc, R.string.show_uf_level, R.string.show_uf_length,
                    PodcastShow.LEVEL_ADVANCED, PodcastShow.SOURCE_NPR, "US", false)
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

    /**
     * Kullanıcı seviyesine göre grup sırası (§4): A2/B1/bilinmiyor ⇒ 0,1,2; B2 ⇒ 1,2,0; C1 ⇒ 2,1,0.
     * Her çağrıda yeni, değiştirilemez bir liste döner.
     */
    public static List<Integer> groupOrder(@Nullable String userLevel) {
        Integer[] order;
        if ("B2".equals(userLevel)) {
            order = new Integer[]{PodcastShow.LEVEL_INTERMEDIATE, PodcastShow.LEVEL_ADVANCED, PodcastShow.LEVEL_BEGINNER};
        } else if ("C1".equals(userLevel)) {
            order = new Integer[]{PodcastShow.LEVEL_ADVANCED, PodcastShow.LEVEL_INTERMEDIATE, PodcastShow.LEVEL_BEGINNER};
        } else {
            order = new Integer[]{PodcastShow.LEVEL_BEGINNER, PodcastShow.LEVEL_INTERMEDIATE, PodcastShow.LEVEL_ADVANCED};
        }
        return Collections.unmodifiableList(Arrays.asList(order));
    }

    /** Grubun dizileri (katalog sırasıyla). */
    public static List<PodcastShow> inGroup(int levelGroup) {
        List<PodcastShow> out = new ArrayList<>();
        for (PodcastShow s : SHOWS) if (s.levelGroup == levelGroup) out.add(s);
        return Collections.unmodifiableList(out);
    }
}
