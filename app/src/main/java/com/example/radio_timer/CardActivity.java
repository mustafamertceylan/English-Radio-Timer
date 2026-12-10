package com.example.radio_timer;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

/** Tur 6: kart ayrıntısı. Bölüm başına yeniden yazdırma (notla), elle düzenleme ve önceki sürüme dönüş. */
public class CardActivity extends AppCompatActivity implements CardBackBinder.Listener {
    public static final String EXTRA_CARD_ID = "card_id";
    private static final int MENU_REGEN = 1;
    private static final int MENU_EDIT = 2;
    private static final int MENU_REVERT = 3;

    @Nullable private String appliedPalette;
    private long cardId;
    @Nullable private WordStore.CardView view;
    private CardBackBinder back;
    private MaterialToolbar toolbar;

    static Intent intent(@NonNull Context c, long cardId) {
        return new Intent(c, CardActivity.class).putExtra(EXTRA_CARD_ID, cardId);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        appliedPalette = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        WordUi.enableEdgeToEdge(this);
        setContentView(R.layout.activity_card);
        cardId = getIntent().getLongExtra(EXTRA_CARD_ID, -1L);
        if (cardId < 0) {
            finish();
            return;
        }
        toolbar = WordUi.setUp(this);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_card_delete) {
                confirmDelete();
                return true;
            }
            if (item.getItemId() == R.id.action_card_known) {
                AppExecutors.diskIO().execute(() -> {
                    List<Long> known = new ArrayList<>();
                    known.add(cardId);
                    WordStore.resolveInbox(this, new ArrayList<>(), known);
                    runOnUiThread(this::finish);
                });
                return true;
            }
            return false;
        });
        back = new CardBackBinder(findViewById(R.id.cardBackView), true, this);
        findViewById(R.id.cardRetry).setOnClickListener(v -> AppExecutors.diskIO().execute(() -> {
            WordStore.retryContent(this, cardId);
            WordJobRunner.kick(this);
        }));
        WordStore.changes().observe(this, n -> load());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ThemeHelper.needsRecreate(this, appliedPalette)) recreate();
    }

    private void load() {
        AppExecutors.diskIO().execute(() -> {
            WordStore.CardView v = WordStore.load(this, cardId);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (v == null) {
                    finish();
                    return;
                }
                view = v;
                render();
            });
        });
    }

    private void render() {
        if (view == null) return;
        WordCard card = view.card;
        toolbar.setTitle(card.display);
        ((TextView) findViewById(R.id.cardWord)).setText(card.display);
        String meta = WordUi.meta(card);
        String state = WordUi.stateLabel(this, card);
        if (card.state == WordCard.STATE_LEARNING && card.contentStatus != WordCard.CONTENT_PENDING) {
            state = getString(R.string.card_next_review, state);
        }
        ((TextView) findViewById(R.id.cardMeta)).setText(meta.isEmpty() ? state : getString(R.string.card_meta, meta, state));
        Menu menu = toolbar.getMenu();
        menu.findItem(R.id.action_card_known).setVisible(card.state != WordCard.STATE_KNOWN);

        CardContext x = view.firstContext();
        TextView sentence = findViewById(R.id.cardSentence);
        TextView caught = findViewById(R.id.cardCaught);
        if (x != null && !x.sentence.isEmpty()) {
            sentence.setText(ReviewActivity.highlight(x.sentence, card.display));
            sentence.setVisibility(View.VISIBLE);
        } else {
            sentence.setVisibility(View.GONE);
        }
        String where = x != null ? whereLabel(x) : "";
        caught.setText(where.isEmpty() ? "" : getString(R.string.card_caught, where));
        caught.setVisibility(where.isEmpty() ? View.GONE : View.VISIBLE);

        View box = findViewById(R.id.cardStatusBox);
        TextView status = findViewById(R.id.cardStatusText);
        View retry = findViewById(R.id.cardRetry);
        View backView = findViewById(R.id.cardBackView);
        View hint = findViewById(R.id.cardHint);
        boolean hasContent = !view.sections.isEmpty();
        if (card.contentStatus == WordCard.CONTENT_PENDING) {
            box.setVisibility(View.VISIBLE);
            status.setText(R.string.card_pending);
            retry.setVisibility(View.GONE);
        } else if (card.contentStatus == WordCard.CONTENT_FAILED) {
            box.setVisibility(View.VISIBLE);
            status.setText(R.string.card_failed);
            retry.setVisibility(View.VISIBLE);
        } else if (view.regenPending) {
            box.setVisibility(View.VISIBLE);
            status.setText(R.string.sec_regen_running);
            retry.setVisibility(View.GONE);
        } else {
            box.setVisibility(View.GONE);
        }
        backView.setVisibility(hasContent ? View.VISIBLE : View.GONE);
        hint.setVisibility(hasContent ? View.VISIBLE : View.GONE);
        if (hasContent) back.bind(view);
    }

    private String whereLabel(CardContext x) {
        List<String> parts = new ArrayList<>();
        PodcastShow show = x.showId != null ? PodcastCatalog.find(x.showId) : null;
        if (show != null) parts.add(show.title);
        if (x.episodeTitle != null && !x.episodeTitle.isEmpty()) parts.add(x.episodeTitle);
        if (x.startMs >= 0) parts.add(TimeFormatter.formatMinSec(x.startMs));
        return TextUtils.join(" · ", parts);
    }

    private static int labelRes(String section) {
        switch (section) {
            case CardContent.SECTION_MNEMONIC:
                return R.string.sec_mnemonic;
            case CardContent.SECTION_EXAMPLES:
                return R.string.sec_examples;
            case CardContent.SECTION_FAMILY:
                return R.string.sec_family;
            case CardContent.SECTION_ORIGIN:
                return R.string.sec_origin;
            case CardContent.SECTION_USAGE:
                return R.string.sec_usage;
            default:
                return R.string.sec_meaning;
        }
    }

    private String label(String section) {
        String s = getString(labelRes(section));
        int dot = s.indexOf(" ·");
        return dot > 0 ? s.substring(0, dot) : s;
    }

    @Override
    public void onSectionMenu(@NonNull String section, @NonNull View anchor) {
        if (view == null) return;
        PopupMenu pm = new PopupMenu(this, anchor);
        Menu m = pm.getMenu();
        m.add(0, MENU_REGEN, 0, R.string.sec_regen).setEnabled(!view.regenPending);
        boolean editable = CardContent.SECTION_MEANING.equals(section) || CardContent.SECTION_MNEMONIC.equals(section);
        if (editable) m.add(0, MENU_EDIT, 1, R.string.sec_edit);
        Integer count = view.versionCounts.get(section);
        CardContent cur = view.sections.get(section);
        if (count != null && count > 1 && cur != null && cur.version > minVersion(section)) {
            m.add(0, MENU_REVERT, 2, R.string.sec_revert);
        }
        pm.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case MENU_REGEN:
                    showRegen(section);
                    return true;
                case MENU_EDIT:
                    showEdit(section);
                    return true;
                case MENU_REVERT:
                    AppExecutors.diskIO().execute(() -> WordStore.revert(this, cardId, section));
                    return true;
                default:
                    return false;
            }
        });
        pm.show();
    }

    /** Sürümler 1'den başlar; geçerli sürüm en eskiyse geri dönülecek bir şey yok. */
    private int minVersion(String section) {
        return 1;
    }

    private void showRegen(String section) {
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_regen, null);
        ChipGroup chips = content.findViewById(R.id.regenChips);
        EditText note = content.findViewById(R.id.regenNote);
        int[] chipRes = CardContent.SECTION_MNEMONIC.equals(section)
                ? new int[]{R.string.chip_shorter, R.string.chip_funnier, R.string.chip_sound}
                : CardContent.SECTION_MEANING.equals(section)
                ? new int[]{R.string.chip_wrong, R.string.chip_more_detail, R.string.chip_simpler}
                : CardContent.SECTION_ORIGIN.equals(section) || CardContent.SECTION_USAGE.equals(section)
                ? new int[]{R.string.chip_more_detail, R.string.chip_wrong, R.string.chip_simpler}
                : CardContent.SECTION_EXAMPLES.equals(section)
                ? new int[]{R.string.chip_more_examples, R.string.chip_everyday, R.string.chip_simpler}
                : new int[]{R.string.chip_everyday, R.string.chip_simpler, R.string.chip_shorter};
        for (int res : chipRes) {
            Chip chip = new Chip(this, null, com.google.android.material.R.attr.chipStyle);
            chip.setText(res);
            chip.setCheckable(true);
            chips.addView(chip);
        }
        int used = new PreferenceHelper(this).getAiUsageToday(System.currentTimeMillis());
        ((TextView) content.findViewById(R.id.regenCost)).setText(getString(R.string.sec_regen_cost, used));
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.sec_regen_title, label(section)))
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.sec_regen_go, (d, w) -> {
                    List<String> parts = new ArrayList<>();
                    for (int i = 0; i < chips.getChildCount(); i++) {
                        Chip c = (Chip) chips.getChildAt(i);
                        if (c.isChecked()) parts.add(c.getText().toString());
                    }
                    String typed = note.getText() != null ? note.getText().toString().trim() : "";
                    if (!typed.isEmpty()) parts.add(typed);
                    final String request = parts.isEmpty() ? null : TextUtils.join(". ", parts);
                    AppExecutors.diskIO().execute(() -> {
                        WordStore.requestRegen(this, cardId, section, request);
                        WordJobRunner.kick(this);
                    });
                    if (!ApiKeyStore.hasKey(this)) {
                        Toast.makeText(this, R.string.done_words_need_key, Toast.LENGTH_LONG).show();
                    }
                })
                .show();
    }

    private void showEdit(String section) {
        if (view == null) return;
        final boolean meaning = CardContent.SECTION_MEANING.equals(section);
        String json = view.json(section);
        String current;
        if (meaning) {
            current = CardJson.meaning(json);
        } else {
            List<String> tips = CardJson.mnemonics(json);
            current = tips.isEmpty() ? "" : tips.get(0);
        }
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_text_input, null);
        EditText input = content.findViewById(R.id.inputText);
        ((TextInputLayout) content.findViewById(R.id.inputLayout))
                .setHint(meaning ? R.string.sec_meaning : R.string.sec_mnemonic);
        input.setText(current);
        input.setSelection(input.getText().length());
        new MaterialAlertDialogBuilder(this)
                .setTitle(meaning ? R.string.sec_edit_meaning : R.string.sec_edit_mnemonic)
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String text = input.getText() != null ? input.getText().toString().trim() : "";
                    if (text.isEmpty()) return;
                    String updated = meaning ? CardJson.withMeaning(json, text) : CardJson.withMnemonic(json, text);
                    AppExecutors.diskIO().execute(() -> WordStore.saveManual(this, cardId, section, updated));
                })
                .show();
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(this)
                .setMessage(getString(R.string.card_delete_confirm, view != null ? view.card.display : ""))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.card_delete, (d, w) -> AppExecutors.diskIO().execute(() -> {
                    WordStore.deleteCard(this, cardId);
                    runOnUiThread(() -> {
                        Toast.makeText(this, R.string.card_deleted, Toast.LENGTH_SHORT).show();
                        finish();
                    });
                }))
                .show();
    }
}
