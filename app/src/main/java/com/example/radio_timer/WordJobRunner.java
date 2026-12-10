package com.example.radio_timer;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import org.json.JSONException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tur 6: YZ iş sırasını işler (networkIO thread'i, tek seferde tek döngü). Tetik: iş eklenince, uygulama
 * öne gelince, anahtar kaydedilince. Kota dolarsa ({@link AiException.Kind#QUOTA}) bir sonraki Pasifik gece
 * yarısına kadar istek gönderilmez; ağ yoksa iş 5 dk ertelenir; anahtar geçersizse işler bekler.
 */
public final class WordJobRunner {
    private static final String TAG = "WordJobRunner";
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    private static final long RETRY_DELAY_MS = 5 * 60 * 1000L;
    private static final int MAX_ATTEMPTS = 4;
    /** Biten/başarısız işlerin saklanma süresi (bölüm işi "bir kez" kuralı için 60 gün). */
    private static final long JOB_KEEP_MS = 60L * 24 * 60 * 60 * 1000;

    public static final String ERROR_QUOTA = "quota";
    public static final String ERROR_BAD_KEY = "bad_key";
    /** Google bu anahtarın projesinde ücretsiz katmanı kapattı (anahtar geçerli). */
    public static final String ERROR_PROJECT = "project";
    public static final String ERROR_NETWORK = "network";

    /** Test/başka sağlayıcı için değiştirilebilir. */
    static CardAiProvider provider = new GeminiClient();

    private WordJobRunner() {}

    public static void kick(@NonNull Context context) {
        final Context app = context.getApplicationContext();
        if (!RUNNING.compareAndSet(false, true)) return;
        AppExecutors.networkIO().execute(() -> {
            try {
                runLoop(app);
            } catch (RuntimeException e) {
                Log.w(TAG, "İş döngüsü hatası", e);
            } finally {
                RUNNING.set(false);
            }
        });
    }

    @WorkerThread
    private static void runLoop(@NonNull Context app) {
        PreferenceHelper prefs = new PreferenceHelper(app);
        WordDao dao = WordStore.dao(app);
        dao.pruneJobs(System.currentTimeMillis() - JOB_KEEP_MS);
        while (true) {
            if (!prefs.isAiCardsEnabled()) return;
            String key = ApiKeyStore.load(app);
            if (key == null) return;
            long now = System.currentTimeMillis();
            if (prefs.getAiBlockedUntil() > now) return;
            AiJob job = dao.nextJob(now);
            if (job == null) return;
            try {
                process(app, prefs, dao, job, key);
                prefs.setAiLastError(null);
            } catch (AiException e) {
                Log.w(TAG, "İş " + job.type + " başarısız: " + e.kind + " · " + e.getMessage());
                boolean stop = handleFailure(app, prefs, dao, job, e);
                WordStore.notifyChanged();
                if (stop) return;
            }
            WordStore.notifyChanged();
        }
    }

    /** true: döngü dursun. */
    private static boolean handleFailure(Context app, PreferenceHelper prefs, WordDao dao, AiJob job, AiException e) {
        long now = System.currentTimeMillis();
        job.lastError = e.kind.name();
        switch (e.kind) {
            case QUOTA:
                prefs.setAiBlockedUntil(AiQuota.nextResetMillis(now) + 60_000L);
                prefs.setAiLastError(ERROR_QUOTA);
                dao.updateJob(job);
                return true;
            case PROJECT:
                prefs.setAiLastError(ERROR_PROJECT);
                dao.updateJob(job);
                return true;
            case BAD_KEY:
            case NO_KEY:
                prefs.setAiLastError(ERROR_BAD_KEY);
                dao.updateJob(job);
                return true;
            case NETWORK:
            case SERVER:
                job.attempts++;
                job.notBefore = now + RETRY_DELAY_MS;
                if (e.kind == AiException.Kind.NETWORK) prefs.setAiLastError(ERROR_NETWORK);
                if (job.attempts >= MAX_ATTEMPTS * 3) fail(dao, job);
                else dao.updateJob(job);
                return true;
            case BAD_RESPONSE:
                job.attempts++;
                if (job.attempts >= MAX_ATTEMPTS) fail(dao, job);
                else dao.updateJob(job);
                return false;
            default:
                fail(dao, job);
                return false;
        }
    }

    private static void fail(WordDao dao, AiJob job) {
        job.status = AiJob.STATUS_FAILED;
        dao.updateJob(job);
        if (AiJob.TYPE_CARD.equals(job.type)) {
            WordCard card = dao.card(job.cardId);
            if (card != null && card.contentStatus == WordCard.CONTENT_PENDING) {
                card.contentStatus = WordCard.CONTENT_FAILED;
                dao.updateCard(card);
            }
        }
    }

    private static void done(WordDao dao, AiJob job) {
        job.status = AiJob.STATUS_DONE;
        job.lastError = null;
        dao.updateJob(job);
    }

    @WorkerThread
    private static void process(Context app, PreferenceHelper prefs, WordDao dao, AiJob job, String key)
            throws AiException {
        switch (job.type) {
            case AiJob.TYPE_EPISODE:
                processEpisode(app, prefs, dao, job, key);
                break;
            case AiJob.TYPE_CARD:
                processCards(app, prefs, dao, key);
                break;
            case AiJob.TYPE_SECTION:
                processSection(app, prefs, dao, job, key);
                break;
            default:
                fail(dao, job);
        }
    }

    private static CardAiProvider.Reply ask(Context app, PreferenceHelper prefs, String key, String user,
                                            org.json.JSONObject schema) throws AiException {
        String system = CardPrompts.system(prefs.getUserLevel(), prefs.getCardNotes());
        prefs.addAiUsage(System.currentTimeMillis());
        CardAiProvider.Reply reply = provider.generateJson(key, system, user, schema);
        prefs.setAiLastModel(reply.model);
        return reply;
    }

    // ===== bölüm sonu: seç + yaz

    private static void processEpisode(Context app, PreferenceHelper prefs, WordDao dao, AiJob job, String key)
            throws AiException {
        final String episodeId = job.episodeId;
        Transcript t = null;
        if (episodeId != null) {
            try {
                t = AppExecutors.diskIO().submit(() -> PodcastStore.loadTranscript(app, episodeId)).get();
            } catch (Exception e) {
                Log.w(TAG, "Metin okunamadı", e);
            }
        }
        if (t == null || t.paragraphs.isEmpty()) {
            job.lastError = "no_transcript";
            fail(dao, job);
            return;
        }
        List<String> texts = new ArrayList<>();
        for (Transcript.Paragraph p : t.paragraphs) {
            texts.add(p.speaker != null && !p.heading ? p.speaker + ": " + p.text : p.text);
        }
        PodcastShow show = PodcastCatalog.find(job.showId);
        String showTitle = show != null ? show.title : "Podcast";
        String user = CardPrompts.episodeRequest(showTitle, job.episodeTitle, texts,
                dao.recentLemmas(CardPrompts.KNOWN_LIST_LIMIT), CardPrompts.EPISODE_MAX_ITEMS);
        CardAiProvider.Reply reply = ask(app, prefs, key, user, CardPrompts.itemsSchema());
        List<CardJson.Draft> drafts;
        try {
            drafts = CardJson.parseItems(reply.json);
        } catch (JSONException e) {
            throw new AiException(AiException.Kind.BAD_RESPONSE, "Kart listesi ayrıştırılamadı", e);
        }
        final Transcript transcript = t;
        final long now = System.currentTimeMillis();
        AppDatabase db = AppDatabase.getInstance(app);
        db.runInTransaction(() -> {
            int added = 0;
            for (CardJson.Draft d : drafts) {
                if (added >= CardPrompts.EPISODE_MAX_ITEMS) break;
                long startMs = -1L;
                String sentence = d.sentence;
                if (d.paragraph >= 0 && d.paragraph < transcript.paragraphs.size()) {
                    Transcript.Paragraph p = transcript.paragraphs.get(d.paragraph);
                    if (transcript.isSynced()) startMs = p.startMs;
                    if (sentence.isEmpty()) sentence = p.text;
                }
                WordCard existing = dao.cardByLemma(d.lemma);
                if (existing != null) {
                    if (dao.contextCount(existing.id, episodeId) == 0) {
                        dao.insertContext(WordStore.context(existing.id, job.showId, episodeId, job.episodeTitle,
                                startMs, sentence, now));
                    }
                    continue;
                }
                WordCard card = new WordCard();
                card.lemma = d.lemma;
                card.display = d.display;
                card.pos = emptyToNull(d.pos);
                card.ipa = emptyToNull(d.ipa);
                card.state = WordCard.STATE_INBOX;
                card.contentStatus = WordCard.CONTENT_READY;
                card.source = WordCard.SOURCE_EPISODE;
                card.createdAt = now;
                long id = dao.insertCard(card);
                if (id <= 0) continue;
                dao.insertContext(WordStore.context(id, job.showId, episodeId, job.episodeTitle, startMs, sentence, now));
                putAll(dao, id, d, reply.model);
                added++;
            }
            done(dao, job);
        });
    }

    // ===== elle eklenenler: bekleyenler tek istekte

    private static void processCards(Context app, PreferenceHelper prefs, WordDao dao, String key)
            throws AiException {
        List<AiJob> jobs = dao.pendingCardJobs(System.currentTimeMillis(), CardPrompts.MANUAL_BATCH);
        List<String[]> items = new ArrayList<>();
        List<AiJob> used = new ArrayList<>();
        for (AiJob j : jobs) {
            WordCard card = dao.card(j.cardId);
            if (card == null) {
                done(dao, j);
                continue;
            }
            List<CardContext> xs = dao.contexts(card.id);
            String sentence = xs.isEmpty() ? "" : xs.get(0).sentence;
            items.add(new String[]{card.display, sentence});
            used.add(j);
        }
        if (used.isEmpty()) return;
        CardAiProvider.Reply reply;
        List<CardJson.Draft> drafts;
        try {
            reply = ask(app, prefs, key, CardPrompts.manualRequest(items), CardPrompts.itemsSchema());
            drafts = CardJson.parseItems(reply.json);
        } catch (JSONException e) {
            for (AiJob j : used) j.attempts++;
            throw new AiException(AiException.Kind.BAD_RESPONSE, "Kartlar ayrıştırılamadı", e);
        }
        Map<Integer, CardJson.Draft> byIndex = new HashMap<>();
        for (int i = 0; i < drafts.size(); i++) {
            CardJson.Draft d = drafts.get(i);
            int idx = d.index >= 0 && d.index < used.size() ? d.index : i;
            if (!byIndex.containsKey(idx)) byIndex.put(idx, d);
        }
        final String model = reply.model;
        AppDatabase db = AppDatabase.getInstance(app);
        db.runInTransaction(() -> {
            for (int i = 0; i < used.size(); i++) {
                AiJob j = used.get(i);
                CardJson.Draft d = byIndex.get(i);
                if (d == null) {
                    j.attempts++;
                    if (j.attempts >= MAX_ATTEMPTS) fail(dao, j);
                    else dao.updateJob(j);
                    continue;
                }
                applyManualDraft(app, dao, j.cardId, d, model);
                done(dao, j);
            }
        });
    }

    private static void applyManualDraft(Context app, WordDao dao, long cardId, CardJson.Draft d, String model) {
        WordCard card = dao.card(cardId);
        if (card == null) return;
        WordCard other = dao.cardByLemma(d.lemma);
        if (other != null && other.id != card.id) {
            // Aynı kelime başka biçimde zaten var (ran → run): bağlamlar ona taşınır, bu kart silinir.
            dao.moveContexts(card.id, other.id);
            dao.deleteContents(card.id);
            dao.deleteCardRow(card.id);
            if (other.state == WordCard.STATE_INBOX || other.state == WordCard.STATE_KNOWN) {
                WordStore.scheduleIntro(dao, other, new PreferenceHelper(app).getDailyNewCards(), DateKeys.today());
                dao.updateCard(other);
            }
            return;
        }
        card.lemma = d.lemma;
        card.display = d.display;
        card.pos = emptyToNull(d.pos);
        card.ipa = emptyToNull(d.ipa);
        card.contentStatus = WordCard.CONTENT_READY;
        dao.updateCard(card);
        putAll(dao, card.id, d, model);
    }

    private static void putAll(WordDao dao, long cardId, CardJson.Draft d, String model) {
        WordStore.putSection(dao, cardId, CardContent.SECTION_MEANING, d.meaningJson, false, null, model);
        WordStore.putSection(dao, cardId, CardContent.SECTION_MNEMONIC, d.mnemonicJson, false, null, model);
        WordStore.putSection(dao, cardId, CardContent.SECTION_EXAMPLES, d.examplesJson, false, null, model);
        WordStore.putSection(dao, cardId, CardContent.SECTION_FAMILY, d.familyJson, false, null, model);
        WordStore.putSection(dao, cardId, CardContent.SECTION_ORIGIN, d.originJson, false, null, model);
        WordStore.putSection(dao, cardId, CardContent.SECTION_USAGE, d.usageJson, false, null, model);
    }

    // ===== tek bölüm

    private static void processSection(Context app, PreferenceHelper prefs, WordDao dao, AiJob job, String key)
            throws AiException {
        WordCard card = dao.card(job.cardId);
        String section = job.section != null ? job.section : CardContent.SECTION_MEANING;
        if (card == null) {
            done(dao, job);
            return;
        }
        List<CardContext> xs = dao.contexts(card.id);
        String sentence = xs.isEmpty() ? "" : xs.get(0).sentence;
        String current = null;
        for (CardContent x : dao.currentContents(card.id)) {
            if (section.equals(x.section)) current = x.json;
        }
        CardAiProvider.Reply reply = ask(app, prefs, key,
                CardPrompts.sectionRequest(section, card.display, sentence, current, job.note),
                CardPrompts.sectionSchema(section));
        final String json;
        try {
            json = CardJson.parseSection(section, reply.json);
        } catch (JSONException e) {
            throw new AiException(AiException.Kind.BAD_RESPONSE, "Bölüm ayrıştırılamadı", e);
        }
        AppDatabase.getInstance(app).runInTransaction(() -> {
            WordStore.putSection(dao, card.id, section, json, false, job.note, reply.model);
            done(dao, job);
        });
    }

    @Nullable
    private static String emptyToNull(@Nullable String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }
}
