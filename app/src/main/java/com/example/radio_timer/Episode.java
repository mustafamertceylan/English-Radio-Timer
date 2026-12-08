package com.example.radio_timer;

import androidx.annotation.Nullable;

/** Bir podcast bölümü (feed'den). Değişmez. (docs/tur4c-kararlar.md §3.1) */
public final class Episode {
    /** Metin türleri. */
    public static final String TT_NONE = "";
    public static final String TT_BBC_PAGE = "bbc";
    public static final String TT_VTT = "vtt";
    public static final String TT_SRT = "srt";
    public static final String TT_NPR_PAGE = "npr";

    /** guid (birincil anahtar). */
    public final String id;
    public final String showId;
    public final String title;
    /** "Web sayfasında aç" bağlantısı (yalnız https); yoksa null. BBC'de transkript sayfasıyla aynıdır. */
    @Nullable public final String pageUrl;
    /** BBC medya kimliği (yalnız BBC); ses URL'si {@link BbcAudioUrl#fromVpid} ile kurulur. */
    @Nullable public final String vpid;
    /** Doğrudan ses adresi (yalnız https); null ⇒ vpid'den kurulur. */
    @Nullable public final String audioUrl;
    /** Metin adresi (yalnız https): BBC'de pageUrl; VTT/SRT/NPR'de ilgili adres. */
    @Nullable public final String transcriptUrl;
    /** {@code TT_*}. */
    public final String transcriptType;
    public final long pubDateMillis;
    /** Feed'deki süre (ms); bilinmiyorsa 0. */
    public final long durationMs;

    public Episode(String id, String showId, String title, @Nullable String pageUrl, @Nullable String vpid,
                   @Nullable String audioUrl, @Nullable String transcriptUrl, @Nullable String transcriptType,
                   long pubDateMillis, long durationMs) {
        this.id = id;
        this.showId = showId;
        this.title = title;
        this.pageUrl = BbcAudioUrl.isSecure(pageUrl) ? pageUrl : null;
        this.vpid = vpid;
        this.audioUrl = BbcAudioUrl.isSecure(audioUrl) ? audioUrl : null;
        this.transcriptUrl = BbcAudioUrl.isSecure(transcriptUrl) ? transcriptUrl : null;
        this.transcriptType = transcriptType == null ? TT_NONE : transcriptType;
        this.pubDateMillis = pubDateMillis;
        this.durationMs = Math.max(0L, durationMs);
    }

    /** BBC bölümü (Tur 4 biçimi): metin = bölüm sayfası. */
    public Episode(String id, String showId, String title, @Nullable String pageUrl, String vpid,
                   long pubDateMillis, long durationMs) {
        this(id, showId, title, pageUrl, vpid, null, pageUrl,
                pageUrl != null ? TT_BBC_PAGE : TT_NONE, pubDateMillis, durationMs);
    }

    /** Metin türü ve https adresi var mı. */
    public boolean hasTranscript() {
        return !TT_NONE.equals(transcriptType) && transcriptUrl != null;
    }

    /** Zaman damgalı (VTT/SRT) metin mi. */
    public boolean hasSyncedTranscript() {
        return hasTranscript() && (TT_VTT.equals(transcriptType) || TT_SRT.equals(transcriptType));
    }

    /** Çalınacak https adres: audioUrl, yoksa vpid'den; ikisi de yoksa null (oynatma hata verir, çökmez). */
    @Nullable
    public String audioUri() {
        if (audioUrl != null) return audioUrl;
        return BbcAudioUrl.isValidVpid(vpid) ? BbcAudioUrl.fromVpid(vpid) : null;
    }
}
