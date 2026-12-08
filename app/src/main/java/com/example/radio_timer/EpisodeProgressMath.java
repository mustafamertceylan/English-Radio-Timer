package com.example.radio_timer;

import java.util.ArrayList;
import java.util.List;

/**
 * Bölüm modunun saf hesapları (docs/tur4-kararlar.md §2). Android ve org.json kullanmaz.
 */
public final class EpisodeProgressMath {

    /** Desteklenen hız kademeleri. */
    public static final float[] SPEEDS = {0.75f, 0.9f, 1f, 1.25f};
    /** Kapsam eşiği: içerik süresinin en az %90'ı. */
    public static final int COVERAGE_PERCENT = 90;
    /** "Sona ulaşıldı" penceresi ve kaldığın yer eşiği. */
    public static final long TAIL_MS = 30_000L;
    /** Tick başına kabul edilen Δ için hızdan bağımsız pay. */
    public static final long DELTA_SLACK_MS = 1_500L;
    /** Aynı bölüm aynı gün en çok bu kadar kredi alır. */
    public static final int MAX_CREDITS_PER_DAY = 2;

    private EpisodeProgressMath() {}

    /** En yakın desteklenen kademe; NaN/geçersiz ⇒ 1. */
    public static float normalizeSpeed(float speed) {
        if (Float.isNaN(speed) || speed <= 0f) return 1f;
        float best = 1f;
        float bestDiff = Float.MAX_VALUE;
        for (float s : SPEEDS) {
            float d = Math.abs(s - speed);
            if (d < bestDiff) {
                bestDiff = d;
                best = s;
            }
        }
        return best;
    }

    /** Tick'te okunan içerik konumu farkı kapsam sayılır mı: 0 < Δ ≤ 1000·hız + 1500. */
    public static boolean acceptDelta(long deltaMs, float speed) {
        return deltaMs > 0 && deltaMs <= (long) (1000f * speed) + DELTA_SLACK_MS;
    }

    /**
     * Tamamlandı mı: kapsam ≥ %90 VE (konum son 30 sn içinde VEYA player STATE_ENDED).
     * Süre bilinmiyorsa (≤ 0) asla.
     */
    public static boolean isComplete(long coveredMs, long durationMs, long positionMs, boolean ended) {
        if (durationMs <= 0) return false;
        boolean enoughCoverage = coveredMs * 100L >= durationMs * COVERAGE_PERCENT;
        boolean atTail = ended || positionMs >= durationMs - TAIL_MS;
        return enoughCoverage && atTail;
    }

    /** Kredi = içerik süresi: player süresi biliniyorsa o, değilse feed süresi; ikisi de yoksa 0. */
    public static long creditFor(long playerDurationMs, long feedDurationMs) {
        if (playerDurationMs > 0) return playerDurationMs;
        return Math.max(0L, feedDurationMs);
    }

    /** Bugün alınan kredi sayısıyla yeni kredi verilebilir mi. */
    public static boolean creditAllowed(int creditsToday) {
        return creditsToday < MAX_CREDITS_PER_DAY;
    }

    /**
     * Faz B2 V6-03: "günlük sınır" engeli yalnız bu oturum henüz kredilendirilmemişken ve sayaç sınırdayken.
     * Oturumun kendi kredisi sayacı sınıra getirdiyse (günün 2. kredisi) engel yoktur.
     */
    public static boolean creditBlockedByLimit(int creditsToday, boolean sessionCredited) {
        return !sessionCredited && !creditAllowed(creditsToday);
    }

    /**
     * Kapsam yüzdesi, %5'lik adımlarla aşağı yuvarlanmış (0–100; docs/tur4d-kararlar.md K11).
     * Süre bilinmiyorsa (≤ 0) ya da kapsam ≤ 0 ise 0; kapsam süreyi aşarsa 100.
     */
    public static int progressPercentStep5(long coveredMs, long durationMs) {
        if (durationMs <= 0 || coveredMs <= 0) return 0;
        if (coveredMs >= durationMs) return 100;
        int percent = (int) (coveredMs * 100L / durationMs);
        return percent - percent % 5;
    }

