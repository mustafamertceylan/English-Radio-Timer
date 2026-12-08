package com.example.radio_timer;

import androidx.annotation.Nullable;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Podcast RSS'ini ayrıştırır (saf Java, string tabanlı; XmlPullParser JVM testinde stub olduğu için).
 * Yalnız tamamlanmış {@code <item>…</item>} blokları okunur (kesilmiş büyük feed'ler güvenle işlenir).
 * Kaynağa göre dallanır (docs/tur4c-kararlar.md §3.2):
 * <ul>
 *   <li><b>BBC</b>: ses vpid'den; sayfa = açıklamadaki Learning English bağlantısı (şemasız da olabilir),
 *       diziye özgü işaretçiyle:
 *     <ul>
 *       <li>6ME: bütün bölümler; işaretçi "6-minute-english".</li>
 *       <li>TEWS (karışık feed): sayfa bağlantısı "the-english-we-speak" içeriyorsa ya da başlık
 *           "The English We Speak" ile başlıyorsa alınır. Aksi halde başka bir Learning English dizisine
 *           ("/features/...") bağlantı veriyorsa ya da başlıkta ":" varsa elenir; kalanlar (2024 öncesi,
 *           bağlantısız eski TEWS bölümleri) alınır.</li>
 *       <li>For Work: bütün bölümler; işaretçi {@code /features/(office-english|business-jargon)/\d{6}}
 *           (TEWS eleme kuralı uygulanmaz; bölümlerin yarısına yakını metinsizdir).</li>
 *     </ul>
 *     vpid'i olmayan item'lar atlanır.</li>
 *   <li><b>RSS</b> (genel): ses = enclosure (http ⇒ https; https olmayan atlanır); metin =
 *       {@code <podcast:transcript>} adaylarından text/vtt &gt; application/x-subrip | application/srt.</li>
 *   <li><b>NPR</b>: ses = enclosure; metin = {@code <link>}'teki bölüm kimliğinden
 *       {@code https://www.npr.org/transcripts/{id}}.</li>
 * </ul>
 * Genel RSS ve NPR'de {@code pageUrl} = {@code <link>} (yalnız https).
 */
public final class RssParser {

    private static final Pattern ITEM = Pattern.compile("<item[\\s>](.*?)</item>", Pattern.DOTALL);
    private static final Pattern LE_LINK = Pattern.compile(
            "(?:https?://)?www\\.bbc\\.co\\.uk/learningenglish/[^\"'<>\\s]+");
    private static final Pattern ENCLOSURE_URL = Pattern.compile(
            "<enclosure\\b[^>]*\\burl=[\"']([^\"']+)[\"']", Pattern.DOTALL);
    private static final Pattern ANY_VPID_URL = Pattern.compile("(https?://[^\"<>\\s]*/vpid/[A-Za-z0-9]+\\.mp3)");
    private static final Pattern CDATA = Pattern.compile("<!\\[CDATA\\[(.*?)]]>", Pattern.DOTALL);
    private static final Pattern PODCAST_TRANSCRIPT = Pattern.compile("<podcast:transcript\\b([^>]*)>");
    private static final Pattern NPR_LINK = Pattern.compile(
            "^https://www\\.npr\\.org/(?:sections/[\\w-]+/)?\\d{4}/\\d{2}/\\d{2}/(nx-s1-\\d+|\\d{6,})/");

    static final String MARKER_6ME = "6-minute-english";
    static final String MARKER_TEWS = "the-english-we-speak";
    static final Pattern MARKER_WORK = Pattern.compile("/features/(?:office-english|business-jargon)/\\d{6}");
    static final String NPR_TRANSCRIPT_PREFIX = "https://www.npr.org/transcripts/";

    /** Etiket/öznitelik Pattern önbelleği (F17): her item'da yeniden derlenmez. Sınırlı küme (≈10 anahtar). */
    private static final Map<String, Pattern> PATTERNS = new ConcurrentHashMap<>();

    private static Pattern tagPattern(String tag) {
        Pattern p = PATTERNS.get("t:" + tag);
        if (p == null) {
            p = Pattern.compile("<" + Pattern.quote(tag) + "(\\s[^>]*)?>(.*?)</" + Pattern.quote(tag) + ">",
                    Pattern.DOTALL);
            PATTERNS.put("t:" + tag, p);
        }
        return p;
    }

    private static Pattern attrPattern(String name) {
        Pattern p = PATTERNS.get("a:" + name);
        if (p == null) {
            p = Pattern.compile("\\b" + Pattern.quote(name) + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");
            PATTERNS.put("a:" + name, p);
        }
        return p;
    }

    private RssParser() {}

    /** Feed ⇒ bölümler (feed sırası). Katalogda olmayan showId ⇒ boş liste. */
    public static List<Episode> parse(@Nullable String xml, String showId) {
        PodcastShow show = PodcastCatalog.find(showId);
        if (show == null) return new ArrayList<>();
        return parse(xml, show);
    }

    /** Feed ⇒ bölümler (feed sırası; yeniden eskiye). Kaynağa göre dallanır. */
    public static List<Episode> parse(@Nullable String xml, PodcastShow show) {
        List<Episode> out = new ArrayList<>();
        if (xml == null) return out;
        Matcher items = ITEM.matcher(xml);
        while (items.find()) {
            String item = items.group(1);
            Episode e;
            if (PodcastShow.SOURCE_BBC.equals(show.source)) {
                e = parseBbcItem(item, show.id);
            } else {
                e = parseEnclosureItem(item, show.id, PodcastShow.SOURCE_NPR.equals(show.source));
            }
            if (e != null) out.add(e);
        }
        return out;
    }

    // ------------------------------------------------------------------ BBC

    /** Bağlantı dizinin bölüm sayfası mı. */
    private static boolean matchesMarker(String showId, String link) {
        if (PodcastShow.ID_6ME.equals(showId)) return link.contains(MARKER_6ME);
        if (PodcastShow.ID_TEWS.equals(showId)) return link.contains(MARKER_TEWS);
        if (PodcastShow.ID_WORK.equals(showId)) return MARKER_WORK.matcher(link).find();
        return false;
    }

    @Nullable
    private static Episode parseBbcItem(String item, String showId) {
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
                if (matchesMarker(showId, link)) {
                    if (pageUrl == null) pageUrl = normalizePageUrl(link);
                } else if (link.contains("/features/")) {
                    otherSeriesLink = true;
                }
            }
        }

        if (PodcastShow.ID_TEWS.equals(showId) && pageUrl == null) {
            boolean titled = title.toLowerCase(Locale.US).startsWith("the english we speak");
            if (!titled && (otherSeriesLink || title.indexOf(':') >= 0)) return null;
        }

        String guid = text(item, "guid");
        String id = guid != null && !guid.isEmpty() ? guid : "vpid:" + vpid;
        long pub = parsePubDate(text(item, "pubDate"));
        long durationMs = parseDurationSeconds(text(item, "itunes:duration")) * 1000L;
        return new Episode(id, showId, title, pageUrl, vpid, pub, durationMs);
    }

    // ------------------------------------------------------------------ genel RSS / NPR

    @Nullable
    private static Episode parseEnclosureItem(String item, String showId, boolean npr) {
        Matcher enc = ENCLOSURE_URL.matcher(item);
        if (!enc.find()) return null;
        String audio = toHttps(TranscriptParser.decodeEntities(enc.group(1)).trim());
        if (!BbcAudioUrl.isSecure(audio)) return null;

        String title = text(item, "title");
        if (title == null || title.isEmpty()) return null;
        String link = text(item, "link");
        String pageUrl = BbcAudioUrl.isSecure(link) ? link : null;

        String tUrl = null;
        String tType = Episode.TT_NONE;
        if (npr) {
            String nprUrl = nprTranscriptUrl(pageUrl);
            if (nprUrl != null) {
                tUrl = nprUrl;
                tType = Episode.TT_NPR_PAGE;
            }
        } else {
            String[] best = bestTimedTranscript(item);
            if (best != null) {
                tUrl = best[0];
                tType = best[1];
            }
        }

        String guid = text(item, "guid");
        String id = guid != null && !guid.isEmpty() ? guid : "url:" + audio;
        long pub = parsePubDate(text(item, "pubDate"));
        long durationMs = parseDurationSeconds(text(item, "itunes:duration")) * 1000L;
        return new Episode(id, showId, title, pageUrl, null, audio, tUrl, tType, pub, durationMs);
    }

    /** {@code <podcast:transcript>} adayları arasından {url, TT_VTT | TT_SRT}; uygun yoksa null. */
    @Nullable
    static String[] bestTimedTranscript(String item) {
        String vtt = null;
        String srt = null;
        Matcher m = PODCAST_TRANSCRIPT.matcher(item);
        while (m.find()) {
            String attrs = m.group(1);
            String url = toHttps(TranscriptParser.decodeEntities(attr(attrs, "url")).trim());
            String type = attr(attrs, "type").trim().toLowerCase(Locale.US);
            if (!BbcAudioUrl.isSecure(url)) continue;
            if (vtt == null && "text/vtt".equals(type)) {
                vtt = url;
            } else if (srt == null && ("application/x-subrip".equals(type) || "application/srt".equals(type))) {
                srt = url;
            }
        }
        if (vtt != null) return new String[]{vtt, Episode.TT_VTT};
        if (srt != null) return new String[]{srt, Episode.TT_SRT};
        return null;
    }

    /** NPR bölüm bağlantısı ⇒ transkript sayfası; kalıba uymuyorsa null. */
    @Nullable
    static String nprTranscriptUrl(@Nullable String link) {
        if (link == null) return null;
        Matcher m = NPR_LINK.matcher(link);
        return m.find() ? NPR_TRANSCRIPT_PREFIX + m.group(1) : null;
    }

    /** Öznitelik değeri (çift ya da tek tırnak); yoksa "". */
    private static String attr(String attrs, String name) {
        Matcher m = attrPattern(name).matcher(attrs);
        if (!m.find()) return "";
        return m.group(1) != null ? m.group(1) : m.group(2);
    }

    /** "http://" ⇒ "https://"; diğerleri aynen. */
    static String toHttps(String url) {
        if (url.regionMatches(true, 0, "http://", 0, 7)) return "https://" + url.substring(7);
        return url;
    }

    /** http ⇒ https, şemasız ⇒ https, yoldaki "//" ⇒ "/", sondaki noktalama atılır. */
    static String normalizePageUrl(String link) {
        String u = link.replaceAll("[).,;:!?]+$", "");
        if (u.startsWith("http://")) u = "https://" + u.substring(7);
        if (u.startsWith("www.")) u = "https://" + u; // şemasız bağlantı (For Work)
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
        Matcher m = tagPattern(tag).matcher(item);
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

    /** RFC 822 ("Thu, 26 Nov 2026 09:31:00 +0000", "… GMT"); bozuksa 0. */
    static long parsePubDate(@Nullable String s) {
        if (s == null) return 0L;
        String[] patterns = {"EEE, dd MMM yyyy HH:mm:ss Z", "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm Z",
                "EEE, dd MMM yyyy HH:mm:ss zzz"};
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
