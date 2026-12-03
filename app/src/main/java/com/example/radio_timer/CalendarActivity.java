package com.example.radio_timer;

import android.content.Context;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;

import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Kendi ay ızgarası (T4): Türkçe ay/gün adları, Pazartesi başlangıç, kütüphanesiz. */
public class CalendarActivity extends AppCompatActivity {

    private static final String STATE_YEAR = "cal_year";
    private static final String STATE_MONTH = "cal_month";
    private static final String STATE_SELECTED = "cal_selected";

    private TextView calendarHeaderTitle;
    private TextView monthlyTotalText;
    private TextView monthlySubtitle;
    private TextView selectedDayText;
    private ScrollView calendarScroll;
    /** Adım 1: ThemeHelper.apply'ın uyguladığı palet; onResume'da değiştiyse recreate. */
    @Nullable private String appliedPalette;
    private MonthGridAdapter gridAdapter;
    private WeekBarsView weekBars;
    private View weekMetrics;
    private TextView weekEmptyText;
    private TextView weekTotalText;
    private TextView weekAvgText;
    private TextView weekReachedText;
    private TextView weekChangeText;
    private PreferenceHelper preferenceHelper;
    private String[] monthNames;

    private int year;
    private int month; // 1..12
    @Nullable private String selectedKey;

    /** Ekranda gösterilen ayın anahtarı ("yyyy-MM"); geç gelen eski sonuçları elemek için. */
    private String displayedMonthKey;
    /** Seçili gün isteklerinin sırası; geç gelen eski sonuçları elemek için. */
    private int dayRequestSeq = 0;
    /** Haftalık özet isteklerinin sırası. */
    private int weekRequestSeq = 0;
    /** Son gösterimde bugünün anahtarı; gece yarısında güncel ayı takip etmek için. */
    private String shownTodayKey;

