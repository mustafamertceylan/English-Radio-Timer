package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BbcAudioUrlTest {

    @Test
    public void fromVpid_buildsHttpsMediaselectorUrl() {
        String url = BbcAudioUrl.fromVpid("p0ppzxv4");
        assertEquals("https://open.live.bbc.co.uk/mediaselector/6/redir/version/2.0/mediaset/"
                + "audio-nondrm-download/proto/https/vpid/p0ppzxv4.mp3", url);
        assertTrue(BbcAudioUrl.isSecure(url));
    }

    @Test(expected = IllegalArgumentException.class)
    public void fromVpid_rejectsPathInjection() {
        BbcAudioUrl.fromVpid("../evil");
    }

    @Test
    public void isValidVpid() {
        assertTrue(BbcAudioUrl.isValidVpid("p065dkwq"));
        assertFalse(BbcAudioUrl.isValidVpid(null));
        assertFalse(BbcAudioUrl.isValidVpid(""));
        assertFalse(BbcAudioUrl.isValidVpid("P0PPZXV4"));
        assertFalse(BbcAudioUrl.isValidVpid("p0p"));
        assertFalse(BbcAudioUrl.isValidVpid("p0pp/zxv4"));
    }

    @Test
    public void extractVpid_fromHttpEnclosure() {
        assertEquals("p0ppzxv4", BbcAudioUrl.extractVpid("http://open.live.bbc.co.uk/mediaselector/6/redir/"
                + "version/2.0/mediaset/audio-nondrm-download-rss-low/proto/http/vpid/p0ppzxv4.mp3"));
        assertNull(BbcAudioUrl.extractVpid("http://example.com/audio.mp3"));
        assertNull(BbcAudioUrl.extractVpid(null));
    }

    @Test
    public void isSecure_onlyHttps() {
        assertTrue(BbcAudioUrl.isSecure("https://podcasts.files.bbci.co.uk/p02pc9tn.rss"));
        assertTrue(BbcAudioUrl.isSecure("HTTPS://www.bbc.co.uk/x"));
        assertFalse(BbcAudioUrl.isSecure("http://open.live.bbc.co.uk/x.mp3"));
        assertFalse(BbcAudioUrl.isSecure("ftp://x"));
        assertFalse(BbcAudioUrl.isSecure("https://"));
        assertFalse(BbcAudioUrl.isSecure("file:///sdcard/x.mp3"));
        assertFalse(BbcAudioUrl.isSecure(null));
    }
}
