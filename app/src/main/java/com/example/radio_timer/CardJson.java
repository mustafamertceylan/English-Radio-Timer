package com.example.radio_timer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Tur 6: YZ yanıtlarının ayrıştırılması ve kart bölümlerinin saklanan JSON biçimi.
 * Bölüm JSON'ları: meaning {meaning_in_context, sentence_tr, other_meanings[]}, mnemonic {mnemonics[]},
 * examples {examples[{en,tr}]}, family {family[{word,meaning}], pitfall}.
 */
public final class CardJson {

    private CardJson() {}

    /** Yanıttaki bir kart. */
    public static final class Draft {
        public int index = -1;
        @NonNull public String lemma = "";
        @NonNull public String display = "";
        @NonNull public String pos = "";
        @NonNull public String ipa = "";
        public int paragraph = -1;
        @NonNull public String sentence = "";
        @NonNull public String sentenceTr = "";
        /** Bölüm → saklanacak JSON. */
        @NonNull public String meaningJson = "{}";
        @NonNull public String mnemonicJson = "{}";
        @NonNull public String examplesJson = "{}";
        @NonNull public String familyJson = "{}";
    }

    /** Model bazen JSON'u ``` çitleri içine koyar; baştaki/sondaki çitleri ve boşluğu atar. */
    @NonNull
    static String stripFences(@NonNull String s) {
        String t = s.trim();
        if (t.startsWith("```")) {
            int nl = t.indexOf('\n');
            t = nl >= 0 ? t.substring(nl + 1) : t.substring(3);
            if (t.endsWith("```")) t = t.substring(0, t.length() - 3);
        }
        return t.trim();
    }

