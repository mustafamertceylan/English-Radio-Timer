package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Adım 1 A6 / §6.4: üretilen palet temalarının (res/values{,-night}/themes_palettes.xml) metin ve
 * vurgu çiftlerinin WCAG AA (≥4,5:1) kontrastını doğrular. 11 palet × 2 mod = 22 tema.
 *
 * <p>Renkler stil item'larında doğrudan hex (#RGB, #RRGGBB, #AARRGGBB) beklenir. Item eksikse
 * aynı klasördeki themes*.xml dosyalarında (gece modunda önce values-night, sonra values) açık
 * ya da noktalı ad üzerinden örtük parent zinciri izlenir.
 */
public class ColorContrastTest {

    static final String[] PALETTE_STYLE_IDS = {
            "Zumrut", "Mercan", "Amber", "Okyanus", "Lavanta", "Gul",
            "Orman", "Kum", "Bordo", "Turuncu", "Grafit"
    };

    /** {ön plan, arka plan} çiftleri (§6.4 / görev tanımı). */
    static final String[][] PAIRS = {
            {"colorOnSurface", "colorSurface"},
            {"colorOnSurfaceVariant", "colorSurface"},
            {"colorOnSurfaceVariant", "colorSurfaceContainer"},
            {"colorPrimary", "colorSurface"},
            {"colorPrimary", "colorSurfaceContainer"},
            {"colorOnPrimary", "colorPrimary"},
            {"colorOnSecondaryContainer", "colorSecondaryContainer"},
    };

    static final double MIN_RATIO = 4.5;
    private static final String PALETTE_FILE = "themes_palettes.xml";

    // ------------------------------------------------------------------ ana test

    @Test
    public void allPaletteThemes_meetAaContrast() throws Exception {
        File res = findResDir();
        List<String> problems = new ArrayList<>();
        int checkedThemes = 0;

        for (boolean night : new boolean[]{false, true}) {
            String mode = night ? "koyu (values-night)" : "açık (values)";
            File dir = new File(res, night ? "values-night" : "values");
            File paletteFile = new File(dir, PALETTE_FILE);
            if (!paletteFile.isFile()) {
                problems.add(mode + ": " + paletteFile.getPath()
                        + " bulunamadı (tools/gen_palettes.py ile üretilmeli)");
                continue;
            }
            Map<String, StyleDef> declaredInPaletteFile = parseStyles(paletteFile);
            Map<String, StyleDef> all = new HashMap<>();
            if (night) all.putAll(parseThemesIn(new File(res, "values")));
            all.putAll(parseThemesIn(dir));

            for (String id : PALETTE_STYLE_IDS) {
                String styleName = "Theme.Radio_Timer." + id;
                if (!declaredInPaletteFile.containsKey(styleName)) {
                    problems.add(mode + ": " + styleName + " stili " + PALETTE_FILE + " içinde yok");
                    continue;
                }
                checkedThemes++;
                for (String[] pair : PAIRS) {
                    String where = mode + " " + styleName + " " + pair[0] + "/" + pair[1];
                    try {
                        int fg = parseColor(resolveItem(all, styleName, pair[0]));
                        int bg = parseColor(resolveItem(all, styleName, pair[1]));
                        if (alpha(bg) != 0xFF) {
                            problems.add(where + ": arka plan opak değil (" + hex(bg) + ")");
                            continue;
                        }
                        double ratio = contrastRatio(composite(fg, bg), bg);
                        if (ratio < MIN_RATIO) {
                            problems.add(String.format(Locale.US, "%s: %.2f:1 < %.1f:1 (%s / %s)",
                                    where, ratio, MIN_RATIO, hex(fg), hex(bg)));
                        }
                    } catch (IllegalArgumentException e) {
                        problems.add(where + ": " + e.getMessage());
                    }
                }
            }
        }

        if (!problems.isEmpty()) {
            fail("Palet kontrast denetimi başarısız (" + problems.size() + " sorun, "
                    + checkedThemes + "/22 tema okundu):\n  - " + String.join("\n  - ", problems));
        }
        assertEquals(PALETTE_STYLE_IDS.length * 2, checkedThemes);
    }

    @Test
    public void paletteStyleIds_matchPreferenceIds() {
        assertEquals(PreferenceHelper.PALETTE_IDS.length, PALETTE_STYLE_IDS.length);
        for (int i = 0; i < PALETTE_STYLE_IDS.length; i++) {
            assertEquals(PreferenceHelper.PALETTE_IDS[i], PALETTE_STYLE_IDS[i].toLowerCase(Locale.ROOT));
        }
    }

    // ------------------------------------------------------------------ yardımcıların kendi testleri

    @Test
    public void contrastRatio_knownValues() {
        assertEquals(21.0, contrastRatio(0xFF000000, 0xFFFFFFFF), 0.01);
        assertEquals(1.0, contrastRatio(0xFF777777, 0xFF777777), 0.0001);
        // #767676 beyaz üstünde AA sınırının hemen üstü (4,54:1).
        assertEquals(4.54, contrastRatio(0xFF767676, 0xFFFFFFFF), 0.01);
        assertEquals(contrastRatio(0xFF123456, 0xFFABCDEF), contrastRatio(0xFFABCDEF, 0xFF123456), 1e-9);
    }

    @Test
    public void parseColor_formats() {
        assertEquals(0xFFFFFFFF, parseColor("#FFF"));
        assertEquals(0xFF112233, parseColor("#112233"));
        assertEquals(0x80112233, parseColor("#80112233"));
        assertEquals(0x88112233, parseColor("#8123"));
        assertEquals(0xFFABCDEF, parseColor(" #abcdef "));
        for (String bad : Arrays.asList("@color/accent", "?attr/colorPrimary", "#12345", "", "red")) {
            try {
                parseColor(bad);
                fail("hata bekleniyordu: " + bad);
            } catch (IllegalArgumentException expected) {
                // beklenen
            }
        }
    }

