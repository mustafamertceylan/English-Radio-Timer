package com.example.radio_timer;

import androidx.annotation.StringRes;

/** Değişmez istasyon modeli (docs/tur4c-kararlar.md §2.1). */
public final class Station {
    // Bölge sabitleri; chip ve başlık sırası StationRepository.regions() sırasıdır.
    public static final String REGION_UK = "uk";
    public static final String REGION_NA = "na";
    public static final String REGION_IE = "ie";
    public static final String REGION_OCEANIA = "oc";
    public static final String REGION_AFRICA = "af";
    public static final String REGION_ASIA = "as";
    /** Yalnız filtre (chip) değeri: Afrika ∪ Asya (docs/tur4d-kararlar.md K13). İstasyon bölgesi olarak kullanılmaz. */
    public static final String FILTER_AFRICA_ASIA = "afas";

    private final String name;
    private final String url;
    private final String region;
    private final String badge;
    @StringRes private final int genreRes;
    private final String level;
    private final boolean musicHeavy;

    public Station(String name, String url, String region, String badge,
                   @StringRes int genreRes, String level, boolean musicHeavy) {
        this.name = name;
        this.url = url;
        this.region = region;
        this.badge = badge;
        this.genreRes = genreRes;
        this.level = level;
        this.musicHeavy = musicHeavy;
    }

    public String getName() { return name; }
    public String getUrl() { return url; }
    /** {@code REGION_*}. */
    public String getRegion() { return region; }
    /** İki harfli rozet: "UK", "US", "CA", "IE", "AU", "NZ", "ZA", "SG". */
    public String getBadge() { return badge; }
    /** Tür metni ("Haber", "Konuşma", "Haber/sohbet", "Müzik ağırlıklı"…; strings_content.xml). */
    @StringRes public int getGenreRes() { return genreRes; }
    /** Yaklaşık dinleme seviyesi: "B2", "B2–C1", "C1". */
    public String getLevel() { return level; }
    public boolean isMusicHeavy() { return musicHeavy; }
}
