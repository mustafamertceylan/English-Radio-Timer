#!/usr/bin/env python3
"""tools/palettes.json -> res/values{,-night}/themes_palettes.xml

Çalıştırma (proje kökünden):  python3 -I tools/gen_palettes.py
Yalnız standart kütüphane. Üretilen XML'leri elle düzenleme; palettes.json'u değiştirip yeniden üret.

Her palet için `Theme.Radio_Timer.<Id>` stili (parent Base.Theme.Radio_Timer) yazılır; değerler doğrudan
#RRGGBB (ColorContrastTest bu dosyaları okur). Türetilen M3 rolleri aşağıdaki karıştırma kurallarıyla
üretilir; türetilen ön plan renkleri gerekirse kontrast hedefine ulaşana dek siyaha/beyaza kaydırılır.
Sonda kontrast raporu basılır; bir çift eşiğin altındaysa çıkış kodu 1.
"""
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'tools', 'palettes.json')
RES = os.path.join(ROOT, 'app', 'src', 'main', 'res')
OUT = {
    'light': os.path.join(RES, 'values', 'themes_palettes.xml'),
    'dark': os.path.join(RES, 'values-night', 'themes_palettes.xml'),
}

# Palet kimliği -> stil son eki (ThemeHelper.PALETTES ile aynı sıra)
STYLE_IDS = {
    'zumrut': 'Zumrut', 'mercan': 'Mercan', 'amber': 'Amber', 'okyanus': 'Okyanus',
    'lavanta': 'Lavanta', 'gul': 'Gul', 'orman': 'Orman', 'kum': 'Kum',
    'bordo': 'Bordo', 'turuncu': 'Turuncu', 'grafit': 'Grafit',
}

WHITE, BLACK = '#FFFFFF', '#000000'


# ---------- renk yardımcıları ----------
def _rgb(h):
    return tuple(int(h[i:i + 2], 16) / 255.0 for i in (1, 3, 5))


def _hex(c):
    return '#%02X%02X%02X' % tuple(max(0, min(255, int(round(v * 255)))) for v in c)


def mix(a, b, t):
    """a'dan b'ye t oranında doğrusal karışım (sRGB)."""
    A, B = _rgb(a), _rgb(b)
    return _hex(tuple(A[i] * (1 - t) + B[i] * t for i in range(3)))


def extrapolate(a, b):
    """b + (b - a): a -> b adımını bir kez daha atar (kenetlenir)."""
    A, B = _rgb(a), _rgb(b)
    return _hex(tuple(2 * B[i] - A[i] for i in range(3)))


def luminance(h):
    v = [x / 12.92 if x <= 0.03928 else ((x + 0.055) / 1.055) ** 2.4 for x in _rgb(h)]
    return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2]


def contrast(a, b):
    la, lb = sorted((luminance(a), luminance(b)), reverse=True)
    return (la + 0.05) / (lb + 0.05)


def ensure(fg, bgs, target, toward):
    """fg'yi, tüm bgs üstünde target oranına ulaşana dek toward'a kaydırır."""
    for i in range(101):
        c = mix(fg, toward, i / 100.0)
        if all(contrast(c, b) >= target for b in bgs):
            return c
    return toward


