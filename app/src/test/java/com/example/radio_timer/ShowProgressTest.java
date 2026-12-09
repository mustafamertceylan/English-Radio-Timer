package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ShowProgressTest {

    private static Episode ep(String id, long pub) {
        return new Episode(id, "send", "t" + id, null, "p0abc123", pub, 0L);
    }

    private static EpisodeState done() {
        return new EpisodeState(0, 0, 0, true);
    }

    private static EpisodeState partial() {
        return new EpisodeState(60_000, 300_000, 0, false);
    }

    @Test
    public void compute_countsOnlyCompleted() {
        List<Episode> list = Arrays.asList(ep("a", 1), ep("b", 2), ep("c", 3), ep("d", 4));
        Map<String, EpisodeState> st = new HashMap<>();
        st.put("a", done());
        st.put("b", partial());
        st.put("zzz", done()); // listede olmayan (feed'den düşmüş) bölüm sayılmaz
        ShowProgress p = ShowProgress.compute(list, st);
        assertEquals(1, p.done);
        assertEquals(4, p.total);
        assertEquals(25, p.percent());
    }

    @Test
    public void compute_deduplicatesIds() {
        List<Episode> list = Arrays.asList(ep("a", 1), ep("a", 1), ep("b", 2));
        Map<String, EpisodeState> st = new HashMap<>();
        st.put("a", done());
        ShowProgress p = ShowProgress.compute(list, st);
        assertEquals(1, p.done);
        assertEquals(2, p.total);
    }

    @Test
    public void compute_nullStates_zero() {
        ShowProgress p = ShowProgress.compute(Collections.singletonList(ep("a", 1)), null);
        assertEquals(0, p.done);
        assertEquals(0, p.percent());
    }

    @Test
    public void percent_floorWithBounds() {
        assertEquals(18, new ShowProgress(18, 100).percent());
        assertEquals(18, new ShowProgress(41, 227).percent()); // 18,06
        assertEquals(2, new ShowProgress(41, 1689).percent()); // 2,4
        assertEquals(1, new ShowProgress(1, 1689).percent()); // 0,06 ⇒ en az 1
        assertEquals(99, new ShowProgress(999, 1000).percent()); // 99,9 ⇒ 100 değil
        assertEquals(100, new ShowProgress(5, 5).percent());
        assertEquals(0, new ShowProgress(0, 0).percent());
        assertEquals(0, new ShowProgress(0, 10).percent());
    }

    @Test
    public void isComplete() {
        assertTrue(new ShowProgress(3, 3).isComplete());
        assertFalse(new ShowProgress(2, 3).isComplete());
        assertFalse(new ShowProgress(0, 0).isComplete());
    }

    @Test
    public void isUnplayed() {
        assertTrue(ShowProgress.isUnplayed(null));
        assertTrue(ShowProgress.isUnplayed(partial()));
        assertFalse(ShowProgress.isUnplayed(done()));
    }

    @Test
    public void order_newestFirst_undatedLast() {
        List<Episode> list = new ArrayList<>(Arrays.asList(ep("old", 10), ep("nodate", 0), ep("new", 30), ep("mid", 20)));
        Collections.sort(list, ShowProgress.order(false));
        assertEquals("new", list.get(0).id);
        assertEquals("mid", list.get(1).id);
        assertEquals("old", list.get(2).id);
        assertEquals("nodate", list.get(3).id);
    }

    @Test
    public void order_oldestFirst_undatedLast() {
        List<Episode> list = new ArrayList<>(Arrays.asList(ep("nodate", 0), ep("new", 30), ep("old", 10)));
        Collections.sort(list, ShowProgress.order(true));
        assertEquals("old", list.get(0).id);
        assertEquals("new", list.get(1).id);
        assertEquals("nodate", list.get(2).id);
    }

    @Test
    public void merge_feedWinsAndArchiveAddsMissing() {
        Episode feedB = ep("b", 2);
        List<Episode> feed = Arrays.asList(ep("c", 3), feedB);
        List<Episode> archive = Arrays.asList(ep("b", 2), ep("a", 1));
        List<Episode> merged = ShowProgress.merge(feed, archive);
        assertEquals(3, merged.size());
        assertEquals("c", merged.get(0).id);
        assertTrue(merged.get(1) == feedB); // feed'deki kopya korunur
        assertEquals("a", merged.get(2).id);
    }

    @Test
    public void merge_nullArchive_returnsFeedCopy() {
        List<Episode> feed = Arrays.asList(ep("a", 1), ep("a", 1));
        assertEquals(1, ShowProgress.merge(feed, null).size());
    }
}
