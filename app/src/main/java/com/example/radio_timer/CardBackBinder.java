package com.example.radio_timer;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;

import java.util.List;

/**
 * Tur 6: kartın arka yüzünü ({@code view_card_back.xml}) {@link WordStore.CardView}'dan doldurur. Tekrar
 * ekranında bölüm menüleri gizli; kart ayrıntısında her bölümün ⋮ menüsü {@link Listener}'a gider.
 */
final class CardBackBinder {

    interface Listener {
        void onSectionMenu(@NonNull String section, @NonNull View anchor);
    }

    private final View root;
    private final boolean editable;
    @Nullable private final Listener listener;
    private int tipIndex = 0;
    @Nullable private List<String> tips;

    CardBackBinder(@NonNull View root, boolean editable, @Nullable Listener listener) {
        this.root = root;
        this.editable = editable;
        this.listener = listener;
        root.findViewById(R.id.mnemonicNext).setOnClickListener(v -> {
            if (tips == null || tips.isEmpty()) return;
            tipIndex = (tipIndex + 1) % tips.size();
            renderTip();
        });
        bindMenu(R.id.meaningMenu, CardContent.SECTION_MEANING, R.string.sec_meaning);
        bindMenu(R.id.mnemonicMenu, CardContent.SECTION_MNEMONIC, R.string.sec_mnemonic);
        bindMenu(R.id.examplesMenu, CardContent.SECTION_EXAMPLES, R.string.sec_examples);
        bindMenu(R.id.familyMenu, CardContent.SECTION_FAMILY, R.string.sec_family);
        for (int id : new int[]{R.id.meaningLabel, R.id.mnemonicLabel, R.id.examplesLabel, R.id.familyLabel}) {
            androidx.core.view.ViewCompat.setAccessibilityHeading(root.findViewById(id), true);
        }
    }

    private void bindMenu(int id, String section, int labelRes) {
        ImageButton b = root.findViewById(id);
        b.setVisibility(editable ? View.VISIBLE : View.GONE);
        Context c = root.getContext();
        String label = c.getString(labelRes);
        int dot = label.indexOf(" ·");
        if (dot > 0) label = label.substring(0, dot);
        b.setContentDescription(c.getString(R.string.sec_menu, label));
        b.setOnClickListener(v -> {
            if (listener != null) listener.onSectionMenu(section, v);
        });
    }

    void resetTip() {
        tipIndex = 0;
    }

    void bind(@NonNull WordStore.CardView view) {
        Context c = root.getContext();
        String meaningJson = view.json(CardContent.SECTION_MEANING);
        setText(R.id.meaningText, CardJson.meaning(meaningJson));
        setText(R.id.sentenceTrText, CardJson.sentenceTr(meaningJson));
        List<String> others = CardJson.otherMeanings(meaningJson);
        setText(R.id.otherMeaningsText, others.isEmpty() ? ""
                : c.getString(R.string.sec_other_meanings, TextUtils.join(" · ", others)));

        tips = CardJson.mnemonics(view.json(CardContent.SECTION_MNEMONIC));
        if (tipIndex >= tips.size()) tipIndex = 0;
        renderTip();

        LinearLayout examples = root.findViewById(R.id.examplesList);
        examples.removeAllViews();
        List<String[]> ex = CardJson.examples(view.json(CardContent.SECTION_EXAMPLES));
        for (int i = 0; i < ex.size(); i++) examples.addView(exampleRow(c, ex.get(i), i > 0));
        root.findViewById(R.id.secExamples).setVisibility(ex.isEmpty() ? View.GONE : View.VISIBLE);

        LinearLayout family = root.findViewById(R.id.familyList);
        family.removeAllViews();
        String familyJson = view.json(CardContent.SECTION_FAMILY);
        List<String[]> fam = CardJson.family(familyJson);
        for (String[] f : fam) family.addView(familyRow(c, f));
        if (fam.isEmpty()) family.addView(plain(c, c.getString(R.string.sec_family_none), 14,
                MaterialColors.getColor(root, com.google.android.material.R.attr.colorOnSurfaceVariant)));
        String pit = CardJson.pitfall(familyJson);
        setText(R.id.pitfallText, pit.isEmpty() ? "" : c.getString(R.string.sec_pitfall, pit));

        tag(R.id.meaningTag, view, CardContent.SECTION_MEANING);
        tag(R.id.mnemonicTag, view, CardContent.SECTION_MNEMONIC);
        tag(R.id.examplesTag, view, CardContent.SECTION_EXAMPLES);
        tag(R.id.familyTag, view, CardContent.SECTION_FAMILY);
    }

    private void renderTip() {
        Context c = root.getContext();
        TextView label = root.findViewById(R.id.mnemonicLabel);
        View next = root.findViewById(R.id.mnemonicNext);
        int n = tips != null ? tips.size() : 0;
        label.setText(n > 1 ? c.getString(R.string.sec_mnemonic_n, tipIndex + 1, n) : c.getString(R.string.sec_mnemonic));
        next.setVisibility(n > 1 ? View.VISIBLE : View.GONE);
        setText(R.id.mnemonicText, n > 0 ? tips.get(tipIndex) : "");
        root.findViewById(R.id.secMnemonic).setVisibility(n > 0 ? View.VISIBLE : View.GONE);
    }

    private void tag(int id, WordStore.CardView view, String section) {
        TextView t = root.findViewById(id);
        CardContent x = view.sections.get(section);
        Integer count = view.versionCounts.get(section);
        String text = null;
        if (x != null && x.manual) text = root.getContext().getString(R.string.sec_tag_manual);
        else if (editable && x != null && count != null && count > 1) {
            text = root.getContext().getString(R.string.sec_tag_version, x.version);
        }
        t.setText(text);
        t.setVisibility(text != null ? View.VISIBLE : View.GONE);
    }

    private void setText(int id, @Nullable String s) {
        TextView t = root.findViewById(id);
        t.setText(s);
        t.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private View exampleRow(Context c, String[] pair, boolean rule) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(c, 8);
        row.setPadding(0, pad, 0, pad);
        row.setMinimumHeight(dp(c, 48));
        TypedValue tv = new TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        row.setBackgroundResource(tv.resourceId);
        TextView en = plain(c, pair[0], 16,
                MaterialColors.getColor(root, com.google.android.material.R.attr.colorOnSurface));
        TextView tr = plain(c, pair[1], 15, MaterialColors.getColor(root, androidx.appcompat.R.attr.colorPrimary));
        tr.setVisibility(View.GONE);
        row.addView(en);
        row.addView(tr);
        row.setContentDescription(pair[0]);
        row.setOnClickListener(v -> {
            boolean show = tr.getVisibility() != View.VISIBLE;
            tr.setVisibility(show ? View.VISIBLE : View.GONE);
            row.setContentDescription(show ? pair[0] + ". " + pair[1] : pair[0]);
        });
        if (rule) {
            View line = new View(c);
            line.setBackgroundColor(MaterialColors.getColor(root, com.google.android.material.R.attr.colorOutlineVariant));
            LinearLayout wrap = new LinearLayout(c);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            wrap.addView(row);
            return wrap;
        }
        return row;
    }

    private View familyRow(Context c, String[] pair) {
        TextView t = plain(c, "", 15, MaterialColors.getColor(root, com.google.android.material.R.attr.colorOnSurface));
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        b.append(pair[0], new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0);
        if (!pair[1].isEmpty()) b.append(" — ").append(pair[1]);
        t.setText(b);
        t.setPadding(0, dp(c, 3), 0, dp(c, 3));
        return t;
    }

    private static TextView plain(Context c, String s, int sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
