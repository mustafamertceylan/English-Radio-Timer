package com.example.radio_timer;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Podcast verisinin JSON dosyaları (Room şeması değişmez). TÜM metotlar AppExecutors.diskIO()
 * üzerinde çağrılır; yazmalar atomiktir (tmp + rename).
 * <pre>
 * filesDir/podcasts/feeds/{showId}.json
 * filesDir/podcasts/transcripts/{sha1(guid)}.json
 * filesDir/podcasts/state.json
 * </pre>
 */
public final class PodcastStore {
    private static final String TAG = "PodcastStore";
    private static final int MAX_COMPLETIONS = 500;

    /** Önbellekteki feed. */
    public static final class Feed {
        public final List<Episode> episodes;
        public final long fetchedAtMillis;
        /** Koşullu GET doğrulayıcıları (yoksa null). */
        @Nullable public final String etag;
        @Nullable public final String lastModified;
        /** Feed boyut sınırında kesildi: daha eski bölümler var ("Geçmiş bölümleri getir"). */
        public final boolean truncated;

        Feed(List<Episode> episodes, long fetchedAtMillis, @Nullable String etag, @Nullable String lastModified,
             boolean truncated) {
            this.episodes = episodes;
            this.fetchedAtMillis = fetchedAtMillis;
            this.etag = etag;
            this.lastModified = lastModified;
            this.truncated = truncated;
        }
    }

    /** Bir bölümün kalıcı kaydı (değiştirilebilir; yalnız diskIO'da). */
    public static final class EpisodeRecord {
        public long positionMs;
        public long durationMs;
        public boolean everCompleted;
        /** Konumun son kaydedildiği an (epoch ms); eski kayıtta 0. */
        public long lastPlayedAt;
        @Nullable public String creditDay;
        public int creditCount;
        /** Açık oturumun başlangıcı (epoch ms); 0 ⇒ açık oturum yok. */
        public long sessionStart;
        /** Açık oturumun kapsamı (düz dizi). */
        public long[] coverage = new long[0];

        public int creditsOn(String dayKey) {
            return dayKey.equals(creditDay) ? creditCount : 0;
        }

        public void addCredit(String dayKey) {
            if (dayKey.equals(creditDay)) {
                creditCount++;
            } else {
                creditDay = dayKey;
                creditCount = 1;
            }
        }

        public void closeSession() {
            sessionStart = 0L;
            coverage = new long[0];
        }
    }

    /** state.json'un bellekteki hali. */
    public static final class StateData {
        final Map<String, EpisodeRecord> records = new HashMap<>();
        final LinkedHashSet<String> completions = new LinkedHashSet<>();

        @Nullable
        public EpisodeRecord get(String guid) {
            return records.get(guid);
        }

        public EpisodeRecord getOrCreate(String guid) {
            EpisodeRecord r = records.get(guid);
            if (r == null) {
                r = new EpisodeRecord();
                records.put(guid, r);
            }
            return r;
        }

        public Map<String, EpisodeRecord> all() {
            return records;
        }

        public boolean hasCompletion(String completionId) {
            return completions.contains(completionId);
        }

        public void addCompletion(String completionId) {
            completions.add(completionId);
            Iterator<String> it = completions.iterator();
            while (completions.size() > MAX_COMPLETIONS && it.hasNext()) {
                it.next();
                it.remove();
            }
        }
    }

    private static StateData cachedState;

    private PodcastStore() {}

    // ------------------------------------------------------------------ yollar

