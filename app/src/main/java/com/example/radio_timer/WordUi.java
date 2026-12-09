package com.example.radio_timer;

import android.app.Activity;
import android.content.Context;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.appbar.MaterialToolbar;

/** Tur 6: kelime ekranlarının ortak kurulumu (palet, kenardan kenara, araç çubuğu) ve kısa metinler. */
final class WordUi {
    private WordUi() {}

    /** setContentView sonrası: kök {@code wordRoot}'a sistem çubuğu payı, alt çubuk {@code wordBottomBar}'a alt pay. */
    static MaterialToolbar setUp(@NonNull Activity a) {
        View root = a.findViewById(R.id.wordRoot);
        View bottom = a.findViewById(R.id.wordBottomBar);
        final int bottomBase = bottom != null ? bottom.getPaddingBottom() : 0;
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            int b = Math.max(bars.bottom, ime.bottom);
            if (bottom != null && bottom.getVisibility() == View.VISIBLE) {
                v.setPadding(bars.left, bars.top, bars.right, 0);
                bottom.setPadding(bottom.getPaddingLeft(), bottom.getPaddingTop(), bottom.getPaddingRight(),
                        bottomBase + b);
            } else {
                v.setPadding(bars.left, bars.top, bars.right, b);
            }
            return insets;
        });
        MaterialToolbar t = a.findViewById(R.id.wordToolbar);
        t.setNavigationOnClickListener(v -> a.finish());
        return t;
    }

    static void enableEdgeToEdge(@NonNull androidx.activity.ComponentActivity a) {
        EdgeToEdge.enable(a);
    }

    /** "bugün" / "yarın" / "N gün sonra" (dueDay'e göre). */
    @NonNull
    static String dueLabel(@NonNull Context c, @Nullable String dueDay) {
        if (dueDay == null) return "";
        String today = DateKeys.today();
        if (dueDay.compareTo(today) <= 0) return c.getString(R.string.due_today);
        if (dueDay.equals(DateKeys.addDays(today, 1))) return c.getString(R.string.due_tomorrow);
        int n = 2;
        String d = DateKeys.addDays(today, 2);
        while (d.compareTo(dueDay) < 0 && n < 400) {
            d = DateKeys.addDays(d, 1);
            n++;
        }
        return c.getString(R.string.due_in_days, n);
    }

    /** Kartın kısa durum metni (defter satırı, kart başlığı). */
    @NonNull
    static String stateLabel(@NonNull Context c, @NonNull WordCard card) {
        if (card.contentStatus == WordCard.CONTENT_PENDING) return c.getString(R.string.due_pending);
        switch (card.state) {
            case WordCard.STATE_LEARNED:
                return c.getString(R.string.due_learned);
            case WordCard.STATE_KNOWN:
                return c.getString(R.string.card_known);
            case WordCard.STATE_INBOX:
                return c.getString(R.string.card_in_inbox);
            default:
                return dueLabel(c, card.dueDay);
        }
    }

    /** Kelime + tür ("pinpoint · fiil"). */
    @NonNull
    static String meta(@NonNull WordCard card) {
        StringBuilder b = new StringBuilder();
        if (card.ipa != null) b.append(card.ipa);
        if (card.pos != null) {
            if (b.length() > 0) b.append(" · ");
            b.append(card.pos);
        }
        return b.toString();
    }
}
