package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.util.List;

public class TimedTextParserTest {

    private static List<Transcript.Paragraph> vtt(String fixture) throws IOException {
        List<Transcript.Paragraph> p = TimedTextParser.parseVtt(TranscriptParserTest.resource(fixture));
        assertNotNull(fixture, p);
        return p;
    }

    private static List<Transcript.Paragraph> srt(String fixture) throws IOException {
        List<Transcript.Paragraph> p = TimedTextParser.parseSrt(TranscriptParserTest.resource(fixture));
        assertNotNull(fixture, p);
        return p;
    }

    private static void assertSorted(List<Transcript.Paragraph> list) {
        long prev = -1;
        for (Transcript.Paragraph p : list) {
            assertTrue(p.startMs >= 0);
            assertTrue(p.endMs >= p.startMs);
            assertTrue(p.startMs >= prev);
            prev = p.startMs;
        }
    }

    // ------------------------------------------------------------------ gerçek örnekler

    @Test
    public void send_vtt_mergesSentences_genericSpeakersHidden_splitsOnSpeakerChange() throws IOException {
        List<Transcript.Paragraph> p = vtt("send_sample.vtt");
        assertSorted(p);
        assertEquals("Hello. Yesterday, some people had problems accessing the Black Friday offer.", p.get(0).text);
        assertEquals(210L, p.get(0).startMs);
        assertEquals(6_530L, p.get(0).endMs);
        // 3 cue tek cümlede birleşir
        assertEquals("Because of that, it's been extended by one day. You can try a month as a Send7 supporter "
                + "for free by going to send7. org slash support. Thank you. Good morning.", p.get(1).text);
        assertEquals(7_269L, p.get(1).startMs);
        assertEquals(23_019L, p.get(1).endMs);
        assertEquals("This is Send7 World News in 7 Minutes. I'm Juliet Martin and today is Tuesday the 1st of "
                + "December 2026.", p.get(2).text);
        assertEquals("Starting in the Americas today.", p.get(3).text);
        // Speaker 1 ⇒ Speaker 2: yeni paragraf; jenerik ad gösterilmez
        assertEquals("The world's first global defence bank was launched yesterday.", p.get(4).text);
        assertEquals(37_490L, p.get(4).startMs);
        for (Transcript.Paragraph x : p) assertNull(x.speaker);
        // Speaker 2 ⇒ Speaker 1 (cümle bitmese de) ve 20 sn'yi aşan tek cue kendi paragrafı
        assertTrue(p.get(5).text.startsWith("Led by Canada."));
        assertEquals(41_979L, p.get(5).startMs);
        assertEquals(62_159L, p.get(5).endMs);
    }

    @Test
    public void send_srt_sameParagraphsAsVtt_speakerPrefixCarriesOver() throws IOException {
        List<Transcript.Paragraph> v = vtt("send_sample.vtt");
        List<Transcript.Paragraph> s = srt("send_sample.srt");
        int n = Math.min(v.size(), s.size());
        assertTrue(n >= 6);
        for (int i = 0; i < 6; i++) {
            assertEquals(v.get(i).text, s.get(i).text);
            assertEquals(v.get(i).startMs, s.get(i).startMs);
            assertEquals(v.get(i).endMs, s.get(i).endMs);
            assertNull(s.get(i).speaker);
        }
        for (Transcript.Paragraph x : s) assertTrue(x.text, !x.text.startsWith("Speaker"));
    }

    @Test
    public void quiet_vttVoiceAndSrtPrefix_sameFirstParagraph() throws IOException {
        List<Transcript.Paragraph> v = vtt("quietenglish_sample.vtt");
        List<Transcript.Paragraph> s = srt("quietenglish_sample.srt"); // ilk kimlik satırı boşlukla başlar
        String first = "Far away in the forest, where the warm sun and the fresh air made a sweet resting place "
                + "grew a pretty little fir tree.";
        assertEquals(first, v.get(0).text);
        assertEquals(first, s.get(0).text);
        assertEquals(8_240L, s.get(0).startMs);
        assertEquals(22_960L, s.get(0).endMs);
        assertNull(v.get(0).speaker); // SPEAKER_00 gizlenir
        assertNull(s.get(0).speaker);
        assertEquals("God bless.", v.get(v.size() - 1).text);
        assertEquals(35 * 60_000L, v.get(v.size() - 1).startMs);
    }