    /** {"items":[...]} yanıtını ayrıştırır; lemma'sı boş öğeler atlanır. Biçim bozuksa JSONException. */
    @NonNull
    public static List<Draft> parseItems(@NonNull String json) throws JSONException {
        JSONObject root = new JSONObject(stripFences(json));
        JSONArray items = root.getJSONArray("items");
        List<Draft> out = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            Draft d = new Draft();
            d.index = o.optInt("index", -1);
            d.lemma = normalizeLemma(o.optString("lemma", ""));
            d.display = o.optString("display", "").trim();
            if (d.display.isEmpty()) d.display = d.lemma;
            if (d.lemma.isEmpty()) d.lemma = normalizeLemma(d.display);
            if (d.lemma.isEmpty()) continue;
            d.pos = o.optString("pos", "").trim();
            d.ipa = o.optString("ipa", "").trim();
            d.paragraph = o.optInt("paragraph", -1);
            d.sentence = o.optString("sentence", "").trim();
            d.sentenceTr = o.optString("sentence_tr", "").trim();
            d.meaningJson = sectionFrom(o, CardContent.SECTION_MEANING).toString();
            d.mnemonicJson = sectionFrom(o, CardContent.SECTION_MNEMONIC).toString();
            d.examplesJson = sectionFrom(o, CardContent.SECTION_EXAMPLES).toString();
            d.familyJson = sectionFrom(o, CardContent.SECTION_FAMILY).toString();
            out.add(d);
        }
        return out;
    }

    /** Tek bölüm yanıtını saklanacak biçime çevirir; gerekli alan yoksa JSONException. */
    @NonNull
    public static String parseSection(@NonNull String section, @NonNull String json) throws JSONException {
        JSONObject o = new JSONObject(stripFences(json));
        JSONObject s = sectionFrom(o, section);
        switch (section) {
            case CardContent.SECTION_MNEMONIC:
                if (s.getJSONArray("mnemonics").length() == 0) throw new JSONException("mnemonics boş");
                break;
            case CardContent.SECTION_EXAMPLES:
                if (s.getJSONArray("examples").length() == 0) throw new JSONException("examples boş");
                break;
            case CardContent.SECTION_FAMILY:
                break;
            default:
                if (s.getString("meaning_in_context").isEmpty()) throw new JSONException("meaning boş");
        }
        return s.toString();
    }

    @NonNull
    static JSONObject sectionFrom(@NonNull JSONObject o, @NonNull String section) {
        JSONObject s = new JSONObject();
        try {
            switch (section) {
                case CardContent.SECTION_MNEMONIC:
                    s.put("mnemonics", strings(o.optJSONArray("mnemonics")));
                    break;
                case CardContent.SECTION_EXAMPLES:
                    s.put("examples", pairs(o.optJSONArray("examples"), "en", "tr"));
                    break;
                case CardContent.SECTION_FAMILY:
                    s.put("family", pairs(o.optJSONArray("family"), "word", "meaning"));
                    s.put("pitfall", o.optString("pitfall", "").trim());
                    break;
                default:
                    s.put("meaning_in_context", o.optString("meaning_in_context", "").trim());
                    s.put("sentence_tr", o.optString("sentence_tr", "").trim());
                    s.put("other_meanings", strings(o.optJSONArray("other_meanings")));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return s;
    }

    private static JSONArray strings(@Nullable JSONArray a) {
        JSONArray out = new JSONArray();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            String v = a.optString(i, "").trim();
            if (!v.isEmpty()) out.put(v);
        }
        return out;
    }

    private static JSONArray pairs(@Nullable JSONArray a, String k1, String k2) throws JSONException {
        JSONArray out = new JSONArray();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject p = a.optJSONObject(i);
            if (p == null) continue;
            String v1 = p.optString(k1, "").trim();
            if (v1.isEmpty()) continue;
            out.put(new JSONObject().put(k1, v1).put(k2, p.optString(k2, "").trim()));
        }
        return out;
    }

    private static final java.util.regex.Pattern SPEAKER =
            java.util.regex.Pattern.compile("^\\s*(?:[A-Z][A-Za-z.'’-]*\\s){0,3}[A-Z][A-Za-z.'’-]*:\\s+");

    /** Metin cümlesinin başındaki konuşmacı adını atar ("Regina G. Barber: Have…" → "Have…"). */
    @NonNull
    public static String stripSpeaker(@Nullable String sentence) {
        if (sentence == null) return "";
        String out = SPEAKER.matcher(sentence).replaceFirst("");
        return out.isEmpty() ? sentence.trim() : out.trim();
    }

    /** Küçük harf, tek boşluk, baştaki/sondaki noktalama yok. */
    @NonNull
    public static String normalizeLemma(@Nullable String s) {
        if (s == null) return "";
        String t = TranscriptSelectionCallback.trimPunctuation(s.trim()).toLowerCase(Locale.ROOT);
        return t.replaceAll("\\s+", " ");
    }

    // ===== okuma (görüntüleme)

    @NonNull
    static JSONObject safe(@Nullable String json) {
        if (json == null) return new JSONObject();
        try {
            return new JSONObject(json);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    @NonNull
    public static String meaning(@Nullable String meaningJson) {
        return safe(meaningJson).optString("meaning_in_context", "");
    }

    @NonNull
    public static String sentenceTr(@Nullable String meaningJson) {
        return safe(meaningJson).optString("sentence_tr", "");
    }

    @NonNull
    public static List<String> otherMeanings(@Nullable String meaningJson) {
        return list(safe(meaningJson).optJSONArray("other_meanings"));
    }

    @NonNull
    public static List<String> mnemonics(@Nullable String mnemonicJson) {
        return list(safe(mnemonicJson).optJSONArray("mnemonics"));
    }

    /** [en, tr] çiftleri. */
    @NonNull
    public static List<String[]> examples(@Nullable String examplesJson) {
        return pairList(safe(examplesJson).optJSONArray("examples"), "en", "tr");
    }

    /** [kelime, anlam] çiftleri. */
    @NonNull
    public static List<String[]> family(@Nullable String familyJson) {
        return pairList(safe(familyJson).optJSONArray("family"), "word", "meaning");
    }

    @NonNull
    public static String pitfall(@Nullable String familyJson) {
        return safe(familyJson).optString("pitfall", "");
    }

    /** Elle düzenlenmiş anlam: diğer alanlar korunur. */
    @NonNull
    public static String withMeaning(@Nullable String meaningJson, @NonNull String meaning) {
        JSONObject o = safe(meaningJson);
        try {
            o.put("meaning_in_context", meaning.trim());
            if (!o.has("sentence_tr")) o.put("sentence_tr", "");
            if (!o.has("other_meanings")) o.put("other_meanings", new JSONArray());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return o.toString();
    }

    /** Elle yazılmış hafıza ipucu: ilk sırada, eskiler arkasında (en çok 3). */
    @NonNull
    public static String withMnemonic(@Nullable String mnemonicJson, @NonNull String tip) {
        List<String> old = mnemonics(mnemonicJson);
        JSONArray a = new JSONArray().put(tip.trim());
        for (String s : old) {
            if (a.length() >= 3) break;
            if (!s.equals(tip.trim())) a.put(s);
        }
        try {
            return new JSONObject().put("mnemonics", a).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> list(@Nullable JSONArray a) {
        if (a == null) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            String v = a.optString(i, "");
            if (!v.isEmpty()) out.add(v);
        }
        return out;
    }

    private static List<String[]> pairList(@Nullable JSONArray a, String k1, String k2) {
        if (a == null) return Collections.emptyList();
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject p = a.optJSONObject(i);
            if (p == null) continue;
            out.add(new String[]{p.optString(k1, ""), p.optString(k2, "")});
        }
        return out;
    }
}
