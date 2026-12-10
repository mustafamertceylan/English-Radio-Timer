package com.example.radio_timer;

import androidx.annotation.NonNull;

/** Tur 6: YZ sağlayıcı hatası; tür, yeniden deneme kararını belirler. */
public final class AiException extends Exception {
    public enum Kind {
        /** Anahtar yok. */
        NO_KEY,
        /** Anahtar geçersiz / yetkisiz (400 API_KEY_INVALID, 401, 403). Yeniden denenmez. */
        BAD_KEY,
        /** Anahtar geçerli ama projenin erişimi yok (403: ücretsiz katman kapalı / proje kısıtlı). Yeniden denenmez. */
        PROJECT,
        /** Kota doldu (429). Sıfırlanınca denenir. */
        QUOTA,
        /** Model yok (404). Başka modelle denenir. */
        MODEL,
        /** Ağ yok / zaman aşımı. Sonra denenir. */
        NETWORK,
        /** Sunucu hatası (5xx). Sonra denenir. */
        SERVER,
        /** Yanıt beklenen biçimde değil ya da güvenlik nedeniyle boş. Birkaç kez denenir. */
        BAD_RESPONSE,
        /** İstek hatalı (400, anahtar dışı). Yeniden denenmez. */
        REQUEST
    }

    @NonNull public final Kind kind;

    public AiException(@NonNull Kind kind, @NonNull String message) {
        super(message);
        this.kind = kind;
    }

    public AiException(@NonNull Kind kind, @NonNull String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public boolean isRetryable() {
        return kind == Kind.QUOTA || kind == Kind.NETWORK || kind == Kind.SERVER || kind == Kind.BAD_RESPONSE;
    }
}
