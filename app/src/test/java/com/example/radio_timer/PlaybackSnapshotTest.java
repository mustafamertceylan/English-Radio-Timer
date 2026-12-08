package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class PlaybackSnapshotTest {

    /** Intent getXxxExtra davranışını taklit eder: tür uyuşmazsa varsayılan. */
    static final class MapExtras implements PlaybackSnapshot.Extras {
        final Map<String, Object> m = new HashMap<>();

        MapExtras put(String k, Object v) {
            m.put(k, v);
            return this;
        }

        @Override public boolean has(@NonNull String key) { return m.containsKey(key); }
        @Nullable @Override public String getString(@NonNull String key) {
            Object v = m.get(key);
            return v instanceof String ? (String) v : null;
        }
        @Override public long getLong(@NonNull String key, long def) {
            Object v = m.get(key);
            return v instanceof Long ? (Long) v : def;
        }
        @Override public int getInt(@NonNull String key, int def) {
            Object v = m.get(key);
            return v instanceof Integer ? (Integer) v : def;
        }
        @Override public boolean getBoolean(@NonNull String key, boolean def) {
            Object v = m.get(key);
            return v instanceof Boolean ? (Boolean) v : def;
        }
        @Override public float getFloat(@NonNull String key, float def) {
            Object v = m.get(key);
            return v instanceof Float ? (Float) v : def;
        }
    }

    private static MapExtras liveBase() {
        return new MapExtras()
                .put(RadioService.EXTRA_MILLIS_PLAYED, 3_600_000L)
                .put(RadioService.EXTRA_DAILY_GOAL, 14_400_000L)
                .put(RadioService.EXTRA_GOAL_REACHED, false)
                .put(RadioService.EXTRA_DATE_KEY, "2026-12-03")
                .put(RadioService.EXTRA_IS_PLAYING, true)
                .put(RadioService.EXTRA_PLAYER_STATE, RadioService.STATE_PLAYING)
                .put(RadioService.EXTRA_STATION_URL, "https://example.org/live")
                .put(RadioService.EXTRA_STATION_NAME, "BBC World Service")
                .put(RadioService.EXTRA_SLEEP_REMAINING_MS, 900_000L)
                .put(RadioService.EXTRA_NOW_PLAYING, "Newshour")
                .put(RadioService.EXTRA_MEDIA_TYPE, RadioService.MEDIA_LIVE)
                .put(RadioService.EXTRA_LAST_CREDIT_ID, "")
                .put(RadioService.EXTRA_LAST_CREDIT_MS, 0L)
                .put(RadioService.EXTRA_PENDING_CREDIT_MS, 0L)
                .put(RadioService.EXTRA_CREDIT_BLOCKED, "")
                .put(RadioService.EXTRA_COVERED_MS, 0L);
    }

    @Test
    public void empty_hasNoServiceState_andSafeDefaults() {
        PlaybackSnapshot e = PlaybackSnapshot.EMPTY;
        assertFalse(e.hasServiceState());
        assertFalse(e.isActive());
        assertFalse(e.isEpisode());
        assertFalse(e.isRetrying());
        assertFalse(e.isPlayingIntent());
        assertFalse(e.hasCredit());
        assertEquals(RadioService.STATE_IDLE, e.getPlayerState());
        assertEquals(RadioService.MEDIA_LIVE, e.getMediaType());
        assertEquals("", e.getNowPlaying());
        assertEquals("", e.getCreditBlocked());
        assertEquals(1f, e.getSpeed(), 0f);
        assertEquals(-1L, e.getPendingCreditMs());
        assertNull(e.getDateKey());
    }

    @Test
    public void parse_liveBroadcast_allFields() {
        PlaybackSnapshot s = PlaybackSnapshot.parse(liveBase());
        assertTrue(s.hasServiceState());
        assertEquals(3_600_000L, s.getMillisPlayed());
        assertEquals(14_400_000L, s.getDailyGoal());
        assertFalse(s.isGoalReached());
        assertEquals("2026-12-03", s.getDateKey());
        assertTrue(s.isPlaying());
        assertEquals(RadioService.STATE_PLAYING, s.getPlayerState());
        assertEquals("https://example.org/live", s.getStationUrl());
        assertEquals("BBC World Service", s.getStationName());
        assertEquals(900_000L, s.getSleepRemainingMs());
        assertEquals("Newshour", s.getNowPlaying());
        assertFalse(s.isEpisode());
        assertTrue(s.isActive());
        assertFalse(s.isRetrying());
        assertNull(s.getErrorCode());
        assertNull(s.getShowId());
        assertNull(s.getEpisodeId());
        assertEquals(0L, s.getPositionMs());
        assertEquals(1f, s.getSpeed(), 0f);
        assertEquals(0L, s.getPendingCreditMs());
        assertEquals(10_800_000L, s.remainingToGoalMs());
        assertEquals(0, s.getRetryAttempt());
        assertEquals(0L, s.getRetryInMs());
    }

    @Test
    public void parse_episodeBroadcast() {
        PlaybackSnapshot s = PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_MEDIA_TYPE, RadioService.MEDIA_EPISODE)
                .put(RadioService.EXTRA_NOW_PLAYING, "")
                .put(RadioService.EXTRA_PLAYER_STATE, RadioService.STATE_PAUSED)
                .put(RadioService.EXTRA_IS_PLAYING, false)
                .put(RadioService.EXTRA_SHOW_ID, "6me")
                .put(RadioService.EXTRA_EPISODE_ID, "ep1")
                .put(RadioService.EXTRA_EPISODE_TITLE, "Title")
                .put(RadioService.EXTRA_POSITION_MS, 61_000L)
                .put(RadioService.EXTRA_DURATION_MS, 360_000L)
                .put(RadioService.EXTRA_SPEED, 0.75f)
                .put(RadioService.EXTRA_PENDING_CREDIT_MS, 360_000L)
                .put(RadioService.EXTRA_COVERED_MS, 50_000L)
                .put(RadioService.EXTRA_CREDIT_BLOCKED, RadioService.CREDIT_BLOCKED_LIMIT)
                .put(RadioService.EXTRA_LAST_CREDIT_ID, "6me/ep0@1")
                .put(RadioService.EXTRA_LAST_CREDIT_MS, 300_000L));
        assertTrue(s.isEpisode());
        assertTrue(s.isActive());
        assertFalse(s.isPlayingIntent());
        assertEquals("6me", s.getShowId());
        assertEquals("ep1", s.getEpisodeId());
        assertEquals("Title", s.getEpisodeTitle());
        assertEquals(61_000L, s.getPositionMs());
        assertEquals(360_000L, s.getDurationMs());
        assertEquals(0.75f, s.getSpeed(), 0f);
        assertEquals(360_000L, s.getPendingCreditMs());
        assertEquals(50_000L, s.getCoveredMs());
        assertTrue(s.isCreditLimitBlocked());
        assertTrue(s.hasCredit());
        assertEquals("6me/ep0@1", s.getLastCreditId());
        assertEquals(300_000L, s.getLastCreditMs());
    }

    @Test
    public void parse_missingExtras_defaults() {
        PlaybackSnapshot s = PlaybackSnapshot.parse(new MapExtras());
        assertTrue(s.hasServiceState());
        assertEquals(RadioService.STATE_IDLE, s.getPlayerState());
        assertFalse(s.isActive());
        assertEquals(RadioService.MEDIA_LIVE, s.getMediaType());
        assertEquals("", s.getNowPlaying());
        assertEquals("", s.getCreditBlocked());
        assertEquals(-1L, s.getPendingCreditMs());
        assertEquals(1f, s.getSpeed(), 0f);
        assertEquals(0, s.getRetryAttempt());
        assertEquals(0, s.getRetryMax());
        assertEquals(0L, s.getRetryInMs());
        assertFalse(s.isWaitingNetwork());
        assertNull(s.getDateKey());
        assertNull(s.getStationUrl());
    }

    @Test
    public void errorCode_onlyInErrorState_unknownWhenMissing() {
        PlaybackSnapshot notError = PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_ERROR_CODE, RadioService.ERROR_NETWORK)
                .put(RadioService.EXTRA_ERROR_MESSAGE, "x"));
        assertNull(notError.getErrorCode());
        assertNull(notError.getErrorMessage());

        PlaybackSnapshot err = PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_PLAYER_STATE, RadioService.STATE_ERROR)
                .put(RadioService.EXTRA_ERROR_CODE, RadioService.ERROR_SOURCE)
                .put(RadioService.EXTRA_ERROR_MESSAGE, "boom"));
        assertTrue(err.isError());
        assertEquals(RadioService.ERROR_SOURCE, err.getErrorCode());
        assertEquals("boom", err.getErrorMessage());
        assertTrue(err.isActive());

        PlaybackSnapshot errNoCode = PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_PLAYER_STATE, RadioService.STATE_ERROR));
        assertEquals(RadioService.ERROR_UNKNOWN, errNoCode.getErrorCode());
    }

    @Test
    public void retryFields_parsedAndIsRetrying() {
        PlaybackSnapshot s = PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_PLAYER_STATE, RadioService.STATE_CONNECTING)
                .put(RadioService.EXTRA_RETRY_ATTEMPT, 2)
                .put(RadioService.EXTRA_RETRY_MAX, 5)
                .put(RadioService.EXTRA_RETRY_IN_MS, 4000L));
        assertTrue(s.isRetrying());
        assertEquals(2, s.getRetryAttempt());
        assertEquals(5, s.getRetryMax());
        assertEquals(4000L, s.getRetryInMs());
        assertFalse(s.isWaitingNetwork());

        PlaybackSnapshot waiting = PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_PLAYER_STATE, RadioService.STATE_CONNECTING)
                .put(RadioService.EXTRA_WAITING_NETWORK, true)
                .put(RadioService.EXTRA_RETRY_MAX, 5));
        assertTrue(waiting.isRetrying());
        assertEquals(0, waiting.getRetryAttempt());

        // Denemeler bitince error: artık "yeniden bağlanıyor" değil.
        PlaybackSnapshot exhausted = PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_PLAYER_STATE, RadioService.STATE_ERROR)
                .put(RadioService.EXTRA_RETRY_ATTEMPT, 5)
                .put(RadioService.EXTRA_RETRY_MAX, 5));
        assertFalse(exhausted.isRetrying());
    }

    @Test
    public void negativeValues_clamped_remainingNeverNegative() {
        PlaybackSnapshot s = PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_MILLIS_PLAYED, 20_000_000L)
                .put(RadioService.EXTRA_SLEEP_REMAINING_MS, -5L)
                .put(RadioService.EXTRA_RETRY_ATTEMPT, -1)
                .put(RadioService.EXTRA_RETRY_IN_MS, -10L));
        assertEquals(0L, s.remainingToGoalMs());
        assertEquals(0L, s.getSleepRemainingMs());
        assertEquals(0, s.getRetryAttempt());
        assertEquals(0L, s.getRetryInMs());
    }

    @Test
    public void hasCredit_requiresIdAndPositiveMs() {
        assertFalse(PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_LAST_CREDIT_ID, "a").put(RadioService.EXTRA_LAST_CREDIT_MS, 0L)).hasCredit());
        assertFalse(PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_LAST_CREDIT_ID, "").put(RadioService.EXTRA_LAST_CREDIT_MS, 5L)).hasCredit());
        assertTrue(PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_LAST_CREDIT_ID, "a").put(RadioService.EXTRA_LAST_CREDIT_MS, 5L)).hasCredit());
    }

    @Test
    public void interruptedAndCompleted_areActive() {
        assertTrue(PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_PLAYER_STATE, RadioService.STATE_INTERRUPTED)).isActive());
        assertTrue(PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_PLAYER_STATE, RadioService.STATE_COMPLETED)).isActive());
    }

    // ---- Faz B2 S20

    @Test
    public void stopPending_parsedDefaultFalse() {
        assertFalse(PlaybackSnapshot.EMPTY.isStopPending());
        assertFalse(PlaybackSnapshot.parse(new MapExtras()).isStopPending());
        assertFalse(PlaybackSnapshot.parse(liveBase()).isStopPending());
        PlaybackSnapshot s = PlaybackSnapshot.parse(liveBase()
                .put(RadioService.EXTRA_PLAYER_STATE, RadioService.STATE_PAUSED)
                .put(RadioService.EXTRA_IS_PLAYING, false)
                .put(RadioService.EXTRA_STOP_PENDING, true));
        assertTrue(s.isStopPending());
        assertEquals(RadioService.STATE_PAUSED, s.getPlayerState());
    }
}
