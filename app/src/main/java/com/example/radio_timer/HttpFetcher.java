package com.example.radio_timer;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

/**
 * Basit HTTPS metin indirici (feed, bölüm sayfası, VTT/SRT). Yalnız networkIO thread'inde çağrılır.
 * gzip kabul edilir; boyut sınırı her zaman <b>açılmış</b> veriye uygulanır (Tur 4c-b F13).
 */
public final class HttpFetcher {
    public static final int CONNECT_TIMEOUT_MS = 15_000;
    public static final int READ_TIMEOUT_MS = 20_000;
    public static final int MAX_FEED_BYTES = 4 * 1024 * 1024;
    /** Çok büyük feed'li diziler (SEND ~10 MB, Short Wave ~6 MB): ilk 1,5 MB yeterince bölüm içerir. */
    public static final int MAX_FEED_BYTES_LARGE = 1536 * 1024;
    public static final int MAX_HTML_BYTES = 2 * 1024 * 1024;
    /** "Geçmiş bölümleri getir": kesilen feed'in tamamı (SEND ~10 MB, Short Wave ~6 MB; açılmış veri). */
    public static final int MAX_ARCHIVE_BYTES = 24 * 1024 * 1024;
    private static final String USER_AGENT = "RadioTimer/1.0 (Android)";
    private static final int MAX_REDIRECTS = 5;

    /** Koşullu GET sonucu. {@code notModified} ise {@code body} null'dır. */
    public static final class Response {
        public final boolean notModified;
        @Nullable public final String body;
        @Nullable public final String etag;
        @Nullable public final String lastModified;
        /** Gövde boyut sınırında kesildi (feed modu): feed'de gösterilenden eski bölümler var. */
        public final boolean truncated;

        Response(boolean notModified, @Nullable String body, @Nullable String etag, @Nullable String lastModified) {
            this(notModified, body, etag, lastModified, false);
        }

        Response(boolean notModified, @Nullable String body, @Nullable String etag, @Nullable String lastModified,
                 boolean truncated) {
            this.notModified = notModified;
            this.body = body;
            this.etag = etag;
            this.lastModified = lastModified;
            this.truncated = truncated;
        }
    }

    private HttpFetcher() {}

    /** Dizinin feed boyut sınırı (F13b): send ve sw için 1,5 MB, diğerleri 4 MB. */
    public static int feedLimitFor(@Nullable String showId) {
        return PodcastShow.ID_SEND.equals(showId) || PodcastShow.ID_SW.equals(showId)
                ? MAX_FEED_BYTES_LARGE : MAX_FEED_BYTES;
    }

    /** Geçmiş bölümler indirmesinin yaklaşık boyutu (MB), kullanıcıya gösterilir. */
    public static int archiveSizeMbFor(@Nullable String showId) {
        if (PodcastShow.ID_SEND.equals(showId)) return 10;
        if (PodcastShow.ID_SW.equals(showId)) return 6;
        return 5;
    }

    /**
     * URL'yi metin olarak indirir. Yalnız https:// (yönlendirmeler dahil); boyut sınırı aşılırsa,
     * HTTP 2xx dışı ya da ağ hatasında IOException.
     */
    @WorkerThread
    public static String fetchText(String url, int maxBytes) throws IOException {
        Response r = fetch(url, maxBytes, false, null, null);
        return r.body != null ? r.body : "";
    }

    /**
     * Feed modu: boyut sınırında hata vermez, okumayı keser. Kesilen metnin sonundaki yarım {@code <item>}
     * RssParser tarafından alınmaz. Doğrulayıcı verilirse koşullu GET yapılır; 304 ⇒ {@code notModified}.
     */
    @WorkerThread
    public static Response fetchFeed(String url, int maxBytes, @Nullable String etag,
                                     @Nullable String lastModified) throws IOException {
        return fetch(url, maxBytes, true, etag, lastModified);
    }

    @WorkerThread
    private static Response fetch(String url, int maxBytes, boolean truncate, @Nullable String etag,
                                  @Nullable String lastModified) throws IOException {
        String current = url;
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            if (!BbcAudioUrl.isSecure(current)) throw new IOException("Yalnız https: " + current);
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            try {
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setInstanceFollowRedirects(false); // her adımda https kontrolü için elle izlenir
                conn.setRequestProperty("User-Agent", USER_AGENT);
                // Elle verildiği için HttpURLConnection şeffaf açmaz; aşağıda açıyoruz.
                conn.setRequestProperty("Accept-Encoding", "gzip");
                if (etag != null) conn.setRequestProperty("If-None-Match", etag);
                if (lastModified != null) conn.setRequestProperty("If-Modified-Since", lastModified);
                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    return new Response(true, null, etag, lastModified);
                }
                if (code >= 300 && code < 400) {
                    String location = conn.getHeaderField("Location");
                    if (location == null) throw new IOException("Yönlendirme adresi yok");
                    current = new URL(new URL(current), location).toString();
                    continue;
                }
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                boolean gzip = isGzip(conn.getContentEncoding());
                long declared = conn.getContentLengthLong();
                // Sıkıştırılmış uzunluk açılmış boyutu söylemez; yalnız düz yanıtta erken red.
                if (!gzip && declared > maxBytes && !truncate) throw new IOException("Çok büyük: " + declared);
                Charset charset = charsetOf(conn.getContentType());
                try (InputStream raw = conn.getInputStream();
                     InputStream in = gzip ? new GZIPInputStream(raw) : raw) {
                    byte[] bytes = readLimited(in, maxBytes, truncate);
                    String body = new String(bytes, charset);
                    return new Response(false, body, conn.getHeaderField("ETag"),
                            conn.getHeaderField("Last-Modified"), truncate && bytes.length >= maxBytes);
                }
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("Çok fazla yönlendirme");
    }

    static boolean isGzip(@Nullable String contentEncoding) {
        return contentEncoding != null && contentEncoding.trim().toLowerCase(Locale.US).contains("gzip");
    }

    /** En çok {@code maxBytes} bayt okur (açılmış akışa uygulanır). Aşımda: truncate ise keser, değilse hata. */
    static byte[] readLimited(InputStream in, int maxBytes, boolean truncate) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
        byte[] buf = new byte[16 * 1024];
        int total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            if (total + n > maxBytes) {
                if (!truncate) throw new IOException("Boyut sınırı aşıldı");
                out.write(buf, 0, maxBytes - total); // kalan bağlantı disconnect ile kapanır
                break;
            }
            total += n;
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static Charset charsetOf(String contentType) {
        if (contentType != null) {
            for (String part : contentType.split(";")) {
                String p = part.trim().toLowerCase(Locale.US);
                if (p.startsWith("charset=")) {
                    try {
                        return Charset.forName(p.substring(8).replace("\"", "").trim());
                    } catch (RuntimeException ignored) {
                        // UTF-8'e düş
                    }
                }
            }
        }
        return StandardCharsets.UTF_8;
    }
}
