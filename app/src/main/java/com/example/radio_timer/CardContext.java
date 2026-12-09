package com.example.radio_timer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** Tur 6: kartın podcast'te geçtiği yer (cümle + an). Bir kartın birden çok bağlamı olabilir. */
@Entity(tableName = "card_contexts", indices = {@Index("cardId"), @Index("episodeId")})
public class CardContext {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public long cardId;
    @Nullable public String showId;
    @Nullable public String episodeId;
    @Nullable public String episodeTitle;
    /** Cümlenin başladığı an (ms); bilinmiyorsa -1. */
    public long startMs = -1L;
    @NonNull public String sentence = "";
    @Nullable public String sentenceTr;
    public long createdAt;
}
