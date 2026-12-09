package com.example.radio_timer;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/**
 * Room veritabanı. v1: dinleme kayıtları. v2 (Tur 6): kelime kartları, bağlamlar, içerik sürümleri, YZ iş sırası.
 * {@code fallbackToDestructiveMigration} YOK: şema değişikliği gerçek bir Migration ister (aksi halde bütün
 * dinleme geçmişi silinirdi).
 */
@Database(entities = {ListeningLog.class, WordCard.class, CardContext.class, CardContent.class, AiJob.class},
        version = 2, exportSchema = true)
public abstract class AppDatabase extends RoomDatabase {

    private static volatile AppDatabase instance;

    public abstract ListeningDao listeningDao();

    public abstract WordDao wordDao();

    /** v1 → v2: yalnız yeni tablolar; dinleme kayıtlarına dokunulmaz. SQL, schemas/.../2.json ile birebir aynı. */
    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            for (String sql : MIGRATION_1_2_SQL) db.execSQL(sql);
        }
    };

    static final String[] MIGRATION_1_2_SQL = {
            "CREATE TABLE IF NOT EXISTS `word_cards` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `lemma` TEXT NOT NULL, `display` TEXT NOT NULL, `pos` TEXT, `ipa` TEXT, `state` INTEGER NOT NULL, `contentStatus` INTEGER NOT NULL, `source` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, `introDay` TEXT, `dueDay` TEXT, `step` INTEGER NOT NULL, `lapses` INTEGER NOT NULL, `reviews` INTEGER NOT NULL, `lastReviewAt` INTEGER NOT NULL)",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_word_cards_lemma` ON `word_cards` (`lemma`)",
            "CREATE INDEX IF NOT EXISTS `index_word_cards_state` ON `word_cards` (`state`)",
            "CREATE INDEX IF NOT EXISTS `index_word_cards_dueDay` ON `word_cards` (`dueDay`)",
            "CREATE TABLE IF NOT EXISTS `card_contexts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `cardId` INTEGER NOT NULL, `showId` TEXT, `episodeId` TEXT, `episodeTitle` TEXT, `startMs` INTEGER NOT NULL, `sentence` TEXT NOT NULL, `sentenceTr` TEXT, `createdAt` INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS `index_card_contexts_cardId` ON `card_contexts` (`cardId`)",
            "CREATE INDEX IF NOT EXISTS `index_card_contexts_episodeId` ON `card_contexts` (`episodeId`)",
            "CREATE TABLE IF NOT EXISTS `card_contents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `cardId` INTEGER NOT NULL, `section` TEXT NOT NULL, `json` TEXT NOT NULL, `version` INTEGER NOT NULL, `isCurrent` INTEGER NOT NULL, `manual` INTEGER NOT NULL, `note` TEXT, `model` TEXT, `createdAt` INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS `index_card_contents_cardId_section` ON `card_contents` (`cardId`, `section`)",
            "CREATE TABLE IF NOT EXISTS `ai_jobs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, `showId` TEXT, `episodeId` TEXT, `episodeTitle` TEXT, `cardId` INTEGER NOT NULL, `section` TEXT, `note` TEXT, `status` INTEGER NOT NULL, `attempts` INTEGER NOT NULL, `lastError` TEXT, `createdAt` INTEGER NOT NULL, `notBefore` INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS `index_ai_jobs_status` ON `ai_jobs` (`status`)",
            "CREATE INDEX IF NOT EXISTS `index_ai_jobs_episodeId` ON `ai_jobs` (`episodeId`)"
    };

    public static AppDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(),
                                    AppDatabase.class, "radio_database")
                            .addMigrations(MIGRATION_1_2)
                            .build();
                }
            }
        }
        return instance;
    }
}
