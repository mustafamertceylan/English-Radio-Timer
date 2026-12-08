package com.example.radio_timer;

import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BBC ses URL'leri. Feed'deki http enclosure kullanılmaz; vpid'den HTTPS mediaselector URL'si kurulur.
 * Son (imzalı) yönlendirme URL'si önbelleğe alınmaz.
 */
public final class BbcAudioUrl {
    private static final String PREFIX =
            "https://open.live.bbc.co.uk/mediaselector/6/redir/version/2.0/mediaset/"
                    + "audio-nondrm-download/proto/https/vpid/";
    private static final Pattern VPID = Pattern.compile("[a-z0-9]{6,16}");
    private static final Pattern VPID_IN_URL = Pattern.compile("/vpid/([A-Za-z0-9]+)\\.mp3");

    private BbcAudioUrl() {}

    /** vpid ⇒ HTTPS URL. Geçersiz vpid ⇒ IllegalArgumentException. */
    public static String fromVpid(String vpid) {
        if (!isValidVpid(vpid)) throw new IllegalArgumentException("Geçersiz vpid: " + vpid);
        return PREFIX + vpid + ".mp3";
    }

    public static boolean isValidVpid(@Nullable String vpid) {
        return vpid != null && VPID.matcher(vpid).matches();
    }

    /** ".../vpid/p0ppzxv4.mp3" ⇒ "p0ppzxv4" (küçük harfe çevrilir); bulunamazsa null. */
    @Nullable
    public static String extractVpid(@Nullable String url) {
        if (url == null) return null;
        Matcher m = VPID_IN_URL.matcher(url);
        if (!m.find()) return null;
        String vpid = m.group(1).toLowerCase(Locale.US);
        return isValidVpid(vpid) ? vpid : null;
    }

    /** Ağ isteklerinde yalnız https:// kabul edilir (cleartext kapalı). */
    public static boolean isSecure(@Nullable String url) {
        return url != null && url.regionMatches(true, 0, "https://", 0, 8) && url.length() > 8;
    }
}
