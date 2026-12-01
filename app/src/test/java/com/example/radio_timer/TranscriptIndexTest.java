package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class TranscriptIndexTest {

    private static Transcript.Paragraph p(long start, long end) {
        return new Transcript.Paragraph(null, "t" + start, false, start, end);
    }

    private static Transcript synced(Transcript.Paragraph... ps) {
        return new Transcript(Arrays.asList(ps), "u");
    }

    @Test
    public void indexAt_lastParagraphStartingAtOrBeforePosition() {
        Transcript t = synced(p(1_000, 4_000), p(5_000, 9_000), p(9_000, 12_000), p(20_000, 25_000));
        assertTrue(t.isSynced());
        assertEquals(-1, t.indexAt(0L));
        assertEquals(-1, t.indexAt(999L));
        assertEquals(0, t.indexAt(1_000L));
        assertEquals(0, t.indexAt(4_500L)); // boşlukta önceki paragraf etkin kalır
        assertEquals(1, t.indexAt(5_000L));
        assertEquals(2, t.indexAt(9_000L));
        assertEquals(2, t.indexAt(19_999L));
        assertEquals(3, t.indexAt(20_000L));
        assertEquals(3, t.indexAt(99_000_000L));
    }

    @Test
    public void indexAt_overlappingParagraphs() {
        // Çakışan aralıklar: başlangıç sırası esas alınır.
        Transcript t = synced(p(0, 10_000), p(8_000, 12_000), p(11_000, 13_000));
        assertEquals(0, t.indexAt(7_999L));
        assertEquals(1, t.indexAt(9_000L));
        assertEquals(2, t.indexAt(11_500L));
    }

    @Test
    public void indexAt_manyParagraphs_matchesLinearScan() {
        List<Transcript.Paragraph> list = new ArrayList<>();
        for (int i = 0; i < 500; i++) list.add(p(i * 3_000L + 500, i * 3_000L + 2_500));
        Transcript t = new Transcript(list, "u");
        for (long pos = 0; pos < 1_600_000L; pos += 777) {
            int expected = -1;
            for (int i = 0; i < list.size(); i++) if (list.get(i).startMs <= pos) expected = i;
            assertEquals(expected, t.indexAt(pos));
        }
    }

    @Test
    public void notSynced_isMinusOne() {
        Transcript plain = new Transcript(Arrays.asList(
                new Transcript.Paragraph("A", "x", false), new Transcript.Paragraph(null, "y", false)), "u");
        assertFalse(plain.isSynced());
        assertEquals(-1, plain.indexAt(0L));
        assertEquals(-1, plain.paragraphs.get(0).startMs);
        assertEquals(-1, plain.paragraphs.get(0).endMs);

        // Tek bir zamansız paragraf bile senkronluğu bozar.
        Transcript mixed = new Transcript(Arrays.asList(p(0, 1_000), new Transcript.Paragraph(null, "z", true)), "u");
        assertFalse(mixed.isSynced());
        assertEquals(-1, mixed.indexAt(500L));

        Transcript empty = new Transcript(new ArrayList<>(), "u");
        assertFalse(empty.isSynced());
        assertEquals(-1, empty.indexAt(0L));
    }

    @Test
    public void negativeTimes_normalizedToMinusOne() {
        Transcript.Paragraph x = new Transcript.Paragraph(null, "x", false, -5L, -7L);
        assertEquals(-1L, x.startMs);
        assertEquals(-1L, x.endMs);
    }
}
