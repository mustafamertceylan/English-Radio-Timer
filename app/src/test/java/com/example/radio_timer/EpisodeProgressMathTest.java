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
    @Test
    public void progressPercentStep5_roundsDownInStepsOf5() {
        assertEquals(0, EpisodeProgressMath.progressPercentStep5(0L, 600_000L));
        assertEquals(0, EpisodeProgressMath.progressPercentStep5(29_999L, 600_000L)); // %4,99
        assertEquals(5, EpisodeProgressMath.progressPercentStep5(30_000L, 600_000L));
        assertEquals(85, EpisodeProgressMath.progressPercentStep5(539_999L, 600_000L)); // %89,99
        assertEquals(90, EpisodeProgressMath.progressPercentStep5(540_000L, 600_000L));
        assertEquals(95, EpisodeProgressMath.progressPercentStep5(599_999L, 600_000L));
        assertEquals(100, EpisodeProgressMath.progressPercentStep5(600_000L, 600_000L));
    }

    @Test
    public void progressPercentStep5_edgeCases() {
        assertEquals(0, EpisodeProgressMath.progressPercentStep5(10_000L, 0L));   // süre bilinmiyor
        assertEquals(0, EpisodeProgressMath.progressPercentStep5(10_000L, -5L));
        assertEquals(0, EpisodeProgressMath.progressPercentStep5(-1L, 600_000L));
        assertEquals(100, EpisodeProgressMath.progressPercentStep5(700_000L, 600_000L)); // covered > duration
        // 3 saatlik bölüm
        assertEquals(50, EpisodeProgressMath.progressPercentStep5(5_400_000L, 10_800_000L));
    }

    @Test
    public void canStillComplete_threshold90() {
        long dur = 600_000L; // %90 = 540 000
        // Baştan, hiç dinlenmemiş: kalan tamamı ⇒ mümkün
        assertTrue(EpisodeProgressMath.canStillComplete(0L, dur, 0L));
        // Tam eşik: 300 000 + (600 000 − 360 000) = 540 000 ⇒ mümkün
        assertTrue(EpisodeProgressMath.canStillComplete(300_000L, dur, 360_000L));
        // Eşiğin 1 ms altı ⇒ değil
        assertFalse(EpisodeProgressMath.canStillComplete(299_999L, dur, 360_000L));
        // Baştan %20 atlanıp sonra dinlendi: kapsam 0, konum 120 000 ⇒ 480 000 < 540 000
        assertFalse(EpisodeProgressMath.canStillComplete(0L, dur, 120_000L));
        // Kapsam zaten ≥ %90 ⇒ her konumda mümkün
        assertTrue(EpisodeProgressMath.canStillComplete(540_000L, dur, dur));
    }

    @Test
    public void canStillComplete_edgeCases() {
        assertTrue(EpisodeProgressMath.canStillComplete(0L, 0L, 50_000L));  // süre bilinmiyor ⇒ uyarı yok
        assertTrue(EpisodeProgressMath.canStillComplete(0L, -1L, 0L));
        // covered > duration ⇒ mümkün
        assertTrue(EpisodeProgressMath.canStillComplete(700_000L, 600_000L, 600_000L));
        // Konum süreyi aşarsa süreye kırpılır: kalan 0
        assertFalse(EpisodeProgressMath.canStillComplete(100_000L, 600_000L, 900_000L));
        // Negatif konum 0'a kırpılır
        assertTrue(EpisodeProgressMath.canStillComplete(0L, 600_000L, -10_000L));
    }

    @Test
    public void creditBlockedByLimit_ignoresOwnCredit() {
        // V6-03: günün 2. kredisini bu oturum aldıysa engel yok.
        assertFalse(EpisodeProgressMath.creditBlockedByLimit(2, true));
        assertTrue(EpisodeProgressMath.creditBlockedByLimit(2, false));
        assertTrue(EpisodeProgressMath.creditBlockedByLimit(3, false));
        assertFalse(EpisodeProgressMath.creditBlockedByLimit(1, false));
        assertFalse(EpisodeProgressMath.creditBlockedByLimit(0, false));
    }

    // ---- C8: son 30 sn'de kapanan bölümde kapsam korunur

    private static final long DUR = 400_000L;

    @Test
    public void resumeAction_noSavedSession_isNewSession() {
        assertEquals(EpisodeProgressMath.ResumeAction.NEW_SESSION,
                EpisodeProgressMath.resumeAction(0L, 100_000, 50_000, DUR));
        assertEquals(EpisodeProgressMath.ResumeAction.NEW_SESSION,
                EpisodeProgressMath.resumeAction(0L, 390_000, 380_000, DUR)); // değerlendirilmiş ⇒ baştan yeni
    }

    @Test
    public void resumeAction_midEpisode_continuesSession() {
        assertEquals(EpisodeProgressMath.ResumeAction.CONTINUE_SESSION,
                EpisodeProgressMath.resumeAction(1234L, 100_000, 50_000, DUR));
        assertEquals(EpisodeProgressMath.ResumeAction.CONTINUE_SESSION,
                EpisodeProgressMath.resumeAction(1234L, 5_000, 0, 0)); // süre bilinmiyor
    }

    @Test
    public void resumeAction_tailWithPartialCoverage_keepsCoverageFromStart() {
        assertEquals(EpisodeProgressMath.ResumeAction.KEEP_COVERAGE_FROM_START,
                EpisodeProgressMath.resumeAction(1234L, 380_000, 200_000, DUR));
        assertEquals(EpisodeProgressMath.ResumeAction.KEEP_COVERAGE_FROM_START,
                EpisodeProgressMath.resumeAction(1234L, DUR, 359_999, DUR)); // ENDED, %90'ın hemen altı
        // Konum 0 (başa sarılıp kapandı) ama kapsam var: eşik dolu olsa da kuyrukta değil ⇒ korunur.
        assertEquals(EpisodeProgressMath.ResumeAction.KEEP_COVERAGE_FROM_START,
                EpisodeProgressMath.resumeAction(1234L, 0, 380_000, DUR));
    }

    @Test
    public void resumeAction_tailWithoutCoverage_isNewSession() {
        assertEquals(EpisodeProgressMath.ResumeAction.NEW_SESSION,
                EpisodeProgressMath.resumeAction(1234L, 390_000, 0, DUR));
        assertEquals(EpisodeProgressMath.ResumeAction.NEW_SESSION,
                EpisodeProgressMath.resumeAction(1234L, 0, 0, DUR));
    }

    @Test
    public void resumeAction_tailWithThresholdMet_evaluatesThenNewSession() {
        assertEquals(EpisodeProgressMath.ResumeAction.EVALUATE_THEN_NEW_SESSION,
                EpisodeProgressMath.resumeAction(1234L, 380_000, 360_000, DUR)); // tam %90
        assertEquals(EpisodeProgressMath.ResumeAction.EVALUATE_THEN_NEW_SESSION,
                EpisodeProgressMath.resumeAction(1234L, DUR, DUR, DUR));
    }

    @Test
    public void resumeAction_evaluateMatchesIsComplete() {
        // Değerlendirme kararı her zaman isComplete ile tutarlı: servis aynı süreyle değerlendirir.
        long[][] cases = {{370_001, 360_000}, {369_999, 390_000}, {380_000, 359_999}, {DUR, 360_000}};
        for (long[] c : cases) {
            boolean eval = EpisodeProgressMath.resumeAction(1L, c[0], c[1], DUR)
                    == EpisodeProgressMath.ResumeAction.EVALUATE_THEN_NEW_SESSION;
            assertEquals(eval, EpisodeProgressMath.isComplete(c[1], DUR, c[0], false)
                    && EpisodeProgressMath.resumePosition(c[0], DUR) == 0);
        }
    }

    @Test
    public void replayStartsNewSession_onlyAfterEvaluation() {
        // V7-23: kredisiz tamamlanmada (değerlendirilmemiş) kapsam korunur; değerlendirilmişse yeni oturum.
        assertFalse(EpisodeProgressMath.replayStartsNewSession(false));
        assertTrue(EpisodeProgressMath.replayStartsNewSession(true));
    }

    @Test
    public void isPrematureEnd_endedRightAfterSeekNearEnd() {
        // V7-21: 21:50'lik bölümde 1250 sn'ye atla, 15 ms sonra ENDED ⇒ erken.
        assertTrue(EpisodeProgressMath.isPrematureEnd(1_250_000L, 15L, 1_310_700L, 1f));
        // Kalanı gerçekten çalındı (60 sn) ⇒ normal bitiş.
        assertFalse(EpisodeProgressMath.isPrematureEnd(1_250_000L, 61_000L, 1_310_700L, 1f));
        // 1,25× hızda 50 sn yeter.
        assertFalse(EpisodeProgressMath.isPrematureEnd(1_250_000L, 50_000L, 1_310_700L, 1.25f));
    }

    @Test
    public void isPrematureEnd_ignoresTailAndUnknown() {
        // Son 10 sn'ye atlama: kuyruk, erken sayılmaz.
        assertFalse(EpisodeProgressMath.isPrematureEnd(1_305_000L, 10L, 1_310_700L, 1f));
        assertFalse(EpisodeProgressMath.isPrematureEnd(-1L, 10L, 1_310_700L, 1f));
        assertFalse(EpisodeProgressMath.isPrematureEnd(1_000L, 10L, 0L, 1f));
    }
}
