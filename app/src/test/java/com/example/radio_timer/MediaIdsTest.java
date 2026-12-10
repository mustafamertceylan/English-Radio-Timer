package com.example.radio_timer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class MediaIdsTest {

    @Test
    public void stationRoundTrip() {
        String url = "https://stream.live.vc.bbcmedia.co.uk/bbc_world_service";
        String id = MediaIds.station(url);
        assertEquals(url, MediaIds.stationUrl(id));
        assertNull(MediaIds.showId(id));
        assertNull(MediaIds.episodeParts(id));
        assertTrue(MediaIds.isPlayable(id));
        assertNull(MediaIds.stationUrl("st:"));
    }

    @Test
    public void episodeRoundTripKeepsSeparatorsInEpisodeId() {
        String id = MediaIds.episode("sw", "urn:npr|abc/def");
        assertArrayEquals(new String[]{"sw", "urn:npr|abc/def"}, MediaIds.episodeParts(id));
        assertTrue(MediaIds.isPlayable(id));
        assertNull(MediaIds.episodeParts("ep:sw|"));
        assertNull(MediaIds.episodeParts("ep:|x"));
        assertNull(MediaIds.episodeParts("ep:swx"));
    }

    @Test
    public void showAndFolders() {
        assertEquals("6me", MediaIds.showId(MediaIds.show("6me")));
        assertFalse(MediaIds.isPlayable(MediaIds.show("6me")));
        assertFalse(MediaIds.isPlayable(MediaIds.ROOT));
        assertFalse(MediaIds.isPlayable(null));
    }

    @Test
    public void bestMatchPrefersExactThenContains() {
        List<String> names = Arrays.asList("BBC Radio 4", "BBC World Service", "RTÉ Radio 1", "World");
        assertEquals(3, MediaIds.bestMatch(names, "world"));
        assertEquals(1, MediaIds.bestMatch(names, "bbc world"));
        assertEquals(2, MediaIds.bestMatch(names, "rte radio"));
        assertEquals(0, MediaIds.bestMatch(names, "play BBC Radio 4 please"));
        assertEquals(-1, MediaIds.bestMatch(names, "jazz"));
        assertEquals(-1, MediaIds.bestMatch(names, "  "));
        assertEquals(-1, MediaIds.bestMatch(names, null));
    }

    @Test
    public void paging() {
        List<Integer> all = Arrays.asList(1, 2, 3, 4, 5);
        assertEquals(Arrays.asList(1, 2), MediaIds.page(all, 0, 2));
        assertEquals(Collections.singletonList(5), MediaIds.page(all, 2, 2));
        assertTrue(MediaIds.page(all, 3, 2).isEmpty());
        assertEquals(all, MediaIds.page(all, 0, Integer.MAX_VALUE));
        assertEquals(all, MediaIds.page(all, 0, 0));
        assertTrue(MediaIds.page(all, 1, 0).isEmpty());
    }
}
