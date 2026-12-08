package com.example.radio_timer;

import android.app.Activity;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.StyleRes;
import androidx.appcompat.app.AppCompatDelegate;

/**
 * Adım 1 Faz A (§6.3): palet kimliği → tema stili eşlemesi ve uygulanışı.
 *
 * <p>Kullanım: her Activity'nin {@code onCreate}'inde {@code super.onCreate}'ten ÖNCE
 * {@code appliedPalette = ThemeHelper.apply(this);}; {@code onResume}'da
 * {@code if (ThemeHelper.needsRecreate(this, appliedPalette)) recreate();}. Giriş noktaları
 * ({@link #apply} gece modunu da uygular; B3.)
 *
 * <p>Renk değerleri {@code res/values*}/themes_palettes.xml'de (tools/gen_palettes.py üretir).
 */
public final class ThemeHelper {

    /** Tercih kimlikleri; sıra Ayarlar'daki sıradır ve {@link PreferenceHelper#PALETTE_IDS} ile aynıdır. */
    static final String[] PALETTES = {
            "zumrut", "mercan", "amber", "okyanus", "lavanta", "gul",
            "orman", "kum", "bordo", "turuncu", "grafit"
    };

    @StyleRes
    private static final int[] STYLES = {
            R.style.Theme_Radio_Timer_Zumrut,
            R.style.Theme_Radio_Timer_Mercan,
            R.style.Theme_Radio_Timer_Amber,
            R.style.Theme_Radio_Timer_Okyanus,
            R.style.Theme_Radio_Timer_Lavanta,
            R.style.Theme_Radio_Timer_Gul,
            R.style.Theme_Radio_Timer_Orman,
            R.style.Theme_Radio_Timer_Kum,
            R.style.Theme_Radio_Timer_Bordo,
            R.style.Theme_Radio_Timer_Turuncu,
            R.style.Theme_Radio_Timer_Grafit,
    };

    @StringRes
    private static final int[] NAMES = {
            R.string.palette_zumrut,
            R.string.palette_mercan,
            R.string.palette_amber,
            R.string.palette_okyanus,
            R.string.palette_lavanta,
            R.string.palette_gul,
            R.string.palette_orman,
            R.string.palette_kum,
            R.string.palette_bordo,
            R.string.palette_turuncu,
            R.string.palette_grafit,
    };

    private ThemeHelper() { }

    private static int indexOf(@Nullable String paletteId) {
        if (paletteId != null) {
            for (int i = 0; i < PALETTES.length; i++) {
                if (PALETTES[i].equals(paletteId)) return i;
            }
        }
        return 0; // bilinmeyen / null → Zümrüt
    }

    /** Palet kimliğinin tema stili; bilinmeyen kimlik → Zümrüt. */
    @StyleRes
    static int styleFor(@Nullable String paletteId) {
        return STYLES[indexOf(paletteId)];
    }

    /** Paletin görünen adı (Ayarlar). */
    @StringRes
    static int nameFor(@Nullable String paletteId) {
        return NAMES[indexOf(paletteId)];
    }

    /** Kayıtlı (normalize edilmiş) palet kimliği. */
    @NonNull
    static String currentPalette(@NonNull Context context) {
        return new PreferenceHelper(context).getPalette();
    }

    /**
     * Kayıtlı gece modunu ve paletin temasını uygular. {@code super.onCreate}'ten ÖNCE çağrılmalı.
     *
     * @return uygulanan palet kimliği ({@link #needsRecreate} için sakla)
     */
    @NonNull
    static String apply(@NonNull Activity activity) {
        // B3: süreç ölümünden sonra doğrudan geri yüklenen ekran da kayıtlı modda açılsın.
        applyNightMode(activity);
        String palette = currentPalette(activity);
        activity.setTheme(styleFor(palette));
        return palette;
    }

    /**
     * Kayıtlı gece modunu (Sistem/Açık/Koyu) uygular. Değer zaten geçerliyse dokunmaz
     * (gereksiz Activity yeniden oluşturmayı önler).
     */
    static void applyNightMode(@NonNull Context context) {
        int mode = new PreferenceHelper(context).getThemeMode();
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode);
        }
    }

    /** Activity açıkken palet değiştiyse true; çağıran {@code recreate()} eder. */
    static boolean needsRecreate(@NonNull Activity activity, @Nullable String appliedPalette) {
        return !currentPalette(activity).equals(appliedPalette);
    }
}
