package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import androidx.appcompat.app.AppCompatDelegate;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Adım 1 §6.3: tema modu ve palet tercihinin saf doğrulaması + ThemeHelper eşlemesi. */
public class PreferenceThemeTest {

    @Test
    public void themeMode_validValuesKept() {
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                PreferenceHelper.normalizeThemeMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO,
                PreferenceHelper.normalizeThemeMode(AppCompatDelegate.MODE_NIGHT_NO));
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES,
                PreferenceHelper.normalizeThemeMode(AppCompatDelegate.MODE_NIGHT_YES));
    }

    @Test
    public void themeMode_unknownFallsBackToFollowSystem() {
        for (int m : new int[]{AppCompatDelegate.MODE_NIGHT_AUTO_BATTERY,
                AppCompatDelegate.MODE_NIGHT_UNSPECIFIED, 0, 3, 99, Integer.MIN_VALUE}) {
            assertEquals("mod " + m, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                    PreferenceHelper.normalizeThemeMode(m));
        }
    }

    @Test
    public void palette_validIdsKept() {
        assertEquals(11, PreferenceHelper.PALETTE_IDS.length);
        assertEquals(11, new HashSet<>(Arrays.asList(PreferenceHelper.PALETTE_IDS)).size());
        for (String id : PreferenceHelper.PALETTE_IDS) {
            assertEquals(id, PreferenceHelper.normalizePalette(id));
        }
        assertEquals("zumrut", PreferenceHelper.PALETTE_IDS[0]);
        assertEquals("zumrut", PreferenceHelper.DEFAULT_PALETTE);
    }

    @Test
    public void palette_caseAndWhitespaceInsensitive() {
        assertEquals("bordo", PreferenceHelper.normalizePalette("Bordo"));
        assertEquals("grafit", PreferenceHelper.normalizePalette("  GRAFIT "));
    }

    @Test
    public void palette_unknownFallsBackToZumrut() {
        for (String bad : new String[]{null, "", "  ", "zümrüt", "Gül", "red", "zumrut2"}) {
            assertEquals("'" + bad + "'", "zumrut", PreferenceHelper.normalizePalette(bad));
        }
    }

    /**
     * ThemeHelper (Ajan 2a) saf eşlemesi: PALETTES tercih kimlikleriyle aynı, styleFor her palete
     * ayrı ve sıfırdan farklı stil verir, bilinmeyen kimlik Zümrüt'e düşer. Yansıma kullanılır ki
     * ThemeHelper henüz yokken derleme kırılmasın (o durumda açık mesajla başarısız olur).
     */
    @Test
    public void themeHelper_mappingMatchesPreferenceIds() throws Exception {
        Class<?> th;
        try {
            th = Class.forName("com.example.radio_timer.ThemeHelper");
        } catch (ClassNotFoundException e) {
            fail("ThemeHelper sınıfı bulunamadı (Adım 1 §6.3, Ajan 2a)");
            return;
        }
        Field f = th.getDeclaredField("PALETTES");
        f.setAccessible(true);
        String[] palettes = (String[]) f.get(null);
        assertTrue("ThemeHelper.PALETTES = " + Arrays.toString(palettes),
                Arrays.equals(PreferenceHelper.PALETTE_IDS, palettes));

        Method styleFor = th.getDeclaredMethod("styleFor", String.class);
        styleFor.setAccessible(true);
        Set<Integer> seen = new HashSet<>();
        for (String id : palettes) {
            int style = (Integer) styleFor.invoke(null, id);
            assertNotEquals("styleFor(" + id + ")", 0, style);
            assertTrue("styleFor(" + id + ") başka paletle aynı", seen.add(style));
        }
        int zumrut = (Integer) styleFor.invoke(null, "zumrut");
        assertEquals(zumrut, (int) (Integer) styleFor.invoke(null, "bilinmeyen"));
        assertEquals(zumrut, (int) (Integer) styleFor.invoke(null, (Object) null));
    }
}
