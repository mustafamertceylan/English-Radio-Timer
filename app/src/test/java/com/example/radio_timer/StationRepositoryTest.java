package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class StationRepositoryTest {

    @Test
    public void seventeenStations_uniqueHttpsUrls_andNames() {
        List<Station> all = StationRepository.getStations();
        assertEquals(17, all.size());
        Set<String> urls = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (Station s : all) {
            assertTrue(s.getUrl(), BbcAudioUrl.isSecure(s.getUrl()));
            assertTrue(s.getUrl(), urls.add(s.getUrl()));
            assertTrue(s.getName(), names.add(s.getName()));
            assertEquals(s.getName(), 2, s.getBadge().length());
            assertTrue(s.getName(), s.getGenreRes() != 0);
            assertTrue(s.getName(), Arrays.asList("B2", "B2–C1", "C1").contains(s.getLevel()));
        }
    }

    @Test
    public void everyRegionHasStation_listInRegionOrder_musicHeavyLast() {
        List<String> regions = StationRepository.regions();
        assertEquals(Arrays.asList(Station.REGION_UK, Station.REGION_NA, Station.REGION_IE,
                Station.REGION_OCEANIA, Station.REGION_AFRICA, Station.REGION_ASIA), regions);
        int lastRegionIdx = 0;
        boolean musicSeen = false;
        String currentRegion = null;
        for (Station s : StationRepository.getStations()) {
            int idx = regions.indexOf(s.getRegion());
            assertTrue(s.getName(), idx >= 0);
            assertTrue(s.getName(), idx >= lastRegionIdx);
            if (!s.getRegion().equals(currentRegion)) {
                currentRegion = s.getRegion();
                musicSeen = false;
            }
            if (s.isMusicHeavy()) musicSeen = true;
            else assertFalse("müzik ağırlıklı bölge sonunda olmalı: " + s.getName(), musicSeen);
            lastRegionIdx = idx;
        }
        int total = 0;
        for (String r : regions) {
            List<Station> list = StationRepository.byRegion(r);
            assertFalse(r, list.isEmpty());
            for (Station s : list) assertEquals(r, s.getRegion());
            total += list.size();
        }
        assertEquals(StationRepository.getStations().size(), total);
        assertSame(StationRepository.getStations(), StationRepository.byRegion(null));
        assertSame(StationRepository.getStations(), StationRepository.byRegion(""));
        assertTrue(StationRepository.byRegion("xx").isEmpty());
    }

    @Test
    public void defaultIsBbcWorldService_unchanged() {
        Station d = StationRepository.getDefault();
        assertEquals("BBC World Service", d.getName());
        assertEquals("https://stream.live.vc.bbcmedia.co.uk/bbc_world_service", d.getUrl());
    }

    @Test
    public void previousUrlsUnchanged_soSavedLastStationStillResolves() {
        String[] old = {
                "https://stream.live.vc.bbcmedia.co.uk/bbc_world_service",
                "https://media-ssl.musicradio.com/LBCNewsUK",
                "https://npr-ice.streamguys1.com/live.mp3",
                "https://fm939.wnyc.org/wnycfm",
                "https://kexp-mp3-128.streamguys1.com/kexp128.mp3",
        };
        for (String u : old) {
            Station s = StationRepository.findByUrl(u);
            assertNotNull(u, s);
            assertEquals(u, s.getUrl());
        }
    }

    @Test
    public void legacyCbcUrl_mapsToRadioOneToronto() {
        Station s = StationRepository.findByUrl(
                "https://cbcradiolive.akamaized.net/hls/live/2041057/ES_R1ETR/master.m3u8");
        assertNotNull(s);
        assertEquals("CBC Radio One", s.getName());
        assertEquals("https://playerservices.streamtheworld.com/api/livestream-redirect/CBLAFM_CBC.mp3", s.getUrl());
        assertEquals(s.getUrl(), StationRepository.canonicalUrl(StationRepository.LEGACY_CBC_URL));
        assertEquals("x", StationRepository.canonicalUrl("x"));
        assertNull(StationRepository.canonicalUrl(null));
        assertNull(StationRepository.findByUrl(null));
        assertNull(StationRepository.findByUrl("https://example.com/none"));
    }

    @Test
    public void hlsUrls_endWithM3u8_soServiceDetectsHlsByExtension() {
        int hls = 0;
        for (Station s : StationRepository.getStations()) {
            String lower = s.getUrl().toLowerCase(Locale.US);
            if (lower.contains("m3u8")) {
                hls++;
                assertTrue(s.getUrl(), lower.endsWith(".m3u8"));
            }
        }
        assertEquals(5, hls); // Radio 4, Scotland, ABC ×2, RNZ
        // Radio 4: Uri.getLastPathSegment "%3d" çözer; uzantı yine ".m3u8"dir.
        assertTrue(StationRepository.findByUrl(
                "https://as-hls-ww-live.akamaized.net/pool_55057080/live/ww/bbc_radio_fourfm/bbc_radio_fourfm.isml/"
                        + "bbc_radio_fourfm-audio%3d96000.norewind.m3u8") != null);
    }

    @Test
    public void nowPlaying_cleaned_trimmed_limited_stationNameDropped() {
        assertEquals("", RadioService.cleanNowPlaying(null, "KEXP 90.3"));
        assertEquals("", RadioService.cleanNowPlaying("   ", "KEXP 90.3"));
        assertEquals("", RadioService.cleanNowPlaying(" kexp 90.3 ", "KEXP 90.3"));
        assertEquals("Artist - Song", RadioService.cleanNowPlaying("  Artist \n - Song ", "KEXP 90.3"));
        StringBuilder longTitle = new StringBuilder();
        for (int i = 0; i < 30; i++) longTitle.append("abcde ");
        String cleaned = RadioService.cleanNowPlaying(longTitle, null);
        assertTrue(cleaned.length() <= RadioService.MAX_NOW_PLAYING_CHARS);
        assertTrue(cleaned.startsWith("abcde abcde"));
    }
    @Test
    public void filterGroups_orderAndAfricaAsiaMerged() {
        assertEquals(Arrays.asList("uk", "na", "ie", "oc", "afas"), StationRepository.filterGroups());
        assertEquals("afas", Station.FILTER_AFRICA_ASIA);
        // Bölgeler değişmedi (satır başlıkları af/as kalır)
        assertEquals(Arrays.asList("uk", "na", "ie", "oc", "af", "as"), StationRepository.regions());
    }

    @Test
    public void byFilter_allSingleRegionAndAfricaAsia() {
        assertSame(StationRepository.getStations(), StationRepository.byFilter(""));
        assertSame(StationRepository.getStations(), StationRepository.byFilter(null));
        assertEquals(StationRepository.byRegion(Station.REGION_UK), StationRepository.byFilter(Station.REGION_UK));
        assertEquals(StationRepository.byRegion(Station.REGION_OCEANIA),
                StationRepository.byFilter(Station.REGION_OCEANIA));

        List<Station> afas = StationRepository.byFilter(Station.FILTER_AFRICA_ASIA);
        List<Station> expected = new java.util.ArrayList<>(StationRepository.byRegion(Station.REGION_AFRICA));
        expected.addAll(StationRepository.byRegion(Station.REGION_ASIA));
        assertEquals(expected, afas); // bölge sırasıyla: önce Afrika, sonra Asya
        assertEquals(2, afas.size());
        assertEquals("SAfm", afas.get(0).getName());
        assertEquals("CNA938", afas.get(1).getName());
        for (Station s : afas) assertTrue(s.getRegion().equals("af") || s.getRegion().equals("as"));

        assertTrue(StationRepository.byFilter("xx").isEmpty());
    }

    @Test
    public void filtersCoverEveryStationExactlyOnce() {
        int total = 0;
        Set<String> urls = new HashSet<>();
        for (String f : StationRepository.filterGroups()) {
            for (Station s : StationRepository.byFilter(f)) {
                total++;
                urls.add(s.getUrl());
            }
        }
        assertEquals(StationRepository.getStations().size(), total);
        assertEquals(total, urls.size());
    }

    @Test
    public void stationFilterMigration_oldAfricaAsiaBecomesAfas() {
        assertEquals("afas", PreferenceHelper.migrateStationFilter("af"));
        assertEquals("afas", PreferenceHelper.migrateStationFilter("as"));
        assertEquals("afas", PreferenceHelper.migrateStationFilter("afas"));
        assertEquals("uk", PreferenceHelper.migrateStationFilter("uk"));
        assertEquals("oc", PreferenceHelper.migrateStationFilter("oc"));
        assertEquals("", PreferenceHelper.migrateStationFilter(""));
        assertEquals("", PreferenceHelper.migrateStationFilter(null));
        assertEquals("", PreferenceHelper.migrateStationFilter("eu"));
    }
}
