package com.example.radio_timer;

import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.LongSupplier;

/**
 * Tur 4: transkript metninde seçim menüsü. Sistem öğeleri (Kopyala, Çevir vb.) korunur.
 * "Kelime kartına ekle" öğesi şimdiden eklenir ama Tur 6'ya kadar gizlidir ({@link #WORD_CARDS_ENABLED}).
 * Seçim; kelime, içinde geçtiği cümle, paragraf indeksi ve o anki oynatma konumunu taşır (L7: "o ana dön").
 */
public final class TranscriptSelectionCallback implements ActionMode.Callback {

    /** Tur 6'da (kelime kartları, Room v2) true yapılır. */
    public static final boolean WORD_CARDS_ENABLED = false;

    /** Seçilen kelime ve bağlamı. */
    public static final class WordSelection {
        @NonNull public final String word;
        @NonNull public final String sentence;
        public final int paragraphIndex;
        /** Seçim anındaki oynatma konumu (ms); bölüm çalmıyorsa son bilinen konum. */
        public final long positionMs;

        WordSelection(@NonNull String word, @NonNull String sentence, int paragraphIndex, long positionMs) {
            this.word = word;
            this.sentence = sentence;
            this.paragraphIndex = paragraphIndex;
            this.positionMs = positionMs;
        }
    }

    public interface Listener {
        void onAddWord(@NonNull WordSelection selection);
    }

    /** Faz B2 (A5-103): seçim menüsü açıldı/kapandı (açıkken sayfanın geri çağrısı devre dışı). */
    public interface ModeListener {
        void onSelectionModeChanged(boolean active);
    }

    @NonNull private final TextView textView;
    @NonNull private final LongSupplier positionSupplier;
    @Nullable private Listener listener;
    @Nullable private TranscriptFormatter.Result result;
    @Nullable private ModeListener modeListener;

    public TranscriptSelectionCallback(@NonNull TextView textView, @NonNull LongSupplier positionSupplier) {
        this.textView = textView;
        this.positionSupplier = positionSupplier;
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    public void setModeListener(@Nullable ModeListener listener) {
        this.modeListener = listener;
    }

    public void setResult(@Nullable TranscriptFormatter.Result result) {
        this.result = result;
    }

    @Override
    public boolean onCreateActionMode(ActionMode mode, Menu menu) {
        MenuItem item = menu.add(Menu.NONE, R.id.action_add_word, Menu.FIRST, R.string.action_add_word);
        item.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        item.setVisible(WORD_CARDS_ENABLED && listener != null);
        if (modeListener != null) modeListener.onSelectionModeChanged(true);
        return true;
    }

    @Override
    public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
        return false;
    }

    @Override
    public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
        if (item.getItemId() != R.id.action_add_word) return false;
        WordSelection selection = currentSelection();
        if (selection != null && listener != null) listener.onAddWord(selection);
        mode.finish();
        return true;
    }

    @Override
    public void onDestroyActionMode(ActionMode mode) {
        // Sistem seçimi kendisi temizler.
        if (modeListener != null) modeListener.onSelectionModeChanged(false);
    }

    /** Geçerli seçimi kelime + bağlam olarak döndürür; seçim boşsa null. */
    @Nullable
    public WordSelection currentSelection() {
        CharSequence text = textView.getText();
        int a = textView.getSelectionStart();
        int b = textView.getSelectionEnd();
        if (text == null || a < 0 || b < 0 || a == b) return null;
        int start = Math.min(a, b);
        int end = Math.min(Math.max(a, b), text.length());
        String word = trimPunctuation(text.subSequence(start, end).toString());
        if (word.isEmpty()) return null;
        String sentence = sentenceAround(text, start, end);
        int paragraph = result != null ? result.paragraphIndexAt(start) : -1;
        return new WordSelection(word, sentence, paragraph, positionSupplier.getAsLong());
    }

    /** Baştaki/sondaki boşluk ve noktalama işaretlerini atar (kelime içindeki kesme işareti kalır). */
    @NonNull
    static String trimPunctuation(@NonNull String s) {
        int i = 0;
        int j = s.length();
        while (i < j && !Character.isLetterOrDigit(s.charAt(i))) i++;
        while (j > i && !Character.isLetterOrDigit(s.charAt(j - 1))) j--;
        return s.substring(i, j);
    }

    /** [start,end) aralığını içeren cümle ('.', '!', '?' ya da satır sonu sınırları). */
    @NonNull
    static String sentenceAround(@NonNull CharSequence text, int start, int end) {
        int s = start;
        while (s > 0 && !isSentenceEnd(text.charAt(s - 1))) s--;
        int e = end;
        while (e < text.length() && !isSentenceEnd(text.charAt(e))) e++;
        if (e < text.length() && text.charAt(e) != '\n') e++;
        return text.subSequence(s, e).toString().trim();
    }

    private static boolean isSentenceEnd(char c) {
        return c == '.' || c == '!' || c == '?' || c == '\n';
    }
}
