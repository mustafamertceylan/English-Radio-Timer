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
    public static final int EPISODE_MAX_ITEMS = 6;
    /** Bir istekte toplanacak en çok elle eklenen kelime. */
    public static final int MANUAL_BATCH = 5;
    /** "Zaten bildiği/kartı olan" listesine konacak en çok kelime. */
    public static final int KNOWN_LIST_LIMIT = 300;
    /** Metnin istemdeki en çok karakteri (çok uzun bölümler kısaltılır). */
    static final int MAX_TRANSCRIPT_CHARS = 60_000;

    private CardPrompts() {}

    /** Kullanıcının seviyesi ve kalıcı stil notları ile ortak sistem yönergesi. */
    @NonNull
    public static String system(@Nullable String level, @Nullable List<String> preferences) {
        StringBuilder b = new StringBuilder();
        b.append("You write rich, detailed vocabulary cards for a native Turkish speaker who learns English by ")
                .append("listening to podcasts. Learner level: ").append(levelText(level)).append(".\n")
                .append("The goal is DEEP knowledge of each word: what it means, how and where it is used, how it ")
                .append("feels, which words go with it, and where it comes from. Be generous with detail, but every ")
                .append("fact must be correct: when you are not sure, say so instead of guessing.\n")
                .append("Every Turkish text must be natural, everyday Turkish (not a word-for-word translation).\n")
                .append("Field rules:\n")
                .append("- lemma: dictionary form in lower case; phrasal verbs and idioms in base form ")
                .append("(e.g. \"lose the thread\", \"tune out\").\n")
                .append("- display: the same expression as it should be shown on the card.\n")
                .append("- pos: Turkish part of speech, one of: isim, fiil, sıfat, zarf, deyim, phrasal verb, kalıp.\n")
                .append("- ipa: IPA between slashes; empty string for multi-word idioms if unsure.\n")
                .append("- forms: the important inflected forms in English (plural, past, past participle, ")
                .append("comparative...), e.g. \"run · ran · run · running\"; empty string if none.\n")
                .append("- meaning_in_context: short Turkish meaning exactly as used in the given podcast sentence ")
                .append("(at most 6 words).\n")
                .append("- sentence_tr: natural Turkish translation of the given podcast sentence.\n")
                .append("- definition_en: a simple English dictionary definition (one sentence, learner-friendly).\n")
                .append("- explanation_tr: 2-4 Turkish sentences that explain the core idea of the word, what picture ")
                .append("it carries and how it differs from the nearest Turkish word.\n")
                .append("- other_meanings: 0-5 other common meanings, each starting with a Turkish part-of-speech ")
                .append("tag such as \"(isim) \" and ending with a short English example in quotes; empty list if none.\n")
                .append("- register: one short Turkish note on tone and where the word is used (resmî / günlük / ")
                .append("argo / akademik / haber dili...) and how common it is.\n")
                .append("- mnemonics: exactly 3 different memory tricks written in Turkish, one sentence each ")
                .append("(at most 20 words). Prefer the keyword method: link the sound of the English word to a ")
                .append("Turkish word or phrase that sounds similar and tie it to the meaning in a vivid scene ")
                .append("(example: skirt -> \"eteğini sıkı ört\"). Other kinds are allowed: word parts, a related ")
                .append("international word, the real word history. Never invent a false etymology.\n")
                .append("- origin_story: the history of the word in Turkish, 4-7 sentences: the source language and ")
                .append("the original form and meaning, how it travelled into English, roughly when it entered ")
                .append("English, and how its meaning changed over time up to today's meaning. Add one interesting ")
                .append("fact if there is a real one. For phrasal verbs and idioms tell where the expression comes ")
                .append("from (its literal picture) and the history of the main word.\n")
                .append("- origin_path: the journey as a chain, e.g. \"Latince punctum (nokta) → Eski Fransızca ")
                .append("point → Orta İngilizce point\"; empty string if unknown.\n")
                .append("- origin_parts: the meaningful parts (prefix, root, suffix) with their Turkish meaning, ")
                .append("e.g. {part: \"pre-\", meaning: \"önce\"}; empty list if the word cannot be split.\n")
                .append("- first_use: when the word (in this meaning) is first recorded in English, in Turkish, ")
                .append("e.g. \"14. yüzyıl\" or \"1900'lerin başı\"; empty string if unknown.\n")
                .append("- turkish_relatives: real Turkish words (loanwords) or very well-known international words ")
                .append("from the same root, each with how it is related, e.g. {word: \"punto\", meaning: \"aynı ")
                .append("Latince punctum'dan\"}; empty list if none. Never force a link.\n")
                .append("- origin_certainty: \"kesin\" when the etymology is well established, \"tartışmalı\" when ")
                .append("experts disagree, \"bilinmiyor\" when the origin is unknown (then say so in origin_story; ")
                .append("never invent a history).\n")
                .append("- collocations: 4-8 very common word combinations with this word, each with a Turkish ")
                .append("translation (en, tr), e.g. \"make a decision\".\n")
                .append("- patterns: 1-4 grammar patterns, e.g. \"pinpoint something\", \"be keen on + -ing\", each ")
                .append("followed by \" — \" and a short Turkish note.\n")
                .append("- synonyms: 0-4 near synonyms; for each a Turkish note on how it differs in meaning or tone ")
                .append("(word, note).\n")
                .append("- antonyms: 0-3 opposites with a short Turkish meaning (word, meaning).\n")
                .append("- uk_us: a short Turkish note on British/American differences in use, spelling or ")
                .append("pronunciation; empty string if none.\n")
                .append("- examples: exactly 7 natural English sentences, each with a natural Turkish translation ")
                .append("(en, tr). Cover the different meanings and forms (tense, plural...), include everyday ")
                .append("speech and one news-style sentence, keep them easy enough for the learner. Do not repeat ")
                .append("the podcast sentence.\n")
                .append("- family: 0-6 REAL words from the same root (derivations, compounds or close relatives); ")
                .append("meaning = Turkish part-of-speech tag plus a short Turkish meaning, e.g. \"(sıfat) kesin\". ")
                .append("example_en = one natural, easy English sentence that uses THAT family word (not the main ")
                .append("word), example_tr = its natural Turkish translation. ")
                .append("Never invent words; return an empty list if unsure.\n")
                .append("- pitfall: 1-2 short Turkish sentences about common mistakes or confusions for Turkish ")
                .append("learners (false friends, similar words, wrong prepositions), or an empty string.\n");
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
        } else if (currentJson != null) {
            b.append("Write a clearly different, better and more detailed version.\n");
        } else {
            b.append("This part is missing from the card: write it in full detail.\n");
        }
        b.append("Follow the field rules.");
        return b.toString();
    }

    static String sectionLabel(String section) {
        switch (section) {
            case CardContent.SECTION_MNEMONIC: return "mnemonics";
            case CardContent.SECTION_EXAMPLES: return "examples";
            case CardContent.SECTION_FAMILY: return "family and pitfall";
            case CardContent.SECTION_ORIGIN:
                return "word history (origin_story, origin_path, origin_parts, first_use, turkish_relatives, "
                        + "origin_certainty)";
            case CardContent.SECTION_USAGE: return "usage (collocations, patterns, synonyms, antonyms, uk_us)";
            default:
                return "meaning (meaning_in_context, sentence_tr, definition_en, explanation_tr, other_meanings, "
                        + "register)";
        }
    }

    // ===== şemalar

    /** Kartın tüm bölümleri (şema sırası). */
    static final String[] ALL_SECTIONS = {CardContent.SECTION_MEANING, CardContent.SECTION_MNEMONIC,
            CardContent.SECTION_ORIGIN, CardContent.SECTION_USAGE, CardContent.SECTION_EXAMPLES,
            CardContent.SECTION_FAMILY};

    @NonNull
    public static JSONObject itemsSchema() {
        try {
            JSONObject item = obj(new String[][]{
                    {"index", "INTEGER"}, {"lemma", "STRING"}, {"display", "STRING"}, {"pos", "STRING"},
                    {"ipa", "STRING"}, {"paragraph", "INTEGER"}, {"sentence", "STRING"}});
            JSONObject props = item.getJSONObject("properties");
            JSONArray req = new JSONArray(new String[]{"index", "lemma", "display", "pos", "ipa", "paragraph",
                    "sentence"});
            for (String section : ALL_SECTIONS) addSection(section, props, req);
            item.put("required", req);
            return new JSONObject().put("type", "OBJECT")
                    .put("properties", new JSONObject().put("items", arr(item)))
                    .put("required", new JSONArray().put("items"));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    @NonNull
    public static JSONObject sectionSchema(@NonNull String section) {
        try {
            JSONObject props = new JSONObject();
            JSONArray req = new JSONArray();
            addSection(section, props, req);
            return new JSONObject().put("type", "OBJECT").put("properties", props).put("required", req);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Bölümün alanları (şema; {@link CardJson#sectionFrom} aynı anahtarları okur). */
    private static void addSection(String section, JSONObject props, JSONArray req) throws JSONException {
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
                props.put("family", arr(familyItem()));
                props.put("pitfall", str());
                req.put("family").put("pitfall");
                break;
            case CardContent.SECTION_ORIGIN:
                props.put("origin_story", str());
                props.put("origin_path", str());
                props.put("origin_parts", arr(pair("part", "meaning")));
                props.put("first_use", str());
                props.put("turkish_relatives", arr(pair("word", "meaning")));
                props.put("origin_certainty", new JSONObject().put("type", "STRING")
                        .put("enum", new JSONArray().put("kesin").put("tartışmalı").put("bilinmiyor")));
                req.put("origin_story").put("origin_path").put("origin_parts").put("first_use")
                        .put("turkish_relatives").put("origin_certainty");
                break;
            case CardContent.SECTION_USAGE:
                props.put("collocations", arr(pair("en", "tr")));
                props.put("patterns", arr(str()));
                props.put("synonyms", arr(pair("word", "note")));
                props.put("antonyms", arr(pair("word", "meaning")));
                props.put("uk_us", str());
                req.put("collocations").put("patterns").put("synonyms").put("antonyms").put("uk_us");
                break;
            default:
                props.put("meaning_in_context", str());
                props.put("sentence_tr", str());
                props.put("definition_en", str());
                props.put("explanation_tr", str());
                props.put("other_meanings", arr(str()));
                props.put("register", str());
                props.put("forms", str());
                req.put("meaning_in_context").put("sentence_tr").put("definition_en").put("explanation_tr")
                        .put("other_meanings").put("register").put("forms");
        }
    }

    private static JSONObject str() throws JSONException {
        return new JSONObject().put("type", "STRING");
    }

    private static JSONObject arr(JSONObject items) throws JSONException {
        return new JSONObject().put("type", "ARRAY").put("items", items);
    }

    /** v1.8: aile kelimesi + anlamı + bir örnek cümle (İngilizce, Türkçe). */
    private static JSONObject familyItem() throws JSONException {
        return obj(new String[][]{{"word", "STRING"}, {"meaning", "STRING"}, {"example_en", "STRING"},
                {"example_tr", "STRING"}})
                .put("required", new JSONArray().put("word").put("meaning").put("example_en").put("example_tr"));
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
