package com.example.radio_timer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/**
 * Son 7 günün çubuk grafiği (C1). Kütüphanesiz; her sütun tüm yükseklik boyunca dokunulabilir.
 * Renkler: hedef tuttu ⇒ goal_reached; bugün (tutmadıysa) ⇒ week_bar_today; diğer ⇒ week_bar_missed.
 * Kaydı olmayan / 0 ms günler çubuk çizmez (D6: nötr). Her sütunda o günün hedefi kısa bir çentiktir.
 */
public class WeekBarsView extends View {

    public interface OnDayClickListener {
        void onDayClick(@NonNull String dateKey);
    }

    private static final int DAYS = 7;

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint notchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint baselinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private final int colorReached;
    private final int colorMissed;
    private final int colorToday;
    private final int colorLabel;
    private final int colorLabelToday;

    private final float barMaxWidth;
    private final float barRadius;
    private final float notchOverhang;
    private final float labelArea;
    private final float topPadding;
    private final int defaultHeight;

    private final String[] weekdayLetters;

    @Nullable private String[] dayKeys;
    private long[] dayMillis = new long[DAYS];
    private boolean[] reached = new boolean[DAYS];
    private long[] goals = new long[DAYS];
    @Nullable private String todayKey;

    @Nullable private OnDayClickListener listener;
    /** ACTION_DOWN'daki sütun; -1 = yok. */
    private int downColumn = -1;
    /** performClick'e aktarılacak sütun; -1 ⇒ erişilebilirlik tıklaması (bugün). */
    private int pendingColumn = -1;

    public WeekBarsView(Context context) {
        this(context, null);
    }

    public WeekBarsView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public WeekBarsView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        colorReached = ContextCompat.getColor(context, R.color.goal_reached);
        colorMissed = ContextCompat.getColor(context, R.color.week_bar_missed);
        colorToday = ContextCompat.getColor(context, R.color.week_bar_today);
        colorLabel = ContextCompat.getColor(context, R.color.text_secondary);
        colorLabelToday = ContextCompat.getColor(context, R.color.text_primary);

