package com.example.radio_timer;

import androidx.annotation.Nullable;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BBC podcast RSS'ini ayrıştırır (saf Java, string tabanlı; XmlPullParser JVM testinde stub olduğu için).
 * Feed BBC'nin ürettiği düzenli bir XML'dir; yalnız gereken alanlar okunur.
 * <p>Dizi filtresi:
 * <ul>
 *   <li>6ME: bütün bölümler; sayfa = açıklamadaki "6-minute-english" içeren Learning English bağlantısı.</li>
 *   <li>TEWS (karışık feed): sayfa bağlantısı "the-english-we-speak" içeriyorsa ya da başlık
 *       "The English We Speak" ile başlıyorsa alınır. Aksi halde başka bir Learning English dizisine
 *       ("/features/...") bağlantı veriyorsa ya da başlıkta ":" varsa ("Beating Speaking Anxiety: 1...",
 *       "My Song, My Home: ...", "IMPORTANT: ...") elenir; kalanlar (2024 öncesi, bağlantısız eski TEWS
 *       bölümleri) alınır.</li>
 * </ul>
 * vpid'i olmayan item'lar atlanır.
 */
public final class RssParser {

    private static final Pattern ITEM = Pattern.compile("<item[\\s>](.*?)</item>", Pattern.DOTALL);
    private static final Pattern LE_LINK = Pattern.compile(
            "https?://www\\.bbc\\.co\\.uk/learningenglish/[^\"'<>\\s]+");
    private static final Pattern ENCLOSURE_URL = Pattern.compile(
            "<enclosure\\b[^>]*\\burl=\"([^\"]+)\"", Pattern.DOTALL);
    private static final Pattern ANY_VPID_URL = Pattern.compile("(https?://[^\"<>\\s]*/vpid/[A-Za-z0-9]+\\.mp3)");
    private static final Pattern CDATA = Pattern.compile("<!\\[CDATA\\[(.*?)]]>", Pattern.DOTALL);

    static final String MARKER_6ME = "6-minute-english";
    static final String MARKER_TEWS = "the-english-we-speak";

    private RssParser() {}

    /** Feed ⇒ bölümler (feed sırası; BBC'de yeniden eskiye). Bilinmeyen showId ⇒ boş liste. */
    public static List<Episode> parse(@Nullable String xml, String showId) {
        List<Episode> out = new ArrayList<>();
        if (xml == null) return out;
        String marker;
        if (PodcastShow.ID_6ME.equals(showId)) {
            marker = MARKER_6ME;
        } else if (PodcastShow.ID_TEWS.equals(showId)) {
            marker = MARKER_TEWS;
        } else {
            return out;
        }
        Matcher items = ITEM.matcher(xml);
        while (items.find()) {
            Episode e = parseItem(items.group(1), showId, marker);
            if (e != null) out.add(e);
        }
        return out;
    }

    @Nullable
    private static Episode parseItem(String item, String showId, String marker) {
        String vpid = null;
        Matcher enc = ENCLOSURE_URL.matcher(item);
        if (enc.find()) vpid = BbcAudioUrl.extractVpid(enc.group(1));
        if (vpid == null) {
            Matcher any = ANY_VPID_URL.matcher(item);
            if (any.find()) vpid = BbcAudioUrl.extractVpid(any.group(1));
        }
        if (vpid == null) return null;

        String title = text(item, "title");
        if (title == null || title.isEmpty()) return null;
        String description = rawText(item, "description");
        String pageUrl = null;
        boolean otherSeriesLink = false;
        if (description != null) {
            Matcher m = LE_LINK.matcher(TranscriptParser.decodeEntities(description));
            while (m.find()) {
                String link = m.group();
                if (link.contains(marker)) {
                    if (pageUrl == null) pageUrl = normalizePageUrl(link);
                } else if (link.contains("/features/")) {
                    otherSeriesLink = true;
                }
            }
        }

        if (MARKER_TEWS.equals(marker) && pageUrl == null) {
            boolean titled = title.toLowerCase(Locale.US).startsWith("the english we speak");
            if (!titled && (otherSeriesLink || title.indexOf(':') >= 0)) return null;
        }

        String guid = text(item, "guid");
        String id = guid != null && !guid.isEmpty() ? guid : "vpid:" + vpid;
        long pub = parsePubDate(text(item, "pubDate"));
        long durationMs = parseDurationSeconds(text(item, "itunes:duration")) * 1000L;
        return new Episode(id, showId, title, pageUrl, vpid, pub, durationMs);
    }

    /** http ⇒ https, yoldaki "//" ⇒ "/", sondaki noktalama atılır. */
    static String normalizePageUrl(String link) {
        String u = link.replaceAll("[).,;:!?]+$", "");
        if (u.startsWith("http://")) u = "https://" + u.substring(7);
        int pathStart = u.indexOf('/', "https://".length());
        if (pathStart > 0) {
            u = u.substring(0, pathStart) + u.substring(pathStart).replaceAll("/{2,}", "/");
        }
        return u;
    }

    /** Etiket içeriği (CDATA açılmış, varlıklar çözülmüş, kırpılmış); yoksa null. */
    @Nullable
    static String text(String item, String tag) {
        String raw = rawText(item, tag);
        if (raw == null) return null;
        return TranscriptParser.decodeEntities(raw).replaceAll("\\s+", " ").trim();
    }

    /** Etiket içeriği, CDATA açılmış ama varlıklar çözülmemiş. */
    @Nullable
    static String rawText(String item, String tag) {
        Matcher m = Pattern.compile("<" + Pattern.quote(tag) + "(\\s[^>]*)?>(.*?)</" + Pattern.quote(tag) + ">",
                Pattern.DOTALL).matcher(item);
        if (!m.find()) return null;
        String body = m.group(2);
        Matcher c = CDATA.matcher(body);
        if (c.find()) {
            StringBuilder sb = new StringBuilder();
            int last = 0;
            c.reset();
            while (c.find()) {
                sb.append(body, last, c.start()).append(c.group(1));
                last = c.end();
            }
            sb.append(body.substring(last));
            return sb.toString();
        }
        return body;
    }

    /** "402" | "6:42" | "1:02:03" ⇒ saniye; bozuksa 0. */
    static long parseDurationSeconds(@Nullable String s) {
        if (s == null) return 0L;
        String t = s.trim();
        if (t.isEmpty()) return 0L;
        try {
            if (t.indexOf(':') < 0) return Math.max(0L, Long.parseLong(t));
            long total = 0;
            for (String part : t.split(":")) total = total * 60 + Long.parseLong(part.trim());
            return Math.max(0L, total);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** RFC 822 ("Thu, 26 Nov 2026 09:31:00 +0000"); bozuksa 0. */
    static long parsePubDate(@Nullable String s) {
        if (s == null) return 0L;
        String[] patterns = {"EEE, dd MMM yyyy HH:mm:ss Z", "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm Z"};
        for (String p : patterns) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
                f.setLenient(false);
                Date d = f.parse(s.trim());
                if (d != null) return d.getTime();
            } catch (ParseException ignored) {
                // sıradaki kalıp
            }
        }
        return 0L;
    }
}
