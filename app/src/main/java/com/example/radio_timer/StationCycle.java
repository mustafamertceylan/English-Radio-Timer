package com.example.radio_timer;

import androidx.annotation.Nullable;

import java.util.List;

/**
 * Tur 5 T4: önceki/sonraki istasyon (saf). Liste döngüseldir.
 * Boş/null liste ⇒ null; geçerli URL listede yoksa (ya da null) next ⇒ ilk, previous ⇒ son.
 * URL'ler {@link StationRepository#canonicalUrl} ile karşılaştırılır (eski CBC takma adı).
 */
public final class StationCycle {

    private StationCycle() {
    }

    @Nullable
    public static Station next(@Nullable List<Station> stations, @Nullable String currentUrl) {
        return step(stations, currentUrl, +1);
    }

    @Nullable
    public static Station previous(@Nullable List<Station> stations, @Nullable String currentUrl) {
        return step(stations, currentUrl, -1);
    }

    @Nullable
    private static Station step(@Nullable List<Station> stations, @Nullable String currentUrl, int dir) {
        if (stations == null || stations.isEmpty()) return null;
        int n = stations.size();
        int idx = indexOf(stations, currentUrl);
        if (idx < 0) return stations.get(dir > 0 ? 0 : n - 1);
        return stations.get(((idx + dir) % n + n) % n);
    }

    static int indexOf(List<Station> stations, @Nullable String url) {
        if (url == null || url.isEmpty()) return -1;
        for (int i = 0; i < stations.size(); i++) {
            if (url.equals(stations.get(i).getUrl())) return i;
        }
        String canonical = StationRepository.canonicalUrl(url);
        if (canonical == null || canonical.equals(url)) return -1;
        for (int i = 0; i < stations.size(); i++) {
            if (canonical.equals(stations.get(i).getUrl())) return i;
        }
        return -1;
    }
}
