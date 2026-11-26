package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.TimeZone;

public class RssParserTest {

    private static long utc(int y, int m, int d, int h, int min) {
        GregorianCalendar c = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(y, m - 1, d, h, min, 0);
        return c.getTimeInMillis();
    }

    @Test
    public void sixMinute_allItems_fieldsAndPage() throws IOException {
        List<Episode> list = RssParser.parse(TranscriptParserTest.resource("6me_feed.xml"), PodcastShow.ID_6ME);
        assertEquals(4, list.size());
        Episode e = list.get(0);
        assertEquals("urn:bbc:podcast:p0ppzy2r", e.id);
        assertEquals(PodcastShow.ID_6ME, e.showId);
        assertEquals("Is Gen Z getting less intelligent?", e.title);
        assertEquals("https://www.bbc.co.uk/learningenglish/english/features/6-minute-english_2026/ep-261126",
                e.pageUrl);
        assertTrue(e.hasTranscriptPage());
        assertEquals("p0ppzxv4", e.vpid);
        assertEquals(402_000L, e.durationMs);
        assertEquals(utc(2026, 11, 26, 9, 31), e.pubDateMillis);

        assertEquals("https://www.bbc.co.uk/learningenglish/english/features/6-minute-english_2025/ep-251225",
                list.get(2).pageUrl);

        Episode old = list.get(3); // 2018: açıklamada sayfa bağlantısı yok
        assertEquals("Internet - good or bad?", old.title);
        assertNull(old.pageUrl);
        assertFalse(old.hasTranscriptPage());
        assertEquals("p065dkwq", old.vpid);
        assertEquals(379_000L, old.durationMs);
    }

    @Test
    public void tews_mixedFeed_isFiltered() throws IOException {
        List<Episode> list = RssParser.parse(TranscriptParserTest.resource("tews_feed.xml"), PodcastShow.ID_TEWS);
        List<String> titles = new ArrayList<>();
        for (Episode e : list) titles.add(e.title);
        assertEquals(4, list.size());
        assertEquals("A regular fixture", titles.get(0)); // başlıkta seri adı yok ama sayfa TEWS
        assertEquals("The English We Speak: In for a treat", titles.get(1));
        assertEquals("The English We Speak: A big ask", titles.get(2));
        assertEquals("Zing", titles.get(3)); // 2024 öncesi, bağlantısız eski TEWS

        assertEquals("https://www.bbc.co.uk/learningenglish/english/features/the-english-we-speak_2026/ep-261123",
                list.get(0).pageUrl);
        assertEquals(145_000L, list.get(0).durationMs);
        // Başlık TEWS ama bağlantı başka diziye ⇒ yanlış transkript yerine sayfa yok.
        assertNull(list.get(2).pageUrl);
        assertNull(list.get(3).pageUrl);
        for (String t : titles) {
            assertFalse(t, t.startsWith("Beating Speaking Anxiety"));
            assertFalse(t, t.startsWith("My Song, My Home"));
            assertFalse(t, t.startsWith("IMPORTANT"));
        }
    }

    @Test
    public void tews_feed_parsedAs6me_keepsEverythingWithVpid() throws IOException {
        // Filtre diziye özgüdür: aynı feed 6ME olarak okunursa hiçbir item elenmez, sayfa bulunmaz.
        List<Episode> list = RssParser.parse(TranscriptParserTest.resource("tews_feed.xml"), PodcastShow.ID_6ME);
        assertEquals(7, list.size());
        for (Episode e : list) assertNull(e.pageUrl);
    }

    @Test
    public void unknownShowOrNull_isEmpty() throws IOException {
        assertTrue(RssParser.parse(TranscriptParserTest.resource("6me_feed.xml"), "voa").isEmpty());
        assertTrue(RssParser.parse(null, PodcastShow.ID_6ME).isEmpty());
    }

    @Test
    public void itemWithoutVpid_isSkipped_entitiesDecoded() {
        String xml = "<rss><channel>"
                + "<item><title>No audio</title><guid>g1</guid></item>"
                + "<item><title>Tom &amp; Jerry</title><guid>g2</guid>"
                + "<enclosure url=\"http://x/proto/http/vpid/P0ABC123.mp3\" type=\"audio/mpeg\"/>"
                + "<itunes:duration>6:42</itunes:duration></item>"
                + "</channel></rss>";
        List<Episode> list = RssParser.parse(xml, PodcastShow.ID_6ME);
        assertEquals(1, list.size());
        assertEquals("g2", list.get(0).id);
        assertEquals("Tom & Jerry", list.get(0).title);
        assertEquals("p0abc123", list.get(0).vpid);
        assertEquals(402_000L, list.get(0).durationMs);
        assertEquals(0L, list.get(0).pubDateMillis);
    }

    @Test
    public void parseDurationSeconds_formats() {
        assertEquals(402L, RssParser.parseDurationSeconds("402"));
        assertEquals(402L, RssParser.parseDurationSeconds(" 6:42 "));
        assertEquals(3723L, RssParser.parseDurationSeconds("1:02:03"));
        assertEquals(0L, RssParser.parseDurationSeconds("abc"));
        assertEquals(0L, RssParser.parseDurationSeconds(""));
        assertEquals(0L, RssParser.parseDurationSeconds(null));
    }

    @Test
    public void parsePubDate_rfc822() {
        assertEquals(utc(2018, 4, 26, 9, 51), RssParser.parsePubDate("Thu, 26 Apr 2018 09:51:00 +0000"));
        assertEquals(utc(2026, 11, 26, 8, 31), RssParser.parsePubDate("Thu, 26 Nov 2026 09:31:00 +0100"));
        assertEquals(0L, RssParser.parsePubDate("yesterday"));
        assertEquals(0L, RssParser.parsePubDate(null));
    }

    @Test
    public void normalizePageUrl_httpsAndDoubleSlash() {
        assertEquals("https://www.bbc.co.uk/learningenglish/english/features/the-english-we-speak_2026/ep-260914",
                RssParser.normalizePageUrl(
                        "http://www.bbc.co.uk/learningenglish/english//features/the-english-we-speak_2026/ep-260914."));
    }
}
