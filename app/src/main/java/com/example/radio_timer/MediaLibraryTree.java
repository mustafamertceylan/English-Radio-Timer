package com.example.radio_timer;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.annotation.WorkerThread;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaConstants;
import androidx.media3.session.MediaSession;

import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.SettableFuture;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tur 7: Android Auto / medya tarayıcıları için kitaplık ağacı ({@link MediaIds}). Kök → Radyo (bölge başlıklı
 * istasyonlar) ve Podcast (diziler → son bölümler). Kapaklar rozet + palet renkleri (oturum kapağıyla aynı
 * görünüm, küçük). Bütün liste üretimi diskIO'da; sonuç {@link ListenableFuture}.
 */
@OptIn(markerClass = UnstableApi.class)
final class MediaLibraryTree {
    private static final String TAG = "MediaLibraryTree";
    /** Tarayıcı kapakları küçük tutulur (Binder sınırı; liste başına onlarca öğe). */
    private static final int ART_PX = 144;
    /** Bir dizide listelenen en çok bölüm (en yeniler). */
    static final int EPISODE_LIMIT = 100;

    private final Context app;
    /** {primaryContainer, onPrimaryContainer}; servis her istekte güncel paleti verir. */
    private volatile int[] colors;
    /** rozet|renkler → PNG. */
    private final Map<String, byte[]> artCache = Collections.synchronizedMap(new HashMap<>());

    MediaLibraryTree(@NonNull Context context, @NonNull int[] colors) {
        this.app = context.getApplicationContext();
        this.colors = colors;
    }

    void setColors(@NonNull int[] colors) {
        this.colors = colors;
    }

    // ------------------------------------------------------------------ klasörler

    @NonNull
    MediaItem root() {
        return folder(MediaIds.ROOT, app.getString(R.string.app_title), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED);
    }

    /** Kökün çocukları: Auto bunları sekme olarak gösterir. */
    @NonNull
    List<MediaItem> rootChildren() {
        return ImmutableList.of(
                folder(MediaIds.RADIO, app.getString(R.string.lib_radio), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS),
                folder(MediaIds.PODCAST, app.getString(R.string.lib_podcast), MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS));
    }

