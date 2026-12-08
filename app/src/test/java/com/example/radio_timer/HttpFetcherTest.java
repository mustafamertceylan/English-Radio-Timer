package com.example.radio_timer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** HttpFetcher'ın saf yardımcıları (F13): sınır açılmış veriye uygulanır, diziye özel feed sınırı. */
public class HttpFetcherTest {

    private static byte[] bytes(int n) {
        byte[] b = new byte[n];
        Arrays.fill(b, (byte) 'a');
        return b;
    }

    @Test
    public void readLimited_underLimit_returnsAll() throws IOException {
        byte[] in = bytes(40_000);
        assertArrayEquals(in, HttpFetcher.readLimited(new ByteArrayInputStream(in), 40_000, false));
    }

    @Test
    public void readLimited_overLimit_throwsOrTruncates() throws IOException {
        byte[] in = bytes(50_000);
        try {
            HttpFetcher.readLimited(new ByteArrayInputStream(in), 40_000, false);
            fail("sınır aşımı hata vermeli");
        } catch (IOException expected) {
            // beklenen
        }
        assertEquals(40_000, HttpFetcher.readLimited(new ByteArrayInputStream(in), 40_000, true).length);
    }

    @Test
    public void gzip_limitAppliesToDecompressedSize() throws IOException {
        byte[] plain = bytes(300_000); // çok iyi sıkışır: sıkıştırılmış hali sınırın çok altında
        ByteArrayOutputStream zipped = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(zipped)) {
            gz.write(plain);
        }
        assertTrue(zipped.size() < 100_000);
        byte[] out = HttpFetcher.readLimited(
                new GZIPInputStream(new ByteArrayInputStream(zipped.toByteArray())), 100_000, true);
        assertEquals(100_000, out.length);
        try {
            HttpFetcher.readLimited(new GZIPInputStream(new ByteArrayInputStream(zipped.toByteArray())),
                    100_000, false);
            fail("açılmış veri sınırı aşıyor");
        } catch (IOException expected) {
            // beklenen
        }
        String round = new String(HttpFetcher.readLimited(
                new GZIPInputStream(new ByteArrayInputStream(zipped.toByteArray())), 400_000, false),
                StandardCharsets.UTF_8);
        assertEquals(300_000, round.length());
    }

    @Test
    public void isGzip_headerVariants() {
        assertTrue(HttpFetcher.isGzip("gzip"));
        assertTrue(HttpFetcher.isGzip(" GZIP "));
        assertTrue(HttpFetcher.isGzip("x-gzip"));
        assertFalse(HttpFetcher.isGzip(null));
        assertFalse(HttpFetcher.isGzip("identity"));
        assertFalse(HttpFetcher.isGzip("br"));
    }

    @Test
    public void feedLimitFor_largeFeeds() {
        assertEquals(1536 * 1024, HttpFetcher.feedLimitFor(PodcastShow.ID_SEND));
        assertEquals(1536 * 1024, HttpFetcher.feedLimitFor(PodcastShow.ID_SW));
        assertEquals(HttpFetcher.MAX_FEED_BYTES, HttpFetcher.feedLimitFor(PodcastShow.ID_PM));
        assertEquals(HttpFetcher.MAX_FEED_BYTES, HttpFetcher.feedLimitFor(PodcastShow.ID_6ME));
        assertEquals(HttpFetcher.MAX_FEED_BYTES, HttpFetcher.feedLimitFor(null));
    }
}
