package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class CardPromptsTest {

    @Test
    public void itemsSchemaRequiresAllCardFields() throws JSONException {
        JSONObject item = CardPrompts.itemsSchema().getJSONObject("properties").getJSONObject("items")
                .getJSONObject("items");
        assertEquals(29, item.getJSONArray("required").length());
        JSONObject props = item.getJSONObject("properties");
        assertEquals("ARRAY", props.getJSONObject("examples").getString("type"));
        assertTrue(props.has("origin_story"));
        assertTrue(props.has("turkish_relatives"));
        assertTrue(props.has("collocations"));
        assertTrue(props.has("definition_en"));
        assertEquals(3, props.getJSONObject("origin_certainty").getJSONArray("enum").length());
    }

    @Test
    public void newSectionSchemasAndLabels() throws JSONException {
        assertEquals(6, CardPrompts.sectionSchema(CardContent.SECTION_ORIGIN).getJSONArray("required").length());
        assertEquals(5, CardPrompts.sectionSchema(CardContent.SECTION_USAGE).getJSONArray("required").length());
        assertTrue(CardPrompts.sectionLabel(CardContent.SECTION_ORIGIN).contains("origin_story"));
        assertTrue(CardPrompts.system("B1", null).contains("origin_story"));
    }

    @Test
    public void missingSectionAsksForFullSection() {
        String r = CardPrompts.sectionRequest(CardContent.SECTION_ORIGIN, "pinpoint", "S.", null, null);
        assertTrue(r.contains("missing"));
        String again = CardPrompts.sectionRequest(CardContent.SECTION_ORIGIN, "pinpoint", "S.", "{}", null);
        assertTrue(again.contains("more detailed"));
    }

    @Test
    public void sectionSchemas() throws JSONException {
        assertTrue(CardPrompts.sectionSchema(CardContent.SECTION_FAMILY).getJSONObject("properties").has("pitfall"));
        assertTrue(CardPrompts.sectionSchema(CardContent.SECTION_MEANING).getJSONObject("properties")
                .has("meaning_in_context"));
    }

    @Test
    public void episodeRequestNumbersParagraphsAndListsKnown() {
        String r = CardPrompts.episodeRequest("Short Wave", "Crowds", Arrays.asList("Hello.", "", "Bye."),
                Arrays.asList("pinpoint", "booth"), 8);
        assertTrue(r.contains("[0] Hello."));
        assertTrue(r.contains("[2] Bye."));
        assertFalse(r.contains("[1]"));
        assertTrue(r.contains("Already known: pinpoint, booth"));
    }

    @Test
    public void longTranscriptIsCut() {
        StringBuilder p = new StringBuilder();
        for (int i = 0; i < 1000; i++) p.append("word ");
        String r = CardPrompts.episodeRequest("S", null, Collections.nCopies(100, p.toString()),
                Collections.emptyList(), 8);
        assertTrue(r.length() < CardPrompts.MAX_TRANSCRIPT_CHARS + 2000);
    }

    @Test
    public void systemIncludesLevelAndPreferences() {
        String s = CardPrompts.system("B2", Arrays.asList("ipuçları kısa olsun", " "));
        assertTrue(s.contains("B2 (CEFR)"));
        assertTrue(s.contains("- ipuçları kısa olsun"));
        assertTrue(CardPrompts.system("", null).contains("assume about B1"));
    }
}
