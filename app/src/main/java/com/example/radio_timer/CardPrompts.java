package com.example.radio_timer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/**
 * Tur 6: YZ istemleri ve yanıt şemaları (sağlayıcıdan bağımsız). Şemalar Gemini'nin OpenAPI alt kümesiyle
 * yazılır (OBJECT/ARRAY/STRING/INTEGER); başka sağlayıcı aynı yapıyı kendi biçimine çevirir.
 * Kartın bölümleri ve JSON anahtarları {@link CardJson} ile ortaktır.
 */
public final class CardPrompts {

    /** Bir bölümden çıkarılacak en çok kelime. */
    public static final int EPISODE_MAX_ITEMS = 8;
    /** Bir istekte toplanacak en çok elle eklenen kelime. */
    public static final int MANUAL_BATCH = 10;
    /** "Zaten bildiği/kartı olan" listesine konacak en çok kelime. */
    public static final int KNOWN_LIST_LIMIT = 300;
    /** Metnin istemdeki en çok karakteri (çok uzun bölümler kısaltılır). */
    static final int MAX_TRANSCRIPT_CHARS = 60_000;

    private CardPrompts() {}

    /** Kullanıcının seviyesi ve kalıcı stil notları ile ortak sistem yönergesi. */
    @NonNull
    public static String system(@Nullable String level, @Nullable List<String> preferences) {
        StringBuilder b = new StringBuilder();
        b.append("You write vocabulary flashcards for a native Turkish speaker who learns English by listening ")
                .append("to podcasts. Learner level: ").append(levelText(level)).append(".\n")
                .append("Every Turkish text must be natural, everyday Turkish (not a word-for-word translation).\n")
                .append("Field rules:\n")
                .append("- lemma: dictionary form in lower case; phrasal verbs and idioms in base form ")
                .append("(e.g. \"lose the thread\", \"tune out\").\n")
                .append("- display: the same expression as it should be shown on the card.\n")
                .append("- pos: Turkish part of speech, one of: isim, fiil, sıfat, zarf, deyim, phrasal verb, kalıp.\n")
                .append("- ipa: IPA between slashes; empty string for multi-word idioms if unsure.\n")
                .append("- meaning_in_context: short Turkish meaning exactly as used in the given podcast sentence ")
                .append("(at most 6 words).\n")
                .append("- sentence_tr: natural Turkish translation of the given podcast sentence.\n")
                .append("- other_meanings: 0-3 other common meanings, each starting with a Turkish part-of-speech ")
                .append("tag such as \"(isim) \"; empty list if none.\n")
                .append("- mnemonics: exactly 3 different memory tricks written in Turkish, one sentence each ")
                .append("(at most 20 words). Prefer the keyword method: link the sound of the English word to a ")
                .append("Turkish word or phrase that sounds similar and tie it to the meaning in a vivid scene ")
                .append("(example: skirt -> \"eteğini sıkı ört\"). Other kinds are allowed: word parts, a related ")
                .append("international word. Never invent a false etymology.\n")
                .append("- examples: exactly 5 natural English sentences showing different common uses or meanings, ")
                .append("easy enough for the learner, each with a natural Turkish translation (en, tr). Do not ")
                .append("repeat the podcast sentence.\n")
                .append("- family: 0-4 REAL words from the same root (derivations, compounds or close relatives) with ")
                .append("a short Turkish meaning. Never invent words; return an empty list if unsure.\n")
                .append("- pitfall: one short Turkish note about a common confusion for Turkish learners, or an empty ")
                .append("string.\n");
        if (preferences != null && !preferences.isEmpty()) {
            b.append("The learner's own preferences (follow them):\n");
            for (String p : preferences) {
                if (p != null && !p.trim().isEmpty()) b.append("- ").append(p.trim()).append('\n');
            }
        }
        return b.toString();
    }

    static String levelText(@Nullable String level) {
        if (level == null || level.isEmpty()) return "unknown, assume about B1";
        return level + " (CEFR)";
    }

    /** Tamamlanan bölümden kelime seçimi + kartlar. {@code paragraphs}: numaralanacak paragraf metinleri. */
    @NonNull
    public static String episodeRequest(@NonNull String showTitle, @Nullable String episodeTitle,
                                        @NonNull List<String> paragraphs, @NonNull List<String> known,
                                        int maxItems) {
        StringBuilder b = new StringBuilder();
        b.append("Podcast: ").append(showTitle);
        if (episodeTitle != null && !episodeTitle.isEmpty()) b.append(" — ").append(episodeTitle);
        b.append("\n\nChoose the ").append(maxItems).append(" most useful words or expressions in this episode for ")
                .append("this learner: a bit above the learner's level but common in real English. Include phrasal ")
                .append("verbs, idioms and collocations; skip names, numbers, very basic words and everything in the ")
                .append("\"already known\" list. If the episode itself teaches vocabulary (it explains words and ")
                .append("their meanings), prefer those words.\n")
                .append("For each item give \"paragraph\" (the [number] where it occurs) and \"sentence\" (the exact ")
                .append("sentence from that paragraph that contains it), then fill every card field.\n\n");
        if (!known.isEmpty()) {
            b.append("Already known: ");
            int n = Math.min(known.size(), KNOWN_LIST_LIMIT);
            for (int i = 0; i < n; i++) {
                if (i > 0) b.append(", ");
                b.append(known.get(i));
            }
            b.append("\n\n");
        }
        b.append("Transcript:\n");
        int used = 0;
        for (int i = 0; i < paragraphs.size(); i++) {
            String p = paragraphs.get(i);
            if (p == null || p.trim().isEmpty()) continue;
            String line = "[" + i + "] " + p.trim() + "\n";
            if (used + line.length() > MAX_TRANSCRIPT_CHARS) break;
            b.append(line);
            used += line.length();
        }
        return b.toString();
    }

