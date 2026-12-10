package com.example.radio_timer;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Tur 6: gelen kutusu. Bildiklerini "Biliyorum" ile ele, gerisi tek dokunuşla deftere geçer. */
public class InboxActivity extends AppCompatActivity {
    private static final String STATE_KNOWN = "known_ids";

    @Nullable private String appliedPalette;
    private final List<Row> rows = new ArrayList<>();
    private final Set<Long> known = new HashSet<>();
    private Adapter adapter;
    private Button addButton;
    private View empty;
    private View list;
    private View intro;
    private View bottom;
    private boolean saving;

    static final class Row {
        final WordCard card;
        final String meaning;
        final String sentence;

        Row(WordCard card, String meaning, String sentence) {
            this.card = card;
            this.meaning = meaning;
            this.sentence = sentence;
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        appliedPalette = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        WordUi.enableEdgeToEdge(this);
        setContentView(R.layout.activity_inbox);
        WordUi.setUp(this);
        if (savedInstanceState != null) {
            long[] ids = savedInstanceState.getLongArray(STATE_KNOWN);
            if (ids != null) for (long id : ids) known.add(id);
        }
        empty = findViewById(R.id.inboxEmpty);
        intro = findViewById(R.id.inboxIntro);
        bottom = findViewById(R.id.wordBottomBar);
        RecyclerView rv = findViewById(R.id.inboxList);
        list = rv;
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new Adapter();
        rv.setAdapter(adapter);
        addButton = findViewById(R.id.inboxAdd);
        addButton.setOnClickListener(v -> commit());
        TextView note = findViewById(R.id.inboxLimitNote);
        note.setText(getString(R.string.inbox_limit_note, new PreferenceHelper(this).getDailyNewCards()));
        findViewById(R.id.inboxGoNotebook).setOnClickListener(v -> {
            startActivity(new Intent(this, NotebookActivity.class));
            finish();
        });
        WordStore.changes().observe(this, n -> {
            if (!saving) load();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ThemeHelper.needsRecreate(this, appliedPalette)) recreate();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        long[] ids = new long[known.size()];
        int i = 0;
        for (long id : known) ids[i++] = id;
        out.putLongArray(STATE_KNOWN, ids);
    }

    private void load() {
        AppExecutors.diskIO().execute(() -> {
            WordDao dao = WordStore.dao(this);
            List<Row> out = new ArrayList<>();
            for (WordCard c : dao.inbox()) {
                String meaning = "";
                for (CardContent x : dao.currentContents(c.id)) {
                    if (CardContent.SECTION_MEANING.equals(x.section)) meaning = CardJson.meaning(x.json);
                }
                List<CardContext> xs = dao.contexts(c.id);
                out.add(new Row(c, meaning, xs.isEmpty() ? "" : xs.get(0).sentence));
            }
            runOnUiThread(() -> {
                if (isFinishing()) return;
                rows.clear();
                rows.addAll(out);
                Set<Long> present = new HashSet<>();
                for (Row r : rows) present.add(r.card.id);
                known.retainAll(present);
                adapter.notifyDataSetChanged();
                render();
            });
        });
    }

    private void render() {
        boolean none = rows.isEmpty();
        empty.setVisibility(none ? View.VISIBLE : View.GONE);
        list.setVisibility(none ? View.GONE : View.VISIBLE);
        intro.setVisibility(none ? View.GONE : View.VISIBLE);
        bottom.setVisibility(none ? View.GONE : View.VISIBLE);
        androidx.core.view.ViewCompat.requestApplyInsets(findViewById(R.id.wordRoot));
        int keep = rows.size() - known.size();
        if (keep > 0) {
            addButton.setText(getResources().getQuantityString(R.plurals.inbox_add, keep, keep));
        } else {
            addButton.setText(R.string.inbox_only_known);
        }
    }

    private void commit() {
        if (saving || rows.isEmpty()) return;
        saving = true;
        final List<Long> keep = new ArrayList<>();
        final List<Long> knownIds = new ArrayList<>();
        for (Row r : rows) {
            if (known.contains(r.card.id)) knownIds.add(r.card.id);
            else keep.add(r.card.id);
        }
        AppExecutors.diskIO().execute(() -> {
            WordStore.resolveInbox(this, keep, knownIds);
            runOnUiThread(() -> {
                if (!keep.isEmpty()) {
                    Toast.makeText(this, getResources().getQuantityString(R.plurals.inbox_done, keep.size(),
                            keep.size()), Toast.LENGTH_SHORT).show();
                }
                finish();
            });
        });
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_inbox_word, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Row r = rows.get(position);
            boolean isKnown = known.contains(r.card.id);
            android.content.Context c = h.itemView.getContext();
            h.word.setText(r.card.pos != null ? c.getString(R.string.inbox_word_pos, r.card.display, r.card.pos)
                    : r.card.display);
            h.meaning.setText(r.meaning);
            h.meaning.setVisibility(r.meaning.isEmpty() ? View.GONE : View.VISIBLE);
            h.context.setText(r.sentence.isEmpty() ? "" : c.getString(R.string.quoted_sentence, r.sentence));
            h.context.setVisibility(r.sentence.isEmpty() ? View.GONE : View.VISIBLE);
            h.itemView.setAlpha(isKnown ? 0.5f : 1f);
            h.known.setText(isKnown ? R.string.inbox_known_undo : R.string.inbox_known);
            h.known.setContentDescription(getString(isKnown ? R.string.inbox_known_undo : R.string.inbox_known)
                    + ": " + r.card.display);
            h.known.setOnClickListener(v -> {
                if (!known.remove(r.card.id)) known.add(r.card.id);
                notifyItemChanged(h.getBindingAdapterPosition());
                render();
            });
            h.body.setOnClickListener(v -> startActivity(CardActivity.intent(InboxActivity.this, r.card.id)));
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView word, meaning, context;
        final MaterialButton known;
        final View body;

        Holder(@NonNull View v) {
            super(v);
            word = v.findViewById(R.id.inboxWord);
            meaning = v.findViewById(R.id.inboxMeaning);
            context = v.findViewById(R.id.inboxContext);
            known = v.findViewById(R.id.inboxKnown);
            body = v.findViewById(R.id.inboxItemBody);
        }
    }
}
