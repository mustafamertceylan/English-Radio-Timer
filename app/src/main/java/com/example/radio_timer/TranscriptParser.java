package com.example.radio_timer;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BBC Learning English bölüm sayfasından transkript ayrıştırır (saf Java, bağımlılıksız).
 * <ul>
 *   <li>Başlangıç: büyük/küçük harfe duyarsız "TRANSCRIPT" başlıklı {@code <strong>}.</li>
 *   <li>Bitiş: ilk {@code </div>}; ondan önce gelen {@code <h3>} ya da yalnız "Next" yazan paragraf
 *       (sayfa sonu bağlantıları) de bitiş sayılır.</li>
 *   <li>{@code <p>} sınırları paragraf; paragraf başında ya da boş satırdan sonra tek başına duran
 *       {@code <strong>Ad</strong>} satırı konuşmacıdır (6ME 2026'da bir {@code <p>} içinde birden çok
 *       konuşmacı {@code <br />&nbsp;<br />} ile ayrılır; TEWS'te {@code <strong>Ad<br /></strong>}).</li>
 *   <li>Tamamı büyük harf kısa satırlar ("VOCABULARY") başlıktır.</li>
 * </ul>
 * Başarısızsa null döner (UI "Web sayfasında aç" gösterir).
 */
public final class TranscriptParser {

    private static final Pattern START = Pattern.compile(
            "<strong[^>]*>\\s*transcript\\s*</strong>", Pattern.CASE_INSENSITIVE);
    private static final Pattern END_DIV = Pattern.compile("</div\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern END_EXTRA = Pattern.compile(
            "<h3[\\s>]|<p[^>]*>\\s*<strong[^>]*>\\s*Next\\s*</strong>\\s*</p>", Pattern.CASE_INSENSITIVE);

    private static final char S_OPEN = '\u0001';
    private static final char S_CLOSE = '\u0002';
    private static final char PARA = '\u0003';

    private static final Pattern SPEAKER_LINE = Pattern.compile(
            "^\\s*" + S_OPEN + "([^" + S_OPEN + S_CLOSE + "]{1,40})" + S_CLOSE + "\\s*:?\\s*$");
    private static final int MAX_SPEAKER_LEN = 40;

    private TranscriptParser() {}

    /** Ayrıştırır; transkript bulunamaz ya da boşsa null. */
    @Nullable
    public static Transcript parse(@Nullable String html, String sourceUrl) {
        if (html == null) return null;
        Matcher start = START.matcher(html);
        if (!start.find()) return null;
        int from = start.end();
        Matcher endDiv = END_DIV.matcher(html);
        if (!endDiv.find(from)) return null;
        int to = endDiv.start();
        Matcher extra = END_EXTRA.matcher(html);
        extra.region(from, to);
        if (extra.find()) to = extra.start();

        List<Transcript.Paragraph> paragraphs = toParagraphs(html.substring(from, to));
        if (paragraphs.isEmpty()) return null;
        return new Transcript(paragraphs, sourceUrl);
    }

    private static List<Transcript.Paragraph> toParagraphs(String segment) {
        String s = segment.replaceAll("[\\r\\n\\t]+", " ");
        s = s.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1\\s*>", " ");
        s = s.replaceAll("(?i)<br\\s*/?>", "\n");
        s = s.replaceAll("(?i)</?(p|h[1-6]|li|ul|ol|blockquote|div)(\\s[^>]*)?>", String.valueOf(PARA));
        s = s.replaceAll("(?i)<strong(\\s[^>]*)?>|<b(\\s[^>]*)?>", String.valueOf(S_OPEN));
        s = s.replaceAll("(?i)</strong\\s*>|</b\\s*>", String.valueOf(S_CLOSE));
        s = s.replaceAll("<[^>]*>", "");
        s = decodeEntities(s).replace(' ', ' ');
        // TEWS: "<strong>Ad<br /></strong>Metin" ⇒ "\u0001Ad\u0002\nMetin"
        s = s.replaceAll(S_OPEN + "([^" + S_OPEN + S_CLOSE + "\n]*)\n\\s*" + S_CLOSE,
                S_OPEN + "$1" + S_CLOSE + "\n");

        List<Transcript.Paragraph> out = new ArrayList<>();
        String pendingSpeaker = null;
        for (String block : s.split(String.valueOf(PARA))) {
            String[] lines = block.split("\n", -1);
            String speaker = pendingSpeaker;
            pendingSpeaker = null;
            StringBuilder text = new StringBuilder();
            boolean atStart = true; // paragraf başı ya da boş satırdan sonra
            for (String rawLine : lines) {
                String plain = clean(rawLine);
                if (plain.isEmpty()) {
                    atStart = true;
                    continue;
                }
                Matcher m = SPEAKER_LINE.matcher(rawLine);
                String name = m.matches() ? clean(m.group(1)).replaceAll("\\s*:$", "") : "";
                if (atStart && isSectionLabel(name)) {
                    // "<strong>Examples</strong>" bir konuşmacı değil, bölüm etiketidir.
                    flush(out, speaker, text);
                    text.setLength(0);
                    out.add(new Transcript.Paragraph(null, name, true));
                    speaker = null;
                    atStart = false;
                    continue;
                }
                if (atStart && looksLikeName(name)) {
                    flush(out, speaker, text);
                    speaker = name;
                    text.setLength(0);
                    atStart = false;
                    continue;
                }
                if (text.length() > 0) text.append('\n');
                text.append(plain);
                atStart = false;
            }
            if (text.length() == 0 && speaker != null) {
                // "<p><strong>Ad</strong></p><p>Metin</p>" biçimi: konuşmacı bir sonraki paragrafa geçer.
                pendingSpeaker = speaker;
                continue;
            }
            flush(out, speaker, text);
        }
        return out;
    }

    private static void flush(List<Transcript.Paragraph> out, @Nullable String speaker, StringBuilder text) {
        if (text.length() == 0) return;
        String t = text.toString();
        boolean heading = speaker == null && isHeading(t);
        out.add(new Transcript.Paragraph(speaker, t, heading));
    }

    /** Sentinel'leri atar, boşlukları sadeleştirir. */
    private static String clean(String line) {
        String t = line.replace(String.valueOf(S_OPEN), "").replace(String.valueOf(S_CLOSE), "");
        return t.replaceAll("[ \\t\\x0B\\f]+", " ").trim();
    }

    private static final java.util.Set<String> SECTION_LABELS = new java.util.HashSet<>(java.util.Arrays.asList(
            "example", "examples", "vocabulary", "quiz", "question", "answer", "introduction", "summary",
            "transcript", "next"));

    private static boolean isSectionLabel(String name) {
        return SECTION_LABELS.contains(name.toLowerCase(Locale.US));
    }

    private static boolean looksLikeName(String name) {
        if (name.isEmpty() || name.length() > MAX_SPEAKER_LEN) return false;
        if (!Character.isLetter(name.charAt(0)) || !Character.isUpperCase(name.charAt(0))) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '.' || c == '?' || c == '!' || c == ',' || c == ';' || c == '"' || c == ':') {
                return false;
            }
        }
        return name.split(" ").length <= 4;
    }

    /** Tamamı büyük harf, en az 3 harfli, kısa tek satır. */
    static boolean isHeading(String text) {
        if (text.length() > 40 || text.indexOf('\n') >= 0) return false;
        int letters = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetter(c)) {
                if (Character.isLowerCase(c)) return false;
                letters++;
            }
        }
        return letters >= 3;
    }

    // ------------------------------------------------------------------ HTML varlıkları

    private static final Map<String, String> NAMED = new HashMap<>();

    static {
        String[][] pairs = {
                {"amp", "&"}, {"lt", "<"}, {"gt", ">"}, {"quot", "\""}, {"apos", "'"},
                {"nbsp", " "}, {"rsquo", "’"}, {"lsquo", "‘"}, {"rdquo", "”"},
                {"ldquo", "“"}, {"ndash", "–"}, {"mdash", "—"}, {"hellip", "…"},
                {"pound", "£"}, {"euro", "€"}, {"copy", "©"}, {"reg", "®"},
                {"trade", "™"}, {"deg", "°"}, {"times", "×"}, {"middot", "·"},
                {"bull", "•"}, {"laquo", "«"}, {"raquo", "»"}, {"shy", ""},
                {"eacute", "é"}, {"egrave", "è"}, {"ecirc", "ê"}, {"euml", "ë"},
                {"aacute", "á"}, {"agrave", "à"}, {"acirc", "â"}, {"auml", "ä"},
                {"iacute", "í"}, {"iuml", "ï"}, {"oacute", "ó"}, {"ouml", "ö"},
                {"ocirc", "ô"}, {"uacute", "ú"}, {"uuml", "ü"}, {"ccedil", "ç"},
                {"ntilde", "ñ"}, {"szlig", "ß"}, {"Eacute", "É"}, {"Ouml", "Ö"},
                {"Uuml", "Ü"}, {"Ccedil", "Ç"}, {"frac12", "½"}, {"frac14", "¼"},
                {"frac34", "¾"}, {"prime", "′"}, {"Prime", "″"}, {"thinsp", " "},
                {"ensp", " "}, {"emsp", " "}, {"zwj", ""}, {"zwnj", ""}, {"lrm", ""}, {"rlm", ""},
        };
        for (String[] p : pairs) NAMED.put(p[0], p[1]);
    }

    private static final Pattern ENTITY = Pattern.compile("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[A-Za-z][A-Za-z0-9]{1,31});");

    /** Adlandırılmış (yaygın küme) ve sayısal varlıkları çözer; bilinmeyenler olduğu gibi kalır. */
    public static String decodeEntities(@Nullable String s) {
        if (s == null || s.indexOf('&') < 0) return s == null ? "" : s;
        Matcher m = ENTITY.matcher(s);
        StringBuilder sb = new StringBuilder(s.length());
        int last = 0;
        while (m.find()) {
            sb.append(s, last, m.start());
            String body = m.group(1);
            String rep = null;
            if (body.charAt(0) == '#') {
                try {
                    int cp = (body.charAt(1) == 'x' || body.charAt(1) == 'X')
                            ? Integer.parseInt(body.substring(2), 16)
                            : Integer.parseInt(body.substring(1));
                    if (cp > 0 && cp <= 0x10FFFF && (cp < 0xD800 || cp > 0xDFFF)) {
                        rep = new String(Character.toChars(cp));
                    }
                } catch (NumberFormatException ignored) {
                    // olduğu gibi bırak
                }
            } else {
                rep = NAMED.get(body);
                if (rep == null) rep = NAMED.get(body.toLowerCase(Locale.US));
            }
            sb.append(rep != null ? rep : m.group());
            last = m.end();
        }
        sb.append(s, last, s.length());
        return sb.toString();
    }
}
