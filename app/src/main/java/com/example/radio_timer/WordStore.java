package com.example.radio_timer;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tur 6: kelime kartı işlemleri (yalnız diskIO / arka plan thread'inde). Gelen kutusu → defter geçişi günlük
 * yeni kart sınırıyla planlanır; notlama {@link ReviewLadder} ile; içerik sürümleri {@link CardContent}.
 * Her değişiklik {@link #changes()} sayacını artırır; ekranlar buna göre yeniden yükler.
 */
public final class WordStore {

    private static final MutableLiveData<Integer> CHANGES = new MutableLiveData<>(0);
    private static int changeCount = 0;

    private WordStore() {}

    /** Kartlar ya da iş sırası değişti (gözlemciler yeniden yükler). */
    public static LiveData<Integer> changes() {
        return CHANGES;
    }

    static synchronized void notifyChanged() {
        CHANGES.postValue(++changeCount);
    }

    static WordDao dao(Context c) {
        return AppDatabase.getInstance(c).wordDao();
    }

    // ===== planlama

    /** Kartı ilk tekrar gününe yerleştirir: yarından başlayarak günlük yeni kart sınırı dolmamış ilk gün. */
    @WorkerThread
    static void scheduleIntro(@NonNull WordDao dao, @NonNull WordCard card, int dailyLimit, @NonNull String today) {
        String day = DateKeys.addDays(today, 1);
        for (int i = 0; i < 366 && dao.introCountOn(day) >= Math.max(1, dailyLimit); i++) {
            day = DateKeys.addDays(day, 1);
        }
        card.state = WordCard.STATE_LEARNING;
        card.introDay = day;
        card.dueDay = day;
        card.step = 0;
        card.addedAt = System.currentTimeMillis();
    }

    // ===== elle ekleme (metin seçimi)

    /** Sonuç: kart kimliği ve kelime zaten defterde miydi. */
    public static final class AddResult {
        public final long cardId;
        public final boolean existed;
        @NonNull public final String display;

        AddResult(long cardId, boolean existed, @NonNull String display) {
            this.cardId = cardId;
            this.existed = existed;
            this.display = display;
        }
    }

    @WorkerThread
    @Nullable
    public static AddResult addManual(@NonNull Context c, @NonNull String word, @NonNull String sentence,
                                      @Nullable String showId, @Nullable String episodeId,
                                      @Nullable String episodeTitle, long startMs) {
        String lemma = CardJson.normalizeLemma(word);
        if (lemma.isEmpty()) return null;
        WordDao dao = dao(c);
        PreferenceHelper prefs = new PreferenceHelper(c);
        String today = DateKeys.today();
        long now = System.currentTimeMillis();
        AddResult result;
        AppDatabase db = AppDatabase.getInstance(c);
        db.beginTransaction();
        try {
            WordCard existing = dao.cardByLemma(lemma);
            if (existing != null) {
                if (episodeId == null || dao.contextCount(existing.id, episodeId) == 0) {
                    dao.insertContext(context(existing.id, showId, episodeId, episodeTitle, startMs, sentence, now));
                }
                if (existing.state == WordCard.STATE_INBOX || existing.state == WordCard.STATE_KNOWN) {
                    scheduleIntro(dao, existing, prefs.getDailyNewCards(), today);
                    dao.updateCard(existing);
                }
                result = new AddResult(existing.id, true, existing.display);
            } else {
                WordCard card = new WordCard();
                card.lemma = lemma;
                card.display = word.trim();
                card.source = WordCard.SOURCE_MANUAL;
                card.contentStatus = WordCard.CONTENT_PENDING;
                card.createdAt = now;
                scheduleIntro(dao, card, prefs.getDailyNewCards(), today);
                long id = dao.insertCard(card);
                dao.insertContext(context(id, showId, episodeId, episodeTitle, startMs, sentence, now));
                AiJob job = new AiJob();
                job.type = AiJob.TYPE_CARD;
                job.cardId = id;
                job.showId = showId;
                job.episodeId = episodeId;
                job.createdAt = now;
                dao.insertJob(job);
                result = new AddResult(id, false, card.display);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        notifyChanged();
        return result;
    }

    static CardContext context(long cardId, @Nullable String showId, @Nullable String episodeId,
                               @Nullable String title, long startMs, @NonNull String sentence, long now) {
        CardContext x = new CardContext();
        x.cardId = cardId;
        x.showId = showId;
        x.episodeId = episodeId;
        x.episodeTitle = title;
        x.startMs = startMs;
        x.sentence = sentence;
        x.createdAt = now;
        return x;
    }

    /** Kartı tamamen siler (bağlamlar, sürümler, bekleyen işler dahil). */
    @WorkerThread
    public static void deleteCard(@NonNull Context c, long cardId) {
        AppDatabase db = AppDatabase.getInstance(c);
        WordDao dao = db.wordDao();
        db.runInTransaction(() -> deleteCardRows(dao, cardId));
        notifyChanged();
    }

    static void deleteCardRows(@NonNull WordDao dao, long cardId) {
        dao.deleteContexts(cardId);
        dao.deleteContents(cardId);
        dao.deleteCardRow(cardId);
        dao.deleteJobsForCard(cardId);
    }

    // ===== gelen kutusu

    /** {@code keep}: deftere geçer (planlanır); {@code known}: "Biliyorum" (bir daha önerilmez). */
    @WorkerThread
    public static void resolveInbox(@NonNull Context c, @NonNull List<Long> keep, @NonNull List<Long> known) {
        AppDatabase db = AppDatabase.getInstance(c);
        WordDao dao = db.wordDao();
        int limit = new PreferenceHelper(c).getDailyNewCards();
        String today = DateKeys.today();
        db.runInTransaction(() -> {
            for (long id : keep) {
                WordCard card = dao.card(id);
                if (card == null || card.state != WordCard.STATE_INBOX) continue;
                scheduleIntro(dao, card, limit, today);
                dao.updateCard(card);
            }
            for (long id : known) {
                WordCard card = dao.card(id);
                if (card == null) continue;
                card.state = WordCard.STATE_KNOWN;
                card.dueDay = null;
                dao.updateCard(card);
            }
        });
        notifyChanged();
    }

    // ===== tekrar

    @WorkerThread
    public static void grade(@NonNull Context c, long cardId, int grade) {
        WordDao dao = dao(c);
        WordCard card = dao.card(cardId);
        if (card == null) return;
        ReviewLadder.Result r = ReviewLadder.grade(card.step, grade);
        card.reviews++;
        card.lastReviewAt = System.currentTimeMillis();
        if (grade == ReviewLadder.AGAIN) card.lapses++;
        card.step = r.step;
        if (r.learned) {
            card.state = WordCard.STATE_LEARNED;
            card.dueDay = null;
        } else {
            card.dueDay = DateKeys.addDays(DateKeys.today(), r.days);
        }
        dao.updateCard(card);
        notifyChanged();
    }

    // ===== kart görünümü ve sürümler

    /** Bir kartın görüntülenecek her şeyi. */
    public static final class CardView {
        @NonNull public final WordCard card;
        @NonNull public final List<CardContext> contexts;
        /** Bölüm → geçerli sürüm. */
        @NonNull public final Map<String, CardContent> sections;
        /** Bölüm → toplam sürüm sayısı. */
        @NonNull public final Map<String, Integer> versionCounts;
        /** Var olan bir bölüm yeniden yazılıyor. */
        public final boolean regenPending;
        /** v1.8: eski kartta eksik tarihçe / kullanım hazırlanıyor. */
        public final boolean originPending;
        public final boolean usagePending;

        CardView(@NonNull WordCard card, @NonNull List<CardContext> contexts, @NonNull Map<String, CardContent> sections,
                 @NonNull Map<String, Integer> versionCounts, boolean regenPending, boolean originPending,
                 boolean usagePending) {
            this.card = card;
            this.contexts = contexts;
            this.sections = sections;
            this.versionCounts = versionCounts;
            this.regenPending = regenPending;
            this.originPending = originPending;
            this.usagePending = usagePending;
        }

        @Nullable
        public String json(@NonNull String section) {
            CardContent x = sections.get(section);
            return x != null ? x.json : null;
        }

        @Nullable
        public CardContext firstContext() {
            return contexts.isEmpty() ? null : contexts.get(0);
        }
    }

    static final String[] SECTIONS = {CardContent.SECTION_MEANING, CardContent.SECTION_MNEMONIC,
            CardContent.SECTION_ORIGIN, CardContent.SECTION_USAGE, CardContent.SECTION_EXAMPLES,
            CardContent.SECTION_FAMILY};

    /** Aile bölümünü örnek cümlelerle tamamlatma notu (kullanıcının yeniden yazımından ayırt etmek için). */
    static final String BACKFILL_FAMILY_NOTE = "Aynı kökten gelen her kelimeye bir örnek cümle ve Türkçesini ekle.";

    /** v1.8 öncesi kartlarda olmayan bölümler (kart açılınca bir kez tamamlatılır). */
    static final String[] LATER_SECTIONS = {CardContent.SECTION_ORIGIN, CardContent.SECTION_USAGE};

    @WorkerThread
    @Nullable
    public static CardView load(@NonNull Context c, long cardId) {
        WordDao dao = dao(c);
        WordCard card = dao.card(cardId);
        if (card == null) return null;
        Map<String, CardContent> sections = new HashMap<>();
        for (CardContent x : dao.currentContents(cardId)) sections.put(x.section, x);
        Map<String, Integer> counts = new HashMap<>();
        for (String s : SECTIONS) counts.put(s, dao.versions(cardId, s).size());
        if (backfill(dao, card, sections)) WordJobRunner.kick(c);
        boolean originPending = !sections.containsKey(CardContent.SECTION_ORIGIN)
                && dao.pendingSectionJobCount(cardId, CardContent.SECTION_ORIGIN) > 0;
        boolean usagePending = !sections.containsKey(CardContent.SECTION_USAGE)
                && dao.pendingSectionJobCount(cardId, CardContent.SECTION_USAGE) > 0;
        int missingPending = (originPending ? 1 : 0) + (usagePending ? 1 : 0);
        boolean regen = dao.pendingRegenCount(cardId, BACKFILL_FAMILY_NOTE) > missingPending;
        return new CardView(card, dao.contexts(cardId), sections, counts, regen, originPending, usagePending);
    }

    /**
     * v1.8: v1.8 öncesi hazırlanmış kartta tarihçe/kullanım yoksa kart ilk görüntülendiğinde bir kez YZ işi açar
     * (iş başarısız olursa tekrar açılmaz; kullanıcı ⋮ → Yeniden yaz ile isteyebilir). İş açıldıysa true.
     */
    @WorkerThread
    static boolean backfill(@NonNull WordDao dao, @NonNull WordCard card, @NonNull Map<String, CardContent> sections) {
        if (card.contentStatus != WordCard.CONTENT_READY || sections.isEmpty()) return false;
        boolean queued = false;
        for (String s : LATER_SECTIONS) {
            if (sections.containsKey(s) || dao.sectionJobCount(card.id, s) > 0) continue;
            AiJob job = new AiJob();
            job.type = AiJob.TYPE_SECTION;
            job.cardId = card.id;
            job.section = s;
            job.createdAt = System.currentTimeMillis();
            dao.insertJob(job);
            queued = true;
        }
        // v1.8: aile kelimelerinde örnek cümle yoksa aile bölümü de bir kez yeniden yazdırılır (elle düzenlenmemişse).
        CardContent fam = sections.get(CardContent.SECTION_FAMILY);
        if (fam != null && !fam.manual && CardJson.familyNeedsExamples(fam.json)
                && dao.sectionJobCount(card.id, CardContent.SECTION_FAMILY) == 0) {
            AiJob job = new AiJob();
            job.type = AiJob.TYPE_SECTION;
            job.cardId = card.id;
            job.section = CardContent.SECTION_FAMILY;
            job.note = BACKFILL_FAMILY_NOTE;
            job.createdAt = System.currentTimeMillis();
            dao.insertJob(job);
            queued = true;
        }
        return queued;
    }

    /** Bölümün yeni sürümünü ekler ve geçerli yapar. */
    @WorkerThread
    static void putSection(@NonNull WordDao dao, long cardId, @NonNull String section, @NonNull String json,
                           boolean manual, @Nullable String note, @Nullable String model) {
        CardContent x = new CardContent();
        x.cardId = cardId;
        x.section = section;
        x.json = json;
        x.version = dao.maxVersion(cardId, section) + 1;
        x.isCurrent = true;
        x.manual = manual;
        x.note = note;
        x.model = model;
        x.createdAt = System.currentTimeMillis();
        dao.clearCurrent(cardId, section);
        dao.insertContent(x);
    }

    @WorkerThread
    public static void saveManual(@NonNull Context c, long cardId, @NonNull String section, @NonNull String json) {
        AppDatabase db = AppDatabase.getInstance(c);
        db.runInTransaction(() -> putSection(db.wordDao(), cardId, section, json, true, null, null));
        notifyChanged();
    }

    /** Geçerli sürümden bir önceki sürüme döner; önceki yoksa false. */
    @WorkerThread
    public static boolean revert(@NonNull Context c, long cardId, @NonNull String section) {
        AppDatabase db = AppDatabase.getInstance(c);
        WordDao dao = db.wordDao();
        List<CardContent> versions = dao.versions(cardId, section); // yeniden eskiye
        int current = -1;
        for (int i = 0; i < versions.size(); i++) {
            if (versions.get(i).isCurrent) {
                current = i;
                break;
            }
        }
        if (current < 0 || current + 1 >= versions.size()) return false;
        final long target = versions.get(current + 1).id;
        db.runInTransaction(() -> {
            dao.clearCurrent(cardId, section);
            dao.setCurrent(target);
        });
        notifyChanged();
        return true;
    }

    /** Bölümü YZ'ye yeniden yazdırır (iş sırasına girer). */
    @WorkerThread
    public static void requestRegen(@NonNull Context c, long cardId, @NonNull String section, @Nullable String note) {
        AiJob job = new AiJob();
        job.type = AiJob.TYPE_SECTION;
        job.cardId = cardId;
        job.section = section;
        job.note = note;
        job.createdAt = System.currentTimeMillis();
        dao(c).insertJob(job);
        notifyChanged();
    }

    /** Kart içeriği hazırlanamadıysa yeniden sıraya koyar. */
    @WorkerThread
    public static void retryContent(@NonNull Context c, long cardId) {
        WordDao dao = dao(c);
        WordCard card = dao.card(cardId);
        if (card == null) return;
        card.contentStatus = WordCard.CONTENT_PENDING;
        dao.updateCard(card);
        AiJob job = new AiJob();
        job.type = AiJob.TYPE_CARD;
        job.cardId = cardId;
        job.createdAt = System.currentTimeMillis();
        dao.insertJob(job);
        notifyChanged();
    }

    // ===== bölüm sonu

    /** Tamamlanan bölüm için kelime işi (bölüm başına bir kez). */
    @WorkerThread
    public static boolean enqueueEpisode(@NonNull Context c, @NonNull String showId, @NonNull String episodeId,
                                         @Nullable String title) {
        if (!new PreferenceHelper(c).isAiCardsEnabled()) return false;
        WordDao dao = dao(c);
        if (dao.episodeJob(episodeId) != null) return false;
        AiJob job = new AiJob();
        job.type = AiJob.TYPE_EPISODE;
        job.showId = showId;
        job.episodeId = episodeId;
        job.episodeTitle = title;
        job.createdAt = System.currentTimeMillis();
        dao.insertJob(job);
        notifyChanged();
        return true;
    }

    /** Tamamlanma sayfası için bölümün kelime durumu. */
    public static final class EpisodeWords {
        /** İş yok (özellik kapalı ya da metin yok). */
        public static final int NONE = 0;
        public static final int PREPARING = 1;
        public static final int READY = 2;
        public static final int FAILED = 3;
        /** Anahtar yok: hazırlanmayı bekliyor. */
        public static final int NEEDS_KEY = 4;

        public final int status;
        public final int count;
        @NonNull public final List<String> words;

        EpisodeWords(int status, int count, @NonNull List<String> words) {
            this.status = status;
            this.count = count;
            this.words = words;
        }
    }

    @WorkerThread
    @NonNull
    public static EpisodeWords episodeWords(@NonNull Context c, @NonNull String episodeId) {
        WordDao dao = dao(c);
        AiJob job = dao.episodeJob(episodeId);
        List<String> words = dao.inboxWordsForEpisode(episodeId, 4);
        int count = dao.inboxCountForEpisode(episodeId);
        if (job == null) return new EpisodeWords(EpisodeWords.NONE, count, words);
        if (job.status == AiJob.STATUS_DONE) return new EpisodeWords(EpisodeWords.READY, count, words);
        if (job.status == AiJob.STATUS_FAILED) return new EpisodeWords(EpisodeWords.FAILED, count, words);
        if (!ApiKeyStore.hasKey(c)) return new EpisodeWords(EpisodeWords.NEEDS_KEY, count, words);
        return new EpisodeWords(EpisodeWords.PREPARING, count, words);
    }
}
