package com.example.radio_timer;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import java.util.Arrays;
import java.util.List;

/**
 * Tur 4: {@link Transcript} paragraflarını tek bir seçilebilir metne dönüştürür.
 * Konuşmacı adı kalın + {@code transcript_speaker}; "VOCABULARY" gibi başlıklar kalın, küçük ve soluk.
 * Paragraflar boş satırla ayrılır. Paragraf başlangıç ofsetleri saklanır; Tur 6'da seçilen kelimenin
 * hangi paragrafta olduğu bu tablodan bulunur.
 */
public final class TranscriptFormatter {

    private static final String PARAGRAPH_SEPARATOR = "\n\n";
    private static final String SPEAKER_SEPARATOR = ": ";

    private TranscriptFormatter() {}

    /** Biçimlenmiş metin + paragraf ofset tablosu. */
    public static final class Result {
        @NonNull public final CharSequence text;
        @NonNull private final int[] paragraphStarts;

        Result(@NonNull CharSequence text, @NonNull int[] paragraphStarts) {
            this.text = text;
            this.paragraphStarts = paragraphStarts;
        }

        public int paragraphCount() {
            return paragraphStarts.length;
        }

        /** Metin ofsetinin ait olduğu paragrafın indeksi; boş metinde -1. */
        public int paragraphIndexAt(int offset) {
            if (paragraphStarts.length == 0) return -1;
            int idx = Arrays.binarySearch(paragraphStarts, Math.max(0, offset));
            if (idx >= 0) return idx;
            int insertion = -idx - 1;
            return Math.max(0, insertion - 1);
        }
    }

    @NonNull
    public static Result format(@NonNull Context context, @NonNull Transcript transcript) {
        int speakerColor = ContextCompat.getColor(context, R.color.transcript_speaker);
        int headingColor = ContextCompat.getColor(context, R.color.transcript_heading);

        List<Transcript.Paragraph> paragraphs = transcript.paragraphs;
        SpannableStringBuilder sb = new SpannableStringBuilder();
        int[] starts = new int[paragraphs.size()];
        for (int i = 0; i < paragraphs.size(); i++) {
            Transcript.Paragraph p = paragraphs.get(i);
            if (i > 0) sb.append(PARAGRAPH_SEPARATOR);
            starts[i] = sb.length();
            String body = p.text != null ? p.text.trim() : "";
            if (p.heading) {
                int s = sb.length();
                sb.append(body);
                int e = sb.length();
                sb.setSpan(new StyleSpan(Typeface.BOLD), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(headingColor), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new RelativeSizeSpan(0.85f), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            String speaker = p.speaker != null ? p.speaker.trim() : "";
            if (!speaker.isEmpty()) {
                int s = sb.length();
                sb.append(speaker).append(SPEAKER_SEPARATOR.trim());
                int e = sb.length();
                sb.setSpan(new StyleSpan(Typeface.BOLD), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(speakerColor), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.append(' ');
            }
            sb.append(body);
        }
        return new Result(sb, starts);
    }
}
