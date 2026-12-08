package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Faz B3 C5/C7 + V7-24: ekran okuyucu metin temizliği ve cümle birleştirme. */
public class PlaybackLabelsTest {

    private static final String ABOUT = "yaklaşık";

    @Test
    public void spoken_replacesTildeAndDot() {
        assertEquals("Haber, yaklaşık B2", PlaybackLabels.spoken("Haber · ~B2", ABOUT));
    }

    @Test
    public void spoken_dropsCheckMark() {
        assertEquals("Hedef tuttu, +15 dk fazla.",
                PlaybackLabels.spoken("Hedef tuttu ✓ · +15 dk fazla.", ABOUT));
        assertEquals("Hedef tuttu.", PlaybackLabels.spoken("Hedef tuttu ✓.", ABOUT));
    }

    @Test
    public void spoken_collapsesDoublePunctuation() {
        assertEquals("Son dinlenen bölüm: Are microplastics harming us? Oynatıcıyı açmak için dokun",
                PlaybackLabels.spoken("Son dinlenen bölüm: Are microplastics harming us?. Oynatıcıyı açmak için dokun",
                        ABOUT));
    }

    @Test
    public void joinSentence_noDoubleDot() {
        assertEquals("Hedefe ulaşıldı! 1 gün seri", PlaybackLabels.joinSentence("Hedefe ulaşıldı!", "1 gün seri"));
        assertEquals("A. B", PlaybackLabels.joinSentence("A", "B"));
        assertTrue(PlaybackLabels.endsWithPunctuation("Neden?"));
        assertFalse(PlaybackLabels.endsWithPunctuation("Neden"));
    }
}
