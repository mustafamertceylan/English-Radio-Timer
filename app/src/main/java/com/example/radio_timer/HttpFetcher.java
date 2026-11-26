package com.example.radio_timer;

import androidx.annotation.WorkerThread;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Basit HTTPS metin indirici (feed, bölüm sayfası). Yalnız networkIO thread'inde çağrılır. */
public final class HttpFetcher {
    public static final int CONNECT_TIMEOUT_MS = 15_000;
    public static final int READ_TIMEOUT_MS = 20_000;
    public static final int MAX_FEED_BYTES = 4 * 1024 * 1024;
    public static final int MAX_HTML_BYTES = 2 * 1024 * 1024;
    private static final String USER_AGENT = "RadioTimer/1.0 (Android)";
    private static final int MAX_REDIRECTS = 5;

    private HttpFetcher() {}

    /**
     * URL'yi metin olarak indirir. Yalnız https:// (yönlendirmeler dahil); boyut sınırı aşılırsa,
     * HTTP 2xx dışı ya da ağ hatasında IOException.
     */
    @WorkerThread
    public static String fetchText(String url, int maxBytes) throws IOException {
        String current = url;
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            if (!BbcAudioUrl.isSecure(current)) throw new IOException("Yalnız https: " + current);
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            try {
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setInstanceFollowRedirects(false); // her adımda https kontrolü için elle izlenir
                conn.setRequestProperty("User-Agent", USER_AGENT);
                conn.setRequestProperty("Accept-Encoding", "identity");
                int code = conn.getResponseCode();
                if (code >= 300 && code < 400) {
                    String location = conn.getHeaderField("Location");
                    if (location == null) throw new IOException("Yönlendirme adresi yok");
                    current = new URL(new URL(current), location).toString();
                    continue;
                }
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                long declared = conn.getContentLengthLong();
                if (declared > maxBytes) throw new IOException("Çok büyük: " + declared);
                Charset charset = charsetOf(conn.getContentType());
                try (InputStream in = conn.getInputStream()) {
                    return new String(readLimited(in, maxBytes), charset);
                }
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("Çok fazla yönlendirme");
    }

    private static byte[] readLimited(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
        byte[] buf = new byte[16 * 1024];
        int total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > maxBytes) throw new IOException("Boyut sınırı aşıldı");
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
