package com.example.radio_timer;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.coordinatorlayout.widget.CoordinatorLayout;

import com.google.android.material.bottomsheet.BottomSheetBehavior;

/**
 * Faz B1 S2 (A5-74): oynatıcı sayfasının davranışı. Material 1.12'de {@code setDraggable(false)} tutamacı da
 * kilitlediği ve {@code draggableOnNestedScroll} olmadığı için sürüklenebilirlik her ACTION_DOWN'da kurulur:
 * daraltılmışken her yerden, açıkken yalnız {@link #setDragRegion(View) sürükleme bölgesinden} (tutamaç +
 * başlık şeridi) başlayan hareket sayfayı taşır. {@link #setLocked(boolean) Kilitliyken} (B1'de podcast,
 * bölüm listesi) hiç sürüklenmez.
 * Faz B2 S19 (A5-107): sürükleyerek gizleme yalnız daraltılmış sayfada başlayan harekette ve etkin oturumda
 * ({@link SheetStateRules#canSwipeDismiss}); karar ACTION_DOWN'da alınır ve sürükleme boyunca sabit kalır.
 * Layout'ta {@code app:layout_behavior="com.example.radio_timer.PlayerSheetBehavior"}.
 */
public class PlayerSheetBehavior<V extends View> extends BottomSheetBehavior<V> {

    /** Oturumun kaydırarak kapatılabilir olup olmadığını söyler (ekran sahibi). */
    interface DismissGate {
        boolean isSessionDismissable();
    }

    @Nullable private View dragRegion;
    private boolean locked = false;
    @Nullable private DismissGate dismissGate;
    /** ACTION_DOWN'da alınan kaydırarak kapatma kararı (sürükleme/yerleşme boyunca geçerli). */
    private boolean dragHideable = false;
    private final Rect tmpRect = new Rect();

    public PlayerSheetBehavior() {
        super();
    }

    public PlayerSheetBehavior(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    /** Açıkken sürüklemenin başlayabileceği alan (sayfanın torunu olabilir). */
    void setDragRegion(@Nullable View region) {
        dragRegion = region;
    }

    /** true: sayfa hiç sürüklenmez (programatik durum değişimi çalışır). */
    void setLocked(boolean locked) {
        this.locked = locked;
        if (locked) setDraggable(false);
    }

    void setDismissGate(@Nullable DismissGate gate) {
        dismissGate = gate;
    }

    /** Şu anki durumda (yerleşik) kaydırarak kapatma serbest mi. */
    boolean canDismissNow() {
        DismissGate gate = dismissGate;
        return gate != null && SheetStateRules.canSwipeDismiss(getState() == STATE_COLLAPSED,
                gate.isSessionDismissable(), locked);
    }

    boolean isLocked() {
        return locked;
    }

    @Override
    public boolean onInterceptTouchEvent(@NonNull CoordinatorLayout parent, @NonNull V child,
                                         @NonNull MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            dragHideable = canDismissNow();
            if (locked) {
                setDraggable(false);
            } else if (getState() == STATE_EXPANDED) {
                setDraggable(isInDragRegion(parent, (int) event.getX(), (int) event.getY()));
            } else {
                setDraggable(true);
            }
        }
        return super.onInterceptTouchEvent(parent, child, event);
    }

    private boolean isInDragRegion(@NonNull CoordinatorLayout parent, int x, int y) {
        View region = dragRegion;
        if (region == null || !region.isShown()) return false;
        // isPointInChildBounds yalnız doğrudan çocuklar için doğru; torunu ebeveyn koordinatına çevir.
        tmpRect.set(0, 0, region.getWidth(), region.getHeight());
        parent.offsetDescendantRectToMyCoords(region, tmpRect);
        return tmpRect.contains(x, y);
    }

    /**
     * S19: sürükleme/yerleşme sırasında ACTION_DOWN kararı; yerleşikken (erişilebilirlik eylemleri) anlık karar.
     * Açık sayfadan hızlı fırlatma yalnız mini'ye indirir, asla kapatmaz.
     */
    @android.annotation.SuppressLint("RestrictedApi")
    @Override
    public boolean isHideableWhenDragging() {
        int state = getState();
        if (state == STATE_DRAGGING || state == STATE_SETTLING) return dragHideable;
        return canDismissNow();
    }
}
