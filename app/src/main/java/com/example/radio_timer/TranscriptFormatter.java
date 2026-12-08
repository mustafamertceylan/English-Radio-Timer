package com.example.radio_timer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.LineBackgroundSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import java.util.Arrays;
import java.util.List;

/**
 * Tur 4: {@link Transcript} paragraflarını tek bir seçilebilir metne dönüştürür.
 * Konuşmacı adı kalın + {@code transcript_speaker}; "VOCABULARY" gibi başlıklar kalın, küçük ve soluk.
 * Paragraflar boş satırla ayrılır. Her paragrafın metindeki [start, end) aralığı saklanır: Tur 4c'de
 * senkron metnin vurgusu ve dokununca atlama, Tur 6'da seçilen kelimenin paragrafı bu tablodan bulunur.
 */
public final class TranscriptFormatter {

    private static final String PARAGRAPH_SEPARATOR = "\n\n";
    private static final String SPEAKER_SEPARATOR = ": ";
    /** Senkron metinde her paragrafın sol boşluğu (vurgu çubuğu buraya çizilir; vurgu metni yeniden dizmez). */
    private static final int SYNC_MARGIN_DP = 12;
    private static final int HIGHLIGHT_BAR_DP = 4;

    /**
     * F2: çalan paragrafın vurgusu. Arka plan rengi + solda 4dp dikey çubuk; yazı tipi değişmediği için
     * metin yeniden dizilmez. Çubuk, senkron metne baştan verilen sol boşluğa çizilir.
     */
    public static final class ParagraphHighlightSpan implements LineBackgroundSpan {
        private final int bgColor;
        private final int barColor;
        private final int barWidth;

        public ParagraphHighlightSpan(@NonNull Context context) {
            bgColor = ContextCompat.getColor(context, R.color.transcript_highlight);
            barColor = ContextCompat.getColor(context, R.color.accent_strong_text);
            barWidth = Math.round(HIGHLIGHT_BAR_DP * context.getResources().getDisplayMetrics().density);
        }

        @Override
        public void drawBackground(@NonNull Canvas canvas, @NonNull Paint paint, int left, int right, int top,
                                   int baseline, int bottom, @NonNull CharSequence text, int start, int end,
                                   int lineNumber) {
            int oldColor = paint.getColor();
            Paint.Style oldStyle = paint.getStyle();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(bgColor);
            canvas.drawRect(left, top, right, bottom, paint);
            paint.setColor(barColor);
            canvas.drawRect(left, top, left + barWidth, bottom, paint);
            paint.setColor(oldColor);
            paint.setStyle(oldStyle);
        }
    }

    private TranscriptFormatter() {}

    /** Biçimlenmiş metin + paragraf ofset tablosu. */
    public static final class Result {
        @NonNull public final CharSequence text;
        @NonNull private final int[] paragraphStarts;
        @NonNull private final int[] paragraphEnds;

        Result(@NonNull CharSequence text, @NonNull int[] paragraphStarts, @NonNull int[] paragraphEnds) {
            this.text = text;
            this.paragraphStarts = paragraphStarts;
            this.paragraphEnds = paragraphEnds;
        }

        public int paragraphCount() {
            return paragraphStarts.length;
        }

        /** Paragrafın (konuşmacı adı dahil) metindeki ilk karakteri. */
        public int paragraphStart(int index) {
            return paragraphStarts[index];
        }

        /** Paragrafın bittiği ofset (hariç; ayırıcı satır sonları dahil değil). */
        public int paragraphEnd(int index) {
            return paragraphEnds[index];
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
        int[] ends = new int[paragraphs.size()];
        boolean synced = transcript.isSynced();
        int margin = Math.round(SYNC_MARGIN_DP * context.getResources().getDisplayMetrics().density);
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
                ends[i] = e;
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
            ends[i] = sb.length();
        }
        if (synced) {
            for (int i = 0; i < starts.length; i++) {
                if (ends[i] > starts[i]) {
                    sb.setSpan(new LeadingMarginSpan.Standard(margin), starts[i], ends[i],
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }
        return new Result(sb, starts, ends);
    }
}
