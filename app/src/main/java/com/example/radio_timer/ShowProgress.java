package com.example.radio_timer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Saf: bir dizinin dinlenme özeti ("41 / 227 bölüm dinlendi · %18"), bölüm sıralaması ve arşiv birleştirme.
 * "Dinlendi" = {@link EpisodeState#everCompleted}; pay ve payda yalnız listede görünen (tekil) bölümlerdir,
 * filtrelerden bağımsızdır.
 */
public final class ShowProgress {
    /** Dinlenmiş (tamamlanmış) bölüm sayısı. */
    public final int done;
    /** Listedeki tekil bölüm sayısı. */
    public final int total;

    public ShowProgress(int done, int total) {
        this.done = Math.max(0, Math.min(done, total));
        this.total = Math.max(0, total);
    }

    @NonNull
    public static ShowProgress compute(@NonNull Collection<Episode> episodes,
                                       @Nullable Map<String, EpisodeState> states) {
        Set<String> seen = new HashSet<>();
        int done = 0;
        for (Episode e : episodes) {
            if (e == null || e.id == null || !seen.add(e.id)) continue;
            if (states != null && !isUnplayed(states.get(e.id))) done++;
        }
        return new ShowProgress(done, seen.size());
    }

    /**
     * Aşağı yuvarlanmış yüzde; en az bir bölüm dinlendiyse en az 1, hepsi dinlenmediyse en çok 99
     * (yuvarlama "%0" ya da erken "%100" göstermesin).
     */
    public int percent() {
        if (total <= 0) return 0;
        if (done >= total) return 100;
        int p = (int) ((long) done * 100 / total);
        if (done > 0 && p < 1) p = 1;
        return Math.min(p, 99);
    }

    public boolean isComplete() {
        return total > 0 && done >= total;
    }

    /** Hiç tamamlanmamış bölüm (durum kaydı yoksa da). */
    public static boolean isUnplayed(@Nullable EpisodeState st) {
        return st == null || !st.everCompleted;
    }

    /** Yayın tarihine göre; tarihi bilinmeyen (0) bölümler her iki sırada da sonda. */
    @NonNull
    public static Comparator<Episode> order(final boolean oldestFirst) {
        return (a, b) -> {
            boolean na = a.pubDateMillis <= 0;
            boolean nb = b.pubDateMillis <= 0;
            if (na != nb) return na ? 1 : -1;
            return oldestFirst ? Long.compare(a.pubDateMillis, b.pubDateMillis)
                    : Long.compare(b.pubDateMillis, a.pubDateMillis);
        };
    }

    /** Feed bölümleri (öncelikli) + arşivde olup feed'de olmayanlar; kimliğe göre tekil, sıra korunur. */
    @NonNull
    public static List<Episode> merge(@NonNull List<Episode> feed, @Nullable List<Episode> archive) {
        Map<String, Episode> map = new LinkedHashMap<>();
        for (Episode e : feed) if (e != null && e.id != null && !map.containsKey(e.id)) map.put(e.id, e);
        if (archive != null) {
            for (Episode e : archive) if (e != null && e.id != null && !map.containsKey(e.id)) map.put(e.id, e);
        }
        return new ArrayList<>(map.values());
    }
}
