package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
import android.os.SystemClock;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.session.LibraryResult;
import androidx.media3.session.MediaBrowser;
import androidx.media3.session.MediaConstants;
import androidx.media3.session.SessionToken;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.ListenableFuture;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Tur 7: RadioService'e Android Auto gibi bir MediaBrowser ile bağlanır; kitaplık ağacını ve tarayıcıdan
 * istasyon çalmayı (setMediaItem → servisin PLAY_STATION yolu) uçtan uca dener. Ağ gerektirir.
 */
@RunWith(AndroidJUnit4.class)
public class MediaLibraryServiceTest {
    private static final long TIMEOUT_S = 20;

    private Context context;
    private MediaBrowser browser;

    @Before
    public void connect() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        SessionToken token = new SessionToken(context, new ComponentName(context, RadioService.class));
        ListenableFuture<MediaBrowser> f = onMain(() -> new MediaBrowser.Builder(context, token).buildAsync());
        browser = f.get(TIMEOUT_S, TimeUnit.SECONDS);
    }

    @After
    public void release() {
        if (browser == null) return;
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            browser.stop();
            browser.release();
        });
    }

    @Test
    public void browseTree() throws Exception {
        LibraryResult<MediaItem> root = onMain(() -> browser.getLibraryRoot(null)).get(TIMEOUT_S, TimeUnit.SECONDS);
        assertNotNull(root.value);
        assertEquals(MediaIds.ROOT, root.value.mediaId);

        ImmutableList<MediaItem> top = children(MediaIds.ROOT);
        assertEquals(2, top.size());
        assertEquals(MediaIds.RADIO, top.get(0).mediaId);
        assertEquals(MediaIds.PODCAST, top.get(1).mediaId);
        assertTrue(top.get(0).mediaMetadata.isBrowsable);

        ImmutableList<MediaItem> stations = children(MediaIds.RADIO);
        assertEquals(StationRepository.getStations().size(), stations.size());
        MediaItem first = stations.get(0);
        assertTrue(first.mediaMetadata.isPlayable);
        assertNotNull(MediaIds.stationUrl(first.mediaId));
        assertNotNull(first.mediaMetadata.artworkData);
        assertNotNull(first.mediaMetadata.extras);
        assertFalse(first.mediaMetadata.extras.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, "")
                .isEmpty());

        ImmutableList<MediaItem> shows = children(MediaIds.PODCAST);
        assertEquals(PodcastCatalog.all().size(), shows.size());
        assertTrue(shows.get(0).mediaMetadata.isBrowsable);

        // Bölümler (önbellek ya da ağ): her öğe oynatılabilir bölüm kimliği taşır.
        ImmutableList<MediaItem> episodes = children(shows.get(0).mediaId);
        for (MediaItem e : episodes) assertNotNull(MediaIds.episodeParts(e.mediaId));

        LibraryResult<ImmutableList<MediaItem>> bad =
                onMain(() -> browser.getChildren("yok", 0, 10, null)).get(TIMEOUT_S, TimeUnit.SECONDS);
        assertTrue(bad.resultCode != LibraryResult.RESULT_SUCCESS);

        LibraryResult<MediaItem> item =
                onMain(() -> browser.getItem(first.mediaId)).get(TIMEOUT_S, TimeUnit.SECONDS);
        assertNotNull(item.value);
        assertEquals(first.mediaMetadata.title, item.value.mediaMetadata.title);
    }

    @Test
    public void playStationFromBrowser() throws Exception {
        Station target = StationRepository.getDefault();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            browser.setMediaItem(new MediaItem.Builder().setMediaId(MediaIds.station(target.getUrl())).build());
            browser.prepare();
            browser.play();
        });
        long deadline = SystemClock.elapsedRealtime() + TimeUnit.SECONDS.toMillis(TIMEOUT_S);
        boolean playing = false;
        while (SystemClock.elapsedRealtime() < deadline) {
            Boolean p = onMain(() -> browser.isPlaying());
            if (p) {
                playing = true;
                break;
            }
            SystemClock.sleep(250);
        }
        assertTrue("istasyon çalmaya başlamadı", playing);
        String title = onMain(() -> String.valueOf(browser.getMediaMetadata().title));
        assertEquals(target.getName(), title);
        assertEquals(Player.STATE_READY, (int) onMain(() -> browser.getPlaybackState()));
    }

    private ImmutableList<MediaItem> children(String parentId) throws Exception {
        LibraryResult<ImmutableList<MediaItem>> r = onMain(() -> browser.getChildren(parentId, 0, 200, null))
                .get(TIMEOUT_S, TimeUnit.SECONDS);
        assertEquals(LibraryResult.RESULT_SUCCESS, r.resultCode);
        assertNotNull(r.value);
        return r.value;
    }

    private static <T> T onMain(Callable<T> c) {
        AtomicReference<T> out = new AtomicReference<>();
        AtomicReference<Exception> err = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try {
                out.set(c.call());
            } catch (Exception e) {
                err.set(e);
            }
        });
        if (err.get() != null) throw new AssertionError(err.get());
        return out.get();
    }
}
