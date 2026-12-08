package com.example.radio_timer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Faz B3 C6: son ortam türünün saf normalleştirmesi. */
public class PreferenceLastMediaTest {

    @Test
    public void episodeWithId_kept() {
        assertEquals("episode", PreferenceHelper.normalizeMediaType("episode", "guid-1"));
    }

    @Test
    public void live_kept() {
        assertEquals("live", PreferenceHelper.normalizeMediaType("live", null));
        assertEquals("live", PreferenceHelper.normalizeMediaType("live", "guid-1"));
    }

    @Test
    public void unknownOrMissing_defaultsToLive() {
        for (String bad : new String[]{null, "", "EPISODE", "podcast", "x"}) {
            assertEquals("'" + bad + "'", "live", PreferenceHelper.normalizeMediaType(bad, "guid-1"));
        }
    }

    @Test
    public void episodeWithoutId_fallsBackToLive() {
        assertEquals("live", PreferenceHelper.normalizeMediaType("episode", null));
        assertEquals("live", PreferenceHelper.normalizeMediaType("episode", ""));
    }

    @Test
    public void constants() {
        assertEquals("live", PreferenceHelper.MEDIA_LIVE);
        assertEquals("episode", PreferenceHelper.MEDIA_EPISODE);
    }
}
