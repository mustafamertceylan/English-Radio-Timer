package com.example.radio_timer;

import static org.junit.Assert.assertEquals;

import org.json.JSONObject;
import org.junit.Test;

public class GeminiClientTest {

    @Test
    public void errorKinds() {
        assertEquals(AiException.Kind.QUOTA, GeminiClient.errorFor(429, null).kind);
        assertEquals(AiException.Kind.BAD_KEY, GeminiClient.errorFor(400,
                "{\"error\":{\"code\":400,\"status\":\"INVALID_ARGUMENT\",\"details\":[{\"reason\":\"API_KEY_INVALID\"}]}}").kind);
        assertEquals(AiException.Kind.REQUEST, GeminiClient.errorFor(400, "{\"error\":{\"status\":\"INVALID_ARGUMENT\"}}").kind);
        assertEquals(AiException.Kind.BAD_KEY, GeminiClient.errorFor(403, "yok").kind);
        assertEquals(AiException.Kind.PROJECT, GeminiClient.errorFor(403, "{\"error\":{\"code\":403,"
                + "\"message\":\"The Gemini API free tier is not available for this project.\","
                + "\"status\":\"PERMISSION_DENIED\"}}").kind);
        assertEquals(AiException.Kind.MODEL, GeminiClient.errorFor(404, null).kind);
        assertEquals(AiException.Kind.SERVER, GeminiClient.errorFor(503, null).kind);
    }

    @Test
    public void extractsTextSkippingThoughts() throws AiException {
        String body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"düşünce\",\"thought\":true},"
                + "{\"text\":\"{\\\"a\\\":\"},{\"text\":\"1}\"}]},\"finishReason\":\"STOP\"}]}";
        assertEquals("{\"a\":1}", GeminiClient.extractText(body));
    }

    @Test(expected = AiException.class)
    public void blockedPromptThrows() throws AiException {
        GeminiClient.extractText("{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}");
    }

    @Test
    public void requestBodyHasSchemaAndSystem() throws Exception {
        JSONObject b = new JSONObject(GeminiClient.requestBody("sys", "usr", CardPrompts.itemsSchema()));
        assertEquals("application/json", b.getJSONObject("generationConfig").getString("responseMimeType"));
        assertEquals("sys", b.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text"));
    }
}
