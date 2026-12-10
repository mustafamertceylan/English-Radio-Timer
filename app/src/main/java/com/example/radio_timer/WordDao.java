package com.example.radio_timer;

import androidx.annotation.Nullable;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

/** Tur 6: kelime kartları, bağlamlar, içerik sürümleri ve YZ iş sırası. Ana thread'den çağrılmaz. */
@Dao
public interface WordDao {

    // ---- kartlar
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertCard(WordCard card);

    @Update
    void updateCard(WordCard card);

    @Query("SELECT * FROM word_cards WHERE id = :id")
    @Nullable WordCard card(long id);

    @Query("SELECT * FROM word_cards WHERE lemma = :lemma LIMIT 1")
    @Nullable WordCard cardByLemma(String lemma);

    @Query("DELETE FROM word_cards WHERE id = :id")
    void deleteCardRow(long id);

    @Query("DELETE FROM card_contexts WHERE cardId = :id")
    void deleteContexts(long id);

    @Query("DELETE FROM card_contents WHERE cardId = :id")
    void deleteContents(long id);

    @Query("SELECT * FROM word_cards WHERE state = 0 ORDER BY createdAt ASC, id ASC")
    List<WordCard> inbox();

    @Query("SELECT COUNT(*) FROM word_cards WHERE state = 0")
    int inboxCount();

    @Query("SELECT * FROM word_cards WHERE state = 1 AND dueDay IS NOT NULL AND dueDay <= :today "
            + "ORDER BY dueDay ASC, id ASC")
    List<WordCard> due(String today);

    @Query("SELECT COUNT(*) FROM word_cards WHERE state = 1 AND dueDay IS NOT NULL AND dueDay <= :today")
    int dueCount(String today);

    @Query("SELECT * FROM word_cards WHERE state IN (1, 3) ORDER BY id DESC")
    List<WordCard> notebook();

    @Query("SELECT COUNT(*) FROM word_cards WHERE introDay = :day")
    int introCountOn(String day);

    @Query("SELECT lemma FROM word_cards ORDER BY id DESC LIMIT :limit")
    List<String> recentLemmas(int limit);

    @Query("SELECT COUNT(DISTINCT c.id) FROM word_cards c JOIN card_contexts x ON x.cardId = c.id "
            + "WHERE x.episodeId = :episodeId AND c.state = 0")
    int inboxCountForEpisode(String episodeId);

    @Query("SELECT c.display FROM word_cards c JOIN card_contexts x ON x.cardId = c.id "
            + "WHERE x.episodeId = :episodeId AND c.state = 0 GROUP BY c.id ORDER BY c.id ASC LIMIT :limit")
    List<String> inboxWordsForEpisode(String episodeId, int limit);

    // ---- bağlamlar
    @Insert
    long insertContext(CardContext context);

    @Query("SELECT * FROM card_contexts WHERE cardId = :cardId ORDER BY id ASC")
    List<CardContext> contexts(long cardId);

    @Query("UPDATE card_contexts SET cardId = :to WHERE cardId = :from")
    void moveContexts(long from, long to);

    @Query("SELECT COUNT(*) FROM card_contexts WHERE cardId = :cardId AND episodeId = :episodeId")
    int contextCount(long cardId, String episodeId);

    @Update
    void updateContext(CardContext context);

    // ---- içerik sürümleri
    @Insert
    long insertContent(CardContent content);

    @Query("SELECT * FROM card_contents WHERE cardId = :cardId AND isCurrent = 1")
    List<CardContent> currentContents(long cardId);

    @Query("SELECT * FROM card_contents WHERE cardId = :cardId AND section = :section ORDER BY version DESC")
    List<CardContent> versions(long cardId, String section);

    @Query("UPDATE card_contents SET isCurrent = 0 WHERE cardId = :cardId AND section = :section")
    void clearCurrent(long cardId, String section);

    @Query("UPDATE card_contents SET isCurrent = 1 WHERE id = :contentId")
    void setCurrent(long contentId);

    @Query("SELECT COALESCE(MAX(version), 0) FROM card_contents WHERE cardId = :cardId AND section = :section")
    int maxVersion(long cardId, String section);

    // ---- iş sırası
    @Insert
    long insertJob(AiJob job);

    @Update
    void updateJob(AiJob job);

    @Query("SELECT * FROM ai_jobs WHERE status = 0 AND notBefore <= :now ORDER BY id ASC LIMIT 1")
    @Nullable AiJob nextJob(long now);

    @Query("SELECT * FROM ai_jobs WHERE status = 0 AND type = 'card' AND notBefore <= :now ORDER BY id ASC LIMIT :limit")
    List<AiJob> pendingCardJobs(long now, int limit);

    @Query("SELECT COUNT(*) FROM ai_jobs WHERE status = 0")
    int pendingJobCount();

    @Query("SELECT * FROM ai_jobs WHERE type = 'episode' AND episodeId = :episodeId ORDER BY id DESC LIMIT 1")
    @Nullable AiJob episodeJob(String episodeId);

    @Query("SELECT * FROM ai_jobs WHERE type = 'section' AND cardId = :cardId AND status = 0 LIMIT 1")
    @Nullable AiJob pendingSectionJob(long cardId);

    /** v1.8: bu bölüm için hiç iş açıldı mı (eski kartları tamamlarken tek deneme). */
    @Query("SELECT COUNT(*) FROM ai_jobs WHERE type = 'section' AND cardId = :cardId AND section = :section")
    int sectionJobCount(long cardId, String section);

    @Query("SELECT COUNT(*) FROM ai_jobs WHERE type = 'section' AND cardId = :cardId AND section = :section AND status = 0")
    int pendingSectionJobCount(long cardId, String section);

    /** Kullanıcının istediği (tamamlama olmayan) bekleyen yeniden yazımlar. */
    @Query("SELECT COUNT(*) FROM ai_jobs WHERE type = 'section' AND cardId = :cardId AND status = 0"
            + " AND (note IS NULL OR note != :backfillNote)")
    int pendingRegenCount(long cardId, String backfillNote);

    @Query("DELETE FROM ai_jobs WHERE cardId = :cardId AND type != 'episode'")
    void deleteJobsForCard(long cardId);

    @Query("UPDATE ai_jobs SET notBefore = 0 WHERE status = 0")
    void releaseDeferredJobs();

    @Query("DELETE FROM ai_jobs WHERE status != 0 AND createdAt < :before")
    void pruneJobs(long before);
}