# ---------- türetme ----------
def derive(r, other, dark):
    """r: bu modun rolleri (json), other: aynı paletin diğer modu (inversePrimary için)."""
    s, c, ch, p, op = r['s'], r['c'], r['ch'], r['p'], r['op']
    os_, osv, sc, osc, ol = r['os'], r['osv'], r['sc'], r['osc'], r['ol']
    text_to = WHITE if dark else BLACK

    lowest = extrapolate(c, s)                 # s'den bir adım "dışarı"
    low = mix(s, c, 0.5)
    highest = extrapolate(c, ch)               # ch'den bir adım "içeri"
    if dark:
        bright, dim = mix(s, os_, 0.16), s
    else:
        bright, dim = s, mix(s, os_, 0.10)

    secondary = ensure(mix(p, osv, 0.45), [s, c], 4.5, text_to)
    on_secondary = ensure(op, [secondary], 4.5, BLACK if dark else WHITE)

    tc, otc = r['tertiaryContainer'], r['onTertiaryContainer']
    tertiary = ensure(mix(otc, tc, 0.2), [s, c], 4.5, text_to)
    on_tertiary = ensure(mix(tc, BLACK, 0.4) if dark else WHITE, [tertiary], 4.5,
                         BLACK if dark else WHITE)

    err = r['error']
    if dark:
        err_c = mix(err, s, 0.72)
        on_err_c = ensure(mix(err, WHITE, 0.6), [err_c], 7, WHITE)
    else:
        err_c = mix(err, WHITE, 0.84)
        on_err_c = ensure(mix(err, BLACK, 0.55), [err_c], 7, BLACK)

    outline = ensure(mix(osv, ol, 0.45), [s, c], 3.0, text_to)

    return [
        ('colorSurface', s),
        ('colorOnSurface', os_),
        ('colorSurfaceVariant', ch),
        ('colorOnSurfaceVariant', osv),
        ('colorSurfaceContainerLowest', lowest),
        ('colorSurfaceContainerLow', low),
        ('colorSurfaceContainer', c),
        ('colorSurfaceContainerHigh', ch),
        ('colorSurfaceContainerHighest', highest),
        ('colorSurfaceBright', bright),
        ('colorSurfaceDim', dim),
        ('colorPrimary', p),
        ('colorOnPrimary', op),
        ('colorPrimaryContainer', r['primaryContainer']),
        ('colorOnPrimaryContainer', r['onPrimaryContainer']),
        ('colorSecondary', secondary),
        ('colorOnSecondary', on_secondary),
        ('colorSecondaryContainer', sc),
        ('colorOnSecondaryContainer', osc),
        ('colorTertiary', tertiary),
        ('colorOnTertiary', on_tertiary),
        ('colorTertiaryContainer', tc),
        ('colorOnTertiaryContainer', otc),
        ('colorError', err),
        ('colorOnError', r['onError']),
        ('colorErrorContainer', err_c),
        ('colorOnErrorContainer', on_err_c),
        ('colorOutline', outline),
        ('colorOutlineVariant', ol),
        ('colorSurfaceInverse', os_),
        ('colorOnSurfaceInverse', s),
        ('colorPrimaryInverse', other['p']),
        ('android:colorBackground', s),
        ('colorOnBackground', os_),
        ('android:windowBackground', s),
        ('rtTextTertiary', r['textTertiary']),
        ('rtSuccess', r['success']),
        ('rtGoalMissed', r['goalMissed']),
        ('rtWarningBg', r['warningBg']),
        ('rtWarningText', r['warningText']),
        ('rtTranscriptSelection', r['transcriptSelection']),
        ('rtTranscriptHighlight', r['transcriptHighlight']),
    ]


# (ön plan, arka plan, eşik, açıklama) — öznitelik adlarıyla
CHECKS = [
    ('colorOnSurface', 'colorSurface', 4.5, 'metin/zemin'),
    ('colorOnSurface', 'colorSurfaceContainer', 4.5, 'metin/kart'),
    ('colorOnSurface', 'colorSurfaceContainerHighest', 4.5, 'metin/giriş'),
    ('colorOnSurfaceVariant', 'colorSurface', 4.5, 'ikincil metin/zemin'),
    ('colorOnSurfaceVariant', 'colorSurfaceContainer', 4.5, 'ikincil metin/kart'),
    ('colorOnSurfaceVariant', 'colorSurfaceContainerHigh', 4.5, 'ikincil metin/sayfa'),
    ('rtTextTertiary', 'colorSurface', 4.5, 'soluk metin/zemin'),
    ('rtTextTertiary', 'colorSurfaceContainer', 4.5, 'soluk metin/kart'),
    ('colorPrimary', 'colorSurface', 4.5, 'vurgu metni/zemin'),
    ('colorPrimary', 'colorSurfaceContainer', 4.5, 'vurgu metni/kart'),
    ('colorPrimary', 'colorSurfaceContainerHigh', 4.5, 'vurgu metni/sayfa'),
    ('colorOnPrimary', 'colorPrimary', 4.5, 'buton metni'),
    ('colorOnSecondaryContainer', 'colorSecondaryContainer', 4.5, 'seçili chip'),
    ('colorOnPrimaryContainer', 'colorPrimaryContainer', 4.5, '"Yeni" rozeti'),
    ('colorOnTertiaryContainer', 'colorTertiaryContainer', 4.5, '"Metinli" rozeti'),
    ('colorOnSecondary', 'colorSecondary', 4.5, 'secondary'),
    ('colorOnTertiary', 'colorTertiary', 4.5, 'tertiary'),
    ('colorOnError', 'colorError', 4.5, 'hata zemini'),
    ('colorOnErrorContainer', 'colorErrorContainer', 4.5, 'hata kabı'),
    ('colorError', 'colorSurface', 4.5, 'hata metni/zemin'),
    ('colorError', 'colorSurfaceContainer', 4.5, 'hata metni/kart'),
    ('rtSuccess', 'colorSurface', 4.5, 'tuttu/zemin'),
    ('rtSuccess', 'colorSurfaceContainer', 4.5, 'tuttu/kart'),
    ('rtGoalMissed', 'colorSurfaceContainer', 4.5, 'tutmadı/kart'),
    ('colorOnPrimary', 'rtSuccess', 4.5, 'takvim: gün no/tuttu'),
    ('colorOnPrimary', 'rtGoalMissed', 4.5, 'takvim: gün no/tutmadı'),
    ('rtWarningText', 'rtWarningBg', 4.5, 'uyarı satırı'),
    ('colorOnSurface', 'rtTranscriptSelection', 4.5, 'metin/seçim'),
    ('colorOnSurface', 'rtTranscriptHighlight', 4.5, 'metin/çalan paragraf'),
    ('colorPrimary', 'rtTranscriptHighlight', 4.5, 'konuşmacı/çalan paragraf'),
    ('colorSurface', 'colorSurfaceInverse', 4.5, 'Snackbar'),
    ('colorOutline', 'colorSurface', 3.0, 'kenarlık (bileşen 3:1)'),
]


