package com.example.radio_timer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.radio_timer.EpisodeProgressMath.Coverage;
import com.example.radio_timer.EpisodeProgressMath.Tracker;

import org.junit.Test;

public class EpisodeProgressMathTest {

    // ---- aralık birleştirme

    @Test
    public void coverage_mergesAdjacentAndOverlapping() {
        Coverage c = new Coverage();
        c.add(0, 1000);
        c.add(2000, 3000);
        assertEquals(2, c.rangeCount());
        c.add(1000, 2000); // iki aralığı birleştirir
        assertEquals(1, c.rangeCount());
        assertEquals(3000, c.coveredMs());
        c.add(500, 2500); // tamamen içeride
        assertEquals(3000, c.coveredMs());
        c.add(2900, 4000); // taşan
        assertEquals(4000, c.coveredMs());
    }

    @Test
    public void coverage_outOfOrderInsert_staysSorted_andRoundTrips() {
        Coverage c = new Coverage();
        c.add(5000, 6000);
        c.add(0, 1000);
        c.add(8000, 9000);
        assertArrayEquals(new long[]{0, 1000, 5000, 6000, 8000, 9000}, c.toArray());
        Coverage back = Coverage.fromArray(c.toArray());
        assertEquals(3000, back.coveredMs());
        assertArrayEquals(c.toArray(), back.toArray());
        assertTrue(Coverage.fromArray(null).isEmpty());
        assertEquals(1000, Coverage.fromArray(new long[]{0, 1000, 7}).coveredMs()); // tek kalan yok sayılır
    }

    @Test
    public void coverage_ignoresEmptyOrInvertedRanges() {
        Coverage c = new Coverage();
        c.add(5, 5);
        c.add(10, 0);
        assertTrue(c.isEmpty());
        c.add(-100, 100); // negatif başlangıç 0'a çekilir
        assertEquals(100, c.coveredMs());
        c.clear();
        assertEquals(0, c.coveredMs());
    }

    // ---- izleyici: kapsam, seek, hız

    @Test
    public void tracker_normalPlayback_addsCoverage() {
        Tracker t = new Tracker(new Coverage());
        assertFalse(t.onTick(0, 1f)); // ilk tick yalnız referans kurar
        assertTrue(t.onTick(1000, 1f));
        assertTrue(t.onTick(2000, 1f));
        assertEquals(2000, t.coverage.coveredMs());
    }

    @Test
    public void tracker_seekForward_doesNotAddCoverage() {
        Tracker t = new Tracker(new Coverage());
        t.onTick(0, 1f);
        t.onTick(1000, 1f);
        assertFalse(t.onTick(60_000, 1f)); // atlama: Δ sınırın dışında
        assertEquals(1000, t.coverage.coveredMs());
        assertTrue(t.onTick(61_000, 1f)); // yeni konumdan devam
        assertEquals(2000, t.coverage.coveredMs());
    }

    @Test
    public void tracker_rewindAndReplay_doesNotInflate() {
        Tracker t = new Tracker(new Coverage());
        for (long p = 0; p <= 10_000; p += 1000) t.onTick(p, 1f);
        assertEquals(10_000, t.coverage.coveredMs());
        assertFalse(t.onTick(0, 1f)); // geri sarma: Δ negatif
        for (long p = 1000; p <= 10_000; p += 1000) t.onTick(p, 1f);
        assertEquals(10_000, t.coverage.coveredMs()); // benzersiz kapsam
    }

    @Test
    public void tracker_resync_movesReferenceWithoutCoverage() {
        Tracker t = new Tracker(new Coverage());
        t.onTick(0, 1f);
        t.resync(30_000); // onPositionDiscontinuity
        assertTrue(t.onTick(31_000, 1f));
        assertEquals(1000, t.coverage.coveredMs());
        t.reset();
        assertFalse(t.onTick(32_000, 1f));
        assertEquals(1000, t.coverage.coveredMs());
    }