    /** Kök için içerik biçimi ipuçları (liste görünümü). */
    @NonNull
    static Bundle rootExtras() {
        Bundle b = new Bundle();
        b.putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM);
        b.putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM);
        return b;
    }

    private MediaItem folder(String id, String title, @MediaMetadata.MediaType int type) {
        return new MediaItem.Builder()
                .setMediaId(id)
                .setMediaMetadata(new MediaMetadata.Builder()
                        .setTitle(title)
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(type)
                        .build())
                .build();
    }

    // ------------------------------------------------------------------ çocuklar

    /** Klasörün çocukları; bilinmeyen klasör için null. */
    @Nullable
    ListenableFuture<List<MediaItem>> children(@NonNull String parentId) {
        if (MediaIds.ROOT.equals(parentId)) return done(rootChildren());
        if (MediaIds.RADIO.equals(parentId)) return onDisk(this::stations);
        if (MediaIds.PODCAST.equals(parentId)) return onDisk(this::shows);
        String showId = MediaIds.showId(parentId);
        if (showId != null && PodcastCatalog.find(showId) != null) return episodes(showId);
        return null;
    }

    /** Tek öğe (ör. tarayıcının onGetItem'ı); bulunamazsa sonuç null. */
    @NonNull
    ListenableFuture<MediaItem> item(@NonNull String mediaId) {
        if (MediaIds.ROOT.equals(mediaId)) return done(root());
        for (MediaItem f : rootChildren()) if (f.mediaId.equals(mediaId)) return done(f);
        SettableFuture<MediaItem> out = SettableFuture.create();
        AppExecutors.diskIO().execute(() -> {
            try {
                out.set(itemNow(mediaId));
            } catch (RuntimeException e) {
                out.setException(e);
            }
        });
        return out;
    }

    @WorkerThread
    @Nullable
    MediaItem itemNow(@NonNull String mediaId) {
        String url = MediaIds.stationUrl(mediaId);
        if (url != null) {
            Station s = StationRepository.findByUrl(url);
            return s != null ? stationItem(s) : null;
        }
        String showId = MediaIds.showId(mediaId);
        if (showId != null) {
            PodcastShow show = PodcastCatalog.find(showId);
            return show != null ? showItem(show) : null;
        }
        String[] ep = MediaIds.episodeParts(mediaId);
        if (ep != null) {
            Episode e = PodcastRepository.get(app).findOnDisk(ep[0], ep[1]);
            if (e == null) return null;
            EpisodeState st = PodcastStore.snapshot(app, DateKeys.today()).get(e.id);
            return episodeItem(e, st);
        }
        return null;
    }

    @WorkerThread
    private List<MediaItem> stations() {
        List<MediaItem> out = new ArrayList<>();
        for (Station s : StationRepository.getStations()) out.add(stationItem(s));
        return out;
    }

    @WorkerThread
    private List<MediaItem> shows() {
        List<MediaItem> out = new ArrayList<>();
        for (PodcastShow s : PodcastCatalog.all()) out.add(showItem(s));
        return out;
    }

    /** Dizinin bölümleri (önce önbellek; ağ yalnız önbellek yoksa). En yeni {@link #EPISODE_LIMIT} bölüm. */
    private ListenableFuture<List<MediaItem>> episodes(@NonNull String showId) {
        SettableFuture<List<MediaItem>> out = SettableFuture.create();
        PodcastRepository.get(app).loadEpisodes(showId, false, (list, fromCache, error) -> {
            if (out.isDone()) return; // önbellek + ağ: ilk sonuç yeter
            if (list == null) {
                out.set(Collections.emptyList());
                return;
            }
            final List<Episode> episodes = new ArrayList<>(list);
            AppExecutors.diskIO().execute(() -> {
                try {
                    Collections.sort(episodes, (a, b) -> Long.compare(b.pubDateMillis, a.pubDateMillis));
                    Map<String, EpisodeState> states = PodcastStore.snapshot(app, DateKeys.today());
                    List<MediaItem> items = new ArrayList<>();
                    for (Episode e : episodes) {
                        if (items.size() >= EPISODE_LIMIT) break;
                        items.add(episodeItem(e, states.get(e.id)));
                    }
                    out.set(items);
                } catch (RuntimeException e) {
                    out.setException(e);
                }
            });
        });
        return out;
    }

    // ------------------------------------------------------------------ öğeler

    @WorkerThread
    @NonNull
    MediaItem stationItem(@NonNull Station s) {
        String sub = app.getString(R.string.lib_station_sub, regionLabel(s.getRegion()), app.getString(s.getGenreRes()));
        Bundle extras = new Bundle();
        extras.putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, regionLabel(s.getRegion()));
        MediaMetadata.Builder md = new MediaMetadata.Builder()
                .setTitle(s.getName())
                .setDisplayTitle(s.getName())
                .setArtist(sub)
                .setSubtitle(sub)
                .setStation(s.getName())
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                .setExtras(extras);
        art(md, s.getBadge());
        return new MediaItem.Builder().setMediaId(MediaIds.station(s.getUrl())).setMediaMetadata(md.build()).build();
    }

    @WorkerThread
    @NonNull
    MediaItem showItem(@NonNull PodcastShow show) {
        MediaMetadata.Builder md = new MediaMetadata.Builder()
                .setTitle(show.title)
                .setSubtitle(app.getString(show.levelRes))
                .setArtist(app.getString(show.levelRes))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST);
        art(md, show.id.toUpperCase(java.util.Locale.ROOT));
        return new MediaItem.Builder().setMediaId(MediaIds.show(show.id)).setMediaMetadata(md.build()).build();
    }

    /** Bölüm: başlık, dizi adı, süre, dinlenme durumu (Auto'da ilerleme göstergesi). */
    @WorkerThread
    @NonNull
    MediaItem episodeItem(@NonNull Episode e, @Nullable EpisodeState st) {
        PodcastShow show = PodcastCatalog.find(e.showId);
        String showTitle = show != null ? show.title : "";
        long dur = e.durationMs > 0 ? e.durationMs : st != null ? st.durationMs : 0L;
        Bundle extras = new Bundle();
        if (st != null && st.everCompleted) {
            extras.putInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS,
                    MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED);
        } else if (st != null && st.positionMs > 0 && dur > 0) {
            extras.putInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS,
                    MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED);
            extras.putDouble(MediaConstants.EXTRAS_KEY_COMPLETION_PERCENTAGE,
                    Math.min(1d, Math.max(0d, st.positionMs / (double) dur)));
        } else {
            extras.putInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS,
                    MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_NOT_PLAYED);
        }
        MediaMetadata.Builder md = new MediaMetadata.Builder()
                .setTitle(e.title)
                .setDisplayTitle(e.title)
                .setArtist(showTitle)
                .setSubtitle(showTitle)
                .setAlbumTitle(showTitle)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                .setExtras(extras);
        if (dur > 0) md.setDurationMs(dur);
        if (show != null) art(md, show.id.toUpperCase(java.util.Locale.ROOT));
        return new MediaItem.Builder().setMediaId(MediaIds.episode(e.showId, e.id)).setMediaMetadata(md.build()).build();
    }

    // ------------------------------------------------------------------ son dinlenen (devam et)

    /**
     * Tur 7: "son dinlenen" (Bluetooth ▶ uygulama kapalıyken, sistemin medya kartı). Bölümse kaldığın yerle;
     * istasyonsa canlı. Hiçbiri yoksa varsayılan istasyon.
     */
    @NonNull
    ListenableFuture<MediaSession.MediaItemsWithStartPosition> lastMedia() {
        SettableFuture<MediaSession.MediaItemsWithStartPosition> out = SettableFuture.create();
        AppExecutors.diskIO().execute(() -> {
            try {
                out.set(lastMediaNow());
            } catch (RuntimeException e) {
                out.setException(e);
            }
        });
        return out;
    }

    @WorkerThread
    @NonNull
    private MediaSession.MediaItemsWithStartPosition lastMediaNow() {
        PreferenceHelper prefs = new PreferenceHelper(app);
        if (PreferenceHelper.MEDIA_EPISODE.equals(prefs.getLastMediaType())) {
            String showId = prefs.getLastShowId();
            String episodeId = prefs.getLastEpisodeId();
            if (episodeId != null) {
                Episode e = PodcastRepository.get(app).findOnDisk(showId, episodeId);
                if (e != null) {
                    EpisodeState st = PodcastStore.snapshot(app, DateKeys.today()).get(e.id);
                    long pos = st != null && !st.everCompleted ? Math.max(0L, st.positionMs) : 0L;
                    return new MediaSession.MediaItemsWithStartPosition(
                            ImmutableList.of(episodeItem(e, st)), 0, pos);
                }
                Log.w(TAG, "Son bölüm önbellekte yok; son istasyona düşülüyor");
            }
        }
        Station s = StationRepository.findByUrl(prefs.getLastStationUrl());
        if (s == null) s = StationRepository.getDefault();
        return new MediaSession.MediaItemsWithStartPosition(ImmutableList.of(stationItem(s)), 0, 0L);
    }

    // ------------------------------------------------------------------ yardımcılar

    @NonNull
    String regionLabel(@NonNull String region) {
        switch (region) {
            case Station.REGION_UK: return app.getString(R.string.region_uk);
            case Station.REGION_NA: return app.getString(R.string.region_na);
            case Station.REGION_IE: return app.getString(R.string.region_ie);
            case Station.REGION_OCEANIA: return app.getString(R.string.region_oc);
            case Station.REGION_AFRICA: return app.getString(R.string.region_af);
            case Station.REGION_ASIA: return app.getString(R.string.region_as);
            default: return "";
        }
    }

    @WorkerThread
    private void art(MediaMetadata.Builder md, @Nullable String badge) {
        byte[] data = artwork(badge);
        if (data != null) md.setArtworkData(data, MediaMetadata.PICTURE_TYPE_FRONT_COVER);
    }

    @WorkerThread
    @Nullable
    private byte[] artwork(@Nullable String badge) {
        if (badge == null || badge.isEmpty()) return null;
        int[] c = colors;
        String key = badge + '|' + c[0] + '|' + c[1];
        byte[] cached = artCache.get(key);
        if (cached != null) return cached;
        try {
            Bitmap bmp = RadioService.badgeBitmap(badge, c[0], c[1], ART_PX);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            bmp.recycle();
            byte[] data = out.toByteArray();
            artCache.put(key, data);
            return data;
        } catch (RuntimeException e) {
            Log.w(TAG, "Kapak üretilemedi", e);
            return null;
        }
    }

    private static <T> ListenableFuture<T> done(T value) {
        SettableFuture<T> f = SettableFuture.create();
        f.set(value);
        return f;
    }

    private interface Work<T> {
        T run();
    }

    private static <T> ListenableFuture<T> onDisk(Work<T> work) {
        SettableFuture<T> out = SettableFuture.create();
        AppExecutors.diskIO().execute(() -> {
            try {
                out.set(work.run());
            } catch (RuntimeException e) {
                out.setException(e);
            }
        });
        return out;
    }
}
