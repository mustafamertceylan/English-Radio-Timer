package com.example.radio_timer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** Tur 6: yapay zekâ iş sırası. Uygulama kapansa da kaybolmaz; kota/ağ yoksa {@link #notBefore}'a ertelenir. */
@Entity(tableName = "ai_jobs", indices = {@Index("status"), @Index("episodeId")})
public class AiJob {
    /** Tamamlanan bölümden kelime seç + kartları yaz. */
    public static final String TYPE_EPISODE = "episode";
    /** Elle eklenen kartın içeriğini yaz (bekleyenler tek istekte toplanır). */
    public static final String TYPE_CARD = "card";
    /** Kartın tek bölümünü yeniden yaz. */
    public static final String TYPE_SECTION = "section";

    public static final int STATUS_PENDING = 0;
    public static final int STATUS_DONE = 1;
    public static final int STATUS_FAILED = 2;

    @PrimaryKey(autoGenerate = true)
    public long id;
    @NonNull public String type = TYPE_EPISODE;
    @Nullable public String showId;
    @Nullable public String episodeId;
    @Nullable public String episodeTitle;
    public long cardId;
    @Nullable public String section;
    @Nullable public String note;
    public int status;
    public int attempts;
    @Nullable public String lastError;
    public long createdAt;
    public long notBefore;
}