    /**
     * Kalan içerik (konumdan sona) tamamen dinlense kapsam %90'a ulaşabilir mi:
     * {@code covered + (duration − position) ≥ 0,9 × duration}. Süre bilinmiyorsa (≤ 0) true (uyarı gösterilmez).
     * Konum [0, süre] aralığına kırpılır. (Kalan kısım kapsamla çakışabileceği için iyimser bir üst sınırdır.)
     */
    public static boolean canStillComplete(long coveredMs, long durationMs, long positionMs) {
        if (durationMs <= 0) return true;
        long pos = Math.max(0L, Math.min(positionMs, durationMs));
        long best = Math.max(0L, coveredMs) + (durationMs - pos);
        return best * 100L >= durationMs * COVERAGE_PERCENT;
    }

    /** Kaldığın yer: {@code konum < süre − 30 sn} ise konum, değilse 0. Süre bilinmiyorsa konum. */
    public static long resumePosition(long savedPositionMs, long durationMs) {
        if (savedPositionMs <= 0) return 0L;
        if (durationMs <= 0) return savedPositionMs;
        return savedPositionMs < durationMs - TAIL_MS ? savedPositionMs : 0L;
    }

    /** Kayıtlı oturumla bölüm yeniden açılırken ne yapılacağı (Faz B3 C8). */
    public enum ResumeAction {
        /** Kayıtlı açık oturum yok (ya da boş): yeni oturum, kaldığın yerden/baştan. */
        NEW_SESSION,
        /** Kaldığın yer > 0: aynı oturum ve kapsamla o konumdan devam (§2). */
        CONTINUE_SESSION,
        /** Konum son 30 sn'de olduğu için başa alınır; kapsam ve oturum başı korunur. */
        KEEP_COVERAGE_FROM_START,
        /** Kayıtlı oturum tamamlanma koşulunu zaten sağlıyor ama değerlendirilmemiş: önce kayıtlı konumla
         *  değerlendir (kredi kuralları ve günde 2 sınırı aynen), sonra baştan yeni oturum. */
        EVALUATE_THEN_NEW_SESSION
    }

    /**
     * C8: kayıtlı oturum ({@code savedSessionStart > 0} ⇒ henüz değerlendirilmemiş; değerlendirilen oturum
     * kayıtta 0 olur) ile açılışta karar. Konum son 30 sn'de olsa bile kapsam silinmez; tamamlanma koşulu
     * (kapsam ≥ %90 + kuyruk) sağlanmışsa kredi hakkı değerlendirmeyle kullanılır. Değerlendirme aynı
     * {@code bölüm@oturumBaşı} kimliğiyle yapıldığı için çift kredi oluşmaz.
     */
    public static ResumeAction resumeAction(long savedSessionStart, long savedPositionMs, long savedCoveredMs,
                                            long durationMs) {
        if (savedSessionStart <= 0) return ResumeAction.NEW_SESSION;
        if (resumePosition(savedPositionMs, durationMs) > 0) return ResumeAction.CONTINUE_SESSION;
        if (savedCoveredMs <= 0) return ResumeAction.NEW_SESSION;
        if (isComplete(savedCoveredMs, durationMs, savedPositionMs, false)) {
            return ResumeAction.EVALUATE_THEN_NEW_SESSION;
        }
        return ResumeAction.KEEP_COVERAGE_FROM_START;
    }

    /** V7-21: erken bitiş için en az kalan içerik ve tolerans. */
    public static final long PREMATURE_MIN_REMAINING_MS = 10_000L;
    public static final long PREMATURE_TOLERANCE_MS = 5_000L;

    /**
     * V7-21: atlamadan (ya da bir konumdan başlatmadan) sonra gelen ENDED, kalan içerik o sürede çalınamayacak kadar
     * erken mi. Geçen süre arabelleği de içerdiği için muhafazakâr (çalınan süreyi fazla sayar).
     * @param seekTargetMs son atlama/başlatma hedefi; &lt;0 ⇒ bilinmiyor (erken sayılmaz)
     * @param msSinceSeek o andan beri geçen gerçek süre
     */
    public static boolean isPrematureEnd(long seekTargetMs, long msSinceSeek, long durationMs, float speed) {
        if (seekTargetMs < 0 || msSinceSeek < 0 || durationMs <= 0) return false;
        long remaining = durationMs - seekTargetMs;
        if (remaining <= PREMATURE_MIN_REMAINING_MS) return false;
        float sp = speed > 0f ? speed : 1f;
        return msSinceSeek * sp + PREMATURE_TOLERANCE_MS < remaining;
    }