    static File root(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "podcasts");
    }

    private static File feedFile(Context c, String showId) {
        return new File(new File(root(c), "feeds"), showId + ".json");
    }

    /** Kullanıcının getirdiği tam bölüm arşivi (kesilen feed'ler); feed yenilense de korunur. */
    private static File archiveFile(Context c, String showId) {
        return new File(new File(root(c), "feeds"), showId + ".archive.json");
    }

    private static File transcriptFile(Context c, String guid) {
        return new File(new File(root(c), "transcripts"), sha1(guid) + ".json");
    }

    private static File stateFile(Context c) {
        return new File(root(c), "state.json");
    }

    /** guid ⇒ 40 karakter hex (dosya adları). */
    public static String sha1(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ feed

    @WorkerThread
    @Nullable
    public static Feed loadFeed(Context c, String showId) {
        String json = readFile(feedFile(c, showId));
        if (json == null) return null;
        try {
            JSONObject o = new JSONObject(json);
            return new Feed(episodesFromJson(o, showId), o.optLong("fetchedAt"), optStringOrNull(o, "etag"),
                    optStringOrNull(o, "lastMod"),
                    // v1.7.0 öncesi önbellekte bilgi yok: kesme sınırı küçük dizilerde (send, sw) kesik say.
                    o.has("trunc") ? o.optBoolean("trunc", false)
                            : HttpFetcher.feedLimitFor(showId) == HttpFetcher.MAX_FEED_BYTES_LARGE);
        } catch (JSONException e) {
            Log.w(TAG, "Feed önbelleği bozuk: " + showId, e);
            return null;
        }
    }

    /** Getirilmiş tam arşiv; yoksa (ya da bozuksa) null. */
    @WorkerThread
    @Nullable
    public static List<Episode> loadArchive(Context c, String showId) {
        String json = readFile(archiveFile(c, showId));
        if (json == null) return null;
        try {
            return episodesFromJson(new JSONObject(json), showId);
        } catch (JSONException e) {
            Log.w(TAG, "Arşiv önbelleği bozuk: " + showId, e);
            return null;
        }
    }

    @WorkerThread
    public static void saveArchive(Context c, String showId, List<Episode> episodes) {
        try {
            JSONObject root = new JSONObject();
            root.put("savedAt", System.currentTimeMillis());
            root.put("episodes", episodesToJson(episodes));
            writeAtomic(archiveFile(c, showId), root.toString());
        } catch (JSONException | IOException e) {
            Log.w(TAG, "Arşiv kaydedilemedi: " + showId, e);
        }
    }

    private static List<Episode> episodesFromJson(JSONObject o, String showId) throws JSONException {
        JSONArray arr = o.getJSONArray("episodes");
        List<Episode> list = new ArrayList<>(arr.length());
        for (int i = 0; i < arr.length(); i++) {
            Episode ep = episodeFromJson(arr.getJSONObject(i), showId);
            if (ep != null) list.add(ep);
        }
        return list;
    }

    private static JSONArray episodesToJson(List<Episode> episodes) throws JSONException {
        JSONArray arr = new JSONArray();
        for (Episode e : episodes) {
            JSONObject o = new JSONObject();
            o.put("id", e.id);
            o.put("title", e.title);
            o.put("page", e.pageUrl == null ? JSONObject.NULL : e.pageUrl);
            if (e.vpid != null) o.put("vpid", e.vpid);
            if (e.audioUrl != null) o.put("audio", e.audioUrl);
            if (e.transcriptUrl != null) o.put("tUrl", e.transcriptUrl);
            o.put("tType", e.transcriptType);
            o.put("pub", e.pubDateMillis);
            o.put("dur", e.durationMs);
            arr.put(o);
        }
        return arr;
    }

    /**
     * Bölüm JSON'u ⇒ Episode (Tur 4 önbelleğiyle geriye uyumlu): {@code tType} yoksa {@code page} doluysa
     * BBC sayfası sayılır ve {@code tUrl = page}. {@code vpid} ve {@code audio} ikisi de yoksa null (atlanır).
     */
    @Nullable
    static Episode episodeFromJson(JSONObject e, String showId) throws JSONException {
        String page = optStringOrNull(e, "page");
        String vpid = optStringOrNull(e, "vpid");
        String audio = optStringOrNull(e, "audio");
        if (vpid == null && audio == null) return null;
        String tType;
        String tUrl;
        if (e.has("tType")) {
            tType = e.optString("tType", Episode.TT_NONE);
            tUrl = optStringOrNull(e, "tUrl");
        } else {
            tType = page != null ? Episode.TT_BBC_PAGE : Episode.TT_NONE;
            tUrl = page;
        }
        return new Episode(e.getString("id"), showId, e.getString("title"), page, vpid, audio, tUrl, tType,
                e.optLong("pub"), e.optLong("dur"));
    }

    @Nullable
    private static String optStringOrNull(JSONObject o, String key) {
        if (!o.has(key) || o.isNull(key)) return null;
        String v = o.optString(key, null);
        return v == null || v.isEmpty() ? null : v;
    }

    @WorkerThread
    public static void saveFeed(Context c, String showId, List<Episode> episodes, long fetchedAt) {
        saveFeed(c, showId, episodes, fetchedAt, null, null, false);
    }

    /** Feed'i doğrulayıcılarıyla (ETag / Last-Modified) kaydeder. */
    @WorkerThread
    public static void saveFeed(Context c, String showId, List<Episode> episodes, long fetchedAt,
                                @Nullable String etag, @Nullable String lastModified, boolean truncated) {
        try {
            JSONObject root = new JSONObject();
            root.put("fetchedAt", fetchedAt);
            if (etag != null) root.put("etag", etag);
            if (lastModified != null) root.put("lastMod", lastModified);
            if (truncated) root.put("trunc", true);
            root.put("episodes", episodesToJson(episodes));
            writeAtomic(feedFile(c, showId), root.toString());
        } catch (JSONException | IOException e) {
            Log.w(TAG, "Feed kaydedilemedi: " + showId, e);
        }
    }

    // ------------------------------------------------------------------ transkript

    @WorkerThread
    @Nullable
    public static Transcript loadTranscript(Context c, String guid) {
        String json = readFile(transcriptFile(c, guid));
        if (json == null) return null;
        try {
            JSONObject o = new JSONObject(json);
            JSONArray arr = o.getJSONArray("paragraphs");
            List<Transcript.Paragraph> list = new ArrayList<>(arr.length());
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.getJSONObject(i);
                list.add(new Transcript.Paragraph(p.isNull("speaker") ? null : p.optString("speaker", null),
                        p.getString("text"), p.optBoolean("heading"), p.optLong("s", -1L), p.optLong("e", -1L)));
            }
            return new Transcript(list, o.optString("source"), o.optBoolean("auto"));
        } catch (JSONException e) {
            Log.w(TAG, "Transkript önbelleği bozuk", e);
            return null;
        }
    }

    @WorkerThread
    public static void saveTranscript(Context c, String guid, Transcript t) {
        try {
            JSONArray arr = new JSONArray();
            for (Transcript.Paragraph p : t.paragraphs) {
                JSONObject o = new JSONObject();
                o.put("speaker", p.speaker == null ? JSONObject.NULL : p.speaker);
                o.put("text", p.text);
                o.put("heading", p.heading);
                if (p.startMs >= 0) o.put("s", p.startMs);
                if (p.endMs >= 0) o.put("e", p.endMs);
                arr.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("source", t.sourceUrl);
            if (t.autoGenerated) root.put("auto", true);
            root.put("paragraphs", arr);
            writeAtomic(transcriptFile(c, guid), root.toString());
        } catch (JSONException | IOException e) {
            Log.w(TAG, "Transkript kaydedilemedi", e);
        }
    }

    @WorkerThread
    public static boolean hasTranscript(Context c, String guid) {
        return transcriptFile(c, guid).isFile();
    }

    // ------------------------------------------------------------------ durum

    /** Bellekteki durum (ilk çağrıda dosyadan okunur). Değişiklikten sonra {@link #commitState}. */
    @WorkerThread
    public static synchronized StateData state(Context c) {
        if (cachedState == null) cachedState = readState(c);
        return cachedState;
    }

    @WorkerThread
    public static synchronized void commitState(Context c) {
        if (cachedState == null) return;
        try {
            JSONObject eps = new JSONObject();
            for (Map.Entry<String, EpisodeRecord> en : cachedState.records.entrySet()) {
                EpisodeRecord r = en.getValue();
                JSONObject o = new JSONObject();
                o.put("pos", r.positionMs);
                o.put("dur", r.durationMs);
                o.put("ever", r.everCompleted);
                if (r.lastPlayedAt > 0) o.put("lp", r.lastPlayedAt);
                if (r.creditDay != null) {
                    o.put("creditDay", r.creditDay);
                    o.put("creditCount", r.creditCount);
                }
                if (r.sessionStart > 0) {
                    o.put("session", r.sessionStart);
                    JSONArray cov = new JSONArray();
                    for (long v : r.coverage) cov.put(v);
                    o.put("cov", cov);
                }
                eps.put(en.getKey(), o);
            }
            JSONArray comps = new JSONArray();
            for (String id : cachedState.completions) comps.put(id);
            JSONObject root = new JSONObject();
            root.put("v", 1);
            root.put("episodes", eps);
            root.put("completions", comps);
            writeAtomic(stateFile(c), root.toString());
        } catch (JSONException | IOException e) {
            Log.w(TAG, "Durum kaydedilemedi", e);
        }
    }

    private static StateData readState(Context c) {
        StateData st = new StateData();
        String json = readFile(stateFile(c));
        if (json == null) return st;
        try {
            JSONObject root = new JSONObject(json);
            JSONObject eps = root.optJSONObject("episodes");
            if (eps != null) {
                Iterator<String> keys = eps.keys();
                while (keys.hasNext()) {
                    String guid = keys.next();
                    JSONObject o = eps.getJSONObject(guid);
                    EpisodeRecord r = new EpisodeRecord();
                    r.positionMs = o.optLong("pos");
                    r.durationMs = o.optLong("dur");
                    r.everCompleted = o.optBoolean("ever");
                    r.lastPlayedAt = o.optLong("lp");
                    r.creditDay = o.has("creditDay") ? o.optString("creditDay") : null;
                    r.creditCount = o.optInt("creditCount");
                    r.sessionStart = o.optLong("session");
                    JSONArray cov = o.optJSONArray("cov");
                    if (cov != null) {
                        long[] flat = new long[cov.length()];
                        for (int i = 0; i < flat.length; i++) flat[i] = cov.optLong(i);
                        r.coverage = flat;
                    }
                    st.records.put(guid, r);
                }
            }
            JSONArray comps = root.optJSONArray("completions");
            if (comps != null) {
                for (int i = 0; i < comps.length(); i++) st.completions.add(comps.optString(i));
            }
        } catch (JSONException e) {
            Log.w(TAG, "state.json bozuk; boş durumla devam", e);
        }
        return st;
    }

    /** UI özeti: guid ⇒ EpisodeState (bugünün kredisiyle). */
    @WorkerThread
    public static Map<String, EpisodeState> snapshot(Context c, String todayKey) {
        Map<String, EpisodeState> out = new HashMap<>();
        for (Map.Entry<String, EpisodeRecord> en : state(c).records.entrySet()) {
            EpisodeRecord r = en.getValue();
            out.put(en.getKey(), new EpisodeState(r.positionMs, r.durationMs,
                    r.creditsOn(todayKey), r.everCompleted, r.lastPlayedAt));
        }
        return out;
    }

    // ------------------------------------------------------------------ dosya yardımcıları

    @Nullable
    private static String readFile(File f) {
        if (!f.isFile()) return null;
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[(int) Math.min(f.length(), 16L * 1024 * 1024)];
            int off = 0;
            int n;
            while (off < buf.length && (n = in.read(buf, off, buf.length - off)) != -1) off += n;
            return new String(buf, 0, off, StandardCharsets.UTF_8);
        } catch (IOException e) {
            Log.w(TAG, "Okunamadı: " + f.getName(), e);
            return null;
        }
    }

    /** tmp dosyaya yazar, fsync, sonra yerine taşır. */
    static void writeAtomic(File target, String content) throws IOException {
        File dir = target.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Klasör oluşturulamadı: " + dir);
        }
        File tmp = new File(dir, target.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        if (!tmp.renameTo(target)) {
            // Bazı dosya sistemlerinde hedef varken rename başarısız olabilir.
            if (!target.delete() || !tmp.renameTo(target)) {
                throw new IOException("Taşınamadı: " + target.getName());
            }
        }
    }
}
