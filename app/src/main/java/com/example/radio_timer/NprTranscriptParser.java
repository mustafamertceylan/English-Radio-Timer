package com.example.radio_timer;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * npr.org/transcripts/{id} sayfasından transkript ayrıştırır (saf Java, bağımlılıksız; docs/tur4c-kararlar.md
 * §7.3). Zaman damgası yoktur.
 * <ul>
 *   <li>Başlangıç {@code <div class="transcript storytext"}; bitiş ilk {@code <p class="disclaimer"}
 *       (yedek: ilk {@code </div>}). Başlangıç işaretçisi yoksa metin henüz yayımlanmamıştır
 *       ({@link #isNotReady}).</li>
 *   <li>{@code <b class="icn-story-transcript-wrap">} atılır; bölme {@code <p>}/{@code </p>} üzerinden.</li>
 *   <li>"AD SOYAD, HOST: metin" ⇒ konuşmacı (Title Case). Konuşmacısı olup metni boş paragraf, sonrakine
 *       konuşmacı olarak geçer.</li>
 *   <li>{@code [MUSIC]} / {@code (SOUNDBITE OF …)} satırları başlıktır; sondaki "Stay tuned for the following
 *       announcements" paragrafı atılır.</li>
 * </ul>
 */
public final class NprTranscriptParser {

    private static final Pattern START = Pattern.compile(
            "<div\\s+class=\"transcript storytext\"[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern END_DISCLAIMER = Pattern.compile(
            "<p\\s+class=\"disclaimer\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern END_DIV = Pattern.compile("</div\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ICON_WRAP = Pattern.compile(
            "<b\\s+class=\"icn-story-transcript-wrap\"[^>]*>.*?</b\\s*>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern P_SPLIT = Pattern.compile("(?i)</?p(?:\\s[^>]*)?>");
    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern SPEAKER = Pattern.compile(
            "^([A-Z0-9][A-Z0-9 .'#\\-]{1,40}(?:, [A-Z ]+)?):\\s*(.*)$", Pattern.DOTALL);
    private static final Pattern BRACKET_HEADING = Pattern.compile("^\\[[^\\]]*]$");
    /** Tamamı büyük harf parantez satırı: "(SOUNDBITE OF MUSIC)", "(LAUGHTER)". */
    private static final Pattern PAREN_HEADING = Pattern.compile("^\\([^a-z()]*\\)$");
    private static final String TRAILER = "stay tuned for the following announcements";
    private static final String NO_TRANSCRIPT = "no-transcript";
    /** "SPEAKER", "SPEAKER 1", "UNIDENTIFIED PERSON #1", "UNIDENTIFIED REPORTER" ⇒ gösterilmez (F16). */
    private static final Pattern GENERIC_SPEAKER = Pattern.compile("^(?:SPEAKER(?: #?\\d+)?|UNIDENTIFIED\\b.*)$");

    private NprTranscriptParser() {}

    /**
     * Metin henüz yayımlanmadı mı (aynı gün): başlangıç işaretçisi yok VE sayfa "no-transcript" sınıfını
     * taşıyor (F5). İşaretçi de "no-transcript" de yoksa sayfa biçimi değişmiştir ⇒ false (çağıran PARSE der).
     */
    public static boolean isNotReady(@Nullable String html) {
        return html != null && !START.matcher(html).find() && html.contains(NO_TRANSCRIPT);
    }

    /** Ayrıştırır; işaretçi yoksa ya da paragraf çıkmazsa null. */
    @Nullable
    public static Transcript parse(@Nullable String html, String sourceUrl) {
        if (html == null) return null;
        Matcher start = START.matcher(html);
        if (!start.find()) return null;
        int from = start.end();
        int to;
        Matcher disc = END_DISCLAIMER.matcher(html);
        if (disc.find(from)) {
            to = disc.start();
        } else {
            Matcher div = END_DIV.matcher(html);
            to = div.find(from) ? div.start() : html.length();
        }
        String segment = ICON_WRAP.matcher(html.substring(from, to)).replaceAll(" ");

        List<Transcript.Paragraph> out = new ArrayList<>();
        String pendingSpeaker = null;
        for (String piece : P_SPLIT.split(segment)) {
            String text = clean(piece);
            if (text.isEmpty()) continue;
            if (BRACKET_HEADING.matcher(text).matches() || PAREN_HEADING.matcher(text).matches()) {
                out.add(new Transcript.Paragraph(null, text, true));
                continue;
            }
            String speaker = null;
            Matcher m = SPEAKER.matcher(text);
            if (m.matches()) {
                String raw = m.group(1).trim();
                // Jenerik ad gösterilmez ama paragraf yine ayrı kalır (her <p> zaten ayrı paragraftır).
                speaker = GENERIC_SPEAKER.matcher(raw).matches() ? null : titleCase(raw);
                text = m.group(2).trim();
                if (text.isEmpty()) {
                    // "STEVE INSKEEP, HOST: <p><p> Leila." biçimi
                    pendingSpeaker = speaker;
                    continue;
                }
            } else if (pendingSpeaker != null) {
                speaker = pendingSpeaker;
            }
            pendingSpeaker = null;
            out.add(new Transcript.Paragraph(speaker, text, false));
        }
        if (!out.isEmpty()) {
            Transcript.Paragraph last = out.get(out.size() - 1);
            if (last.text.toLowerCase(Locale.US).startsWith(TRAILER)) out.remove(out.size() - 1);
        }
        if (out.isEmpty()) return null;
        return new Transcript(out, sourceUrl);
    }

    private static String clean(String s) {
        String t = TAG.matcher(s).replaceAll(" ");
        return TranscriptParser.decodeEntities(t).replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
    }

    /** "STEVE INSKEEP, HOST" ⇒ "Steve Inskeep, Host"; "O'BRIEN-SMITH" ⇒ "O'Brien-Smith". */
    static String titleCase(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        boolean upper = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c)) {
                sb.append(upper ? Character.toUpperCase(c) : Character.toLowerCase(c));
                upper = false;
            } else {
                sb.append(c);
                upper = c == ' ' || c == '-' || c == '\'' || c == '.' || c == ',';
            }
        }
        return sb.toString();
    }
}
