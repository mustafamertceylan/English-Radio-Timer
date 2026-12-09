package com.example.radio_timer;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import org.json.JSONObject;

/**
 * Tur 6: sağlayıcıdan bağımsız YZ katmanı. İstem ve JSON şeması ({@link CardPrompts}) ortaktır; sağlayıcı
 * yalnız isteği gönderip şemaya uyan JSON metnini döndürür. Bugün tek uygulama {@link GeminiClient}.
 */
public interface CardAiProvider {

    /** Yanıt metni ve onu üreten model. */
    final class Reply {
        @NonNull public final String json;
        @NonNull public final String model;

        public Reply(@NonNull String json, @NonNull String model) {
            this.json = json;
            this.model = model;
        }
    }

    @WorkerThread
    @NonNull
    Reply generateJson(@NonNull String apiKey, @NonNull String system, @NonNull String user,
                       @NonNull JSONObject schema) throws AiException;
}
