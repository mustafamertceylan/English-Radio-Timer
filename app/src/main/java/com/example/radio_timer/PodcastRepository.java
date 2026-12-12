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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Podcast verisinin tek giriş noktası. Disk işleri diskIO'da, ağ işleri networkIO'da yapılır;
 * callback'ler ana thread'de çağrılır.
 * <p>Callback birden çok kez çağrılabilir: önce önbellek ({@code fromCache=true}), ardından ağ sonucu
 * ({@code fromCache=false}). Hata durumunda {@code error != null} ve {@code data} eldeki önbellek
 * (yoksa null) olur. Hata kodları: {@link #ERROR_NETWORK}, {@link #ERROR_PARSE}, {@link #ERROR_NO_PAGE},
 * {@link #ERROR_NOT_READY}, {@link #ERROR_UNKNOWN_SHOW}.
 */
public final class PodcastRepository {
    private static final String TAG = "PodcastRepository";

    public static final String ERROR_NETWORK = "network";
    public static final String ERROR_PARSE = "parse";
    public static final String ERROR_NO_PAGE = "no_page";
    public static final String ERROR_UNKNOWN_SHOW = "unknown_show";
    /** NPR: metin sayfası henüz yayımlanmamış (aynı gün); önbelleğe yazılmaz, sonra tekrar denenebilir. */
    public static final String ERROR_NOT_READY = "not_ready";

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
    /** showId ⇒ süren feed isteğini bekleyen callback'ler (F14). */
    private final Map<String, List<Callback<List<Episode>>>> inFlight = new HashMap<>();
    /** showId ⇒ süren "Geçmiş bölümleri getir" isteğini bekleyen callback'ler (yalnız ana thread). */
    private final Map<String, List<Callback<List<Episode>>>> archiveInFlight = new HashMap<>();
    /** showId ⇒ feed kesik ve arşiv yok: daha eski bölümler getirilebilir. */
    private final Map<String, Boolean> olderAvailable = new ConcurrentHashMap<>();
    /** showId ⇒ tam arşiv getirildi. */
    private final Map<String, Boolean> archived = new ConcurrentHashMap<>();
    /** Bir dizinin listesi arşivle büyüdüğünde artar; ana ekran önbelleğindeki listeyi yeniden okur. */
    private volatile int listVersion = 0;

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

    /**
     * Önce önbellek; önbellek yoksa, 6 saatten eskiyse ya da forceRefresh ise ağdan yeniler.
     * Aynı dizi için süren ağ isteği varsa yenisi açılmaz; callback o isteğin sonucuna eklenir (F14).
     * Önbellekte ETag/Last-Modified varsa koşullu GET yapılır; 304 ⇒ yalnız fetchedAt güncellenir ve önbellek
     * listesi {@code fromCache=false} ile döner (F13c).
     */
    public void loadEpisodes(final String showId, final boolean forceRefresh, final Callback<List<Episode>> cb) {
        final PodcastShow show = PodcastCatalog.find(showId);
        if (show == null) {
            main.post(() -> cb.onResult(null, false, ERROR_UNKNOWN_SHOW));
            return;
        }
        AppExecutors.diskIO().execute(() -> {
            final PodcastStore.Feed cached = PodcastStore.loadFeed(app, showId);
            if (cached != null) {
                final List<Episode> shown = withArchive(showId, cached.episodes, cached.truncated);
                remember(shown);
                main.post(() -> cb.onResult(shown, true, null));
            }
            boolean stale = cached == null
                    || System.currentTimeMillis() - cached.fetchedAtMillis > FEED_MAX_AGE_MS
                    || cached.fetchedAtMillis > System.currentTimeMillis(); // saat geri alındıysa
            if (!forceRefresh && !stale) return;
            synchronized (inFlight) {
                List<Callback<List<Episode>>> waiting = inFlight.get(showId);
                if (waiting != null) {
                    waiting.add(cb); // F14: aynı dizi için ikinci istek açılmaz
                    return;
                }
                waiting = new ArrayList<>();
                waiting.add(cb);
                inFlight.put(showId, waiting);
            }
            AppExecutors.networkIO().execute(() -> fetchFeed(show, cached));
        });
    }

    @WorkerThread
    private void fetchFeed(PodcastShow show, @Nullable PodcastStore.Feed cached) {
        final String showId = show.id;
        final HttpFetcher.Response resp;
        try {
            resp = HttpFetcher.fetchFeed(show.feedUrl, HttpFetcher.feedLimitFor(showId),
                    cached != null ? cached.etag : null, cached != null ? cached.lastModified : null);
        } catch (Exception e) {
            Log.w(TAG, "Feed indirilemedi: " + showId, e);
            finishFeedFromCache(showId, cached, ERROR_NETWORK);
            return;
        }
        if (resp.notModified && cached != null) {
            AppExecutors.diskIO().execute(() -> {
                PodcastStore.saveFeed(app, showId, cached.episodes, System.currentTimeMillis(),
                        resp.etag, resp.lastModified, cached.truncated);
                List<Episode> shown = withArchive(showId, cached.episodes, cached.truncated);
                finishFeed(showId, shown, false, null);
            });
            return;
        }
        List<Episode> fresh = RssParser.parse(resp.body, show);
        if (fresh.isEmpty()) {
            finishFeedFromCache(showId, cached, ERROR_PARSE);
            return;
        }
        final List<Episode> list = Collections.unmodifiableList(new ArrayList<>(fresh));
        AppExecutors.diskIO().execute(() -> {
            PodcastStore.saveFeed(app, showId, list, System.currentTimeMillis(), resp.etag, resp.lastModified,
                    resp.truncated);
            // Arşiv diskIO'da (sıralı) okunur: aynı anda süren "Geçmiş bölümleri getir" kaydı kaybolmaz.
            List<Episode> shown = withArchive(showId, list, resp.truncated);
            remember(shown);
            finishFeed(showId, shown, false, null);
        });
    }

    /** Ağ/ayrıştırma hatası: elde önbellek varsa arşivle birleştirilmiş hâli döner. */
    private void finishFeedFromCache(String showId, @Nullable PodcastStore.Feed cached, String error) {
        if (cached == null) {
            finishFeed(showId, null, true, error);
            return;
        }
        AppExecutors.diskIO().execute(() ->
                finishFeed(showId, withArchive(showId, cached.episodes, cached.truncated), true, error));
    }

    /**
     * Feed listesine getirilmiş arşivdeki (feed'de olmayan) bölümleri ekler ve "daha eski bölüm var" bilgisini
     * günceller. YALNIZ diskIO'da.
     */
    @WorkerThread
    private List<Episode> withArchive(String showId, List<Episode> feed, boolean truncated) {
        List<Episode> archive = PodcastStore.loadArchive(app, showId);
        boolean hasArchive = archive != null && !archive.isEmpty();
        archived.put(showId, hasArchive);
        olderAvailable.put(showId, truncated && !hasArchive);
        if (!hasArchive) return feed;
        return Collections.unmodifiableList(ShowProgress.merge(feed, archive));
    }

    /** Feed kesik ve tam arşiv henüz getirilmedi (son yüklemeye göre). Ana thread'de güvenli. */
    public boolean hasOlderEpisodes(String showId) {
        return Boolean.TRUE.equals(olderAvailable.get(showId));
    }

    /** Dizinin tam arşivi getirildi (son yüklemeye göre). */
    public boolean hasArchive(String showId) {
        return Boolean.TRUE.equals(archived.get(showId));
    }

    public boolean isArchiveLoading(String showId) {
        return archiveInFlight.containsKey(showId);
    }

    /** Arşiv getirildikçe artar; listeleri önbellekte tutan ekranlar karşılaştırır. */
    public int listVersion() {
        return listVersion;
    }

    /**
     * "Geçmiş bölümleri getir": feed'in tamamını (boyut sınırı {@link HttpFetcher#MAX_ARCHIVE_BYTES}) indirir,
     * arşiv dosyasına yazar ve feed ile birleştirilmiş listeyi döner. Süren istek varsa ona katılır.
     * YALNIZ ana thread'den çağrılır; callback ana thread'de.
     */
    public void loadArchive(final String showId, final Callback<List<Episode>> cb) {
        final PodcastShow show = PodcastCatalog.find(showId);
        if (show == null) {
            main.post(() -> cb.onResult(null, false, ERROR_UNKNOWN_SHOW));
            return;
        }
        List<Callback<List<Episode>>> waiting = archiveInFlight.get(showId);
        if (waiting != null) {
            waiting.add(cb);
            return;
        }
        waiting = new ArrayList<>();
        waiting.add(cb);
        archiveInFlight.put(showId, waiting);
        AppExecutors.networkIO().execute(() -> {
            final List<Episode> full;
            try {
                HttpFetcher.Response resp = HttpFetcher.fetchFeed(show.feedUrl, HttpFetcher.MAX_ARCHIVE_BYTES,
                        null, null);
                full = RssParser.parse(resp.body, show);
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "Arşiv indirilemedi: " + showId, e);
                finishArchive(showId, null, e instanceof OutOfMemoryError ? ERROR_PARSE : ERROR_NETWORK);
                return;
            }
            if (full.isEmpty()) {
                finishArchive(showId, null, ERROR_PARSE);
                return;
            }
            AppExecutors.diskIO().execute(() -> {
                PodcastStore.saveArchive(app, showId, full);
                PodcastStore.Feed feed = PodcastStore.loadFeed(app, showId);
                List<Episode> base = feed != null ? feed.episodes : Collections.<Episode>emptyList();
                List<Episode> shown = withArchive(showId, base, feed != null && feed.truncated);
                remember(shown);
                listVersion++;
                finishArchive(showId, shown, null);
            });
        });
    }

    private void finishArchive(String showId, @Nullable List<Episode> data, @Nullable String error) {
        main.post(() -> {
            List<Callback<List<Episode>>> waiting = archiveInFlight.remove(showId);
            if (waiting == null) return;
            for (Callback<List<Episode>> c : waiting) c.onResult(data, false, error);
        });
    }

    /** Bekleyen bütün callback'lere sonucu ana thread'de iletir ve isteği kapatır. */
    private void finishFeed(String showId, @Nullable List<Episode> data, boolean fromCache, @Nullable String error) {
        final List<Callback<List<Episode>>> waiting;
        synchronized (inFlight) {
            waiting = inFlight.remove(showId);
        }
        if (waiting == null) return;
        main.post(() -> {
            for (Callback<List<Episode>> c : waiting) c.onResult(data, fromCache, error);
        });
    }

    /**
     * Önce dosya önbelleği; yoksa metin {@link Episode#transcriptType}'a göre indirilip ayrıştırılır
     * (BBC sayfası, VTT, SRT, NPR sayfası) ve yalnız başarılıysa önbelleğe yazılır.
     */
    public void loadTranscript(final Episode e, final Callback<Transcript> cb) {
        AppExecutors.diskIO().execute(() -> {
            Transcript cached = PodcastStore.loadTranscript(app, e.id);
            if (cached != null) {
                main.post(() -> cb.onResult(cached, true, null));
                return;
            }
            final String url = e.transcriptUrl;
            if (!e.hasTranscript() || !BbcAudioUrl.isSecure(url)) {
                main.post(() -> cb.onResult(null, false, ERROR_NO_PAGE));
                return;
            }
            AppExecutors.networkIO().execute(() -> {
                final String body;
                try {
                    body = HttpFetcher.fetchText(url, HttpFetcher.MAX_HTML_BYTES);
                } catch (Exception ex) {
                    Log.w(TAG, "Metin indirilemedi", ex);
                    main.post(() -> cb.onResult(null, false, ERROR_NETWORK));
                    return;
                }
                // F5: işaretçi yok + "no-transcript" ⇒ henüz yayımlanmadı; yalnız işaretçi yoksa PARSE.
                if (Episode.TT_NPR_PAGE.equals(e.transcriptType) && NprTranscriptParser.isNotReady(body)) {
                    main.post(() -> cb.onResult(null, false, ERROR_NOT_READY));
                    return;
                }
                final Transcript t = parseTranscript(e.transcriptType, body, url, e.showId);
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

    /** Türüne göre ayrıştırır; başarısızsa null. */
    @Nullable
    static Transcript parseTranscript(String type, @Nullable String body, String url, @Nullable String showId) {
        try {
            switch (type) {
                case Episode.TT_BBC_PAGE:
                    return TranscriptParser.parse(body, url);
                case Episode.TT_NPR_PAGE:
                    return NprTranscriptParser.parse(body, url);
                case Episode.TT_VTT:
                case Episode.TT_SRT:
                    return TimedTextParser.toTranscript(body, url, showId);
                default:
                    return null;
            }
        } catch (RuntimeException ex) {
            // Ayrıştırıcı hatası uygulamayı düşürmesin (ör. beklenmedik biçimde regex taşması).
            Log.w(TAG, "Metin ayrıştırılamadı: " + type, ex);
            return null;
        }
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

    /** Bellekte yoksa dizinin feed önbelleğinden, orada da yoksa arşivlerden arar. YALNIZ diskIO'da. */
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
        // Tur 7 (telefonda bulundu): "Geçmiş bölümleri getir" ile gelen eski bölümler yalnız arşiv dosyasında.
        // Feed'lerde yoksa arşivlere bak (büyük dosyalar; ancak feed'de bulunamayınca okunur).
        for (String id : shows) {
            List<Episode> archive = PodcastStore.loadArchive(app, id);
            if (archive == null) continue;
            for (Episode a : archive) {
                if (a.id.equals(episodeId)) {
                    byId.put(a.id, a);
                    return a;
                }
            }
        }
        return null;
    }

    private void remember(List<Episode> list) {
        for (Episode e : list) byId.put(e.id, e);
    }
}
