package com.example.radio_timer;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputLayout;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Tur 6: Ayarlar'daki "Kelime kartları" kartı (anahtar, kullanım, günlük yeni kart, kart tercihleri). */
final class AiSettingsSection {
    private final AppCompatActivity activity;
    private final PreferenceHelper prefs;
    private final View showRow;
    private final View editRow;
    private final TextView keyStatus;
    private final EditText keyInput;
    private final TextView usage;
    private final TextView usageDesc;
    private final TextView status;
    private final ChipGroup notesGroup;

    AiSettingsSection(@NonNull AppCompatActivity a, @NonNull PreferenceHelper prefs) {
        this.activity = a;
        this.prefs = prefs;
        showRow = a.findViewById(R.id.aiKeyShowRow);
        editRow = a.findViewById(R.id.aiKeyEditRow);
        keyStatus = a.findViewById(R.id.aiKeyStatus);
        keyInput = a.findViewById(R.id.aiKeyInput);
        usage = a.findViewById(R.id.aiUsage);
        usageDesc = a.findViewById(R.id.aiUsageDesc);
        status = a.findViewById(R.id.aiStatus);
        notesGroup = a.findViewById(R.id.aiNotesGroup);

        MaterialSwitch sw = a.findViewById(R.id.aiSwitch);
        sw.setChecked(prefs.isAiCardsEnabled());
        sw.setOnCheckedChangeListener((b, on) -> {
            prefs.setAiCardsEnabled(on);
            if (on) WordJobRunner.kick(a);
        });
        ((TextView) a.findViewById(R.id.aiProvider)).setText(
                a.getString(R.string.card_meta, a.getString(R.string.ai_provider), a.getString(R.string.ai_provider_value)));

        a.findViewById(R.id.aiKeyChange).setOnClickListener(v -> showEdit(true));
        a.findViewById(R.id.aiKeyRemove).setOnClickListener(v -> {
            ApiKeyStore.save(a, null);
            prefs.setAiLastError(null);
            Toast.makeText(a, R.string.ai_key_removed, Toast.LENGTH_SHORT).show();
            refresh();
        });
        a.findViewById(R.id.aiKeySave).setOnClickListener(v -> saveKey());

        ChipGroup daily = a.findViewById(R.id.aiDailyChips);
        int current = prefs.getDailyNewCards();
        for (int n : PreferenceHelper.DAILY_NEW_CARD_CHOICES) {
            Chip chip = new Chip(a, null, com.google.android.material.R.attr.chipStyle);
            chip.setId(View.generateViewId());
            chip.setText(String.valueOf(n));
            chip.setCheckable(true);
            chip.setChecked(n == current);
            chip.setOnClickListener(v -> prefs.setDailyNewCards(n));
            daily.addView(chip);
        }
        a.findViewById(R.id.aiNotesAdd).setOnClickListener(v -> addNote());
        renderNotes();
        refresh();
    }

    /** Anahtar durumu, kullanım ve son hata (onResume'da da çağrılır). */
    void refresh() {
        Activity a = activity;
        final android.content.Context app = a.getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            String key = ApiKeyStore.load(app);
            int pending = WordStore.dao(app).pendingJobCount();
            a.runOnUiThread(() -> {
                if (a.isFinishing()) return;
                boolean has = key != null;
                if (editRow.getVisibility() != View.VISIBLE || has) {
                    showEdit(!has);
                }
                keyStatus.setText(has ? ApiKeyStore.masked(key) : a.getString(R.string.ai_key_none));
                long now = System.currentTimeMillis();
                usage.setText(a.getString(R.string.ai_usage, prefs.getAiUsageToday(now),
                        AiQuota.ESTIMATED_DAILY_REQUESTS));
                String reset = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(AiQuota.nextResetMillis(now)));
                String desc = a.getString(R.string.ai_usage_desc, reset);
                String model = prefs.getAiLastModel();
                if (model != null) desc += "\n" + a.getString(R.string.ai_model, model);
                if (pending > 0) desc += "\n" + a.getString(R.string.ai_pending_jobs, pending);
                usageDesc.setText(desc);
                String err = prefs.getAiLastError();
                String msg = null;
                if (WordJobRunner.ERROR_QUOTA.equals(err) && prefs.getAiBlockedUntil() > now) {
                    msg = a.getString(R.string.ai_error_quota, DateFormat.getTimeInstance(DateFormat.SHORT)
                            .format(new Date(prefs.getAiBlockedUntil())));
                } else if (WordJobRunner.ERROR_PROJECT.equals(err) && has) {
                    msg = a.getString(R.string.ai_error_project);
                } else if (WordJobRunner.ERROR_BAD_KEY.equals(err) && has) {
                    msg = a.getString(R.string.ai_error_bad_key);
                } else if (WordJobRunner.ERROR_NETWORK.equals(err) && pending > 0) {
                    msg = a.getString(R.string.ai_error_network);
                }
                status.setText(msg);
                status.setVisibility(msg != null ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void showEdit(boolean edit) {
        editRow.setVisibility(edit ? View.VISIBLE : View.GONE);
        showRow.setVisibility(edit ? View.GONE : View.VISIBLE);
        if (!edit) keyInput.setText(null);
    }

    private void saveKey() {
        String k = keyInput.getText() != null ? keyInput.getText().toString().trim() : "";
        if (k.isEmpty()) return;
        boolean ok = ApiKeyStore.save(activity, k);
        if (!ok) return;
        prefs.setAiLastError(null);
        prefs.setAiBlockedUntil(0L);
        keyInput.setText(null);
        InputMethodManager imm = (InputMethodManager) activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(keyInput.getWindowToken(), 0);
        Toast.makeText(activity, R.string.ai_key_saved, Toast.LENGTH_SHORT).show();
        showEdit(false);
        AppExecutors.diskIO().execute(() -> {
            WordStore.dao(activity).releaseDeferredJobs();
            WordJobRunner.kick(activity);
        });
        refresh();
    }

    private void renderNotes() {
        notesGroup.removeAllViews();
        List<String> notes = prefs.getCardNotes();
        for (String n : notes) {
            Chip chip = new Chip(activity, null, com.google.android.material.R.attr.chipStyle);
            chip.setText(n);
            chip.setCloseIconVisible(true);
            chip.setCloseIconContentDescription(activity.getString(R.string.ai_notes_remove, n));
            chip.setOnCloseIconClickListener(v -> {
                List<String> rest = new ArrayList<>(prefs.getCardNotes());
                rest.remove(n);
                prefs.setCardNotes(rest);
                renderNotes();
            });
            notesGroup.addView(chip);
        }
        notesGroup.setVisibility(notes.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void addNote() {
        View content = LayoutInflater.from(activity).inflate(R.layout.dialog_text_input, null);
        EditText input = content.findViewById(R.id.inputText);
        ((TextInputLayout) content.findViewById(R.id.inputLayout)).setHint(R.string.ai_notes_add_hint);
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.ai_notes_add_title)
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String t = input.getText() != null ? input.getText().toString().trim() : "";
                    if (t.isEmpty()) return;
                    List<String> notes = new ArrayList<>(prefs.getCardNotes());
                    if (!notes.contains(t)) notes.add(t);
                    prefs.setCardNotes(notes);
                    renderNotes();
                })
                .show();
    }
}
