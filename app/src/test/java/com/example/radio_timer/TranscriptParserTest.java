package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class TranscriptParserTest {

    static String resource(String name) throws IOException {
        try (InputStream in = TranscriptParserTest.class.getClassLoader().getResourceAsStream("podcast/" + name)) {
            assertNotNull("fixture yok: " + name, in);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static Transcript parse(String fixture) throws IOException {
        Transcript t = TranscriptParser.parse(resource(fixture), "https://example/" + fixture);
        assertNotNull(fixture, t);
        return t;
    }

    private static void assertNoPageChrome(Transcript t) {
        for (Transcript.Paragraph p : t.paragraphs) {
            assertFalse(p.text, p.text.contains("A-Z list"));
            assertFalse(p.text, p.text.contains("sonraki bölüm"));
            assertFalse(p.text, p.text.contains("\u0001") || p.text.contains("\u0002"));
            assertFalse(p.text, p.text.contains("&nbsp;") || p.text.contains("<"));
            assertEquals(p.text, p.text.trim(), p.text);
        }
    }

    private static int indexOfSpeaker(Transcript t, String speaker) {
        for (int i = 0; i < t.paragraphs.size(); i++) {
            if (speaker.equals(t.paragraphs.get(i).speaker)) return i;
        }
        return -1;
    }

    @Test
    public void sixMinute2024_speakersAndEntities() throws IOException {
        Transcript t = parse("6me_2024.html");
        assertEquals("https://example/6me_2024.html", t.sourceUrl);
        assertNull(t.paragraphs.get(0).speaker); // "Note: This is not a word-for-word transcript."
        Transcript.Paragraph first = t.paragraphs.get(1);
        assertEquals("Phil", first.speaker);
        assertEquals("Hello. This is 6 Minute English from BBC Learning English. I’m Phil.", first.text);
        assertEquals("Georgie", t.paragraphs.get(2).speaker);
        assertTrue(indexOfSpeaker(t, "Jaega Wise") > 0);
        assertTrue(indexOfSpeaker(t, "Henrietta Norton") > 0);
        Transcript.Paragraph last = t.paragraphs.get(t.paragraphs.size() - 1);
        assertEquals("Georgie", last.speaker);
        assertEquals("Bye!", last.text);
        assertNoPageChrome(t);
    }

    @Test
    public void sixMinute2025_inlineBoldKeptAsText_quizLines() throws IOException {
        Transcript t = parse("6me_2025.html");
        assertEquals("Beth", t.paragraphs.get(1).speaker);
        assertTrue(indexOfSpeaker(t, "Daryl O’Connor") > 0);
        boolean quiz = false;
        boolean indeed = false;
        boolean dyingFor = false;
        for (Transcript.Paragraph p : t.paragraphs) {
            if (p.text.equals("a) turkey ramen\nb) fried chicken\nc) takeaway pizza")) quiz = true;
            if ("Beth".equals(p.speaker) && p.text.equals("Indeed, I do!")) indeed = true;
            // Paragraf başındaki kalın kelime (konuşmacı değil) metinde kalır.
            if (p.speaker == null && p.text.startsWith("Dying for something is an informal")) dyingFor = true;
            if ("Neil".equals(p.speaker) && p.text.startsWith("Yes, thinking about the past")) {
                assertTrue(p.text.contains("we call nostalgia."));
            }
        }
        assertTrue(quiz);
        assertTrue(indeed);
        assertTrue(dyingFor);
        assertEquals("Bye.", t.paragraphs.get(t.paragraphs.size() - 1).text);
        assertNoPageChrome(t);
    }

    @Test
    public void sixMinute2026_severalSpeakersInOneParagraph() throws IOException {
        Transcript t = parse("6me_2026.html");
        assertEquals("Georgie", t.paragraphs.get(1).speaker);
        assertEquals("Hi Phil.", t.paragraphs.get(1).text);
        assertEquals("Phil", t.paragraphs.get(2).speaker);
        assertEquals("Hi Georgie. Georgie, how do you find tests and exams?", t.paragraphs.get(2).text);
        assertTrue(indexOfSpeaker(t, "Amy Orben") > 0);
        assertTrue(indexOfSpeaker(t, "Andreas Schleicher") > 0);
        boolean goodbye = false;
        for (Transcript.Paragraph p : t.paragraphs) {
            if ("Georgie".equals(p.speaker) && p.text.equals("Goodbye!")) goodbye = true;
        }
        assertTrue(goodbye);
        assertNoPageChrome(t);
    }

    @Test
    public void tews2024_h3Heading_nbspAfterSpeaker_examplesLabel() throws IOException {
        Transcript t = parse("tews_2024.html");
        Transcript.Paragraph first = t.paragraphs.get(0);
        assertEquals("Feifei", first.speaker);
        assertTrue(first.text.startsWith("Hello and welcome to The English We Speak"));
        assertEquals("Beth", t.paragraphs.get(1).speaker);
        assertEquals("Hello Feifei. How are you today?", t.paragraphs.get(1).text);
        int ex = -1;
        for (int i = 0; i < t.paragraphs.size(); i++) {
            Transcript.Paragraph p = t.paragraphs.get(i);
            if (p.heading && p.text.equals("Examples")) ex = i;
            assertFalse("Examples konuşmacı olmamalı", "Examples".equals(p.speaker));
        }
        assertTrue(ex > 0);
        assertNull(t.paragraphs.get(ex + 1).speaker);
        assertTrue(t.paragraphs.get(ex + 1).text.startsWith("I've always wanted to try karaoke."));
        assertEquals("Bye!", t.paragraphs.get(t.paragraphs.size() - 1).text);
        assertNoPageChrome(t);
    }

    @Test
    public void tews2026_breakInsideStrong() throws IOException {
        Transcript t = parse("tews_2026.html");
        assertEquals("Feifei", t.paragraphs.get(0).speaker);
        assertTrue(t.paragraphs.get(0).text.startsWith("Hello and welcome to The English We Speak"));
        assertEquals("Georgie", t.paragraphs.get(1).speaker);
        assertEquals("I'm very well, thank you Feifei. But Feifei… What have you just put on the desk?",
                t.paragraphs.get(1).text);
        assertEquals("Bye bye!", t.paragraphs.get(t.paragraphs.size() - 1).text);
        assertNoPageChrome(t);
    }

    @Test
    public void allCapsLine_isHeading() {
        String html = "<p><strong>TRANSCRIPT</strong></p><p>VOCABULARY</p>"
                + "<p><strong>Neil</strong><br />Hi &amp; welcome</p></div>";
        Transcript t = TranscriptParser.parse(html, "u");
        assertNotNull(t);
        assertEquals(2, t.paragraphs.size());
        assertTrue(t.paragraphs.get(0).heading);
        assertEquals("VOCABULARY", t.paragraphs.get(0).text);
        assertFalse(t.paragraphs.get(1).heading);
        assertEquals("Neil", t.paragraphs.get(1).speaker);
        assertEquals("Hi & welcome", t.paragraphs.get(1).text);
    }

    @Test
    public void speakerInOwnParagraph_carriesToNext() {
        String html = "<p><strong>Transcript</strong></p><p><strong>Neil</strong></p><p>Hello there.</p></div>";
        Transcript t = TranscriptParser.parse(html, "u");
        assertNotNull(t);
        assertEquals(1, t.paragraphs.size());
        assertEquals("Neil", t.paragraphs.get(0).speaker);
        assertEquals("Hello there.", t.paragraphs.get(0).text);
    }

    @Test
    public void failures_returnNull() {
        assertNull(TranscriptParser.parse(null, "u"));
        assertNull(TranscriptParser.parse("<html><p>No script here</p></div></html>", "u"));
        // Başlık var ama bitiş (</div>) yok
        assertNull(TranscriptParser.parse("<p><strong>TRANSCRIPT</strong></p><p>text</p>", "u"));
        // Başlık var ama içerik boş
        assertNull(TranscriptParser.parse("<p><strong>TRANSCRIPT</strong></p><p>&nbsp;</p><h3>Next</h3></div>", "u"));
    }

    @Test
    public void decodeEntities_namedNumericAndUnknown() {
        assertEquals("& < > \" ' ’ ‘ “” – — … £",
                TranscriptParser.decodeEntities(
                        "&amp; &lt; &gt; &quot; &#39; &rsquo; &lsquo; &ldquo;&rdquo; &ndash; &mdash; &hellip; &pound;"));
        assertEquals("’’ ", TranscriptParser.decodeEntities("&#x2019;&#8217;&nbsp;"));
        assertEquals("&unknownthing; & alone &#xZZ;",
                TranscriptParser.decodeEntities("&unknownthing; & alone &#xZZ;"));
        assertEquals("", TranscriptParser.decodeEntities(null));
        assertEquals("café", TranscriptParser.decodeEntities("caf&eacute;"));
    }
}
