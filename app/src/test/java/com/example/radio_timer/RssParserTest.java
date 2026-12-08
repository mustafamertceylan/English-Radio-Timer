package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.GregorianCalendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
        assertTrue(e.hasTranscript());
        assertEquals("p0ppzxv4", e.vpid);
        assertEquals(402_000L, e.durationMs);
        assertEquals(utc(2026, 11, 26, 9, 31), e.pubDateMillis);

        assertEquals("https://www.bbc.co.uk/learningenglish/english/features/6-minute-english_2025/ep-251225",
                list.get(2).pageUrl);

        Episode old = list.get(3); // 2018: açıklamada sayfa bağlantısı yok
        assertEquals("Internet - good or bad?", old.title);
        assertNull(old.pageUrl);
        assertFalse(old.hasTranscript());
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
        assertEquals("https://www.bbc.co.uk/learningenglish/english/features/office-english/260511",
                RssParser.normalizePageUrl("www.bbc.co.uk/learningenglish/english/features/office-english/260511."));
    }

    // ------------------------------------------------------------------ Tur 4c: BBC For Work

    @Test
    public void forWork_markerAndSchemelessLink_noTewsFilter() throws IOException {
        List<Episode> list = RssParser.parse(TranscriptParserTest.resource("forwork_feed.xml"), PodcastShow.ID_WORK);
        assertEquals(4, list.size()); // TEWS eleme kuralı yok: başlıkta ":" olanlar da kalır
        Episode e = list.get(0);
        assertEquals("Office English: Plans and strategies", e.title);
        // Açıklamadaki TEWS bağlantısı değil, For Work işaretçisi seçilir.
        assertEquals("https://www.bbc.co.uk/learningenglish/english/features/office-english/260817", e.pageUrl);
        assertEquals(e.pageUrl, e.transcriptUrl);
        assertEquals(Episode.TT_BBC_PAGE, e.transcriptType);
        assertTrue(e.hasTranscript());
        assertFalse(e.hasSyncedTranscript());
        assertEquals("p0p4ybmp", e.vpid);
        assertNull(e.audioUrl);
        assertEquals(BbcAudioUrl.fromVpid("p0p4ybmp"), e.audioUri());
        assertEquals(470_000L, e.durationMs);
        // Şemasız bağlantı
        assertEquals("https://www.bbc.co.uk/learningenglish/english/features/office-english/260511",
                list.get(1).pageUrl);
        // Bağlantısız bölümler metinsiz
        assertNull(list.get(2).pageUrl);
        assertFalse(list.get(2).hasTranscript());
        assertEquals(Episode.TT_NONE, list.get(3).transcriptType);
    }

    @Test
    public void forWork_pageParsesWithExistingTranscriptParser() throws IOException {
        Transcript t = TranscriptParser.parse(TranscriptParserTest.resource("forwork_260817.html"),
                "https://www.bbc.co.uk/learningenglish/english/features/office-english/260817");
        assertNotNull(t);
        assertTrue(t.paragraphs.size() > 10);
        Set<String> speakers = new HashSet<>();
        for (Transcript.Paragraph p : t.paragraphs) if (p.speaker != null) speakers.add(p.speaker);
        assertTrue(speakers.toString(), speakers.contains("Pippa") && speakers.contains("Phil"));
    }

    // ------------------------------------------------------------------ Tur 4c: genel RSS (VTT/SRT)

    @Test
    public void send_vttPreferredOverSrtAndTxt() throws IOException {
        List<Episode> list = RssParser.parse(TranscriptParserTest.resource("send_feed.xml"), PodcastShow.ID_SEND);
        assertEquals(3, list.size());
        Episode e = list.get(0);
        assertEquals("https://api.spreaker.com/episode/76707662", e.id);
        assertEquals(PodcastShow.ID_SEND, e.showId);
        assertTrue(e.title.startsWith("Tuesday 1st December 2026."));
        assertEquals(Episode.TT_VTT, e.transcriptType);
        assertEquals("https://transcription.spreaker.com/starship/e31607ff-69ba-479c-9820-ffc50258c0e5/"
                + "e31607ff-69ba-479c-9820-ffc50258c0e5.vtt", e.transcriptUrl);
        assertTrue(e.hasSyncedTranscript());
        assertNull(e.vpid);
        assertTrue(e.audioUrl.startsWith("https://dts.podtrac.com/redirect.mp3/"));
        assertEquals(e.audioUrl, e.audioUri());
        assertTrue(e.pageUrl.startsWith("https://www.spreaker.com/episode/"));
        assertEquals(436_000L, e.durationMs);
        assertEquals(utc(2026, 11, 30, 23, 30) + 2_000L, e.pubDateMillis);
    }

    @Test
    public void easy_srtOnly_someEpisodesWithoutTranscript_gmtDate() throws IOException {
        List<Episode> list = RssParser.parse(TranscriptParserTest.resource("easyeng_feed.xml"), PodcastShow.ID_EASY);
        assertEquals(3, list.size());
        Episode e = list.get(0);
        assertEquals("Why Do the British Go So Big at Christmas? | Easy English Podcast", e.title);
        assertEquals(Episode.TT_SRT, e.transcriptType);
        assertTrue(e.hasSyncedTranscript());
        assertEquals("https://traffic.megaphone.fm/APO2317144579.mp3", e.audioUri());
        assertEquals(21 * 60_000L + 50_000L, e.durationMs);
        assertEquals(utc(2026, 11, 30, 4, 30), e.pubDateMillis);
        assertFalse(list.get(1).hasTranscript());
        assertEquals(Episode.TT_NONE, list.get(1).transcriptType);
        assertEquals(Episode.TT_SRT, list.get(2).transcriptType);
        // anchor.fm oynatma adresi (yönlendirici) de https
        assertTrue(list.get(2).audioUri().startsWith("https://anchor.fm/"));
    }

    @Test
    public void quiet_vttPreferred_htmlOnlyMeansNoTranscript_noLink() throws IOException {
        List<Episode> list = RssParser.parse(TranscriptParserTest.resource("quietenglish_feed.xml"), PodcastShow.ID_QUIET);
        assertEquals(3, list.size());
        assertEquals("Buzzsprout-20172040", list.get(0).id);
        assertEquals(Episode.TT_VTT, list.get(0).transcriptType);
        assertEquals("https://www.buzzsprout.com/2503220/20172040/transcript.vtt", list.get(0).transcriptUrl);
        assertNull(list.get(0).pageUrl); // feed'de <link> yok
        assertEquals(2_110_000L, list.get(0).durationMs);
        assertEquals(utc(2026, 11, 28, 5, 0), list.get(0).pubDateMillis);
        assertFalse(list.get(2).hasTranscript()); // yalnız text/html
    }

    @Test
    public void dtbe_vtt() throws IOException {
        List<Episode> list = RssParser.parse(TranscriptParserTest.resource("dtbe_feed.xml"), PodcastShow.ID_DTBE);
        assertEquals(3, list.size());
        for (Episode e : list) {
            assertEquals(Episode.TT_VTT, e.transcriptType);
            assertTrue(e.transcriptUrl.startsWith("https://downtobusinessenglish.com/vtt/"));
            assertTrue(e.audioUri().startsWith("https://traffic.libsyn.com/"));
            assertTrue(e.pageUrl.startsWith("https://downtobusinessenglish.com/"));
        }
        assertEquals("iFlation", list.get(0).title);
    }

    @Test
    public void genericRss_httpUpgraded_nonHttpsSkipped_srtTypeVariants() {
        String xml = "<rss><channel>"
                + "<item><title>Upgraded</title><guid>a</guid><link>http://example.com/a</link>"
                + "<enclosure type=\"audio/mpeg\" url=\"http://cdn.example.com/a.mp3?x=1&amp;y=2\"/>"
                + "<podcast:transcript url=\"http://example.com/a.srt\" type=\"application/srt\"/></item>"
                + "<item><title>Ftp</title><guid>b</guid><enclosure url=\"ftp://example.com/b.mp3\"/></item>"
                + "<item><title>No audio</title><guid>c</guid></item>"
                + "<item><title>Sub</title><enclosure url='https://example.com/d.mp3'/>"
                + "<podcast:transcript type='application/x-subrip' url='https://example.com/d.srt'/>"
                + "<podcast:transcript type=\"application/json\" url=\"https://example.com/d.json\"/></item>"
                + "</channel></rss>";
        List<Episode> list = RssParser.parse(xml, PodcastShow.ID_SEND);
        assertEquals(2, list.size());
        Episode a = list.get(0);
        assertEquals("https://cdn.example.com/a.mp3?x=1&y=2", a.audioUrl);
        assertNull(a.pageUrl); // <link> https değil
        assertEquals(Episode.TT_SRT, a.transcriptType);
        assertEquals("https://example.com/a.srt", a.transcriptUrl);
        Episode d = list.get(1);
        assertEquals("url:https://example.com/d.mp3", d.id); // guid yok
        assertEquals(Episode.TT_SRT, d.transcriptType);
        assertEquals("https://example.com/d.srt", d.transcriptUrl);
    }

    @Test
    public void truncatedFeed_onlyCompleteItems() throws IOException {
        String xml = TranscriptParserTest.resource("send_feed.xml");
        int third = xml.indexOf("<item", xml.indexOf("<item", xml.indexOf("<item") + 1) + 1);
        String cut = xml.substring(0, third + 200);
        assertEquals(2, RssParser.parse(cut, PodcastShow.ID_SEND).size());
    }

    // ------------------------------------------------------------------ Tur 4c: NPR

    @Test
    public void npr_shortWave_transcriptUrlFromLink() throws IOException {
        List<Episode> list = RssParser.parse(TranscriptParserTest.resource("shortwave_feed.xml"), PodcastShow.ID_SW);
        assertEquals(3, list.size());
        Episode e = list.get(0);
        assertEquals("332fa5a3-0229-4472-810c-f62e94602ee5", e.id);
        assertEquals(Episode.TT_NPR_PAGE, e.transcriptType);
        assertEquals("https://www.npr.org/transcripts/nx-s1-6050957", e.transcriptUrl);
        assertTrue(e.hasTranscript());
        assertFalse(e.hasSyncedTranscript());
        assertEquals("https://www.npr.org/2026/12/01/nx-s1-6050957/mushroom-supplement-health-hype-science", e.pageUrl);
        assertTrue(e.audioUri().startsWith("https://prfx.byspotify.com/"));
        assertFalse(e.audioUri().contains("&amp;"));
        assertTrue(e.audioUri().contains("&awEpisodeId="));
        assertEquals(605_000L, e.durationMs);
        // Eski sayısal kimlik
        assertEquals("https://www.npr.org/transcripts/1255224483", list.get(2).transcriptUrl);
    }

    @Test
    public void npr_planetMoney_sectionsLink() throws IOException {
        List<Episode> list = RssParser.parse(TranscriptParserTest.resource("planetmoney_feed.xml"), PodcastShow.ID_PM);
        assertEquals(3, list.size());
        assertEquals("https://www.npr.org/transcripts/nx-s1-6053171", list.get(0).transcriptUrl);
        assertEquals("https://www.npr.org/transcripts/1256812311", list.get(2).transcriptUrl);
        List<Episode> uf = RssParser.parse(TranscriptParserTest.resource("upfirst_feed.xml"), PodcastShow.ID_UF);
        assertEquals("https://www.npr.org/transcripts/nx-s1-6059973", uf.get(0).transcriptUrl);
    }

    @Test
    public void npr_linkPattern() {
        assertNull(RssParser.nprTranscriptUrl(null));
        assertNull(RssParser.nprTranscriptUrl("https://www.npr.org/podcasts/510351/short-wave"));
        assertNull(RssParser.nprTranscriptUrl("http://www.npr.org/2026/12/01/nx-s1-1/x"));
        assertEquals("https://www.npr.org/transcripts/nx-s1-6050957",
                RssParser.nprTranscriptUrl("https://www.npr.org/2026/12/01/nx-s1-6050957/slug"));
    }

    // ------------------------------------------------------------------ Episode

    @Test
    public void episode_audioUriAndTranscriptFlags() {
        Episode bbc = new Episode("g", "6me", "t", null, "p0abc123", 0L, 0L);
        assertEquals(BbcAudioUrl.fromVpid("p0abc123"), bbc.audioUri());
        assertFalse(bbc.hasTranscript());

        Episode direct = new Episode("g", "send", "t", "https://p", null, "https://a.mp3",
                "https://t.vtt", Episode.TT_VTT, 0L, 0L);
        assertEquals("https://a.mp3", direct.audioUri());
        assertTrue(direct.hasSyncedTranscript());

        // https olmayan adresler alınmaz; ikisi de yoksa ses adresi null (oynatma hata verir, çökmez)
        Episode none = new Episode("g", "send", "t", "http://p", null, "http://a.mp3",
                "http://t.vtt", Episode.TT_VTT, 0L, -5L);
        assertNull(none.pageUrl);
        assertNull(none.audioUri());
        assertFalse(none.hasTranscript());
        assertEquals(0L, none.durationMs);

        Episode badVpid = new Episode("g", "6me", "t", null, "BAD!", null, null, null, 0L, 0L);
        assertNull(badVpid.audioUri());
        assertEquals(Episode.TT_NONE, badVpid.transcriptType);

        Episode srt = new Episode("g", "easy", "t", null, null, "https://a", "https://t.srt", Episode.TT_SRT, 0L, 0L);
        assertTrue(srt.hasSyncedTranscript());
        Episode npr = new Episode("g", "sw", "t", null, null, "https://a", "https://t", Episode.TT_NPR_PAGE, 0L, 0L);
        assertTrue(npr.hasTranscript());
        assertFalse(npr.hasSyncedTranscript());
    }
}
