package com.example.radio_timer;

import android.content.Context;

import androidx.annotation.WorkerThread;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class StatsHelper {
    private StatsHelper() {}

    /** 0..100 sınırlı; goal<=0 ⇒ 0. */
    public static int progressPercent(long playedMillis, long goalMillis) {
        if (goalMillis <= 0 || playedMillis <= 0) return 0;
        long pct = (playedMillis * 100L) / goalMillis;
        return (int) Math.min(100L, pct);
    }

    /**
     * Ardışık hedef günleri. Bugün ulaşıldıysa bugünden geriye, ulaşılmadıysa dünden geriye sayar.
     * Saf fonksiyon.
     */
    public static int computeStreak(List<String> reachedDatesDesc, String todayKey) {
        if (reachedDatesDesc == null || reachedDatesDesc.isEmpty() || todayKey == null) return 0;
        Set<String> reached = new HashSet<>(reachedDatesDesc);
        String day = reached.contains(todayKey) ? todayKey : DateKeys.previousDay(todayKey);
        int streak = 0;
        while (reached.contains(day)) {
            streak++;
            day = DateKeys.previousDay(day);
        }
        return streak;
    }

    /** DAO + computeStreak. ANA THREAD'DE ÇAĞRILMAZ. */
    @WorkerThread
    public static int loadStreak(Context context) {
        List<String> dates = AppDatabase.getInstance(context.getApplicationContext())
                .listeningDao().getReachedDates();
        return computeStreak(dates, DateKeys.today());
    }

    /**
     * O günün kendi hedefiyle (getGoalFor) bayrağını yeniden değerlendirir (yalnız false -> true).
     * ANA THREAD'DE ÇAĞRILMAZ; AppExecutors.diskIO() içinde çağrılır.
     */
    @WorkerThread
    public static void recomputeGoalFlag(Context context, String dateKey) {
        Context app = context.getApplicationContext();
        long goal = new PreferenceHelper(app).getGoalFor(dateKey);
        AppDatabase.getInstance(app).listeningDao().markGoalReachedIfAtLeast(dateKey, goal);
    }

    // ------------------------------------------------------------------ haftalık özet (C1)

    /** Son 7 günün (bugün dahil, kayan pencere) özeti. Değişmez. */
    public static final class WeekSummary {
        /** 7 eleman, eskiden yeniye; [6] = bugün. */
        public final String[] dayKeys;
        public final long[] dayMillis;
        /** DB bayrağı (isGoalReached). */
        public final boolean[] dayReached;
        public final long total;
        /** total / 7. */
        public final long avgPerDay;
        public final int reachedCount;
        /** 8–14 gün önceki 7 günün toplamı. */
        public final long prevTotal;
        /** prevTotal == 0 ise null; aksi halde round((total - prev) * 100 / prev). */
        public final Integer changePct;

        WeekSummary(String[] dayKeys, long[] dayMillis, boolean[] dayReached, long total,
                    int reachedCount, long prevTotal) {
            this.dayKeys = dayKeys;
            this.dayMillis = dayMillis;
            this.dayReached = dayReached;
            this.total = total;
            this.avgPerDay = total / 7;
            this.reachedCount = reachedCount;
            this.prevTotal = prevTotal;
            this.changePct = prevTotal == 0 ? null
                    : (int) Math.round((total - prevTotal) * 100.0 / prevTotal);
        }

        public boolean isEmpty() {
            return total == 0;
        }
    }

    /**
     * Saf hesap. {@code logs14}: [today-13, today] aralığındaki kayıtlar (sıra önemsiz, eksik gün olabilir,
     * aralık dışındakiler yok sayılır).
     */
    public static WeekSummary weekSummary(List<ListeningLog> logs14, String todayKey) {
        Map<String, ListeningLog> byDate = new HashMap<>();
        if (logs14 != null) {
            for (ListeningLog log : logs14) {
                if (log != null && log.date != null) byDate.put(log.date, log);
            }
        }
        String[] keys = new String[7];
        long[] millis = new long[7];
        boolean[] reached = new boolean[7];
        long total = 0L;
        int reachedCount = 0;
        for (int i = 0; i < 7; i++) {
            String key = DateKeys.addDays(todayKey, i - 6);
            keys[i] = key;
            ListeningLog log = byDate.get(key);
            if (log != null) {
                millis[i] = Math.max(0L, log.durationMillis);
                reached[i] = log.isGoalReached;
                total += millis[i];
                if (reached[i]) reachedCount++;
            }
        }
        long prevTotal = 0L;
        for (int d = 7; d <= 13; d++) {
            ListeningLog log = byDate.get(DateKeys.addDays(todayKey, -d));
            if (log != null) prevTotal += Math.max(0L, log.durationMillis);
        }
        return new WeekSummary(keys, millis, reached, total, reachedCount, prevTotal);
    }

    /** 14 günlük sorgu + weekSummary. ANA THREAD'DE ÇAĞRILMAZ; AppExecutors.diskIO() içinde çağrılır. */
    @WorkerThread
    public static WeekSummary loadWeekSummary(Context context) {
        String today = DateKeys.today();
        List<ListeningLog> logs = AppDatabase.getInstance(context.getApplicationContext())
                .listeningDao().getLogsBetween(DateKeys.addDays(today, -13), today);
        return weekSummary(logs, today);
    }
}