    /**
     * V7-23: tamamlanmış/ilerlemiş bölüm yeniden çalınırken (Tekrar dinle, ▶ RESTART, atla + çal) yeni oturum
     * yalnız oturum zaten değerlendirildiyse (kredi verildi ya da sınıra takıldı) açılır; değerlendirilmemiş
     * oturumun kapsamı korunur (aynı bölüm@oturumBaşı kimliği ⇒ çift kredi yok).
     */
    public static boolean replayStartsNewSession(boolean sessionEvaluated) {
        return sessionEvaluated;
    }

    /** Benzersiz içerik kapsamı: sıralı, çakışmasız [başlangıç, bitiş) aralıkları. */
    public static final class Coverage {
        // Çift indeksler başlangıç, tek indeksler bitiş; sıralı ve birleşik.
        private final List<long[]> ranges = new ArrayList<>();

        public Coverage() {}

        /** {@link #toArray()} çıktısından geri kurar; bozuk çiftler yok sayılır. */
        public static Coverage fromArray(long[] flat) {
            Coverage c = new Coverage();
            if (flat != null) {
                for (int i = 0; i + 1 < flat.length; i += 2) c.add(flat[i], flat[i + 1]);
            }
            return c;
        }

        /** [start, end) ekler, komşu/çakışan aralıklarla birleştirir. end ≤ start ⇒ yok sayılır. */
        public void add(long start, long end) {
            if (start < 0) start = 0;
            if (end <= start) return;
            long s = start;
            long e = end;
            List<long[]> out = new ArrayList<>(ranges.size() + 1);
            boolean inserted = false;
            for (long[] r : ranges) {
                if (r[1] < s) {
                    out.add(r);
                } else if (r[0] > e) {
                    if (!inserted) {
                        out.add(new long[]{s, e});
                        inserted = true;
                    }
                    out.add(r);
                } else {
                    s = Math.min(s, r[0]);
                    e = Math.max(e, r[1]);
                }
            }
            if (!inserted) out.add(new long[]{s, e});
            ranges.clear();
            ranges.addAll(out);
        }

        /** Toplam kapsanan içerik süresi (ms). */
        public long coveredMs() {
            long sum = 0;
            for (long[] r : ranges) sum += r[1] - r[0];
            return sum;
        }

        public int rangeCount() {
            return ranges.size();
        }

        public boolean isEmpty() {
            return ranges.isEmpty();
        }

        public void clear() {
            ranges.clear();
        }

        /** Düz dizi: [s0, e0, s1, e1, ...]. */
        public long[] toArray() {
            long[] flat = new long[ranges.size() * 2];
            for (int i = 0; i < ranges.size(); i++) {
                flat[2 * i] = ranges.get(i)[0];
                flat[2 * i + 1] = ranges.get(i)[1];
            }
            return flat;
        }
    }

    /**
     * Tick izleyicisi: her okunan konumda Δ kabul edilirse [son, şimdiki] kapsama eklenir;
     * seek ya da aralık dışı Δ'da yalnız son konum güncellenir.
     */
    public static final class Tracker {
        public final Coverage coverage;
        private long lastPositionMs = -1L;

        public Tracker(Coverage coverage) {
            this.coverage = coverage;
        }

        /** Çalarken her tick'te çağrılır. Kapsam eklendiyse true. */
        public boolean onTick(long positionMs, float speed) {
            long last = lastPositionMs;
            lastPositionMs = positionMs;
            if (last < 0) return false;
            long delta = positionMs - last;
            if (!acceptDelta(delta, speed)) return false;
            coverage.add(last, positionMs);
            return true;
        }

        /** Seek, duraklatma ya da yeniden hazırlama: kapsam eklemeden referansı taşır. */
        public void resync(long positionMs) {
            lastPositionMs = positionMs;
        }

        /** Referansı unutur (bir sonraki tick yalnız referans kurar). */
        public void reset() {
            lastPositionMs = -1L;
        }
    }
}