    @Test
    public void dtbe_vtt_noteBlockSkipped_multilineCueJoined() throws IOException {
        List<Transcript.Paragraph> p = vtt("dtbe_sample.vtt");
        assertSorted(p);
        assertEquals("From Tokyo, Japan and Changsha, China – this is Down to Business English.", p.get(0).text);
        assertEquals(292L, p.get(0).startMs);
        assertEquals("With your hosts Skip Montreux and Dez Morgan.", p.get(1).text);
        for (Transcript.Paragraph x : p) assertTrue(x.text, !x.text.contains("Descript"));
        assertEquals("Bye-bye!", p.get(p.size() - 2).text);
        assertEquals((24 * 60 + 9) * 1000L + 182, p.get(p.size() - 2).startMs);
        assertEquals("Down to Business English … Business News, to improve your Business English.",
                p.get(p.size() - 1).text);
    }

    @Test
    public void easy_srt_commaTimes_trailingSpacesTrimmed() throws IOException {
        List<Transcript.Paragraph> p = srt("easyeng_sample.srt");
        assertEquals("Picture this. It's Christmas Day in Britain.", p.get(0).text);
        assertEquals(280L, p.get(0).startMs);
        assertEquals(3_800L, p.get(0).endMs);
        assertEquals("Around the table, every single adult is wearing a paper crown, a paper hat. Everybody is "
                + "reading out a terrible joke, nobody laughs and everybody loves it.", p.get(1).text);
        assertEquals(4_200L, p.get(1).startMs);
        assertEquals(18_120L, p.get(1).endMs);
    }

    // ------------------------------------------------------------------ kurallar

    @Test
    public void bom_crlf_shortTimes_entitiesAndTags() {
        String in = "﻿WEBVTT\r\n\r\n  cue-1\r\n00:01.000 --> 00:04.500 align:start\r\n<i>Tom</i> &amp; "
                + "<b>Jerry</b>.\r\n\r\n02:03.250 --> 02:05.000\r\nSecond <00:02:04.000>line!\r\n";
        List<Transcript.Paragraph> p = TimedTextParser.parseVtt(in);
        assertNotNull(p);
        assertEquals(2, p.size());
        assertEquals("Tom & Jerry.", p.get(0).text);
        assertEquals(1_000L, p.get(0).startMs);
        assertEquals(4_500L, p.get(0).endMs);
        assertEquals("Second line!", p.get(1).text);
        assertEquals(123_250L, p.get(1).startMs);
    }

    @Test
    public void hourTimes_andNoteStyleRegionBlocks() {
        String in = "WEBVTT\n\nSTYLE\n::cue { color: red }\n\nREGION\nid:a\n\nNOTE a comment\nspanning lines\n\n"
                + "1:02:03.004 --> 1:02:05.000\nLate cue.\n";
        List<Transcript.Paragraph> p = TimedTextParser.parseVtt(in);
        assertNotNull(p);
        assertEquals(1, p.size());
        assertEquals("Late cue.", p.get(0).text);
        assertEquals(3_723_004L, p.get(0).startMs);
    }

    @Test
    public void voiceTag_namedSpeakersShown_changeSplitsParagraph() {
        String in = "WEBVTT\n\n00:00.000 --> 00:02.000\n<v Anna>Hello there\n\n"
                + "00:02.000 --> 00:03.000\n<v Ben>Hi Anna\n\n00:03.000 --> 00:04.000\n<v.loud Ben>how are you?\n";
        List<Transcript.Paragraph> p = TimedTextParser.parseVtt(in);
        assertNotNull(p);
        assertEquals(2, p.size());
        assertEquals("Anna", p.get(0).speaker);
        assertEquals("Hello there", p.get(0).text);
        assertEquals("Ben", p.get(1).speaker);
        assertEquals("Hi Anna how are you?", p.get(1).text);
        assertEquals(2_000L, p.get(1).startMs);
        assertEquals(4_000L, p.get(1).endMs);
    }

    @Test
    public void prefixSpeaker_namedAndGeneric_lowercaseIsNotSpeaker() {
        String in = "1\n00:00:00,000 --> 00:00:01,000\nSkip: Good morning.\n\n"
                + "2\n00:00:01,000 --> 00:00:02,000\nSPEAKER_01: Hi.\n\n"
                + "3\n00:00:02,000 --> 00:00:03,000\nnote: this is text.\n";
        List<Transcript.Paragraph> p = TimedTextParser.parseSrt(in);
        assertNotNull(p);
        assertEquals(3, p.size());
        assertEquals("Skip", p.get(0).speaker);
        assertEquals("Good morning.", p.get(0).text);
        assertNull(p.get(1).speaker);
        assertEquals("Hi.", p.get(1).text);
        assertNull(p.get(2).speaker); // önceki (jenerik) konuşmacının devamı
        assertEquals("note: this is text.", p.get(2).text);
    }

