package com.example.radio_timer;

import android.content.Context;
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
        bindMenu(R.id.originMenu, CardContent.SECTION_ORIGIN, R.string.sec_origin);
        bindMenu(R.id.usageMenu, CardContent.SECTION_USAGE, R.string.sec_usage);
        for (int id : new int[]{R.id.meaningLabel, R.id.mnemonicLabel, R.id.examplesLabel, R.id.familyLabel,
                R.id.originLabel, R.id.usageLabel}) {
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
        setText(R.id.definitionText, CardJson.text(meaningJson, "definition_en"));
        setText(R.id.explanationText, CardJson.text(meaningJson, "explanation_tr"));
        LinearLayout extras = root.findViewById(R.id.meaningExtras);
        extras.removeAllViews();
        List<String> others = CardJson.otherMeanings(meaningJson);
        if (!others.isEmpty()) {
            sub(extras, R.string.sec_meaning_other);
            for (String o : others) extras.addView(bullet(c, o));
        }
        String register = CardJson.text(meaningJson, "register");
        if (!register.isEmpty()) {
            sub(extras, R.string.sec_meaning_register);
            extras.addView(body(c, register));
        }
        String forms = CardJson.text(meaningJson, "forms");
        if (!forms.isEmpty()) {
            sub(extras, R.string.sec_meaning_forms);
            extras.addView(body(c, forms));
        }

        bindOrigin(c, view.json(CardContent.SECTION_ORIGIN), view.originPending);
        bindUsage(c, view.json(CardContent.SECTION_USAGE), view.usagePending);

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
        tag(R.id.originTag, view, CardContent.SECTION_ORIGIN);
        tag(R.id.usageTag, view, CardContent.SECTION_USAGE);
    }

    /** Tarihçe: yol zinciri, hikâye, parçalar, ilk kullanım, Türkçedeki akrabalar. Eski kartta "hazırlanıyor". */
    private void bindOrigin(Context c, @Nullable String json, boolean pending) {
        LinearLayout body = root.findViewById(R.id.originBody);
        body.removeAllViews();
        TextView label = root.findViewById(R.id.originLabel);
        String story = CardJson.text(json, "origin_story");
        if (story.isEmpty()) {
            label.setText(R.string.sec_origin);
            body.addView(muted(c, c.getString(pending ? R.string.sec_origin_pending : R.string.sec_none)));
            root.findViewById(R.id.secOrigin).setVisibility(pending || (editable && json != null) ? View.VISIBLE : View.GONE);
            return;
        }
        root.findViewById(R.id.secOrigin).setVisibility(View.VISIBLE);
        String certainty = CardJson.text(json, "origin_certainty");
        label.setText(certainty.isEmpty() || "kesin".equals(certainty) ? c.getString(R.string.sec_origin)
                : c.getString(R.string.sec_origin_with, certainty));
        String path = CardJson.text(json, "origin_path");
        if (!path.isEmpty()) {
            TextView t = plain(c, path, 15, MaterialColors.getColor(root, androidx.appcompat.R.attr.colorPrimary));
            t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
            t.setPadding(0, 0, 0, dp(c, 8));
            body.addView(t);
        }
        body.addView(body(c, story));
        List<String[]> parts = CardJson.pairs(json, "origin_parts", "part", "meaning");
        if (!parts.isEmpty()) {
            sub(body, R.string.sec_origin_parts);
            for (String[] p : parts) body.addView(pairRow(c, p));
        }
        String first = CardJson.text(json, "first_use");
        if (!first.isEmpty()) {
            TextView t = muted(c, c.getString(R.string.sec_origin_first_use, first));
            t.setPadding(0, dp(c, 10), 0, 0);
            body.addView(t);
        }
        List<String[]> rel = CardJson.pairs(json, "turkish_relatives", "word", "meaning");
        if (!rel.isEmpty()) {
            sub(body, R.string.sec_origin_relatives);
            for (String[] p : rel) body.addView(pairRow(c, p));
        }
    }

    /** Kullanım: eşdizimler (Türkçesi altta), kalıplar, yakın/zıt anlamlılar, İngiliz/Amerikan farkı. */
    private void bindUsage(Context c, @Nullable String json, boolean pending) {
        LinearLayout body = root.findViewById(R.id.usageBody);
        body.removeAllViews();
        List<String[]> col = CardJson.pairs(json, "collocations", "en", "tr");
        List<String> patterns = CardJson.strings(json, "patterns");
        List<String[]> syn = CardJson.pairs(json, "synonyms", "word", "note");
        List<String[]> ant = CardJson.pairs(json, "antonyms", "word", "meaning");
        String ukUs = CardJson.text(json, "uk_us");
        if (col.isEmpty() && patterns.isEmpty() && syn.isEmpty() && ant.isEmpty() && ukUs.isEmpty()) {
            body.addView(muted(c, c.getString(pending ? R.string.sec_usage_pending : R.string.sec_none)));
            root.findViewById(R.id.secUsage).setVisibility(pending || (editable && json != null) ? View.VISIBLE : View.GONE);
            return;
        }
        root.findViewById(R.id.secUsage).setVisibility(View.VISIBLE);
        boolean first = true;
        if (!col.isEmpty()) {
            subAt(body, R.string.sec_usage_collocations, first);
            first = false;
            for (String[] p : col) body.addView(pairRow(c, p));
        }
        if (!patterns.isEmpty()) {
            subAt(body, R.string.sec_usage_patterns, first);
            first = false;
            for (String p : patterns) body.addView(bullet(c, p));
        }
        if (!syn.isEmpty()) {
            subAt(body, R.string.sec_usage_synonyms, first);
            first = false;
            for (String[] p : syn) body.addView(pairRow(c, p));
        }
        if (!ant.isEmpty()) {
            subAt(body, R.string.sec_usage_antonyms, first);
            first = false;
            for (String[] p : ant) body.addView(pairRow(c, p));
        }
        if (!ukUs.isEmpty()) {
            subAt(body, R.string.sec_usage_uk_us, first);
            body.addView(body(c, ukUs));
        }
    }

    private void sub(LinearLayout parent, int res) {
        subAt(parent, res, false);
    }

    /** Bölüm içi alt başlık (erişilebilirlik başlığı). */
    private void subAt(LinearLayout parent, int res, boolean first) {
        Context c = parent.getContext();
        TextView t = plain(c, c.getString(res), 13,
                MaterialColors.getColor(root, com.google.android.material.R.attr.colorOnSurfaceVariant));
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(0, first ? 0 : dp(c, 12), 0, dp(c, 4));
        androidx.core.view.ViewCompat.setAccessibilityHeading(t, true);
        parent.addView(t);
    }

    private TextView body(Context c, String s) {
        TextView t = plain(c, s, 15, MaterialColors.getColor(root, com.google.android.material.R.attr.colorOnSurface));
        t.setLineSpacing(dp(c, 2), 1f);
        return t;
    }

    private TextView muted(Context c, String s) {
        return plain(c, s, 14, MaterialColors.getColor(root, com.google.android.material.R.attr.colorOnSurfaceVariant));
    }

    private TextView bullet(Context c, String s) {
        TextView t = body(c, "• " + s);
        t.setPadding(0, dp(c, 2), 0, dp(c, 2));
        return t;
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

    private View pairRow(Context c, String[] pair) {
        return familyRow(c, pair);
    }

    private View familyRow(Context c, String[] pair) {
        TextView t = plain(c, "", 15, MaterialColors.getColor(root, com.google.android.material.R.attr.colorOnSurface));
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        b.append(pair[0], new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0);
        if (!pair[1].isEmpty()) b.append(" — ").append(pair[1]);
        t.setText(b);
        t.setPadding(0, dp(c, 3), 0, dp(c, 3));
        if (pair.length < 4 || pair[2].isEmpty()) return t;
        // v1.8: aile kelimesinin cümle içinde kullanımı (İngilizce, altında Türkçesi).
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(c, 4), 0, dp(c, 6));
        t.setPadding(0, 0, 0, 0);
        box.addView(t);
        TextView en = plain(c, pair[2], 15,
                MaterialColors.getColor(root, com.google.android.material.R.attr.colorOnSurface));
        en.setTypeface(en.getTypeface(), android.graphics.Typeface.ITALIC);
        en.setPadding(dp(c, 12), dp(c, 2), 0, 0);
        box.addView(en);
        if (!pair[3].isEmpty()) {
            TextView tr = plain(c, pair[3], 14, MaterialColors.getColor(root, androidx.appcompat.R.attr.colorPrimary));
            tr.setPadding(dp(c, 12), dp(c, 1), 0, 0);
            box.addView(tr);
        }
        return box;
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
