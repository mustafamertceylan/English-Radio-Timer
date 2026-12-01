package com.example.radio_timer;

import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Android DownloadManager sarmalayıcısı (izin gerektirmez). Dosyalar:
 * {@code getExternalFilesDir("podcasts")/{sha1(guid)}.mp3}. sha1 ⇒ downloadId eşlemesi ayrı bir
 * SharedPreferences dosyasında tutulur. {@link #query}, {@link #totalBytes}, {@link #count},
 * {@link #deleteAll} ve {@link #localFileIfDone} DownloadManager'ı sorguladığı için arka planda çağrılır.
 * Durum değiştiğinde (indirme bitti/başarısız, silindi) uygulama içi {@link #ACTION_CHANGED} yayını yapılır.
 */
public final class PodcastDownloads {
    private static final String TAG = "PodcastDownloads";
    private static final String PREFS = "podcast_downloads";
    private static final String DIR = "podcasts";

    /** Uygulama içi yayın (setPackage); UI RECEIVER_NOT_EXPORTED ile dinler. Extra: {@link #EXTRA_EPISODE_ID} (olabilir). */
    public static final String ACTION_CHANGED = "com.example.radio_timer.action.DOWNLOADS_CHANGED";
    public static final String EXTRA_EPISODE_ID = "episode_id";

    public enum Status { NONE, QUEUED, WAITING_WIFI, WAITING_NETWORK, RUNNING, DONE, FAILED }

    public static final class Info {
        public final Status status;
        /** 0..100; bilinmiyorsa 0. */
        public final int progressPercent;

        public Info(Status status, int progressPercent) {
            this.status = status;
            this.progressPercent = progressPercent;
        }
    }

    private PodcastDownloads() {}

    /** İndirmeyi kuyruğa alır (zaten varsa yeniden başlatmaz) ve transkripti önbelleğe alır. */
    public static void start(Context c, Episode e, boolean allowMetered) {
        final Context app = c.getApplicationContext();
        // Transkript de birlikte kaydedilsin (önbellekteyse ağ yok).
        if (e.hasTranscript()) {
            PodcastRepository.get(app).loadTranscript(e, (t, fromCache, error) -> { });
        }
        final String audio = e.audioUri();
        if (audio == null) {
            Log.w(TAG, "Bölümün ses adresi yok: " + e.id);
            return;
        }
        AppExecutors.diskIO().execute(() -> {
            Info current = query(app, e.id);
            if (current.status == Status.DONE || current.status == Status.RUNNING) return;
            if (current.status != Status.NONE) removeQuietly(app, e.id, false);
            DownloadManager dm = (DownloadManager) app.getSystemService(Context.DOWNLOAD_SERVICE);
            File dir = app.getExternalFilesDir(DIR);
            if (dm == null || dir == null) {
                Log.w(TAG, "DownloadManager ya da harici dosya klasörü yok");
                return;
            }
            String name = PodcastStore.sha1(e.id) + ".mp3";
            File target = new File(dir, name);
            if (target.exists() && !target.delete()) Log.w(TAG, "Eski dosya silinemedi");
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(audio))
                    .setTitle(e.title)
                    .setMimeType("audio/mpeg")
                    .setAllowedOverMetered(allowMetered)
                    .setAllowedOverRoaming(allowMetered)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setDestinationInExternalFilesDir(app, DIR, name);
            try {
                long id = dm.enqueue(req);
                // P2: "yalnız Wi-Fi" bayrağı saklanır; query() bekleyen durumu WAITING_WIFI olarak raporlar.
                prefs(app).edit()
                        .putLong(PodcastStore.sha1(e.id), id)
                        .putBoolean(wifiKey(PodcastStore.sha1(e.id)), !allowMetered)
                        .putString(guidKey(PodcastStore.sha1(e.id)), e.id) // queryAll için ters eşleme
                        .apply();
            } catch (RuntimeException ex) {
                Log.w(TAG, "İndirme başlatılamadı", ex);
            }
            notifyChanged(app, e.id);
        });
    }

    /** Sürüyorsa iptal eder, bittiyse dosyayı siler. */
    public static void cancelOrDelete(Context c, String episodeId) {
        final Context app = c.getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            removeQuietly(app, episodeId, true);
            notifyChanged(app, episodeId);
        });
    }

    @WorkerThread
    public static Info query(Context c, String episodeId) {
        Context app = c.getApplicationContext();
        return queryKey(app, prefs(app), (DownloadManager) app.getSystemService(Context.DOWNLOAD_SERVICE),
                app.getExternalFilesDir(DIR), PodcastStore.sha1(episodeId));
    }

    /**
     * Toplu durum (F15): yalnız indirme kaydı ya da dosyası olan bölümler; guid ⇒ Info (NONE olanlar yok).
     * Klasör ve DownloadManager bir kez alınır. Kayıtta guid yoksa (Tur 4 indirmesi) feed önbelleklerinden çözülür.
     */
    @WorkerThread
    public static Map<String, Info> queryAll(Context c) {
        Context app = c.getApplicationContext();
        SharedPreferences p = prefs(app);
        File dir = app.getExternalFilesDir(DIR);
        DownloadManager dm = (DownloadManager) app.getSystemService(Context.DOWNLOAD_SERVICE);
        Set<String> keys = new HashSet<>();
        for (Map.Entry<String, ?> en : p.getAll().entrySet()) {
            if (en.getValue() instanceof Long) keys.add(en.getKey());
        }
        File[] files = dir != null ? dir.listFiles((d, n) -> n.endsWith(".mp3")) : null;
        if (files != null) {
            for (File f : files) keys.add(f.getName().substring(0, f.getName().length() - 4));
        }
        Map<String, Info> out = new HashMap<>();
        if (keys.isEmpty()) return out;
        Map<String, String> guids = new HashMap<>();
        Set<String> unresolved = new HashSet<>();
        for (String k : keys) {
            String g = p.getString(guidKey(k), null);
            if (g != null) guids.put(k, g); else unresolved.add(k);
        }
        if (!unresolved.isEmpty()) {
            for (PodcastShow s : PodcastCatalog.all()) {
                PodcastStore.Feed f = PodcastStore.loadFeed(app, s.id);
                if (f == null) continue;
                for (Episode e : f.episodes) {
                    String k = PodcastStore.sha1(e.id);
                    if (unresolved.remove(k)) guids.put(k, e.id);
                }
                if (unresolved.isEmpty()) break;
            }
        }
        for (Map.Entry<String, String> en : guids.entrySet()) {
            Info info = queryKey(app, p, dm, dir, en.getKey());
            if (info.status != Status.NONE) out.put(en.getValue(), info);
        }
        return out;
    }

    @WorkerThread
    private static Info queryKey(Context app, SharedPreferences prefs, @Nullable DownloadManager dm,
                                 @Nullable File dir, String key) {
        File file = dir == null ? null : new File(dir, key + ".mp3");
        long id = prefs.getLong(key, -1L);
        if (id < 0) {
            return new Info(file != null && file.isFile() && file.length() > 0 ? Status.DONE : Status.NONE,
                    file != null && file.isFile() ? 100 : 0);
        }
        if (dm == null) return new Info(Status.NONE, 0);
        boolean wifiOnly = prefs.getBoolean(wifiKey(key), false);
        try (Cursor cur = dm.query(new DownloadManager.Query().setFilterById(id))) {
            if (cur == null || !cur.moveToFirst()) {
                // Kayıt sistemden silinmiş: dosya duruyorsa bitmiş say.
                boolean exists = file != null && file.isFile() && file.length() > 0;
                return new Info(exists ? Status.DONE : Status.NONE, exists ? 100 : 0);
            }
            int status = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            int reason = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
            long done = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long total = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            int pct = total > 0 ? (int) Math.max(0, Math.min(100, done * 100 / total)) : 0;
            switch (status) {
                case DownloadManager.STATUS_SUCCESSFUL:
                    return new Info(file != null && file.isFile() ? Status.DONE : Status.FAILED, 100);
                case DownloadManager.STATUS_FAILED:
                    return new Info(Status.FAILED, 0);
                case DownloadManager.STATUS_RUNNING:
                    return new Info(Status.RUNNING, pct);
                case DownloadManager.STATUS_PAUSED:
                    if (reason == DownloadManager.PAUSED_QUEUED_FOR_WIFI) return new Info(Status.WAITING_WIFI, pct);
                    if (reason == DownloadManager.PAUSED_WAITING_FOR_NETWORK
                            || reason == DownloadManager.PAUSED_WAITING_TO_RETRY) {
                        // P2: mobil veride DM "ağ bekleniyor" der; Wi-Fi'ye kısıtlıysa asıl neden Wi-Fi.
                        return new Info(wifiOnly ? Status.WAITING_WIFI : Status.WAITING_NETWORK, pct);
                    }
                    return new Info(Status.QUEUED, pct);
                case DownloadManager.STATUS_PENDING:
                default:
                    return new Info(wifiOnly ? Status.WAITING_WIFI : Status.QUEUED, pct);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "İndirme sorgulanamadı", e);
            return new Info(Status.NONE, 0);
        }
    }

    /** İndirmesi tamamlanmış yerel dosya; yoksa null. Servis bölümü çalmadan önce (diskIO'da) çağırır. */
    @WorkerThread
    @Nullable
    public static File localFileIfDone(Context c, String episodeId) {
        if (query(c, episodeId).status != Status.DONE) return null;
        File f = fileFor(c.getApplicationContext(), PodcastStore.sha1(episodeId));
        return f != null && f.isFile() && f.length() > 0 ? f : null;
    }

    /** Tamamlanmış indirmelerin toplam boyutu (bayt). */
    @WorkerThread
    public static long totalBytes(Context c) {
        long sum = 0;
        for (File f : completedFiles(c)) sum += f.length();
        return sum;
    }

    /** Tamamlanmış indirme sayısı. */
    @WorkerThread
    public static int count(Context c) {
        return completedFiles(c).length;
    }

    /** Bütün indirmeleri (sürenler dahil) iptal eder ve dosyaları siler. */
    @WorkerThread
    public static void deleteAll(Context c) {
        Context app = c.getApplicationContext();
        DownloadManager dm = (DownloadManager) app.getSystemService(Context.DOWNLOAD_SERVICE);
        SharedPreferences p = prefs(app);
        if (dm != null) {
            for (Object v : p.getAll().values()) {
                if (v instanceof Long) {
                    try {
                        dm.remove((Long) v);
                    } catch (RuntimeException ignored) {
                        // zaten yok
                    }
                }
            }
        }
        p.edit().clear().apply();
        File dir = app.getExternalFilesDir(DIR);
        File[] files = dir != null ? dir.listFiles() : null;
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && !f.delete()) Log.w(TAG, "Silinemedi: " + f.getName());
            }
        }
        notifyChanged(app, null);
    }

    // ------------------------------------------------------------------ iç

    private static File[] completedFiles(Context c) {
        Context app = c.getApplicationContext();
        File dir = app.getExternalFilesDir(DIR);
        File[] files = dir != null ? dir.listFiles((d, n) -> n.endsWith(".mp3")) : null;
        if (files == null) return new File[0];
        java.util.List<File> done = new java.util.ArrayList<>();
        DownloadManager dm = (DownloadManager) app.getSystemService(Context.DOWNLOAD_SERVICE);
        SharedPreferences p = prefs(app);
        for (File f : files) {
            String key = f.getName().substring(0, f.getName().length() - 4);
            long id = p.getLong(key, -1L);
            if (id < 0 || dm == null || isSuccessful(dm, id)) done.add(f);
        }
        return done.toArray(new File[0]);
    }

    private static boolean isSuccessful(DownloadManager dm, long id) {
        try (Cursor cur = dm.query(new DownloadManager.Query().setFilterById(id))) {
            if (cur == null || !cur.moveToFirst()) return true; // kayıt silinmiş, dosya duruyor
            return cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    == DownloadManager.STATUS_SUCCESSFUL;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void removeQuietly(Context app, String episodeId, boolean deleteFile) {
        String key = PodcastStore.sha1(episodeId);
        long id = prefs(app).getLong(key, -1L);
        if (id >= 0) {
            DownloadManager dm = (DownloadManager) app.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm != null) {
                try {
                    dm.remove(id); // sürüyorsa iptal eder, dosyayı da siler
                } catch (RuntimeException ignored) {
                    // zaten yok
                }
            }
            prefs(app).edit().remove(key).remove(wifiKey(key)).remove(guidKey(key)).apply();
        }
        File f = fileFor(app, key);
        if ((deleteFile || id >= 0) && f != null && f.exists() && !f.delete()) {
            Log.w(TAG, "Dosya silinemedi: " + f.getName());
        }
    }

    @Nullable
    private static File fileFor(Context app, String sha1) {
        File dir = app.getExternalFilesDir(DIR);
        return dir == null ? null : new File(dir, sha1 + ".mp3");
    }

    private static String wifiKey(String sha1) {
        return sha1 + ":wifi";
    }

    private static String guidKey(String sha1) {
        return sha1 + ":guid";
    }

    private static SharedPreferences prefs(Context app) {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static void notifyChanged(Context app, @Nullable String episodeId) {
        Intent i = new Intent(ACTION_CHANGED).setPackage(app.getPackageName());
        if (episodeId != null) i.putExtra(EXTRA_EPISODE_ID, episodeId);
        app.sendBroadcast(i);
    }

    /**
     * DownloadManager'ın ACTION_DOWNLOAD_COMPLETE yayını (manifest, exported: sistem indirme
     * sağlayıcısı başka bir uid'den gönderir). Yalnız UI'ı uyarır; başarısız indirmede eşleme
     * {@link #query} tarafından FAILED olarak raporlanır. Servis başlatmaz.
     */
    public static final class CompletionReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) return;
            long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
            Context app = context.getApplicationContext();
            // Yalnız bizim kuyruğa aldığımız indirmeler için yayın yap.
            for (Object v : prefs(app).getAll().values()) {
                if (v instanceof Long && (Long) v == id) {
                    notifyChanged(app, null);
                    return;
                }
            }
        }
    }
}
