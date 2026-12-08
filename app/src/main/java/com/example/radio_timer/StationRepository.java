package com.example.radio_timer;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * İstasyon listesinin tek kaynağı (docs/tur4c-kararlar.md §7.1; URL'ler 2026-12-01'de curl ile doğrulandı).
 * Tur 4'e kadarki istasyonların URL'leri değişmez (kayıtlı "son istasyon" bozulmasın); yalnız CBC'nin eski
 * (aslında CBC Music çalan) adresi {@link #findByUrl} içinde yeni CBC Radio One'a eşlenir.
 * HLS adreslerinin hepsi ".m3u8" ile biter; servis türü uzantıdan çıkarır.
 */
public final class StationRepository {

    /** Eski CBC adresi (Tur 1–4); yalnız takma ad olarak tanınır. */
    static final String LEGACY_CBC_URL =
            "https://cbcradiolive.akamaized.net/hls/live/2041057/ES_R1ETR/master.m3u8";
    static final String CBC_URL =
            "https://playerservices.streamtheworld.com/api/livestream-redirect/CBLAFM_CBC.mp3";

    private static final List<String> REGIONS = Collections.unmodifiableList(Arrays.asList(
            Station.REGION_UK, Station.REGION_NA, Station.REGION_IE,
            Station.REGION_OCEANIA, Station.REGION_AFRICA, Station.REGION_ASIA));

    /** Filtre chip sırası (K13): Afrika ve Asya tek chip'te. */
    private static final List<String> FILTER_GROUPS = Collections.unmodifiableList(Arrays.asList(
            Station.REGION_UK, Station.REGION_NA, Station.REGION_IE,
            Station.REGION_OCEANIA, Station.FILTER_AFRICA_ASIA));

    private static final List<Station> STATIONS;

    static {
        List<Station> list = new ArrayList<>();
        // Britanya
        list.add(new Station("BBC World Service",
                "https://stream.live.vc.bbcmedia.co.uk/bbc_world_service",
                Station.REGION_UK, "UK", R.string.genre_news, "B2–C1", false));
        list.add(new Station("BBC Radio 4",
                "https://as-hls-ww-live.akamaized.net/pool_55057080/live/ww/bbc_radio_fourfm/"
                        + "bbc_radio_fourfm.isml/bbc_radio_fourfm-audio%3d96000.norewind.m3u8",
                Station.REGION_UK, "UK", R.string.genre_talk, "B2–C1", false));
        list.add(new Station("BBC Radio Scotland",
                "https://as-hls-ww-live.akamaized.net/pool_43322914/live/ww/bbc_radio_scotland_fm/"
                        + "bbc_radio_scotland_fm.isml/bbc_radio_scotland_fm-audio%3d96000.norewind.m3u8",
                Station.REGION_UK, "UK", R.string.genre_news_talk, "C1", false));
        list.add(new Station("LBC News",
                "https://media-ssl.musicradio.com/LBCNewsUK",
                Station.REGION_UK, "UK", R.string.genre_news, "C1", false));
        // Kuzey Amerika (müzik ağırlıklı KEXP bölge sonunda)
        list.add(new Station("NPR News",
                "https://npr-ice.streamguys1.com/live.mp3",
                Station.REGION_NA, "US", R.string.genre_news, "B2–C1", false));
        list.add(new Station("WNYC 93.9 FM",
                "https://fm939.wnyc.org/wnycfm",
                Station.REGION_NA, "US", R.string.genre_news_talk, "C1", false));
        list.add(new Station("C-SPAN Radio",
                "https://playerservices.streamtheworld.com/api/livestream-redirect/CSPANRADIO.mp3",
                Station.REGION_NA, "US", R.string.genre_talk_clear, "B2–C1", false));
        list.add(new Station("KCRW News24",
                "https://streams.kcrw.com/news24_mp3",
                Station.REGION_NA, "US", R.string.genre_news, "C1", false));
        list.add(new Station("CBC Radio One", CBC_URL,
                Station.REGION_NA, "CA", R.string.genre_news_talk, "B2–C1", false));
        list.add(new Station("KEXP 90.3",
                "https://kexp-mp3-128.streamguys1.com/kexp128.mp3",
                Station.REGION_NA, "US", R.string.genre_music, "C1", true));
        // İrlanda (RTÉ'nin HLS adresi oturumlu, 410 ⇒ MP3 Icecast)
        list.add(new Station("RTÉ Radio 1",
                "https://icecast.rte.ie/radio1",
                Station.REGION_IE, "IE", R.string.genre_news_talk, "B2–C1", false));
        list.add(new Station("Newstalk",
                "https://edge.audioxi.com/NT",
                Station.REGION_IE, "IE", R.string.genre_talk, "C1", false));
        // Avustralya / Yeni Zelanda
        list.add(new Station("ABC NewsRadio",
                "https://streaming.abc-cdn.net.au/audio/hls/newsradio.m3u8",
                Station.REGION_OCEANIA, "AU", R.string.genre_news, "B2–C1", false));
        list.add(new Station("ABC Radio National",
                "https://streaming.abc-cdn.net.au/audio/hls/rnnsw.m3u8",
                Station.REGION_OCEANIA, "AU", R.string.genre_doc_talk, "C1", false));
        list.add(new Station("RNZ National",
                "https://radionz.streamguys1.com/national/national/national/national-mainstream/playlist.m3u8",
                Station.REGION_OCEANIA, "NZ", R.string.genre_news_doc, "B2", false));
        // Afrika
        list.add(new Station("SAfm",
                "https://playerservices.streamtheworld.com/api/livestream-redirect/SAFMAAC.aac",
                Station.REGION_AFRICA, "ZA", R.string.genre_talk, "C1", false));
        // Asya
        list.add(new Station("CNA938",
                "https://playerservices.streamtheworld.com/api/livestream-redirect/938NOW_PREM.aac",
                Station.REGION_ASIA, "SG", R.string.genre_news_business, "B2", false));
        STATIONS = Collections.unmodifiableList(sortByRegion(list));
    }

    private StationRepository() {}

    /** Bölge sırası korunarak sıralar; bölge içinde müzik ağırlıklılar sonda (kararlı). */
    static List<Station> sortByRegion(List<Station> in) {
        List<Station> out = new ArrayList<>(in.size());
        for (String region : REGIONS) {
            for (Station s : in) if (region.equals(s.getRegion()) && !s.isMusicHeavy()) out.add(s);
            for (Station s : in) if (region.equals(s.getRegion()) && s.isMusicHeavy()) out.add(s);
        }
        return out;
    }

    /** Değiştirilemez liste: bölge sırasına göre; bölge içinde müzik ağırlıklılar sonda. */
    public static List<Station> getStations() {
        return STATIONS;
    }

    /** {@code REGION_*} sırası (chip ve başlık sırası). */
    public static List<String> regions() {
        return REGIONS;
    }

    /** Bölgenin istasyonları (liste sırasıyla); null ya da "" ⇒ hepsi. Bilinmeyen bölge ⇒ boş liste. */
    public static List<Station> byRegion(@Nullable String region) {
        if (region == null || region.isEmpty()) return STATIONS;
        List<Station> out = new ArrayList<>();
        for (Station s : STATIONS) if (region.equals(s.getRegion())) out.add(s);
        return Collections.unmodifiableList(out);
    }

    /** Filtre chip sırası: uk, na, ie, oc, afas (docs/tur4d-kararlar.md K13). */
    public static List<String> filterGroups() {
        return FILTER_GROUPS;
    }

    /**
     * Filtrenin istasyonları (liste sırasıyla): null ya da "" ⇒ hepsi; {@code afas} ⇒ af ∪ as (bölge sırasıyla);
     * tek bölge ⇒ {@link #byRegion}. Bilinmeyen değer ⇒ boş liste.
     */
    public static List<Station> byFilter(@Nullable String filter) {
        if (Station.FILTER_AFRICA_ASIA.equals(filter)) {
            List<Station> out = new ArrayList<>();
            for (Station s : STATIONS) {
                if (Station.REGION_AFRICA.equals(s.getRegion()) || Station.REGION_ASIA.equals(s.getRegion())) {
                    out.add(s);
                }
            }
            return Collections.unmodifiableList(out);
        }
        return byRegion(filter);
    }

    /** BBC World Service (değişmez). */
    public static Station getDefault() {
        return STATIONS.get(0);
    }

    /** Bilinen eski adresleri güncel adrese çevirir (şimdilik yalnız CBC); diğerleri aynen döner. */
    @Nullable
    public static String canonicalUrl(@Nullable String url) {
        return LEGACY_CBC_URL.equals(url) ? CBC_URL : url;
    }

    /** URL ⇒ istasyon; eski CBC adresi yeni CBC Radio One'a eşlenir. Bilinmiyorsa null. */
    @Nullable
    public static Station findByUrl(@Nullable String url) {
        if (url == null) return null;
        String key = canonicalUrl(url);
        for (Station s : STATIONS) {
            if (s.getUrl().equals(key)) return s;
        }
        return null;
    }
}