    @Test
    public void acceptDelta_speedDependentBound() {
        // sınır = 1000·hız + 1500
        assertTrue(EpisodeProgressMath.acceptDelta(750, 0.75f));
        assertTrue(EpisodeProgressMath.acceptDelta(2250, 0.75f));
        assertFalse(EpisodeProgressMath.acceptDelta(2300, 0.75f));
        assertTrue(EpisodeProgressMath.acceptDelta(2500, 1f));
        assertFalse(EpisodeProgressMath.acceptDelta(2501, 1f));
        assertTrue(EpisodeProgressMath.acceptDelta(1250, 1.25f));
        assertFalse(EpisodeProgressMath.acceptDelta(0, 1f));
        assertFalse(EpisodeProgressMath.acceptDelta(-500, 1f));
    }

    @Test
    public void tracker_slowSpeed_countsContentTime() {
        // 0.75× hızda saniyede ~750 ms içerik ilerler; kapsam içerik zamanıyla ölçülür.
        Tracker t = new Tracker(new Coverage());
        for (long p = 0; p <= 7500; p += 750) t.onTick(p, 0.75f);
        assertEquals(7500, t.coverage.coveredMs());
    }

    // ---- tamamlanma eşiği

    @Test
    public void isComplete_needsNinetyPercentAndTail() {
        long dur = 400_000;
        assertFalse(EpisodeProgressMath.isComplete(359_999, dur, 390_000, false)); // %89.99
        assertTrue(EpisodeProgressMath.isComplete(360_000, dur, 370_000, false));  // tam %90, son 30 sn
        assertFalse(EpisodeProgressMath.isComplete(360_000, dur, 369_999, false)); // kuyruğa varılmadı
        assertTrue(EpisodeProgressMath.isComplete(360_000, dur, 100_000, true));   // STATE_ENDED
        assertFalse(EpisodeProgressMath.isComplete(100_000, dur, 400_000, true));  // sona atlandı, kapsam az
        assertFalse(EpisodeProgressMath.isComplete(400_000, 0, 400_000, true));    // süre bilinmiyor
    }

    @Test
    public void creditFor_prefersPlayerDuration() {
        assertEquals(402_500, EpisodeProgressMath.creditFor(402_500, 402_000));
        assertEquals(402_000, EpisodeProgressMath.creditFor(0, 402_000));
        assertEquals(5, EpisodeProgressMath.creditFor(-1, 5));
        assertEquals(0, EpisodeProgressMath.creditFor(0, 0));
    }

    @Test
    public void creditAllowed_twicePerDay() {
        assertTrue(EpisodeProgressMath.creditAllowed(0));
        assertTrue(EpisodeProgressMath.creditAllowed(1));
        assertFalse(EpisodeProgressMath.creditAllowed(2));
        assertFalse(EpisodeProgressMath.creditAllowed(3));
    }

    @Test
    public void resumePosition_tailRestartsFromBeginning() {
        assertEquals(100_000, EpisodeProgressMath.resumePosition(100_000, 400_000));
        assertEquals(369_999, EpisodeProgressMath.resumePosition(369_999, 400_000));
        assertEquals(0, EpisodeProgressMath.resumePosition(370_000, 400_000));
        assertEquals(0, EpisodeProgressMath.resumePosition(400_000, 400_000));
        assertEquals(5_000, EpisodeProgressMath.resumePosition(5_000, 0)); // süre bilinmiyor
        assertEquals(0, EpisodeProgressMath.resumePosition(0, 400_000));
        assertEquals(0, EpisodeProgressMath.resumePosition(-5, 400_000));
    }

    @Test
    public void normalizeSpeed_snapsToSupportedSteps() {
        assertEquals(0.75f, EpisodeProgressMath.normalizeSpeed(0.8f), 0f);
        assertEquals(0.9f, EpisodeProgressMath.normalizeSpeed(0.92f), 0f);
        assertEquals(1f, EpisodeProgressMath.normalizeSpeed(1.1f), 0f);
        assertEquals(1.25f, EpisodeProgressMath.normalizeSpeed(2f), 0f);
        assertEquals(1f, EpisodeProgressMath.normalizeSpeed(Float.NaN), 0f);
        assertEquals(1f, EpisodeProgressMath.normalizeSpeed(-1f), 0f);
        for (float s : EpisodeProgressMath.SPEEDS) assertEquals(s, EpisodeProgressMath.normalizeSpeed(s), 0f);
    }
}