    @Test
    public void merge_sentenceEndWithQuoteOrParen_andTwentySecondLimit() {
        String in = "WEBVTT\n\n"
                + "00:00.000 --> 00:01.000\nHe said \"stop.\"\n\n"
                + "00:01.000 --> 00:02.000\n(Laughs!)\n\n"
                + "00:02.000 --> 00:10.000\none\n\n00:10.000 --> 00:18.000\ntwo\n\n"
                + "00:18.000 --> 00:23.000\nthree\n\n00:23.000 --> 00:24.000\nfour…\n";
        List<Transcript.Paragraph> p = TimedTextParser.parseVtt(in);
        assertNotNull(p);
        assertEquals(4, p.size());
        assertEquals("He said \"stop.\"", p.get(0).text);
        assertEquals("(Laughs!)", p.get(1).text);
        assertEquals("one two three", p.get(2).text); // 21 sn > 20 sn ⇒ kapanır
        assertEquals(2_000L, p.get(2).startMs);
        assertEquals(23_000L, p.get(2).endMs);
        assertEquals("four…", p.get(3).text);
    }

    @Test
    public void outOfOrderCues_areSorted() {
        String in = "WEBVTT\n\n00:05.000 --> 00:06.000\nSecond.\n\n00:01.000 --> 00:02.000\nFirst.\n";
        List<Transcript.Paragraph> p = TimedTextParser.parseVtt(in);
        assertNotNull(p);
        assertEquals("First.", p.get(0).text);
        assertEquals("Second.", p.get(1).text);
    }

    @Test
    public void brokenInput_isNull() {
        assertNull(TimedTextParser.parseVtt(null));
        assertNull(TimedTextParser.parseVtt(""));
        assertNull(TimedTextParser.parseVtt("WEBVTT\n\nNOTE only a note\n"));
        assertNull(TimedTextParser.parseSrt("<html><body>Not found</body></html>"));
        assertNull(TimedTextParser.parseSrt("1\n00:00:01 --> 00:00:02\nno millis\n"));
        assertNull(TimedTextParser.parseVtt("WEBVTT\n\n00:00.000 --> 00:01.000\n<i></i>\n")); // boş cue
    }

    @Test
    public void parseTime_formats() {
        assertEquals(1_280L, TimedTextParser.parseTime("00:00:01,280"));
        assertEquals(61_500L, TimedTextParser.parseTime("01:01.500"));
        assertEquals(36_000_000L, TimedTextParser.parseTime("10:00:00.000"));
        assertEquals(-1L, TimedTextParser.parseTime("00:61.000"));
        assertEquals(-1L, TimedTextParser.parseTime("abc"));
    }

    @Test
    public void autoGenerated_genericSpeakerOrSendShow() throws IOException {
        // Jenerik etiket (Speaker 1 / SPEAKER_00) ⇒ otomatik metin
        Transcript send = TimedTextParser.toTranscript(TranscriptParserTest.resource("send_sample.vtt"), "u", "x");
        assertNotNull(send);
        assertTrue(send.autoGenerated);
        Transcript quiet = TimedTextParser.toTranscript(
                TranscriptParserTest.resource("quietenglish_sample.srt"), "u", PodcastShow.ID_QUIET);
        assertTrue(quiet.autoGenerated);
        // Etiketsiz metin: yalnız dizi SEND ise otomatik sayılır
        String easy = TranscriptParserTest.resource("easyeng_sample.srt");
        Transcript e1 = TimedTextParser.toTranscript(easy, "u", PodcastShow.ID_EASY);
        assertFalse(e1.autoGenerated);
        assertTrue(e1.isSynced());
        assertTrue(TimedTextParser.toTranscript(easy, "u", PodcastShow.ID_SEND).autoGenerated);
        // Adlı konuşmacılar otomatik sayılmaz
        Transcript named = TimedTextParser.toTranscript(
                "WEBVTT\n\n00:00.000 --> 00:01.000\n<v Anna>Hi.\n", "u", PodcastShow.ID_DTBE);
        assertFalse(named.autoGenerated);
        assertNull(TimedTextParser.toTranscript("garbage", "u", PodcastShow.ID_SEND));
    }

    @Test
    public void transcriptFromTimedText_isSynced() throws IOException {
        Transcript t = new Transcript(vtt("send_sample.vtt"), "https://x/t.vtt");
        assertTrue(t.isSynced());
        assertEquals(0, t.indexAt(210L));
        assertEquals(4, t.indexAt(38_000L));
    }
}
