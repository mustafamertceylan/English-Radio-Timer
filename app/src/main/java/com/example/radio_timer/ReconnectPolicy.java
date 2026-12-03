package com.example.radio_timer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Tur 5 T8 (B2): uygulama düzeyi otomatik yeniden bağlanma politikası (saf, thread-safe değil;
 * servisin ana thread'inden kullanılır).
 *
 * <p>Varsayılan 5 deneme, bekleme 2 → 4 → 8 → 15 → 30 sn (dizi kısaysa son değer tekrarlanır).
 * Ağ yokken deneme harcanmaz.</p>
 *
 * <p>Servis akışı:</p>
 * <pre>
 * hata (isRetryable &amp;&amp; playWhenReady):
 *     d = nextDelayMs();
 *     d &gt;= 0             → postDelayed(retry, d)   [retry_attempt = attempt(), retry_in_ms = d]
 *     d == WAITING_NETWORK → bekle               [waiting_network = true, deneme harcanmadı]
 *     d == DONE (-1)       → error (mevcut)
 * retry runnable:          onRetryStarted(); yeniden hazırla
 * NetworkCallback.onLost:  if (onNetworkLost()) removeCallbacks(retry)   // bekleyen deneme iade edildi
 * NetworkCallback.onAvailable: if (onNetworkAvailable()) post(retry, nextDelayMs())  // 0 döner
 * READY / kullanıcı eylemi (STOP, PLAY_*, TOGGLE, uyku): reset()
 * </pre>
 * Not: {@code registerDefaultNetworkCallback} ağ yoksa onLost çağırmaz; hata anında ağ yoksa
 * servis {@link #onNetworkLost()}'u kendisi çağırmalıdır.
 */
public final class ReconnectPolicy {

    public static final int DEFAULT_MAX_ATTEMPTS = 5;
    public static final long[] DEFAULT_DELAYS_MS = {2000L, 4000L, 8000L, 15000L, 30000L};

    /** {@link #nextDelayMs()}: denemeler bitti. */
    public static final long DONE = -1L;
    /** {@link #nextDelayMs()}: ağ yok, deneme harcanmadı; {@link #onNetworkAvailable()} beklenir. */
    public static final long WAITING_NETWORK = -2L;

    private final int maxAttempts;
    private final long[] delaysMs;

    private int attempt;
    /** Bir yeniden deneme dizisi içindeyiz (reset'ten beri nextDelayMs çağrıldı). */
    private boolean inSequence;
    /** Son nextDelayMs ile planlanan deneme henüz başlamadı. */
    private boolean pending;
    private boolean waitingNetwork;
    /** Ağ geri geldi: sıradaki deneme beklemesiz. */
    private boolean immediateNext;

    public ReconnectPolicy() {
        this(DEFAULT_MAX_ATTEMPTS, DEFAULT_DELAYS_MS);
    }

    public ReconnectPolicy(int maxAttempts, @NonNull long[] delaysMs) {
        if (maxAttempts < 0) throw new IllegalArgumentException("maxAttempts < 0");
        if (delaysMs == null || delaysMs.length == 0) throw new IllegalArgumentException("delaysMs empty");
        for (long d : delaysMs) {
            if (d < 0) throw new IllegalArgumentException("negative delay");
        }
        this.maxAttempts = maxAttempts;
        this.delaysMs = delaysMs.clone();
    }

    /** T8: yalnız ağ ve kaynak hatalarında yeniden denenir. */
    public static boolean isRetryable(@Nullable String errorCode) {
        return RadioService.ERROR_NETWORK.equals(errorCode) || RadioService.ERROR_SOURCE.equals(errorCode);
    }

    /**
     * Sıradaki denemeyi planlar ve bekleme süresini döner (deneme sayacını artırır).
     * @return bekleme ms (≥ 0), {@link #WAITING_NETWORK} (harcanmadı) ya da {@link #DONE}.
     */
    public long nextDelayMs() {
        inSequence = true;
        if (waitingNetwork) return WAITING_NETWORK;
        if (attempt >= maxAttempts) {
            pending = false;
            return DONE;
        }
        attempt++;
        pending = true;
        if (immediateNext) {
            immediateNext = false;
            return 0L;
        }
        return delaysMs[Math.min(attempt - 1, delaysMs.length - 1)];
    }

    /** Planlanan deneme başladı (artık iade edilmez). */
    public void onRetryStarted() {
        pending = false;
    }

    /**
     * Ağ kayboldu. Planlanmış ama başlamamış bir deneme varsa iade edilir.
     * @return true ⇒ bekleyen denemeyi iptal et (removeCallbacks).
     */
    public boolean onNetworkLost() {
        waitingNetwork = true;
        immediateNext = false;
        if (pending) {
            pending = false;
            attempt = Math.max(0, attempt - 1);
            return true;
        }
        return false;
    }

    /**
     * Ağ geldi.
     * @return true ⇒ şimdi dene: servis {@link #nextDelayMs()} çağırır (0 döner).
     */
    public boolean onNetworkAvailable() {
        boolean wasWaiting = waitingNetwork;
        waitingNetwork = false;
        if (wasWaiting && inSequence && !pending && attempt < maxAttempts) {
            immediateNext = true;
            return true;
        }
        return false;
    }

    public boolean isWaitingNetwork() {
        return waitingNetwork;
    }

    /** Harcanan deneme sayısı (= {@code retry_attempt}; 0 = yok). */
    public int attempt() {
        return attempt;
    }

    /** {@code retry_max}. */
    public int maxAttempts() {
        return maxAttempts;
    }

    /** Tüm denemeler harcandı. */
    public boolean exhausted() {
        return attempt >= maxAttempts;
    }

    /**
     * Başarı (READY) ya da kullanıcı eylemi: sayaç ve tüm bayraklar sıfırlanır (ağ bekleme dahil;
     * NetworkCallback kaydı da kalkacağı için bayatlamasın — hata anında ağ yoksa servis
     * {@link #onNetworkLost()}'u yeniden çağırır).
     */
    public void reset() {
        attempt = 0;
        waitingNetwork = false;
        inSequence = false;
        pending = false;
        immediateNext = false;
    }
}
