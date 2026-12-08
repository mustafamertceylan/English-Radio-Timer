package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReconnectPolicyTest {

    @Test
    public void defaults_fiveAttempts_expectedDelays_thenDone() {
        ReconnectPolicy p = new ReconnectPolicy();
        assertEquals(5, p.maxAttempts());
        assertEquals(0, p.attempt());
        long[] expected = {2000L, 4000L, 8000L, 15000L, 30000L};
        for (int i = 0; i < expected.length; i++) {
            assertFalse(p.exhausted());
            assertEquals(expected[i], p.nextDelayMs());
            assertEquals(i + 1, p.attempt());
            p.onRetryStarted();
        }
        assertTrue(p.exhausted());
        assertEquals(ReconnectPolicy.DONE, p.nextDelayMs());
        assertEquals(5, p.attempt());
    }

    @Test
    public void shortDelayArray_lastValueRepeats() {
        ReconnectPolicy p = new ReconnectPolicy(4, new long[]{100L, 200L});
        assertEquals(100L, p.nextDelayMs());
        assertEquals(200L, p.nextDelayMs());
        assertEquals(200L, p.nextDelayMs());
        assertEquals(200L, p.nextDelayMs());
        assertEquals(ReconnectPolicy.DONE, p.nextDelayMs());
    }

    @Test
    public void zeroAttempts_immediatelyDone() {
        ReconnectPolicy p = new ReconnectPolicy(0, new long[]{1L});
        assertTrue(p.exhausted());
        assertEquals(ReconnectPolicy.DONE, p.nextDelayMs());
    }

    @Test(expected = IllegalArgumentException.class)
    public void emptyDelays_rejected() {
        new ReconnectPolicy(3, new long[0]);
    }

    @Test(expected = IllegalArgumentException.class)
    public void negativeDelay_rejected() {
        new ReconnectPolicy(3, new long[]{-1L});
    }

    @Test
    public void constructorCopiesArray() {
        long[] d = {10L};
        ReconnectPolicy p = new ReconnectPolicy(2, d);
        d[0] = 99L;
        assertEquals(10L, p.nextDelayMs());
    }

    @Test
    public void reset_startsOver() {
        ReconnectPolicy p = new ReconnectPolicy();
        p.nextDelayMs();
        p.nextDelayMs();
        p.reset();
        assertEquals(0, p.attempt());
        assertFalse(p.exhausted());
        assertEquals(2000L, p.nextDelayMs());
    }

    @Test
    public void noNetwork_doesNotSpendAttempts() {
        ReconnectPolicy p = new ReconnectPolicy();
        assertFalse(p.onNetworkLost()); // bekleyen deneme yok
        assertTrue(p.isWaitingNetwork());
        for (int i = 0; i < 20; i++) {
            assertEquals(ReconnectPolicy.WAITING_NETWORK, p.nextDelayMs());
        }
        assertEquals(0, p.attempt());
        assertFalse(p.exhausted());
    }

    @Test
    public void networkBack_retriesImmediately_andCountsAttempt() {
        ReconnectPolicy p = new ReconnectPolicy();
        p.onNetworkLost();
        assertEquals(ReconnectPolicy.WAITING_NETWORK, p.nextDelayMs());
        assertTrue(p.onNetworkAvailable());
        assertFalse(p.isWaitingNetwork());
        assertEquals(0L, p.nextDelayMs()); // hemen
        assertEquals(1, p.attempt());
        p.onRetryStarted();
        assertEquals(4000L, p.nextDelayMs()); // sonraki normal sıradan
    }

    @Test
    public void networkLost_refundsPendingAttempt() {
        ReconnectPolicy p = new ReconnectPolicy();
        assertEquals(2000L, p.nextDelayMs()); // planlandı, başlamadı
        assertEquals(1, p.attempt());
        assertTrue(p.onNetworkLost());        // iptal et + iade
        assertEquals(0, p.attempt());
        assertTrue(p.onNetworkAvailable());
        assertEquals(0L, p.nextDelayMs());
        assertEquals(1, p.attempt());
    }

    @Test
    public void networkLost_afterRetryStarted_noRefund() {
        ReconnectPolicy p = new ReconnectPolicy();
        p.nextDelayMs();
        p.onRetryStarted();
        assertFalse(p.onNetworkLost());
        assertEquals(1, p.attempt());
    }

    @Test
    public void networkAvailable_withoutSequence_orNotWaiting_noRetry() {
        ReconnectPolicy p = new ReconnectPolicy();
        assertFalse(p.onNetworkAvailable());     // hiç beklemiyorduk
        p.onNetworkLost();
        assertFalse(p.onNetworkAvailable());     // ağ gitti-geldi ama hata dizisi yok
        assertEquals(2000L, p.nextDelayMs());    // anlık bayrak kalmadı
    }

    @Test
    public void networkAvailable_whilePending_noDoubleRetry() {
        ReconnectPolicy p = new ReconnectPolicy();
        p.nextDelayMs();               // planlandı
        // onLost hiç gelmeden onAvailable (registerDefaultNetworkCallback kayıt anı)
        assertFalse(p.onNetworkAvailable());
        assertEquals(1, p.attempt());
    }

    @Test
    public void networkAvailable_whenExhausted_noRetry() {
        ReconnectPolicy p = new ReconnectPolicy(1, new long[]{10L});
        p.nextDelayMs();
        p.onRetryStarted();
        p.onNetworkLost();
        assertFalse(p.onNetworkAvailable());
        assertEquals(ReconnectPolicy.DONE, p.nextDelayMs());
    }

    @Test
    public void reset_clearsWaitingNetwork() {
        ReconnectPolicy p = new ReconnectPolicy();
        p.onNetworkLost();
        p.reset();
        assertFalse(p.isWaitingNetwork());
        assertEquals(2000L, p.nextDelayMs());
    }

    @Test
    public void isRetryable_onlyNetworkAndSource() {
        assertTrue(ReconnectPolicy.isRetryable(RadioService.ERROR_NETWORK));
        assertTrue(ReconnectPolicy.isRetryable(RadioService.ERROR_SOURCE));
        assertFalse(ReconnectPolicy.isRetryable(RadioService.ERROR_UNKNOWN));
        assertFalse(ReconnectPolicy.isRetryable(null));
    }
}
