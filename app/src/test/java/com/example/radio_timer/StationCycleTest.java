package com.example.radio_timer;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class StationCycleTest {

    private static Station st(String name, String url) {
        return new Station(name, url, Station.REGION_UK, "XX", 0, "B2", false);
    }

    private final Station a = st("A", "https://a.example/1");
    private final Station b = st("B", "https://b.example/1");
    private final Station c = st("C", "https://c.example/1");
    private final List<Station> list = Arrays.asList(a, b, c);

    @Test
    public void emptyOrNullList_returnsNull() {
        assertNull(StationCycle.next(Collections.<Station>emptyList(), a.getUrl()));
        assertNull(StationCycle.previous(Collections.<Station>emptyList(), a.getUrl()));
        assertNull(StationCycle.next(null, null));
        assertNull(StationCycle.previous(null, null));
    }

    @Test
    public void next_advances_andWraps() {
        assertSame(b, StationCycle.next(list, a.getUrl()));
        assertSame(c, StationCycle.next(list, b.getUrl()));
        assertSame(a, StationCycle.next(list, c.getUrl()));
    }

    @Test
    public void previous_goesBack_andWraps() {
        assertSame(c, StationCycle.previous(list, a.getUrl()));
        assertSame(a, StationCycle.previous(list, b.getUrl()));
        assertSame(b, StationCycle.previous(list, c.getUrl()));
    }

    @Test
    public void unknownOrNullUrl_nextFirst_previousLast() {
        assertSame(a, StationCycle.next(list, "https://unknown.example"));
        assertSame(c, StationCycle.previous(list, "https://unknown.example"));
        assertSame(a, StationCycle.next(list, null));
        assertSame(c, StationCycle.previous(list, null));
        assertSame(a, StationCycle.next(list, ""));
    }

    @Test
    public void singleStation_cyclesToItself() {
        List<Station> one = Collections.singletonList(a);
        assertSame(a, StationCycle.next(one, a.getUrl()));
        assertSame(a, StationCycle.previous(one, a.getUrl()));
    }

    @Test
    public void legacyCbcUrl_resolvedToCanonical() {
        Station cbc = StationRepository.findByUrl(StationRepository.CBC_URL);
        List<Station> l = Arrays.asList(a, cbc, c);
        assertSame(c, StationCycle.next(l, StationRepository.LEGACY_CBC_URL));
        assertSame(a, StationCycle.previous(l, StationRepository.LEGACY_CBC_URL));
    }

    @Test
    public void worksWithRepositoryFilter() {
        List<Station> all = StationRepository.byFilter("");
        Station first = all.get(0);
        Station last = all.get(all.size() - 1);
        assertSame(first, StationCycle.next(all, last.getUrl()));
        assertSame(last, StationCycle.previous(all, first.getUrl()));
    }
}