        barMaxWidth = dp(28);
        barRadius = dp(4);
        notchOverhang = dp(5);
        topPadding = dp(8);
        defaultHeight = Math.round(dp(140));

        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12,
                getResources().getDisplayMetrics()));
        Paint.FontMetrics fm = labelPaint.getFontMetrics();
        labelArea = (fm.descent - fm.ascent) + dp(10);

        notchPaint.setStyle(Paint.Style.STROKE);
        notchPaint.setStrokeWidth(dp(2));
        notchPaint.setStrokeCap(Paint.Cap.ROUND);
        notchPaint.setColor(ContextCompat.getColor(context, R.color.week_goal_notch));

        baselinePaint.setStrokeWidth(dp(1));
        baselinePaint.setColor(ContextCompat.getColor(context, R.color.progress_track));

        weekdayLetters = getResources().getStringArray(R.array.calendar_weekdays_letter);

        setClickable(true);
        setFocusable(true);
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }

    /**
     * @param dayKeys   7 gün, eskiden yeniye ("yyyy-MM-dd")
     * @param dayMillis her günün dinleme süresi (ms)
     * @param reached   her günün DB bayrağı
     * @param goals     her günün kendi hedefi (ms), çentik için
     * @param todayKey  bugünün anahtarı
     */
    public void setData(@NonNull String[] dayKeys, @NonNull long[] dayMillis, @NonNull boolean[] reached,
                        @NonNull long[] goals, @NonNull String todayKey) {
        if (dayKeys.length != DAYS || dayMillis.length != DAYS || reached.length != DAYS
                || goals.length != DAYS) {
            throw new IllegalArgumentException("WeekBarsView 7 günlük veri bekler");
        }
        this.dayKeys = dayKeys.clone();
        this.dayMillis = dayMillis.clone();
        this.reached = reached.clone();
        this.goals = goals.clone();
        this.todayKey = todayKey;
        invalidate();
    }

    public void setOnDayClickListener(@Nullable OnDayClickListener listener) {
        this.listener = listener;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = getDefaultSize(getSuggestedMinimumWidth(), widthMeasureSpec);
        int h = resolveSize(defaultHeight, heightMeasureSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (dayKeys == null) return;

        float left = getPaddingLeft();
        float width = getWidth() - getPaddingLeft() - getPaddingRight();
        float colW = width / DAYS;
        float baseY = getHeight() - getPaddingBottom() - labelArea;
        float chartTop = getPaddingTop() + topPadding;
        float chartH = Math.max(1f, baseY - chartTop);

        long scale = 1L;
        for (int i = 0; i < DAYS; i++) {
            scale = Math.max(scale, Math.max(dayMillis[i], goals[i]));
        }

        float barW = Math.min(colW * 0.5f, barMaxWidth);
        canvas.drawLine(left, baseY, left + width, baseY, baselinePaint);

        Paint.FontMetrics fm = labelPaint.getFontMetrics();
        float labelY = baseY + dp(6) - fm.ascent;

        for (int i = 0; i < DAYS; i++) {
            float cx = left + colW * i + colW / 2f;
            boolean isToday = dayKeys[i].equals(todayKey);

            if (dayMillis[i] > 0) {
                float h = Math.max(dp(2), chartH * dayMillis[i] / (float) scale);
                if (reached[i]) {
                    barPaint.setColor(colorReached);
                } else if (isToday) {
                    barPaint.setColor(colorToday);
                } else {
                    barPaint.setColor(colorMissed);
                }
                rect.set(cx - barW / 2f, baseY - h, cx + barW / 2f, baseY);
                canvas.drawRoundRect(rect, barRadius, barRadius, barPaint);
                // Alt köşeler düz kalsın
                if (h > barRadius) {
                    canvas.drawRect(cx - barW / 2f, baseY - barRadius, cx + barW / 2f, baseY, barPaint);
                }
            }

            if (goals[i] > 0) {
                float gy = baseY - chartH * goals[i] / (float) scale;
                canvas.drawLine(cx - barW / 2f - notchOverhang, gy,
                        cx + barW / 2f + notchOverhang, gy, notchPaint);
            }

            int iso = safeIso(dayKeys[i]);
            String letter = iso >= 1 && iso <= weekdayLetters.length ? weekdayLetters[iso - 1] : "";
            labelPaint.setColor(isToday ? colorLabelToday : colorLabel);
            labelPaint.setTypeface(isToday ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            canvas.drawText(letter, cx, labelY, labelPaint);
        }
    }

    private static int safeIso(String key) {
        try {
            return DateKeys.dayOfWeekIso(key);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private int columnAt(float x) {
        float width = getWidth() - getPaddingLeft() - getPaddingRight();
        if (width <= 0) return -1;
        int col = (int) ((x - getPaddingLeft()) / (width / DAYS));
        return col >= 0 && col < DAYS ? col : -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || dayKeys == null) return super.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downColumn = columnAt(event.getX());
                setPressed(true);
                return true;
            case MotionEvent.ACTION_UP:
                setPressed(false);
                int col = columnAt(event.getX());
                if (col >= 0 && col == downColumn) {
                    pendingColumn = col;
                    performClick();
                }
                downColumn = -1;
                return true;
            case MotionEvent.ACTION_CANCEL:
                setPressed(false);
                downColumn = -1;
                return true;
            default:
                return true;
        }
    }

    /** Dokunma sütunu yoksa (TalkBack / klavye) bugünün sütunu seçilir. */
    @Override
    public boolean performClick() {
        super.performClick();
        int col = pendingColumn >= 0 ? pendingColumn : DAYS - 1;
        pendingColumn = -1;
        if (listener != null && dayKeys != null) {
            listener.onDayClick(dayKeys[col]);
        }
        return true;
    }
}