    /** Elle eklenen kelimeler: her biri podcast cümlesiyle; yanıt aynı sırayla ve {@code index} ile. */
    @NonNull
    public static String manualRequest(@NonNull List<String[]> wordAndSentence) {
        StringBuilder b = new StringBuilder();
        b.append("The learner picked these words while listening. Write one card for each, in the same order, ")
                .append("and set \"index\" to the item's number. The meaning must fit the given sentence. Set ")
                .append("\"paragraph\" to -1 and \"sentence\" to the given sentence.\n\n");
        for (int i = 0; i < wordAndSentence.size(); i++) {
            String[] ws = wordAndSentence.get(i);
            b.append(i).append(". word: \"").append(ws[0]).append("\"\n   sentence: \"").append(ws[1]).append("\"\n");
        }
        return b.toString();
    }

    /** Tek bölümün yeniden yazımı: mevcut içerik + kullanıcının isteği. */
    @NonNull
    public static String sectionRequest(@NonNull String section, @NonNull String word, @NonNull String sentence,
                                        @Nullable String currentJson, @Nullable String request) {
        StringBuilder b = new StringBuilder();
        b.append("Rewrite only the \"").append(sectionLabel(section)).append("\" part of the card for \"")
                .append(word).append("\".\nPodcast sentence: \"").append(sentence).append("\"\n");
        if (currentJson != null) b.append("Current version (the learner did not like it): ").append(currentJson).append('\n');
        if (request != null && !request.trim().isEmpty()) {
            b.append("The learner asks (Turkish, follow it): ").append(request.trim()).append('\n');
        } else {
            b.append("Write a clearly different, better version.\n");
        }
        b.append("Follow the field rules.");
        return b.toString();
    }

    static String sectionLabel(String section) {
        switch (section) {
            case CardContent.SECTION_MNEMONIC: return "mnemonics";
            case CardContent.SECTION_EXAMPLES: return "examples";
            case CardContent.SECTION_FAMILY: return "family and pitfall";
            default: return "meaning_in_context, sentence_tr and other_meanings";
        }
    }

    // ===== şemalar

    @NonNull
    public static JSONObject itemsSchema() {
        try {
            JSONObject item = obj(new String[][]{
                    {"index", "INTEGER"}, {"lemma", "STRING"}, {"display", "STRING"}, {"pos", "STRING"},
                    {"ipa", "STRING"}, {"paragraph", "INTEGER"}, {"sentence", "STRING"},
                    {"meaning_in_context", "STRING"}, {"sentence_tr", "STRING"}, {"pitfall", "STRING"}});
            JSONObject props = item.getJSONObject("properties");
            props.put("other_meanings", arr(str()));
            props.put("mnemonics", arr(str()));
            props.put("examples", arr(pair("en", "tr")));
            props.put("family", arr(pair("word", "meaning")));
            item.put("required", new JSONArray(new String[]{"index", "lemma", "display", "pos", "ipa", "paragraph",
                    "sentence", "meaning_in_context", "sentence_tr", "other_meanings", "mnemonics", "examples",
                    "family", "pitfall"}));
            JSONObject root = new JSONObject().put("type", "OBJECT")
                    .put("properties", new JSONObject().put("items", arr(item)))
                    .put("required", new JSONArray().put("items"));
            return root;
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    @NonNull
    public static JSONObject sectionSchema(@NonNull String section) {
        try {
            JSONObject root = new JSONObject().put("type", "OBJECT");
            JSONObject props = new JSONObject();
            JSONArray req = new JSONArray();
            switch (section) {
                case CardContent.SECTION_MNEMONIC:
                    props.put("mnemonics", arr(str()));
                    req.put("mnemonics");
                    break;
                case CardContent.SECTION_EXAMPLES:
                    props.put("examples", arr(pair("en", "tr")));
                    req.put("examples");
                    break;
                case CardContent.SECTION_FAMILY:
                    props.put("family", arr(pair("word", "meaning")));
                    props.put("pitfall", str());
                    req.put("family").put("pitfall");
                    break;
                default:
                    props.put("meaning_in_context", str());
                    props.put("sentence_tr", str());
                    props.put("other_meanings", arr(str()));
                    req.put("meaning_in_context").put("sentence_tr").put("other_meanings");
            }
            return root.put("properties", props).put("required", req);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JSONObject str() throws JSONException {
        return new JSONObject().put("type", "STRING");
    }

    private static JSONObject arr(JSONObject items) throws JSONException {
        return new JSONObject().put("type", "ARRAY").put("items", items);
    }

    private static JSONObject pair(String a, String b) throws JSONException {
        return obj(new String[][]{{a, "STRING"}, {b, "STRING"}}).put("required", new JSONArray().put(a).put(b));
    }

    private static JSONObject obj(String[][] fields) throws JSONException {
        JSONObject props = new JSONObject();
        for (String[] f : fields) props.put(f[0], new JSONObject().put("type", f[1]));
        return new JSONObject().put("type", "OBJECT").put("properties", props);
    }
}