    /** D7: ekran açıkken gece yarısında ızgarayı ve haftalık kartı yeniler. */
    private final Handler midnightHandler = new Handler(Looper.getMainLooper());
    private final Runnable midnightRunnable = new Runnable() {
        @Override
        public void run() {
            // Kullanıcı (eski) güncel ayı izliyorsa yeni güne ait aya geç.
            if (shownTodayKey != null
                    && DateKeys.monthKey(year, month).equals(shownTodayKey.substring(0, 7))) {
                int[] ym = CalendarMath.currentYearMonth();
                if (ym[0] != year || ym[1] != month) {
                    year = ym[0];
                    month = ym[1];
                    selectedKey = null;
                    dayRequestSeq++;
                    selectedDayText.setText(R.string.calendar_day_prompt);
                }
            }
            showMonth();
            loadWeek();
            if (selectedKey != null) showDayDetail(selectedKey);
            scheduleMidnightRefresh();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedPalette = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_calendar);
        // A8: üst çubuk status bar payını, kaydırma alanı nav bar payını alır (içerik çubuğun altına kayar).
        View appBar = findViewById(R.id.calendarAppBar);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            appBar.setPadding(0, bars.top, 0, 0);
            v.setPadding(bars.left, 0, bars.right, 0);
            View scroll = findViewById(R.id.calendarScroll);
            scroll.setPadding(0, 0, 0, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        monthNames = getResources().getStringArray(R.array.calendar_month_names);
        calendarHeaderTitle = findViewById(R.id.calendarHeaderTitle);
        monthlyTotalText = findViewById(R.id.monthlyTotalTime);
        monthlySubtitle = findViewById(R.id.monthlySubtitle);
        selectedDayText = findViewById(R.id.selectedDayText);
        calendarScroll = findViewById(R.id.calendarScroll);
        weekBars = findViewById(R.id.weekBars);
        weekMetrics = findViewById(R.id.weekMetrics);
        weekEmptyText = findViewById(R.id.weekEmptyText);
        weekTotalText = findViewById(R.id.weekTotalText);
        weekAvgText = findViewById(R.id.weekAvgText);
        weekReachedText = findViewById(R.id.weekReachedText);
        weekChangeText = findViewById(R.id.weekChangeText);
        preferenceHelper = new PreferenceHelper(this);
        weekBars.setOnDayClickListener(this::onWeekDayClicked);

        if (savedInstanceState != null && savedInstanceState.containsKey(STATE_YEAR)) {
            year = savedInstanceState.getInt(STATE_YEAR);
            month = savedInstanceState.getInt(STATE_MONTH);
            selectedKey = savedInstanceState.getString(STATE_SELECTED);
        } else {
            int[] ym = CalendarMath.currentYearMonth();
            year = ym[0];
            month = ym[1];
        }

        buildWeekdayHeader();

        RecyclerView grid = findViewById(R.id.calendarGrid);
        grid.setLayoutManager(new GridLayoutManager(this, 7));
        grid.setNestedScrollingEnabled(false);
        grid.setItemAnimator(null);
        gridAdapter = new MonthGridAdapter(this, this::onDayClicked);
        grid.setAdapter(gridAdapter);

        MaterialToolbar toolbar = findViewById(R.id.calendarToolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        findViewById(R.id.btnPrevMonth).setOnClickListener(v -> changeMonth(-1));
        findViewById(R.id.btnNextMonth).setOnClickListener(v -> changeMonth(1));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ThemeHelper.needsRecreate(this, appliedPalette)) {
            recreate();
            return;
        }
        showMonth();
        loadWeek();
        if (selectedKey != null) showDayDetail(selectedKey);
        scheduleMidnightRefresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        midnightHandler.removeCallbacks(midnightRunnable);
    }

    private void scheduleMidnightRefresh() {
        midnightHandler.removeCallbacks(midnightRunnable);
        Calendar next = Calendar.getInstance();
        next.add(Calendar.DAY_OF_MONTH, 1);
        next.set(Calendar.HOUR_OF_DAY, 0);
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 1);
        next.set(Calendar.MILLISECOND, 0);
        long delay = Math.max(1000L, next.getTimeInMillis() - System.currentTimeMillis());
        midnightHandler.postDelayed(midnightRunnable, delay);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_YEAR, year);
        outState.putInt(STATE_MONTH, month);
        outState.putString(STATE_SELECTED, selectedKey);
    }

    private void buildWeekdayHeader() {
        LinearLayout header = findViewById(R.id.weekdayHeader);
        header.removeAllViews();
        int color = ContextCompat.getColor(this, R.color.text_secondary);
        for (String name : getResources().getStringArray(R.array.calendar_weekdays_short)) {
            TextView tv = new TextView(this);
            tv.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            tv.setGravity(Gravity.CENTER);
            tv.setText(name);
            tv.setTextColor(color);
            tv.setTextSize(12);
            header.addView(tv);
        }
    }

    private void changeMonth(int delta) {
        int[] ym = CalendarMath.addMonths(year, month, delta);
        year = ym[0];
        month = ym[1];
        // Önceki ayın gün detayı yeni ayda kalmasın; bekleyen detay sorgusunu da geçersiz kıl.
        selectedKey = null;
        dayRequestSeq++;
        selectedDayText.setText(R.string.calendar_day_prompt);
        showMonth();
    }

    private void showMonth() {
        final String monthKey = DateKeys.monthKey(year, month);
        displayedMonthKey = monthKey;

        String monthName = monthNames[month - 1];
        calendarHeaderTitle.setText(getString(R.string.calendar_header, monthName, year));
        monthlySubtitle.setText(getString(R.string.calendar_month_subtitle, monthName));

        shownTodayKey = DateKeys.today();
        gridAdapter.setMonth(CalendarMath.monthCells(year, month), shownTodayKey);
        gridAdapter.setSelected(selectedKey);

        final Context appContext = getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            ListeningDao dao = AppDatabase.getInstance(appContext).listeningDao();
            List<ListeningLog> logs = dao.getLogsForMonth(monthKey);
            long monthlyTotalMillis = dao.getTotalTimeForMonth(monthKey);

            Map<String, Boolean> goalByDate = new HashMap<>();
            for (ListeningLog log : logs) {
                if (log.isGoalReached || log.durationMillis > 0) {
                    goalByDate.put(log.date, log.isGoalReached);
                }
            }

            runOnUiThread(() -> {
                if (isFinishing() || !monthKey.equals(displayedMonthKey)) return;
                monthlyTotalText.setText(getString(R.string.calendar_month_total,
                        TimeFormatter.formatGoal(monthlyTotalMillis)));
                gridAdapter.setGoalStatus(goalByDate);
            });
        });
    }

    // ===== Haftalık özet (C1) =====

    private void loadWeek() {
        final int seq = ++weekRequestSeq;
        final Context appContext = getApplicationContext();
        final PreferenceHelper prefs = preferenceHelper;
        AppExecutors.diskIO().execute(() -> {
            final StatsHelper.WeekSummary summary = StatsHelper.loadWeekSummary(appContext);
            final long[] goals = new long[summary.dayKeys.length];
            for (int i = 0; i < goals.length; i++) {
                goals[i] = prefs.getGoalFor(summary.dayKeys[i]);
            }
            runOnUiThread(() -> {
                if (isFinishing() || seq != weekRequestSeq) return;
                showWeek(summary, goals);
            });
        });
    }

    private void showWeek(@NonNull StatsHelper.WeekSummary summary, @NonNull long[] goals) {
        if (summary.isEmpty()) {
            weekBars.setVisibility(View.GONE);
            weekMetrics.setVisibility(View.GONE);
            weekEmptyText.setVisibility(View.VISIBLE);
            return;
        }
        weekEmptyText.setVisibility(View.GONE);
        weekBars.setVisibility(View.VISIBLE);
        weekMetrics.setVisibility(View.VISIBLE);

        String todayKey = summary.dayKeys[summary.dayKeys.length - 1];
        weekBars.setData(summary.dayKeys, summary.dayMillis, summary.dayReached, goals, todayKey);
        weekBars.setContentDescription(getString(R.string.week_cd_summary,
                TimeFormatter.formatGoal(summary.total), summary.reachedCount));

        weekTotalText.setText(getString(R.string.week_total, TimeFormatter.formatGoal(summary.total)));
        weekAvgText.setText(getString(R.string.week_avg, TimeFormatter.formatGoal(summary.avgPerDay)));
        weekReachedText.setText(getString(R.string.week_reached, summary.reachedCount));
        if (summary.changePct == null) {
            weekChangeText.setText(R.string.week_change_new);
        } else {
            int pct = summary.changePct;
            // "%+18" / "%−12" (U+2212 eksi) / "%0"
            String sign = pct > 0 ? "+" : (pct < 0 ? "−" : "");
            // U9: |%| > 999 ⇒ "%999+"
            String value = Math.abs(pct) > 999
                    ? getString(R.string.week_change_pct_max, 999)
                    : getString(R.string.week_change_pct, sign, Math.abs(pct));
            weekChangeText.setText(getString(R.string.week_change, value));
        }
    }

    /** Haftalık sütuna dokunma: gün başka aydaysa o aya geçilir, ardından gün detayı gösterilir. */
    private void onWeekDayClicked(@NonNull String dateKey) {
        int[] ymd = DateKeys.parse(dateKey);
        if (ymd[0] != year || ymd[1] != month) {
            year = ymd[0];
            month = ymd[1];
            selectedKey = dateKey;
            showMonth();
        }
        onDayClicked(dateKey);
        // U3: detay metni görünür olacak şekilde kaydır (ızgara yeniden yerleşince).
        calendarScroll.post(() -> {
            Rect r = new Rect(0, 0, selectedDayText.getWidth(), selectedDayText.getHeight());
            selectedDayText.requestRectangleOnScreen(r, false);
        });
    }

    private void onDayClicked(String dateKey) {
        selectedKey = dateKey;
        gridAdapter.setSelected(dateKey);
        showDayDetail(dateKey);
    }

    private void showDayDetail(@NonNull final String dateKey) {
        int[] ymd = DateKeys.parse(dateKey);
        final String label = ymd[2] + " " + monthNames[ymd[1] - 1] + " " + ymd[0];
        final int seq = ++dayRequestSeq;
        final Context appContext = getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            ListeningLog log = AppDatabase.getInstance(appContext).listeningDao().getLogByDate(dateKey);
            final long duration = log != null ? log.durationMillis : 0L;
            final boolean reached = log != null && log.isGoalReached;
            final boolean hasRecord = log != null && (duration > 0 || reached);
            final boolean isToday = dateKey.equals(DateKeys.today());
            runOnUiThread(() -> {
                if (isFinishing() || seq != dayRequestSeq) return;
                if (!hasRecord) {
                    selectedDayText.setText(getString(R.string.calendar_day_empty, label));
                    return;
                }
                String time = TimeFormatter.formatShort(duration);
                int res;
                if (reached) {
                    res = R.string.calendar_day_detail_reached;
                } else if (isToday) {
                    res = R.string.calendar_day_detail_today;
                } else {
                    res = R.string.calendar_day_detail_missed;
                }
                selectedDayText.setText(getString(res, label, time));
            });
        });
    }
}
