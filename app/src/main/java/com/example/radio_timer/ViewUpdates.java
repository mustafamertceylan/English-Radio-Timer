package com.example.radio_timer;

import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import com.google.android.material.button.MaterialButton;

/**
 * Saniyelik servis yayınında yalnız değişen görünüm özelliklerini yazar. Aynı simgeyi/metni yeniden atamak her
 * saniye yeni Drawable, tam düzen geçişi ve erişilebilirlik olayı üretiyordu (hata-arastirma-ui.md, Görev B).
 */
final class ViewUpdates {

    private ViewUpdates() {
    }

    static void setIcon(@NonNull MaterialButton button, @DrawableRes int res) {
        Object tag = button.getTag(R.id.tag_icon_res);
        if (tag instanceof Integer && (Integer) tag == res) return;
        button.setIconResource(res);
        button.setTag(R.id.tag_icon_res, res);
    }

    static void setText(@NonNull TextView view, @Nullable CharSequence text) {
        if (TextUtils.equals(view.getText(), text == null ? "" : text)) return;
        view.setText(text);
    }

    static void setContentDescription(@NonNull View view, @Nullable CharSequence text) {
        if (TextUtils.equals(view.getContentDescription(), text)) return;
        view.setContentDescription(text);
    }

    /** ACTION_CLICK etiketini yalnız değiştiğinde yeniden kurar. */
    static void setClickLabel(@NonNull View view, @NonNull String label) {
        if (label.equals(view.getTag(R.id.tag_click_label))) return;
        ViewCompat.replaceAccessibilityAction(view,
                AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK, label, null);
        view.setTag(R.id.tag_click_label, label);
    }
}
