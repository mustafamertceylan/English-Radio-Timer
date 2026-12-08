package com.example.radio_timer;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Tur 4 → Faz B3 C9: trampolin. Podcast oynatıcısı Faz B2'den beri ana ekranın sayfasında; bu Activity yalnız
 * eski sürümün bildirimlerinde kalmış PendingIntent'ler için manifestte durur. Gelen intent'i
 * {@link MainActivity}'ye ({@code EXTRA_OPEN_PLAYER} + bölüm kimlikleri, autoplay → {@code EXTRA_OPEN_AUTOPLAY})
 * iletir ve hemen kapanır; arayüzü yoktur.
 */
public class PlayerActivity extends Activity {

    // Eski PendingIntent'lerin taşıdığı anahtarlar (değiştirilmez).
    static final String EXTRA_SHOW_ID = "player_show_id";
    static final String EXTRA_EPISODE_ID = "player_episode_id";
    static final String EXTRA_AUTOPLAY = "player_autoplay";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent in = getIntent();
        Intent out = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true);
        String showId = in != null ? in.getStringExtra(EXTRA_SHOW_ID) : null;
        String episodeId = in != null ? in.getStringExtra(EXTRA_EPISODE_ID) : null;
        if (showId != null && episodeId != null) {
            out.putExtra(MainActivity.EXTRA_OPEN_SHOW_ID, showId)
                    .putExtra(MainActivity.EXTRA_OPEN_EPISODE_ID, episodeId);
            if (in.getBooleanExtra(EXTRA_AUTOPLAY, false)) {
                out.putExtra(MainActivity.EXTRA_OPEN_AUTOPLAY, true);
            }
        }
        startActivity(out);
        finish();
        overridePendingTransition(0, 0);
    }
}
