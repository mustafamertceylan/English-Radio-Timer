package com.example.radio_timer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Tur 6: kartın bir bölümünün bir sürümü (JSON). Bölümler: {@link #SECTION_MEANING}, {@link #SECTION_MNEMONIC}, {@link #SECTION_ORIGIN}, {@link #SECTION_USAGE},
 * {@link #SECTION_EXAMPLES}, {@link #SECTION_FAMILY}. Her bölümün tek bir geçerli ({@link #isCurrent}) sürümü olur;
 * yeniden yazım ve elle düzenleme yeni sürüm ekler, eskiler saklanır.
 */
@Entity(tableName = "card_contents", indices = {@Index(value = {"cardId", "section"})})
public class CardContent {
    public static final String SECTION_MEANING = "meaning";
    public static final String SECTION_MNEMONIC = "mnemonic";
    public static final String SECTION_EXAMPLES = "examples";
    public static final String SECTION_FAMILY = "family";
    /** v1.8: kullanım (eşdizimler, kalıplar, eş/zıt anlamlılar, ton, İngiliz/Amerikan farkı). */
    public static final String SECTION_USAGE = "usage";
    /** v1.8: tarihçe (köken, yolculuk, parçalar, ilk kullanım, Türkçedeki akrabalar). */
    public static final String SECTION_ORIGIN = "origin";

    @PrimaryKey(autoGenerate = true)
    public long id;
    public long cardId;
    @NonNull public String section = SECTION_MEANING;
    @NonNull public String json = "{}";
    public int version;
    public boolean isCurrent;
    /** Elle düzenlendi: yeniden yazımlar bu alanı ezmez. */
    public boolean manual;
    /** Yeniden yazım notu (kullanıcının isteği). */
    @Nullable public String note;
    @Nullable public String model;
    public long createdAt;
}
