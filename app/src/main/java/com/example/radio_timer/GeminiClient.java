package com.example.radio_timer;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Tur 6: Google Gemini API (generateContent, REST). Ücretsiz katman: faturalama bağlanmamış AI Studio anahtarı.
 * Yanıt JSON şemaya bağlanır ({@code responseMimeType} + {@code responseSchema}). Önce Flash; kota dolarsa
 * ya da model yoksa Flash-Lite denenir. Anahtar URL'de değil başlıkta gider; loglara yazılmaz.
 */
public final class GeminiClient implements CardAiProvider {
    private static final String TAG = "GeminiClient";
    static final String BASE = "https://generativelanguage.googleapis.com/v1beta/models/";
    public static final String MODEL_FLASH = "gemini-flash-latest";
    public static final String MODEL_FLASH_LITE = "gemini-flash-lite-latest";
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    /** v1.8: ayrıntılı kartlar uzun yanıt üretir (6 kart × ~1500 belirteç + düşünme). */
    private static final int READ_TIMEOUT_MS = 240_000;
    static final int MAX_OUTPUT_TOKENS = 65_536;
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;

    @WorkerThread
    @NonNull
    @Override
    public Reply generateJson(@NonNull String apiKey, @NonNull String system, @NonNull String user,
                              @NonNull JSONObject schema) throws AiException {
        try {
            return new Reply(call(MODEL_FLASH, apiKey, system, user, schema), MODEL_FLASH);
        } catch (AiException e) {
            if (e.kind != AiException.Kind.QUOTA && e.kind != AiException.Kind.MODEL) throw e;
            Log.i(TAG, "Flash kullanılamadı (" + e.kind + "), Flash-Lite deneniyor");
            return new Reply(call(MODEL_FLASH_LITE, apiKey, system, user, schema), MODEL_FLASH_LITE);
        }
    }

    @NonNull
    static String requestBody(@NonNull String system, @NonNull String user, @NonNull JSONObject schema) {
        try {
            JSONObject body = new JSONObject();
            body.put("systemInstruction", new JSONObject().put("parts",
                    new JSONArray().put(new JSONObject().put("text", system))));
            body.put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                    .put("parts", new JSONArray().put(new JSONObject().put("text", user)))));
            body.put("generationConfig", new JSONObject()
                    .put("maxOutputTokens", MAX_OUTPUT_TOKENS)
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", schema));
            return body.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    @NonNull
    private String call(@NonNull String model, @NonNull String apiKey, @NonNull String system, @NonNull String user,
                        @NonNull JSONObject schema) throws AiException {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(BASE + model + ":generateContent").openConnection();
            c.setConnectTimeout(CONNECT_TIMEOUT_MS);
            c.setReadTimeout(READ_TIMEOUT_MS);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("x-goog-api-key", apiKey);
            byte[] out = requestBody(system, user, schema).getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(out.length);
            try (OutputStream os = c.getOutputStream()) {
                os.write(out);
            }
            int code = c.getResponseCode();
            String body = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            if (code >= 400) throw errorFor(code, body);
            return extractText(body);
        } catch (IOException e) {
            throw new AiException(AiException.Kind.NETWORK, "Bağlantı hatası", e);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    @NonNull
    static AiException errorFor(int code, @Nullable String body) {
        String status = "";
        String message = "HTTP " + code;
        boolean keyInvalid = false;
        if (body != null) {
            try {
                JSONObject err = new JSONObject(body).getJSONObject("error");
                status = err.optString("status", "");
                message = err.optString("message", message);
                JSONArray details = err.optJSONArray("details");
                if (details != null) {
                    for (int i = 0; i < details.length(); i++) {
                        JSONObject d = details.optJSONObject(i);
                        if (d != null && "API_KEY_INVALID".equals(d.optString("reason"))) keyInvalid = true;
                    }
                }
            } catch (JSONException ignored) {
                // gövde JSON değil
            }
        }
        if (code == 429 || "RESOURCE_EXHAUSTED".equals(status)) return new AiException(AiException.Kind.QUOTA, message);
        if (code == 403 && !keyInvalid && isProjectDenied(message)) {
            return new AiException(AiException.Kind.PROJECT, message);
        }
        if (code == 401 || code == 403 || keyInvalid) return new AiException(AiException.Kind.BAD_KEY, message);
        if (code == 404) return new AiException(AiException.Kind.MODEL, message);
        if (code >= 500) return new AiException(AiException.Kind.SERVER, message);
        return new AiException(AiException.Kind.REQUEST, message);
    }

    /** 403 mesajı projenin (anahtarın değil) engellendiğini mi söylüyor ("free tier is not available", "denied access"). */
    static boolean isProjectDenied(@Nullable String message) {
        if (message == null) return false;
        String m = message.toLowerCase(java.util.Locale.ROOT);
        return m.contains("free tier") || m.contains("project has been denied") || m.contains("billing");
    }

    /** candidates[0].content.parts[*].text (düşünce parçaları hariç) birleştirilir. */
    @NonNull
    static String extractText(@Nullable String body) throws AiException {
        if (body == null) throw new AiException(AiException.Kind.BAD_RESPONSE, "Boş yanıt");
        try {
            JSONObject root = new JSONObject(body);
            JSONArray cands = root.optJSONArray("candidates");
            if (cands == null || cands.length() == 0) {
                JSONObject fb = root.optJSONObject("promptFeedback");
                String reason = fb != null ? fb.optString("blockReason", "") : "";
                throw new AiException(AiException.Kind.BAD_RESPONSE, "Yanıt yok " + reason);
            }
            JSONObject content = cands.getJSONObject(0).optJSONObject("content");
            JSONArray parts = content != null ? content.optJSONArray("parts") : null;
            StringBuilder b = new StringBuilder();
            if (parts != null) {
                for (int i = 0; i < parts.length(); i++) {
                    JSONObject p = parts.optJSONObject(i);
                    if (p == null || p.optBoolean("thought", false)) continue;
                    b.append(p.optString("text", ""));
                }
            }
            if (b.length() == 0) {
                String finish = cands.getJSONObject(0).optString("finishReason", "");
                throw new AiException(AiException.Kind.BAD_RESPONSE, "Boş metin " + finish);
            }
            return b.toString();
        } catch (JSONException e) {
            throw new AiException(AiException.Kind.BAD_RESPONSE, "Yanıt ayrıştırılamadı", e);
        }
    }

    @Nullable
    private static String read(@Nullable InputStream in) throws IOException {
        if (in == null) return null;
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = s.read(buf)) > 0) {
                if (out.size() + n > MAX_RESPONSE_BYTES) throw new IOException("Yanıt çok büyük");
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        }
    }
}
