package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PodcastCatalogTest {

    @Test
    public void tenShows_uniqueIdsAndFeeds_validFields() {
        List<PodcastShow> all = PodcastCatalog.all();
        assertEquals(10, all.size());
        Set<String> ids = new HashSet<>();
        Set<String> feeds = new HashSet<>();
        for (PodcastShow s : all) {
            assertTrue(s.id, ids.add(s.id));
            assertTrue(s.id, feeds.add(s.feedUrl));
            assertTrue(s.id, BbcAudioUrl.isSecure(s.feedUrl));
            assertTrue(s.id, s.descRes != 0 && s.levelRes != 0 && s.lengthRes != 0);
            assertTrue(s.id, s.levelGroup >= PodcastShow.LEVEL_BEGINNER && s.levelGroup <= PodcastShow.LEVEL_ADVANCED);
            assertTrue(s.id, Arrays.asList(PodcastShow.SOURCE_BBC, PodcastShow.SOURCE_RSS, PodcastShow.SOURCE_NPR)
                    .contains(s.source));
            assertTrue(s.id, Arrays.asList("UK", "US").contains(s.badge));
            // Senkron metin yalnız genel RSS (VTT/SRT) dizilerinde.
            assertEquals(s.id, PodcastShow.SOURCE_RSS.equals(s.source), s.syncedTranscript);
            assertSame(s, PodcastCatalog.find(s.id));
        }
        assertEquals(new HashSet<>(Arrays.asList("6me", "tews", "work", "send", "easy", "quiet", "dtbe",
                "sw", "pm", "uf")), ids);
        assertNull(PodcastCatalog.find("voa"));
        assertNull(PodcastCatalog.find(null));
    }

    @Test
    public void existingShowsUnchanged() {
        PodcastShow sixMe = PodcastCatalog.find(PodcastShow.ID_6ME);
        assertNotNull(sixMe);
        assertEquals("https://podcasts.files.bbci.co.uk/p02pc9tn.rss", sixMe.feedUrl);
        assertEquals(R.string.show_6me_desc, sixMe.descRes);
        PodcastShow tews = PodcastCatalog.find(PodcastShow.ID_TEWS);
        assertNotNull(tews);
        assertEquals("https://podcasts.files.bbci.co.uk/p02pc9zn.rss", tews.feedUrl);
        assertEquals(PodcastShow.SOURCE_BBC, PodcastCatalog.find(PodcastShow.ID_WORK).source);
        assertEquals(PodcastShow.SOURCE_NPR, PodcastCatalog.find(PodcastShow.ID_UF).source);
    }

    @Test
    public void groupOrder_byUserLevel() {
        List<Integer> def = Arrays.asList(0, 1, 2);
        assertEquals(def, PodcastCatalog.groupOrder("A2"));
        assertEquals(def, PodcastCatalog.groupOrder("B1"));
        assertEquals(Arrays.asList(1, 2, 0), PodcastCatalog.groupOrder("B2"));
        assertEquals(Arrays.asList(2, 1, 0), PodcastCatalog.groupOrder("C1"));
        assertEquals(def, PodcastCatalog.groupOrder(""));
        assertEquals(def, PodcastCatalog.groupOrder(null));
        assertEquals(def, PodcastCatalog.groupOrder("x"));
    }

    @Test
    public void everyGroupHasShows() {
        int total = 0;
        for (int g : PodcastCatalog.groupOrder("")) {
            List<PodcastShow> list = PodcastCatalog.inGroup(g);
            assertFalse(String.valueOf(g), list.isEmpty());
            for (PodcastShow s : list) assertEquals(g, s.levelGroup);
            total += list.size();
        }
        assertEquals(PodcastCatalog.all().size(), total);
    }
}
