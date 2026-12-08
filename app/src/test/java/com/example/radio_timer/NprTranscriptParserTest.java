package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;

public class NprTranscriptParserTest {

    private static Transcript parse(String fixture) throws IOException {
        String html = TranscriptParserTest.resource(fixture);
        assertFalse(NprTranscriptParser.isNotReady(html));
        Transcript t = NprTranscriptParser.parse(html, "https://www.npr.org/transcripts/x");
        assertNotNull(fixture, t);
        return t;
    }

    private static void assertNoChrome(Transcript t) {
        for (Transcript.Paragraph p : t.paragraphs) {
            assertFalse(p.text, p.text.contains("Copyright"));
            assertFalse(p.text, p.text.contains("Accuracy and availability"));
            assertFalse(p.text, p.text.toLowerCase(java.util.Locale.US).startsWith("stay tuned"));
            assertFalse(p.text, p.text.equals("Transcript"));
            assertFalse(p.text, p.text.contains("<"));
        }
    }

    @Test
    public void shortWave_speakersHeadingsAndTrailer() throws IOException {
        Transcript t = parse("npr_shortwave_transcript.html");
        assertNoChrome(t);
        assertFalse(t.isSynced());
        assertEquals(-1, t.indexAt(0L));

        Transcript.Paragraph first = t.paragraphs.get(0);
        assertEquals("[THEME MUSIC]", first.text);
        assertTrue(first.heading);
        assertNull(first.speaker);

        Transcript.Paragraph second = t.paragraphs.get(1);
        assertEquals("Emily Kwong", second.speaker);
        assertTrue(second.text.startsWith("You're listening to Short Wave from NPR."));
        assertFalse(second.heading);

        assertEquals("Will Stone", t.paragraphs.get(2).speaker);
        assertEquals("Hey, Emily. How's it going?", t.paragraphs.get(2).text);
        assertEquals("Kwong", t.paragraphs.get(3).speaker);

        // F16: "SPEAKER 1" gösterilmez ama paragraf ayrı kalır.
        int idx = -1;
        for (int i = 0; i < t.paragraphs.size(); i++) {
            Transcript.Paragraph p = t.paragraphs.get(i);
            assertFalse(String.valueOf(p.speaker), p.speaker != null && p.speaker.startsWith("Speaker"));
            if (p.text.startsWith("Here are some of my winter arc rules")) idx = i;
        }
        assertTrue(idx > 0);
        assertNull(t.paragraphs.get(idx).speaker);
        assertTrue(t.paragraphs.get(idx + 1).text.startsWith("Welcome back to the winter arc."));
        assertNull(t.paragraphs.get(idx + 1).speaker);

        Transcript.Paragraph last = t.paragraphs.get(t.paragraphs.size() - 1);
        assertEquals("[MUSIC PLAYING]", last.text); // "Stay tuned…" atıldı
        assertTrue(last.heading);
    }

    @Test
    public void upFirst_emptySpeakerParagraphMergesIntoNext_soundbiteHeading() throws IOException {
        Transcript t = parse("npr_upfirst_transcript.html");
        assertNoChrome(t);
        assertEquals("Steve Inskeep, Host", t.paragraphs.get(0).speaker);
        assertEquals("Leila.", t.paragraphs.get(0).text);
        assertEquals("Leila Fadel, Host", t.paragraphs.get(1).speaker);
        assertEquals("Yeah?", t.paragraphs.get(1).text);
        assertEquals("Inskeep", t.paragraphs.get(2).speaker);

        boolean soundbite = false;
        for (Transcript.Paragraph p : t.paragraphs) {
            if (p.text.equals("(SOUNDBITE OF MUSIC)")) {
                assertTrue(p.heading);
                assertNull(p.speaker);
                soundbite = true;
            }
            assertTrue(p.text, !p.text.isEmpty());
        }
        assertTrue(soundbite);
        boolean vanHollen = false;
        for (Transcript.Paragraph p : t.paragraphs) {
            if ("Chris Van Hollen".equals(p.speaker)) vanHollen = true;
        }
        assertTrue(vanHollen);
    }

    @Test
    public void noTranscriptYet_isNotReady() throws IOException {
        String html = TranscriptParserTest.resource("npr_no_transcript.html");
        assertTrue(NprTranscriptParser.isNotReady(html));
        assertNull(NprTranscriptParser.parse(html, "https://www.npr.org/transcripts/nx-s1-6050957"));
        assertFalse(NprTranscriptParser.isNotReady(null));
    }

    @Test
    public void markerWithoutDisclaimer_endsAtFirstDiv_emptyIsNull() {
        String html = "<div class=\"transcript storytext\"><p>HOST: Hello &amp; welcome.<p></p></div>"
                + "<div><p>Footer</p></div>";
        Transcript t = NprTranscriptParser.parse(html, "u");
        assertNotNull(t);
        assertEquals(1, t.paragraphs.size());
        assertEquals("Host", t.paragraphs.get(0).speaker);
        assertEquals("Hello & welcome.", t.paragraphs.get(0).text);

        assertNull(NprTranscriptParser.parse("<div class=\"transcript storytext\"><p> </p></div>", "u"));
    }

    @Test
    public void noMarkerWithoutNoTranscriptClass_isParseErrorNotNotReady() {
        // F5: sayfa biçimi değişmişse NOT_READY değil PARSE (isNotReady false, parse null).
        String html = "<html><body class=\"news\"><article><p>Changed layout</p></article></body></html>";
        assertFalse(NprTranscriptParser.isNotReady(html));
        assertNull(NprTranscriptParser.parse(html, "u"));
    }

    @Test
    public void genericSpeakers_hiddenButSplit_pendingGenericGivesNoSpeaker() {
        String html = "<div class=\"transcript storytext\"><p>UNIDENTIFIED PERSON #1: Hi there."
                + "<p>SPEAKER: Hello.<p>UNIDENTIFIED REPORTER:<p>Next line.<p>AILSA CHANG, HOST: Thanks.</div>";
        Transcript t = NprTranscriptParser.parse(html, "u");
        assertNotNull(t);
        assertEquals(4, t.paragraphs.size());
        assertEquals("Hi there.", t.paragraphs.get(0).text);
        assertNull(t.paragraphs.get(0).speaker);
        assertEquals("Hello.", t.paragraphs.get(1).text);
        assertNull(t.paragraphs.get(1).speaker);
        assertEquals("Next line.", t.paragraphs.get(2).text);
        assertNull(t.paragraphs.get(2).speaker);
        assertEquals("Ailsa Chang, Host", t.paragraphs.get(3).speaker);
        assertFalse(t.autoGenerated);
    }

    @Test
    public void titleCase_namesAndRoles() {
        assertEquals("Steve Inskeep, Host", NprTranscriptParser.titleCase("STEVE INSKEEP, HOST"));
        assertEquals("O'Brien-Smith", NprTranscriptParser.titleCase("O'BRIEN-SMITH"));
        assertEquals("Speaker 1", NprTranscriptParser.titleCase("SPEAKER 1"));
    }
}
