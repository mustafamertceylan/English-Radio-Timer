package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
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
            + "\"family\":[{\"word\":\"pin\",\"meaning\":\"iğne\"}],\"pitfall\":\"point out ile karıştırma\"}";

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
