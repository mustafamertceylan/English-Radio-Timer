package com.example.radio_timer;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Podcast verisinin tek giriş noktası. Disk işleri diskIO'da, ağ işleri networkIO'da yapılır;
 * callback'ler ana thread'de çağrılır.
 * <p>Callback birden çok kez çağrılabilir: önce önbellek ({@code fromCache=true}), ardından ağ sonucu
 * ({@code fromCache=false}). Hata durumunda {@code error != null} ve {@code data} eldeki önbellek
 * (yoksa null) olur. Hata kodları: {@link #ERROR_NETWORK}, {@link #ERROR_PARSE}, {@link #ERROR_NO_PAGE},
 * {@link #ERROR_UNKNOWN_SHOW}.
 */
public final class PodcastRepository {
    private static final String TAG = "PodcastRepository";

    public static final String ERROR_NETWORK = "network";
    public static final String ERROR_PARSE = "parse";
    public static final String ERROR_NO_PAGE = "no_page";
    public static final String ERROR_UNKNOWN_SHOW = "unknown_show";

    /** Önbellek bu süreden eskiyse ağdan yenilenir. */
    public static final long FEED_MAX_AGE_MS = 6L * 60 * 60 * 1000;

    public interface Callback<T> {
        void onResult(@Nullable T data, boolean fromCache, @Nullable String error);
    }

    // Yalnız application context tutulur; sızıntı yok.
    @SuppressLint("StaticFieldLeak")
    private static volatile PodcastRepository instance;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** guid ⇒ bölüm (yüklenen feed'lerden). */
    private final Map<String, Episode> byId = new ConcurrentHashMap<>();

    private PodcastRepository(Context app) {
        this.app = app;
    }

    public static PodcastRepository get(Context c) {
        PodcastRepository r = instance;
        if (r == null) {
            synchronized (PodcastRepository.class) {
                r = instance;
                if (r == null) {
                    r = new PodcastRepository(c.getApplicationContext());
                    instance = r;
                }
            }
        }
        return r;
    }

    /** Önce önbellek; önbellek yoksa, 6 saatten eskiyse ya da forceRefresh ise ağdan yeniler. */
    public void loadEpisodes(final String showId, final boolean forceRefresh, final Callback<List<Episode>> cb) {
        final PodcastShow show = PodcastCatalog.find(showId);
        if (show == null) {
            main.post(() -> cb.onResult(null, false, ERROR_UNKNOWN_SHOW));
            return;
        }
        AppExecutors.diskIO().execute(() -> {
            PodcastStore.Feed cached = PodcastStore.loadFeed(app, showId);
            final List<Episode> cachedList = cached != null ? cached.episodes : null;
            if (cachedList != null) {
                remember(cachedList);
                main.post(() -> cb.onResult(cachedList, true, null));
            }
            boolean stale = cached == null
                    || System.currentTimeMillis() - cached.fetchedAtMillis > FEED_MAX_AGE_MS
                    || cached.fetchedAtMillis > System.currentTimeMillis(); // saat geri alındıysa
            if (!forceRefresh && !stale) return;
            AppExecutors.networkIO().execute(() -> {
                final List<Episode> fresh;
                try {
                    fresh = RssParser.parse(HttpFetcher.fetchText(show.feedUrl, HttpFetcher.MAX_FEED_BYTES), showId);
                } catch (Exception e) {
                    Log.w(TAG, "Feed indirilemedi: " + showId, e);
                    main.post(() -> cb.onResult(cachedList, true, ERROR_NETWORK));
                    return;
                }
                if (fresh.isEmpty()) {
                    main.post(() -> cb.onResult(cachedList, true, ERROR_PARSE));
                    return;
                }
                final List<Episode> list = Collections.unmodifiableList(new ArrayList<>(fresh));
                remember(list);
                AppExecutors.diskIO().execute(() -> {
                    PodcastStore.saveFeed(app, showId, list, System.currentTimeMillis());
                    main.post(() -> cb.onResult(list, false, null));
                });
            });
        });
    }

    /** Önce dosya önbelleği; yoksa bölüm sayfası indirilip ayrıştırılır ve önbelleğe yazılır. */
    public void loadTranscript(final Episode e, final Callback<Transcript> cb) {
        AppExecutors.diskIO().execute(() -> {
            Transcript cached = PodcastStore.loadTranscript(app, e.id);
            if (cached != null) {
                main.post(() -> cb.onResult(cached, true, null));
                return;
            }
            if (!e.hasTranscriptPage() || !BbcAudioUrl.isSecure(e.pageUrl)) {
                main.post(() -> cb.onResult(null, false, ERROR_NO_PAGE));
                return;
            }
            AppExecutors.networkIO().execute(() -> {
                final Transcript t;
                try {
                    t = TranscriptParser.parse(HttpFetcher.fetchText(e.pageUrl, HttpFetcher.MAX_HTML_BYTES), e.pageUrl);
                } catch (Exception ex) {
                    Log.w(TAG, "Bölüm sayfası indirilemedi", ex);
                    main.post(() -> cb.onResult(null, false, ERROR_NETWORK));
                    return;
                }
                if (t == null) {
                    main.post(() -> cb.onResult(null, false, ERROR_PARSE));
                    return;
                }
                AppExecutors.diskIO().execute(() -> {
                    PodcastStore.saveTranscript(app, e.id, t);
                    main.post(() -> cb.onResult(t, false, null));
                });
            });
        });
    }

    /** guid ⇒ durum (kaldığın yer, bugünkü kredi, tamamlandı mı). */
    public void loadStates(final Callback<Map<String, EpisodeState>> cb) {
        AppExecutors.diskIO().execute(() -> {
            final Map<String, EpisodeState> map = PodcastStore.snapshot(app, DateKeys.today());
            main.post(() -> cb.onResult(map, true, null));
        });
    }

    /** Bellekteki (bu oturumda yüklenmiş) bölüm; yoksa null. Ana thread'de güvenli. */
    @Nullable
    public Episode findCached(@Nullable String episodeId) {
        return episodeId == null ? null : byId.get(episodeId);
    }

    /** Bellekte yoksa dizinin feed önbelleğinden arar. YALNIZ diskIO'da. */
    @WorkerThread
    @Nullable
    Episode findOnDisk(@Nullable String showId, String episodeId) {
        Episode e = byId.get(episodeId);
        if (e != null) return e;
        List<String> shows = new ArrayList<>();
        if (showId != null) shows.add(showId);
        for (PodcastShow s : PodcastCatalog.all()) if (!s.id.equals(showId)) shows.add(s.id);
        for (String id : shows) {
            PodcastStore.Feed f = PodcastStore.loadFeed(app, id);
            if (f == null) continue;
            remember(f.episodes);
            e = byId.get(episodeId);
            if (e != null) return e;
        }
        return null;
    }

    private void remember(List<Episode> list) {
        for (Episode e : list) byId.put(e.id, e);
    }
}
