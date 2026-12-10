package com.example.radio_timer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Tur 7: medya kitaplığının (Android Auto, Bluetooth/sistem "devam et") kimlikleri. Saf; testli.
 * <ul>
 *   <li>{@link #ROOT} → {@link #RADIO} (istasyonlar) ve {@link #PODCAST} (diziler)</li>
 *   <li>istasyon: {@code st:<akış URL'si>}</li>
 *   <li>dizi: {@code show:<dizi id>}</li>
 *   <li>bölüm: {@code ep:<dizi id>|<bölüm id>} (dizi kimliklerinde '|' yok; bölüm kimliği ilk '|'dan sonrası)</li>
 * </ul>
 */
public final class MediaIds {
    public static final String ROOT = "root";
    public static final String RADIO = "radio";
    public static final String PODCAST = "podcast";

    static final String STATION_PREFIX = "st:";
    static final String SHOW_PREFIX = "show:";
    static final String EPISODE_PREFIX = "ep:";
    private static final char SEP = '|';

    private MediaIds() {}

    @NonNull
    public static String station(@NonNull String url) {
        return STATION_PREFIX + url;
    }

    @NonNull
    public static String show(@NonNull String showId) {
        return SHOW_PREFIX + showId;
    }

    @NonNull
    public static String episode(@NonNull String showId, @NonNull String episodeId) {
        return EPISODE_PREFIX + showId + SEP + episodeId;
    }

    /** İstasyon kimliğiyse akış URL'si, değilse null. */
    @Nullable
    public static String stationUrl(@Nullable String mediaId) {
        if (mediaId == null || !mediaId.startsWith(STATION_PREFIX)) return null;
        String url = mediaId.substring(STATION_PREFIX.length());
        return url.isEmpty() ? null : url;
    }

    /** Dizi kimliğiyse dizi id'si, değilse null. */
    @Nullable
    public static String showId(@Nullable String mediaId) {
        if (mediaId == null || !mediaId.startsWith(SHOW_PREFIX)) return null;
        String id = mediaId.substring(SHOW_PREFIX.length());
        return id.isEmpty() ? null : id;
    }

    /** Bölüm kimliğiyse {dizi id, bölüm id}, değilse null. */
    @Nullable
    public static String[] episodeParts(@Nullable String mediaId) {
        if (mediaId == null || !mediaId.startsWith(EPISODE_PREFIX)) return null;
        String rest = mediaId.substring(EPISODE_PREFIX.length());
        int i = rest.indexOf(SEP);
        if (i <= 0 || i == rest.length() - 1) return null;
        return new String[]{rest.substring(0, i), rest.substring(i + 1)};
    }

    /** Oynatılabilir (istasyon ya da bölüm) mi. */
    public static boolean isPlayable(@Nullable String mediaId) {
        return stationUrl(mediaId) != null || episodeParts(mediaId) != null;
    }

    /**
     * Sesli arama ("BBC World Service çal"): adlar içinde en iyi eşleşmenin sırası, yoksa -1. Büyük/küçük harf,
     * aksan ve noktalama yok sayılır. Önce tam eşleşme, sonra adın sorguyu içermesi, sonra sorgunun adı içermesi;
     * eşitlikte listedeki ilk ad.
     */
    public static int bestMatch(@NonNull List<String> names, @Nullable String query) {
        String q = normalize(query);
        if (q.isEmpty()) return -1;
        int contains = -1;
        int contained = -1;
        for (int i = 0; i < names.size(); i++) {
            String n = normalize(names.get(i));
            if (n.isEmpty()) continue;
            if (n.equals(q)) return i;
            if (contains < 0 && n.contains(q)) contains = i;
            if (contained < 0 && q.contains(n)) contained = i;
        }
        return contains >= 0 ? contains : contained;
    }

    @NonNull
    static String normalize(@Nullable String s) {
        if (s == null) return "";
        String t = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        t = t.toLowerCase(Locale.ROOT).replace('ı', 'i');
        t = t.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        return t;
    }

    /** Kitaplık sayfalaması: {@code page} 0'dan; geçersiz boyut tüm listeyi verir, liste dışı sayfa boş. */
    @NonNull
    public static <T> List<T> page(@NonNull List<T> all, int page, int pageSize) {
        if (pageSize <= 0 || pageSize == Integer.MAX_VALUE) return page <= 0 ? all : Collections.emptyList();
        long from = (long) Math.max(0, page) * pageSize;
        if (from >= all.size()) return Collections.emptyList();
        int to = (int) Math.min(all.size(), from + pageSize);
        return all.subList((int) from, to);
    }
}
