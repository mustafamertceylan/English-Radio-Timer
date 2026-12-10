package com.example.radio_timer;

import android.graphics.Typeface;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tur 6: günlük tekrar. Ön yüz kelime + yakalandığı cümle; "Cevabı göster" arka yüzü açar; üç not
 * ({@link ReviewLadder}). Kuyruk açılışta bir kez yüklenir; döndürmede konum korunur.
 */
public class ReviewActivity extends AppCompatActivity {
    private static final String STATE_IDS = "ids";
    private static final String STATE_POS = "pos";
    private static final String STATE_REVEALED = "revealed";
    private static final String STATE_GOOD = "good";

    @Nullable private String appliedPalette;
    private long[] ids = new long[0];
    private int pos;
    private boolean revealed;
    private int goodCount;
    @Nullable private WordStore.CardView current;
    private CardBackBinder back;
    private MaterialToolbar toolbar;
    private LinearProgressIndicator progress;
    @Nullable private TextToSpeech tts;
    private boolean ttsReady;
    private boolean grading;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        appliedPalette = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        WordUi.enableEdgeToEdge(this);
        setContentView(R.layout.activity_review);
        toolbar = WordUi.setUp(this);
        progress = findViewById(R.id.reviewProgress);
        back = new CardBackBinder(findViewById(R.id.reviewBack), false, null);
        findViewById(R.id.reviewReveal).setOnClickListener(v -> {
            revealed = true;
            render();
        });
        findViewById(R.id.gradeAgain).setOnClickListener(v -> grade(ReviewLadder.AGAIN));
        findViewById(R.id.gradeHard).setOnClickListener(v -> grade(ReviewLadder.HARD));
        findViewById(R.id.gradeGood).setOnClickListener(v -> grade(ReviewLadder.GOOD));
        findViewById(R.id.reviewDoneClose).setOnClickListener(v -> finish());
        findViewById(R.id.reviewEdit).setOnClickListener(v -> {
            if (current != null) startActivity(CardActivity.intent(this, current.card.id));
        });
        findViewById(R.id.frontSay).setOnClickListener(v -> {
            if (current != null) speak(current.card.display);
        });
        findViewById(R.id.frontListen).setOnClickListener(v -> {
            CardContext x = current != null ? current.firstContext() : null;
            if (x != null) speak(x.sentence);
        });
        tts = new TextToSpeech(getApplicationContext(), status -> {
            if (status == TextToSpeech.SUCCESS && tts != null) {
                int r = tts.setLanguage(Locale.US);
                ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED;
                runOnUiThread(this::renderTtsButtons);
            }
        });

        if (savedInstanceState != null && savedInstanceState.getLongArray(STATE_IDS) != null) {
            ids = savedInstanceState.getLongArray(STATE_IDS);
            pos = savedInstanceState.getInt(STATE_POS);
            revealed = savedInstanceState.getBoolean(STATE_REVEALED);
            goodCount = savedInstanceState.getInt(STATE_GOOD);
            loadCurrent();
        } else {
            AppExecutors.diskIO().execute(() -> {
                List<WordCard> due = WordStore.dao(this).due(DateKeys.today());
                long[] out = new long[due.size()];
                for (int i = 0; i < out.length; i++) out[i] = due.get(i).id;
                runOnUiThread(() -> {
                    ids = out;
                    pos = 0;
                    loadCurrent();
                });
            });
        }
        // Kart ayrıntısında düzenleme yapılırsa açık kartı yenile.
        WordStore.changes().observe(this, n -> {
            if (current != null && !grading) loadCurrent();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ThemeHelper.needsRecreate(this, appliedPalette)) recreate();
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.shutdown();
            tts = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putLongArray(STATE_IDS, ids);
        out.putInt(STATE_POS, pos);
        out.putBoolean(STATE_REVEALED, revealed);
        out.putInt(STATE_GOOD, goodCount);
    }