    @Test
    public void composite_halfAlphaOverWhite() {
        int c = composite(0x80000000, 0xFFFFFFFF);
        assertEquals(0xFF, alpha(c));
        assertTrue(((c >> 16) & 0xFF) >= 0x7F && ((c >> 16) & 0xFF) <= 0x80);
    }

    // ------------------------------------------------------------------ XML

    static final class StyleDef {
        final String name;
        final String parent; // null = örtük (noktalı ad), "" = parent yok
        final Map<String, String> items = new LinkedHashMap<>();

        StyleDef(String name, String parent) {
            this.name = name;
            this.parent = parent;
        }
    }

    static File findResDir() {
        // Gradle birim testinin çalışma dizini modül klasörüdür (app/); IDE proje kökünden de çalıştırabilir.
        for (String p : new String[]{"src/main/res", "app/src/main/res"}) {
            File f = new File(p);
            if (f.isDirectory()) return f;
        }
        throw new AssertionError("res klasörü bulunamadı; çalışma dizini: "
                + new File(".").getAbsolutePath());
    }

    private static Map<String, StyleDef> parseThemesIn(File dir) throws Exception {
        Map<String, StyleDef> out = new HashMap<>();
        File[] files = dir.listFiles((d, n) -> n.startsWith("themes") && n.endsWith(".xml"));
        if (files == null) return out;
        Arrays.sort(files);
        for (File f : files) out.putAll(parseStyles(f));
        return out;
    }

    static Map<String, StyleDef> parseStyles(File file) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(false);
        dbf.setExpandEntityReferences(false);
        DocumentBuilder db = dbf.newDocumentBuilder();
        Document doc = db.parse(file);
        Map<String, StyleDef> out = new LinkedHashMap<>();
        NodeList styles = doc.getElementsByTagName("style");
        for (int i = 0; i < styles.getLength(); i++) {
            Element s = (Element) styles.item(i);
            String parent = s.hasAttribute("parent") ? s.getAttribute("parent").trim() : null;
            StyleDef def = new StyleDef(s.getAttribute("name").trim(), parent);
            NodeList items = s.getElementsByTagName("item");
            for (int j = 0; j < items.getLength(); j++) {
                Element it = (Element) items.item(j);
                String name = it.getAttribute("name").trim();
                if (name.startsWith("android:")) name = name.substring("android:".length());
                def.items.put(name, it.getTextContent().trim());
            }
            out.put(def.name, def);
        }
        return out;
    }

    /** Stil zincirinde item'ı bulur (açık parent, yoksa noktalı addan örtük parent). */
    static String resolveItem(Map<String, StyleDef> styles, String styleName, String attr) {
        String current = styleName;
        for (int depth = 0; current != null && depth < 16; depth++) {
            StyleDef def = styles.get(current);
            if (def == null) break;
            String v = def.items.get(attr);
            if (v != null) return v;
            current = parentOf(def);
        }
        throw new IllegalArgumentException(attr + " tanımlı değil (" + styleName + " zincirinde)");
    }

    private static String parentOf(StyleDef def) {
        String p = def.parent;
        if (p == null) {
            int dot = def.name.lastIndexOf('.');
            return dot > 0 ? def.name.substring(0, dot) : null;
        }
        if (p.isEmpty()) return null;
        if (p.startsWith("@style/")) p = p.substring("@style/".length());
        if (p.startsWith("@android:") || p.startsWith("android:")) return null;
        return p;
    }

    // ------------------------------------------------------------------ renk matematiği (WCAG 2.x)

    static int parseColor(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (!s.startsWith("#")) {
            throw new IllegalArgumentException("doğrudan hex değil: '" + s + "'");
        }
        String h = s.substring(1);
        if (!h.matches("[0-9a-fA-F]+")) throw new IllegalArgumentException("geçersiz hex: '" + s + "'");
        switch (h.length()) {
            case 3:
                h = "F" + h;
                // fall through
            case 4: {
                StringBuilder b = new StringBuilder();
                for (char c : h.toCharArray()) b.append(c).append(c);
                h = b.toString();
                break;
            }
            case 6:
                h = "FF" + h;
                break;
            case 8:
                break;
            default:
                throw new IllegalArgumentException("geçersiz hex uzunluğu: '" + s + "'");
        }
        return (int) Long.parseLong(h, 16);
    }

    static int alpha(int c) {
        return (c >>> 24) & 0xFF;
    }

    /** Yarı saydam ön planı opak arka plan üstüne bindirir. */
    static int composite(int fg, int bg) {
        double a = alpha(fg) / 255.0;
        int r = (int) Math.round(((fg >> 16) & 0xFF) * a + ((bg >> 16) & 0xFF) * (1 - a));
        int g = (int) Math.round(((fg >> 8) & 0xFF) * a + ((bg >> 8) & 0xFF) * (1 - a));
        int b = (int) Math.round((fg & 0xFF) * a + (bg & 0xFF) * (1 - a));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    static double luminance(int c) {
        return 0.2126 * channel((c >> 16) & 0xFF) + 0.7152 * channel((c >> 8) & 0xFF)
                + 0.0722 * channel(c & 0xFF);
    }

    private static double channel(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    static double contrastRatio(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static String hex(int c) {
        return String.format(Locale.US, "#%08X", c);
    }
}
