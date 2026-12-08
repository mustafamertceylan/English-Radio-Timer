package com.example.radio_timer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;

/**
 * Tur 5 T11: oynatma durumunun uygulama düzeyi tek kaynağı. Kaynak servis yayınıdır
 * ({@link RadioService#ACTION_STATE_UPDATE}); MediaController değil (A5-58).
 *
 * <ul>
 *   <li>İlk etkin gözlemcide tek bir {@code RECEIVER_NOT_EXPORTED} alıcı kaydedilir, tarih filtresi
 *       sıfırlanır ve {@link #requestRefresh(Context)} çağrılır; son gözlemci gidince alıcı çıkarılır
 *       ve değer {@link PlaybackSnapshot#EMPTY}'ye döner (yeniden gelen ekran bayat durum görmez).</li>
 *   <li>Eski {@code date_key} filtresi: son kabul edilenden sözlük sırasıyla küçük anahtarlı yayın yok sayılır.</li>
 *   <li>Saat / saat dilimi değişince filtre kendiliğinden sıfırlanır ve durum yeniden istenir (D5).</li>
 *   <li>"Kredi bir kez": {@link #consumeCredit(String)} aynı kimlik için uygulama genelinde (süreç
 *       ölse de) yalnız bir kez true döner.</li>
 * </ul>
 * Tüm metotlar ana thread'den çağrılır.
 */
public final class PlaybackStateStore {

    /** Kredi "gösterildi" deposu/anahtarı; UI yalnız {@link #consumeCredit} üzerinden okur (PlaybackLabels.takeNewCredit). */
    static final String UI_PREFS = "ui_state";
    static final String KEY_LAST_CREDIT_SHOWN = "last_credit_shown";

    @Nullable private static volatile PlaybackStateStore instance;

    @NonNull
    public static PlaybackStateStore get(@NonNull Context context) {
        PlaybackStateStore s = instance;
        if (s == null) {
            synchronized (PlaybackStateStore.class) {
                s = instance;
                if (s == null) {
                    s = new PlaybackStateStore(context.getApplicationContext());
                    instance = s;
                }
            }
        }
        return s;
    }

    private final Context appContext;
    private final DateFilter dateFilter = new DateFilter();
    private final StateLiveData liveData = new StateLiveData();
    private static final long REFRESH_DEDUP_MS = 500L;
    private long lastRefreshAt = 0L;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (RadioService.ACTION_STATE_UPDATE.equals(action)) {
                PlaybackSnapshot snap = PlaybackSnapshot.fromIntent(intent);
                if (dateFilter.accept(snap.getDateKey())) liveData.publish(snap);
            } else if (Intent.ACTION_TIME_CHANGED.equals(action)
                    || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
                dateFilter.reset();
                requestRefresh(appContext);
            }
        }
    };

    private PlaybackStateStore(@NonNull Context appContext) {
        this.appContext = appContext;
    }

    /** Gözlenebilir durum. İlk değer {@link PlaybackSnapshot#EMPTY} ({@code hasServiceState() == false}). */
    @NonNull
    public LiveData<PlaybackSnapshot> state() {
        return liveData;
    }

    /** Son değer (hiç yoksa / gözlemci yokken {@link PlaybackSnapshot#EMPTY}). */
    @NonNull
    public PlaybackSnapshot current() {
        PlaybackSnapshot v = liveData.getValue();
        return v != null ? v : PlaybackSnapshot.EMPTY;
    }

    /** ACTION_REQUEST_STATE (yalnız startService, try/catch; servis boşsa kendini kapatır). */
    public void requestRefresh(@NonNull Context context) {
        // Aynı açılışta store'un etkinleşmesi ve Activity'nin onResume'u ayrı ayrı istiyordu: kısa aralıkta tek
        // istek yeter (servis yanıtı herkese yayınlanır).
        long now = android.os.SystemClock.uptimeMillis();
        if (lastRefreshAt != 0L && now - lastRefreshAt < REFRESH_DEDUP_MS) return;
        lastRefreshAt = now;
        Intent i = new Intent(context, RadioService.class).setAction(RadioService.ACTION_REQUEST_STATE);
        try {
            context.startService(i);
        } catch (IllegalStateException | SecurityException ignored) {
            // Arka plan kısıtı: bir sonraki yayında durum düzelir.
        }
    }

    /**
     * Aynı kredi kimliği uygulama genelinde yalnız bir kez true döner (ve "gösterildi" işaretlenir).
     * null/boş kimlik ⇒ false.
     */
    @MainThread
    public boolean consumeCredit(@Nullable String creditId) {
        SharedPreferences prefs = appContext.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE);
        if (!CreditGate.isNew(creditId, prefs.getString(KEY_LAST_CREDIT_SHOWN, null))) return false;
        prefs.edit().putString(KEY_LAST_CREDIT_SHOWN, creditId).apply();
        return true;
    }

    /** Kolaylık: {@link PlaybackSnapshot#hasCredit()} ve {@link #consumeCredit(String)}. */
    @MainThread
    public boolean consumeCredit(@NonNull PlaybackSnapshot snapshot) {
        return snapshot.hasCredit() && consumeCredit(snapshot.getLastCreditId());
    }

    /** Tarih filtresini sıfırlar (gözlemci etkinleşince ve saat değişince zaten otomatik). */
    @MainThread
    public void resetDateFilter() {
        dateFilter.reset();
    }

    /** Gece yarısı: filtreyi bugüne yükseltir (önceki günün geç yayınları yok sayılır). Geri almaz. */
    @MainThread
    public void advanceDateFilter(@Nullable String dateKey) {
        dateFilter.advance(dateKey);
    }

    private final class StateLiveData extends LiveData<PlaybackSnapshot> {
        StateLiveData() {
            super(PlaybackSnapshot.EMPTY);
        }

        void publish(@NonNull PlaybackSnapshot snapshot) {
            setValue(snapshot);
        }

        @Override
        protected void onActive() {
            dateFilter.reset();
            IntentFilter f = new IntentFilter(RadioService.ACTION_STATE_UPDATE);
            f.addAction(Intent.ACTION_TIME_CHANGED);
            f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            ContextCompat.registerReceiver(appContext, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED);
            requestRefresh(appContext);
        }

        @Override
        protected void onInactive() {
            try {
                appContext.unregisterReceiver(receiver);
            } catch (IllegalArgumentException ignored) {
                // Kayıtlı değildi.
            }
            setValue(PlaybackSnapshot.EMPTY);
        }
    }

    // ------------------------------------------------------------------ saf yardımcılar

    /** T5: eski date_key filtresi (sözlük sırası). */
    static final class DateFilter {
        @Nullable private String floor;

        /** Kabul edilirse true ve taban yükselir; null anahtar her zaman kabul (tabanı değiştirmez). */
        boolean accept(@Nullable String dateKey) {
            if (dateKey == null) return true;
            if (floor != null && dateKey.compareTo(floor) < 0) return false;
            floor = dateKey;
            return true;
        }

        void advance(@Nullable String dateKey) {
            if (dateKey != null && (floor == null || dateKey.compareTo(floor) > 0)) floor = dateKey;
        }

        void reset() {
            floor = null;
        }

        @Nullable
        String floor() {
            return floor;
        }
    }

    /** Kredi tekilliği kararı. */
    static final class CreditGate {
        private CreditGate() {
        }

        static boolean isNew(@Nullable String creditId, @Nullable String lastShownId) {
            return creditId != null && !creditId.isEmpty() && !creditId.equals(lastShownId);
        }
    }
}