    private void loadCurrent() {
        if (pos >= ids.length) {
            current = null;
            render();
            return;
        }
        final long id = ids[pos];
        AppExecutors.diskIO().execute(() -> {
            WordStore.CardView v = WordStore.load(this, id);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (v == null) { // silinmiş kart: atla
                    pos++;
                    revealed = false;
                    loadCurrent();
                    return;
                }
                boolean changedCard = current == null || current.card.id != v.card.id;
                current = v;
                if (changedCard) back.resetTip();
                render();
            });
        });
    }

    private void render() {
        boolean done = current == null || pos >= ids.length;
        findViewById(R.id.reviewScroll).setVisibility(done ? View.GONE : View.VISIBLE);
        findViewById(R.id.reviewDone).setVisibility(done ? View.VISIBLE : View.GONE);
        findViewById(R.id.wordBottomBar).setVisibility(done ? View.GONE : View.VISIBLE);
        androidx.core.view.ViewCompat.requestApplyInsets(findViewById(R.id.wordRoot));
        progress.setVisibility(done ? View.INVISIBLE : View.VISIBLE);
        if (done) {
            toolbar.setSubtitle(null);
            TextView title = findViewById(R.id.reviewDoneTitle);
            TextView text = findViewById(R.id.reviewDoneText);
            if (ids.length == 0) {
                title.setText(R.string.review_none_title);
                text.setText(R.string.review_none_text);
            } else {
                title.setText(R.string.review_done_title);
                text.setText(getString(R.string.review_done_text, ids.length, goodCount));
            }
            return;
        }
        toolbar.setSubtitle(getString(R.string.review_counter, pos + 1, ids.length));
        progress.setProgress(ids.length == 0 ? 0 : (pos * 100) / ids.length);
        WordCard card = current.card;
        ((TextView) findViewById(R.id.frontWord)).setText(card.display);
        TextView meta = findViewById(R.id.frontMeta);
        String m = WordUi.meta(card);
        meta.setText(m);
        meta.setVisibility(m.isEmpty() ? View.GONE : View.VISIBLE);
        CardContext x = current.firstContext();
        TextView sentence = findViewById(R.id.frontSentence);
        if (x != null && !x.sentence.isEmpty()) {
            sentence.setText(highlight(x.sentence, card.display));
            sentence.setVisibility(View.VISIBLE);
        } else {
            sentence.setVisibility(View.GONE);
        }
        renderTtsButtons();

        boolean ready = card.contentStatus == WordCard.CONTENT_READY && !current.sections.isEmpty();
        View backView = findViewById(R.id.reviewBack);
        backView.setVisibility(revealed && ready ? View.VISIBLE : View.GONE);
        findViewById(R.id.frontPending).setVisibility(revealed && !ready ? View.VISIBLE : View.GONE);
        if (revealed && ready) back.bind(current);
        findViewById(R.id.reviewEdit).setVisibility(revealed ? View.VISIBLE : View.GONE);
        findViewById(R.id.reviewThink).setVisibility(revealed ? View.GONE : View.VISIBLE);
        findViewById(R.id.reviewReveal).setVisibility(revealed ? View.GONE : View.VISIBLE);
        findViewById(R.id.reviewGrades).setVisibility(revealed ? View.VISIBLE : View.GONE);
        findViewById(R.id.reviewLadder).setVisibility(revealed ? View.VISIBLE : View.GONE);
        if (revealed) {
            gradeLabel(R.id.gradeAgain, R.string.review_again, card.step, ReviewLadder.AGAIN);
            gradeLabel(R.id.gradeHard, R.string.review_hard, card.step, ReviewLadder.HARD);
            gradeLabel(R.id.gradeGood, R.string.review_good, card.step, ReviewLadder.GOOD);
        }
    }

    private void renderTtsButtons() {
        CardContext x = current != null ? current.firstContext() : null;
        findViewById(R.id.frontSay).setVisibility(ttsReady ? View.VISIBLE : View.GONE);
        Button listen = findViewById(R.id.frontListen);
        listen.setText(R.string.review_listen_tts);
        listen.setVisibility(ttsReady && x != null && !x.sentence.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void gradeLabel(int id, int labelRes, int step, int grade) {
        ReviewLadder.Result r = ReviewLadder.grade(step, grade);
        String when = r.learned ? getString(R.string.review_learned)
                : r.days == 1 ? getString(R.string.review_tomorrow) : getString(R.string.review_in_days, r.days);
        Button b = findViewById(id);
        b.setText(getString(R.string.review_grade_label, getString(labelRes), when));
        b.setContentDescription(getString(R.string.review_grade_spoken, getString(labelRes), when));
    }

    private void grade(int grade) {
        if (current == null || grading) return;
        grading = true;
        final long id = current.card.id;
        if (grade == ReviewLadder.GOOD) goodCount++;
        AppExecutors.diskIO().execute(() -> {
            WordStore.grade(this, id, grade);
            runOnUiThread(() -> {
                grading = false;
                pos++;
                revealed = false;
                ((NestedScrollView) findViewById(R.id.reviewScroll)).scrollTo(0, 0);
                loadCurrent();
            });
        });
    }

    private void speak(@Nullable String text) {
        if (tts == null || !ttsReady || text == null || text.isEmpty()) return;
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "review");
    }

    /** Cümlede kelimeyi (ya da ilk 4 harfiyle başlayan biçimini) kalın yapar. */
    static CharSequence highlight(@NonNull String sentence, @NonNull String word) {
        SpannableString s = new SpannableString(sentence);
        String lower = sentence.toLowerCase(Locale.US);
        String w = word.toLowerCase(Locale.US).trim();
        int at = w.isEmpty() ? -1 : lower.indexOf(w);
        int len = w.length();
        if (at < 0 && w.length() >= 5) {
            String stem = w.substring(0, 4);
            at = lower.indexOf(stem);
            if (at >= 0) {
                int end = at;
                while (end < lower.length() && Character.isLetter(lower.charAt(end))) end++;
                len = end - at;
            }
        }
        if (at >= 0) s.setSpan(new StyleSpan(Typeface.BOLD), at, at + len, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }
}
