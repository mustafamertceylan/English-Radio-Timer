package com.example.radio_timer;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Tur 6: kelime defteri (öğrenilen + öğrenilmekte olan). Sıralama ve filtre FAB menüsünde, oturum içinde. */
public class NotebookActivity extends AppCompatActivity {
    private static final String STATE_SORT = "sort";
    private static final String STATE_HARD = "hard";
    private static final String STATE_HIDE = "hide_learned";
    private static final int SORT_DUE = 0, SORT_NEW = 1, SORT_AZ = 2;
    private static final int M_SORT_DUE = 1, M_SORT_NEW = 2, M_SORT_AZ = 3, M_HARD = 4, M_HIDE = 5;

    @Nullable private String appliedPalette;
    private int sort = SORT_DUE;
    private boolean onlyHard;
    private boolean hideLearned;
    private final List<Row> all = new ArrayList<>();
    private final List<Row> shown = new ArrayList<>();
    private int dueCount;
    private int inboxCount;
    private Adapter adapter;

    static final class Row {
        final WordCard card;
        final String meaning;

        Row(WordCard card, String meaning) {
            this.card = card;
            this.meaning = meaning;
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        appliedPalette = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        WordUi.enableEdgeToEdge(this);
        setContentView(R.layout.activity_notebook);
        WordUi.setUp(this);
        if (savedInstanceState != null) {
            sort = savedInstanceState.getInt(STATE_SORT, SORT_DUE);
            onlyHard = savedInstanceState.getBoolean(STATE_HARD);
            hideLearned = savedInstanceState.getBoolean(STATE_HIDE);
        }
        RecyclerView rv = findViewById(R.id.notebookList);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new Adapter();
        rv.setAdapter(adapter);
        findViewById(R.id.notebookFab).setOnClickListener(this::showOptions);
        WordStore.changes().observe(this, n -> load());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ThemeHelper.needsRecreate(this, appliedPalette)) {
            recreate();
            return;
        }
        if (!all.isEmpty() || adapter.getItemCount() > 0) load(); // gün değişmiş olabilir
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_SORT, sort);
        out.putBoolean(STATE_HARD, onlyHard);
        out.putBoolean(STATE_HIDE, hideLearned);
    }

    private void load() {
        AppExecutors.diskIO().execute(() -> {
            WordDao dao = WordStore.dao(this);
            List<Row> out = new ArrayList<>();
            for (WordCard c : dao.notebook()) {
                String meaning = "";
                for (CardContent x : dao.currentContents(c.id)) {
                    if (CardContent.SECTION_MEANING.equals(x.section)) meaning = CardJson.meaning(x.json);
                }
                out.add(new Row(c, meaning));
            }
            int due = dao.dueCount(DateKeys.today());
            int inbox = dao.inboxCount();
            runOnUiThread(() -> {
                if (isFinishing()) return;
                all.clear();
                all.addAll(out);
                dueCount = due;
                inboxCount = inbox;
                apply();
            });
        });
    }

    private void apply() {
        shown.clear();
        for (Row r : all) {
            if (hideLearned && r.card.state == WordCard.STATE_LEARNED) continue;
            if (onlyHard && r.card.lapses == 0) continue;
            shown.add(r);
        }
        switch (sort) {
            case SORT_NEW:
                Collections.sort(shown, (a, b) -> Long.compare(b.card.id, a.card.id));
                break;
            case SORT_AZ:
                Collections.sort(shown, (a, b) -> a.card.display.toLowerCase(Locale.US)
                        .compareTo(b.card.display.toLowerCase(Locale.US)));
                break;
            default:
                Collections.sort(shown, (a, b) -> {
                    String da = a.card.dueDay != null ? a.card.dueDay : "9999";
                    String db = b.card.dueDay != null ? b.card.dueDay : "9999";
                    int c = da.compareTo(db);
                    return c != 0 ? c : a.card.display.compareToIgnoreCase(b.card.display);
                });
        }
        findViewById(R.id.notebookEmpty).setVisibility(all.isEmpty() && inboxCount == 0 ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }

    private String viewNote() {
        List<String> parts = new ArrayList<>();
        if (sort == SORT_NEW) parts.add(getString(R.string.notebook_sort_new));
        if (sort == SORT_AZ) parts.add(getString(R.string.notebook_sort_az));
        if (onlyHard) parts.add(getString(R.string.notebook_filter_hard));
        if (hideLearned) parts.add(getString(R.string.notebook_hide_learned));
        return parts.isEmpty() ? "" : getString(R.string.notebook_view_note, TextUtils.join(" · ", parts));
    }

    private void showOptions(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        Menu m = pm.getMenu();
        m.add(1, M_SORT_DUE, 0, R.string.notebook_sort_due).setChecked(sort == SORT_DUE);
        m.add(1, M_SORT_NEW, 1, R.string.notebook_sort_new).setChecked(sort == SORT_NEW);
        m.add(1, M_SORT_AZ, 2, R.string.notebook_sort_az).setChecked(sort == SORT_AZ);
        m.setGroupCheckable(1, true, true);
        m.add(2, M_HARD, 3, R.string.notebook_filter_hard).setCheckable(true).setChecked(onlyHard);
        m.add(3, M_HIDE, 4, R.string.notebook_hide_learned).setCheckable(true).setChecked(hideLearned);
        pm.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case M_SORT_DUE: sort = SORT_DUE; break;
                case M_SORT_NEW: sort = SORT_NEW; break;
                case M_SORT_AZ: sort = SORT_AZ; break;
                case M_HARD: onlyHard = !onlyHard; break;
                case M_HIDE: hideLearned = !hideLearned; break;
                default: return false;
            }
            apply();
            return true;
        });
        pm.show();
    }

    private static final int TYPE_HEADER = 0, TYPE_ROW = 1;

    private final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override
        public int getItemViewType(int position) {
            return position == 0 ? TYPE_HEADER : TYPE_ROW;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inf = LayoutInflater.from(parent.getContext());
            View v = inf.inflate(viewType == TYPE_HEADER ? R.layout.item_notebook_header : R.layout.item_notebook_word,
                    parent, false);
            return new RecyclerView.ViewHolder(v) {};
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            View v = h.itemView;
            if (position == 0) {
                boolean any = !all.isEmpty() || inboxCount > 0;
                v.setVisibility(any ? View.VISIBLE : View.GONE);
                v.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        any ? ViewGroup.LayoutParams.WRAP_CONTENT : 0));
                int learned = 0;
                for (Row r : all) if (r.card.state == WordCard.STATE_LEARNED) learned++;
                ((TextView) v.findViewById(R.id.nbSummary)).setText(getString(R.string.notebook_summary, all.size(), dueCount));
                TextView l = v.findViewById(R.id.nbLearned);
                l.setText(getString(R.string.notebook_learned, learned));
                l.setVisibility(learned > 0 ? View.VISIBLE : View.GONE);
                Button start = v.findViewById(R.id.nbStart);
                start.setVisibility(dueCount > 0 ? View.VISIBLE : View.GONE);
                start.setOnClickListener(b -> startActivity(new Intent(NotebookActivity.this, ReviewActivity.class)));
                Button inbox = v.findViewById(R.id.nbInbox);
                inbox.setVisibility(inboxCount > 0 ? View.VISIBLE : View.GONE);
                inbox.setText(getString(R.string.menu_inbox_count, inboxCount));
                inbox.setOnClickListener(b -> startActivity(new Intent(NotebookActivity.this, InboxActivity.class)));
                TextView note = v.findViewById(R.id.nbViewNote);
                String n = viewNote();
                note.setText(n);
                note.setVisibility(n.isEmpty() ? View.GONE : View.VISIBLE);
                return;
            }
            Row r = shown.get(position - 1);
            ((TextView) v.findViewById(R.id.nbWord)).setText(r.card.display);
            TextView meaning = v.findViewById(R.id.nbMeaning);
            meaning.setText(r.meaning);
            meaning.setVisibility(r.meaning.isEmpty() ? View.GONE : View.VISIBLE);
            ((TextView) v.findViewById(R.id.nbDue)).setText(WordUi.stateLabel(NotebookActivity.this, r.card));
            v.setOnClickListener(b -> startActivity(CardActivity.intent(NotebookActivity.this, r.card.id)));
        }

        @Override
        public int getItemCount() {
            return shown.size() + 1;
        }
    }
}
