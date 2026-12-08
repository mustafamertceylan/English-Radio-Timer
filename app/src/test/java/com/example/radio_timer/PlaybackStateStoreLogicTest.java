package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PlaybackStateStoreLogicTest {

    @Test
    public void dateFilter_firstKeyAccepted_olderRejected_newerRaisesFloor() {
        PlaybackStateStore.DateFilter f = new PlaybackStateStore.DateFilter();
        assertNull(f.floor());
        assertTrue(f.accept("2026-12-03"));
        assertEquals("2026-12-03", f.floor());
        assertTrue(f.accept("2026-12-03"));
        assertFalse(f.accept("2026-12-02"));
        assertEquals("2026-12-03", f.floor());
        assertTrue(f.accept("2026-12-04"));
        assertFalse(f.accept("2026-12-03"));
    }

    @Test
    public void dateFilter_lexicographic_acrossMonthAndYear() {
        PlaybackStateStore.DateFilter f = new PlaybackStateStore.DateFilter();
        assertTrue(f.accept("2026-12-31"));
        assertTrue(f.accept("2027-01-01"));
        assertFalse(f.accept("2026-12-31"));
    }

    @Test
    public void dateFilter_nullKeyAlwaysAccepted_floorUnchanged() {
        PlaybackStateStore.DateFilter f = new PlaybackStateStore.DateFilter();
        assertTrue(f.accept(null));
        assertNull(f.floor());
        f.accept("2026-12-03");
        assertTrue(f.accept(null));
        assertEquals("2026-12-03", f.floor());
    }

    @Test
    public void dateFilter_reset_acceptsOlderAgain() {
        PlaybackStateStore.DateFilter f = new PlaybackStateStore.DateFilter();
        f.accept("2026-12-03");
        f.reset();
        assertNull(f.floor());
        assertTrue(f.accept("2026-12-02")); // saat geri alındı (D5)
    }

    @Test
    public void dateFilter_advance_onlyRaises() {
        PlaybackStateStore.DateFilter f = new PlaybackStateStore.DateFilter();
        f.advance("2026-12-04");
        assertFalse(f.accept("2026-12-03"));
        f.advance("2026-12-01");
        assertEquals("2026-12-04", f.floor());
        f.advance(null);
        assertEquals("2026-12-04", f.floor());
    }

    @Test
    public void creditGate_sameIdOnlyOnce() {
        assertTrue(PlaybackStateStore.CreditGate.isNew("a", null));
        assertFalse(PlaybackStateStore.CreditGate.isNew("a", "a"));
        assertTrue(PlaybackStateStore.CreditGate.isNew("b", "a"));
        assertFalse(PlaybackStateStore.CreditGate.isNew(null, "a"));
        assertFalse(PlaybackStateStore.CreditGate.isNew("", null));
    }

    @Test
    public void creditGate_matchesLegacyPrefsKey() {
        // Eski sürümlerle aynı depo/anahtar (PlaybackLabels.takeNewCredit → consumeCredit): kredi iki kez gösterilmez.
        assertEquals("ui_state", PlaybackStateStore.UI_PREFS);
        assertEquals("last_credit_shown", PlaybackStateStore.KEY_LAST_CREDIT_SHOWN);
    }
}
