package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONException;
import org.junit.Test;

import java.util.List;

public class CardJsonTest {

    private static final String ITEM = "{\"index\":0,\"lemma\":\"Pinpoint\",\"display\":\"pinpoint\",\"pos\":\"fiil\","
            + "\"ipa\":\"/ˈpɪn.pɔɪnt/\",\"paragraph\":3,\"sentence\":\"Researchers are still trying to pinpoint why.\","
            + "\"meaning_in_context\":\"tam nedenini saptamak\",\"sentence_tr\":\"Araştırmacılar hâlâ...\","
            + "\"other_meanings\":[\"(sıf.) çok kesin\",\" \"],\"mnemonics\":[\"a\",\"b\",\"c\"],"
            + "\"examples\":[{\"en\":\"E1\",\"tr\":\"T1\"},{\"en\":\"\",\"tr\":\"x\"},{\"en\":\"E2\",\"tr\":\"T2\"}],"
            + "\"family\":[{\"word\":\"pin\",\"meaning\":\"iğne\"}],\"pitfall\":\"point out ile karıştırma\","
            + "\"definition_en\":\"to find exactly\",\"explanation_tr\":\"İğneyle işaretlemek gibi.\","
            + "\"register\":\"haber dili\",\"forms\":\"pinpoint · pinpointed\","
            + "\"origin_story\":\"pin + point birleşimi.\",\"origin_path\":\"pin + point\","
            + "\"origin_parts\":[{\"part\":\"pin\",\"meaning\":\"iğne\"},{\"part\":\"\",\"meaning\":\"x\"}],"
            + "\"first_use\":\"1840'lar\",\"turkish_relatives\":[{\"word\":\"punto\",\"meaning\":\"punctum\"}],"
            + "\"origin_certainty\":\"kesin\",\"collocations\":[{\"en\":\"pinpoint the cause\",\"tr\":\"nedeni saptamak\"}],"
            + "\"patterns\":[\"pinpoint something — bir şeyi\"],\"synonyms\":[{\"word\":\"identify\",\"note\":\"daha genel\"}],"
            + "\"antonyms\":[],\"uk_us\":\"\"}";

    @Test
    public void parsesItemsAndSections() throws JSONException {
        List<CardJson.Draft> ds = CardJson.parseItems("```json\n{\"items\":[" + ITEM + ",{\"lemma\":\"\"}]}\n```");
        assertEquals(1, ds.size());
        CardJson.Draft d = ds.get(0);
        assertEquals("pinpoint", d.lemma);
        assertEquals(3, d.paragraph);
        assertEquals("tam nedenini saptamak", CardJson.meaning(d.meaningJson));
        assertEquals(1, CardJson.otherMeanings(d.meaningJson).size());
        assertEquals(3, CardJson.mnemonics(d.mnemonicJson).size());
        assertEquals(2, CardJson.examples(d.examplesJson).size());
        assertEquals("pin", CardJson.family(d.familyJson).get(0)[0]);
        assertEquals("point out ile karıştırma", CardJson.pitfall(d.familyJson));
        assertEquals("to find exactly", CardJson.text(d.meaningJson, "definition_en"));
        assertEquals("haber dili", CardJson.text(d.meaningJson, "register"));
        assertEquals("pin + point birleşimi.", CardJson.text(d.originJson, "origin_story"));
        assertEquals(1, CardJson.pairs(d.originJson, "origin_parts", "part", "meaning").size());
        assertEquals("punto", CardJson.pairs(d.originJson, "turkish_relatives", "word", "meaning").get(0)[0]);
        assertEquals("identify", CardJson.pairs(d.usageJson, "synonyms", "word", "note").get(0)[0]);
        assertEquals(1, CardJson.strings(d.usageJson, "patterns").size());
    }

    @Test
    public void familyKeepsExampleAndDetectsOldCards() throws JSONException {
        String s = CardJson.parseSection(CardContent.SECTION_FAMILY, "{\"family\":[{\"word\":\"pinpointed\","
                + "\"meaning\":\"(sıfat) kesin\",\"example_en\":\"A pinpointed spot.\",\"example_tr\":\"Kesin yer.\"}],"
                + "\"pitfall\":\"\"}");
        String[] f = CardJson.family(s).get(0);
        assertEquals("A pinpointed spot.", f[2]);
        assertEquals("Kesin yer.", f[3]);
        assertFalse(CardJson.familyNeedsExamples(s));
        assertTrue(CardJson.familyNeedsExamples("{\"family\":[{\"word\":\"pin\",\"meaning\":\"iğne\"}]}"));
        assertFalse(CardJson.familyNeedsExamples("{\"family\":[]}"));
    }

    @Test(expected = JSONException.class)
    public void emptyOriginThrows() throws JSONException {
        CardJson.parseSection(CardContent.SECTION_ORIGIN, "{\"origin_story\":\"\"}");
    }

    @Test
    public void parsesUsageSection() throws JSONException {
        String s = CardJson.parseSection(CardContent.SECTION_USAGE,
                "{\"collocations\":[{\"en\":\"a\",\"tr\":\"b\"}],\"patterns\":[]}");
        assertEquals(1, CardJson.pairs(s, "collocations", "en", "tr").size());
    }

    @Test(expected = JSONException.class)
    public void missingItemsThrows() throws JSONException {
        CardJson.parseItems("{\"cards\":[]}");
    }

    @Test
    public void parsesSection() throws JSONException {
        String s = CardJson.parseSection(CardContent.SECTION_MNEMONIC, "{\"mnemonics\":[\"x\",\"y\",\"z\"]}");
        assertEquals(3, CardJson.mnemonics(s).size());
    }

    @Test(expected = JSONException.class)
    public void emptySectionThrows() throws JSONException {
        CardJson.parseSection(CardContent.SECTION_EXAMPLES, "{\"examples\":[]}");
    }

    @Test
    public void normalizeLemma() {
        assertEquals("lose the thread", CardJson.normalizeLemma("  Lose   the THREAD. "));
        assertEquals("", CardJson.normalizeLemma(null));
    }

    @Test
    public void manualEditsKeepOtherFields() throws JSONException {
        String m = CardJson.parseItems("{\"items\":[" + ITEM + "]}").get(0).meaningJson;
        String edited = CardJson.withMeaning(m, " tam yerini bulmak ");
        assertEquals("tam yerini bulmak", CardJson.meaning(edited));
        assertEquals("Araştırmacılar hâlâ...", CardJson.sentenceTr(edited));
        String tips = CardJson.withMnemonic("{\"mnemonics\":[\"a\",\"b\",\"c\"]}", "yeni");
        List<String> l = CardJson.mnemonics(tips);
        assertEquals("yeni", l.get(0));
        assertEquals(3, l.size());
    }

    @Test
    public void brokenJsonReadsAsEmpty() {
        assertTrue(CardJson.mnemonics("{bozuk").isEmpty());
        assertEquals("", CardJson.meaning(null));
    }

    @Test
    public void stripSpeaker() {
        assertEquals("Have you ever been to a party?", CardJson.stripSpeaker("Barber: Have you ever been to a party?"));
        assertEquals("Hi there.", CardJson.stripSpeaker("Regina G. Barber: Hi there."));
        assertEquals("No speaker here: fine.", CardJson.stripSpeaker("No speaker here: fine."));
        assertEquals("", CardJson.stripSpeaker(null));
    }
}
