package com.example.radio_timer;

import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;

/** Bir bölümün transkripti (BBC sayfasından ayrıştırılmış). Değişmez. */
public final class Transcript {

    public static final class Paragraph {
        /** Konuşmacı adı; yoksa null. */
        @Nullable public final String speaker;
        /** Düz metin; satır sonları "\n" olarak korunur. */
        public final String text;
        /** "VOCABULARY" gibi tamamı büyük harf başlık satırı. */
        public final boolean heading;

        public Paragraph(@Nullable String speaker, String text, boolean heading) {
            this.speaker = speaker;
            this.text = text;
            this.heading = heading;
        }
    }

    public final List<Paragraph> paragraphs;
    public final String sourceUrl;

    public Transcript(List<Paragraph> paragraphs, String sourceUrl) {
        this.paragraphs = Collections.unmodifiableList(paragraphs);
        this.sourceUrl = sourceUrl;
    }
}
