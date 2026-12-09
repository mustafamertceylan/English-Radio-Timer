package com.example.radio_timer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Tur 6: kelime kartı (Room v2). Kart {@link #lemma} (sözlük biçimi, küçük harf) ile tekildir; aynı kelime başka
 * bölümde yine geçerse karta yeni bağlam ({@link CardContext}) eklenir. İçerik bölümleri {@link CardContent}'te.
 */
@Entity(tableName = "word_cards",
        indices = {@Index(value = {"lemma"}, unique = true), @Index("state"), @Index("dueDay")})
public class WordCard {
    /** Gelen kutusunda: otomatik bulundu, henüz deftere alınmadı. */
    public static final int STATE_INBOX = 0;
    /** Defterde, tekrar merdiveninde. */
    public static final int STATE_LEARNING = 1;
    /** "Biliyorum": bir daha önerilmez, tekrar edilmez. */
    public static final int STATE_KNOWN = 2;
    /** Merdivenin sonunu (35 gün) geçti. */
    public static final int STATE_LEARNED = 3;

    public static final int CONTENT_PENDING = 0;
    public static final int CONTENT_READY = 1;
    public static final int CONTENT_FAILED = 2;

    public static final String SOURCE_EPISODE = "episode";
    public static final String SOURCE_MANUAL = "manual";

    @PrimaryKey(autoGenerate = true)
    public long id;
    /** Sözlük biçimi, küçük harf (tekillik anahtarı). */
    @NonNull public String lemma = "";
    /** Gösterilen biçim (ör. "lose the thread"). */
    @NonNull public String display = "";
    @Nullable public String pos;
    @Nullable public String ipa;
    public int state;
    public int contentStatus;
    @NonNull public String source = SOURCE_EPISODE;
    public long createdAt;
    /** Deftere alındığı an (gelen kutusundaysa 0). */
    public long addedAt;
    /** İlk tekrar günü (günlük yeni kart sınırı için), "yyyy-MM-dd". */
    @Nullable public String introDay;
    /** Sonraki tekrar günü; öğrenildi/biliyorum ise null. */
    @Nullable public String dueDay;
    /** Merdiven basamağı: 0 → 1 gün, 1 → 3, 2 → 7, 3 → 16, 4 → 35. */
    public int step;
    public int lapses;
    public int reviews;
    public long lastReviewAt;
}