def write_xml(path, mode, styles):
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        '<!-- ÜRETİLDİ: tools/gen_palettes.py (kaynak tools/palettes.json). Elle düzenleme;',
        '     json\'u değiştirip "python3 -I tools/gen_palettes.py" çalıştır. Mod: %s -->' % mode,
        '<resources>',
    ]
    for pid, name, items in styles:
        lines.append('')
        lines.append('    <!-- %s -->' % name)
        lines.append('    <style name="Theme.Radio_Timer.%s" parent="Base.Theme.Radio_Timer">' % STYLE_IDS[pid])
        for k, v in items:
            lines.append('        <item name="%s">%s</item>' % (k, v))
        lines.append('    </style>')
    lines.append('</resources>')
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        f.write('\n'.join(lines) + '\n')


def main():
    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except (AttributeError, ValueError):
        pass
    with open(SRC, encoding='utf-8') as f:
        data = json.load(f)
    pals = data['palettes']
    ids = [p['id'] for p in pals]
    if ids != list(STYLE_IDS):
        print('HATA: palet sırası/kimlikleri STYLE_IDS ile uyuşmuyor: %s' % ids)
        return 1

    failures = 0
    worst = []  # (oran, eşik, palet, mod, açıklama)
    for mode in ('light', 'dark'):
        other_mode = 'dark' if mode == 'light' else 'light'
        styles = []
        for p in pals:
            items = derive(p[mode], p[other_mode], mode == 'dark')
            styles.append((p['id'], p['name'], items))
            d = dict(items)
            for fg, bg, thr, label in CHECKS:
                ratio = contrast(d[fg], d[bg])
                worst.append((ratio / thr, ratio, thr, p['id'], mode, label))
                if ratio < thr:
                    failures += 1
                    print('YETERSİZ  %-8s %-5s %-28s %s/%s = %.2f (< %.1f)'
                          % (p['id'], mode, label, d[fg], d[bg], ratio, thr))
        write_xml(OUT[mode], mode, styles)
        print('yazıldı: %s' % os.path.relpath(OUT[mode], ROOT))

    worst.sort()
    print('\nKontrast: %d palet x 2 mod x %d çift = %d kontrol, %d yetersiz.'
          % (len(pals), len(CHECKS), len(worst), failures))
    print('En düşük 8 (eşiğe göre):')
    for _, ratio, thr, pid, mode, label in worst[:8]:
        print('  %.2f:1 (eşik %.1f)  %-8s %-5s %s' % (ratio, thr, pid, mode, label))
    return 1 if failures else 0


if __name__ == '__main__':
    sys.exit(main())
