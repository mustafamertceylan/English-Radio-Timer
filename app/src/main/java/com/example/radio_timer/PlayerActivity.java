package com.example.radio_timer;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;

/**
 * Tur 4 → Faz B2 S13: yedek tam ekran podcast oynatıcısı. Uygulama içinden giriş kalmadı (S17); eski sürümün
 * bildirimlerindeki PendingIntent'ler ve elle açılış için durur. Bütün oynatıcı işlevi
 * {@link PodcastPlayerController}'da (oynatıcı sayfasıyla aynı kod ve {@code view_player_podcast.xml}).
 * Bu sınıf yalnız host: tema/palet, araç çubuğu, sistem payları, durum gözlemcisi ve kredi Snackbar'ı.
 */
public class PlayerActivity extends AppCompatActivity {

    public static final String EXTRA_SHOW_ID = "player_show_id";
    public static final String EXTRA_EPISODE_ID = "player_episode_id";
    /** true: ekran açılınca bölüm (zaten çalmıyorsa) başlatılır. */
    public static final String EXTRA_AUTOPLAY = "player_autoplay";

    @Nullable private String appliedPalette;
    private PodcastPlayerController controller;

    @NonNull
    public static Intent intent(@NonNull Context c, @NonNull String showId, @NonNull String episodeId, boolean autoplay) {
        return new Intent(c, PlayerActivity.class)
                .putExtra(EXTRA_SHOW_ID, showId)
                .putExtra(EXTRA_EPISODE_ID, episodeId)
                .putExtra(EXTRA_AUTOPLAY, autoplay);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Bildirimden doğrudan açılabilen giriş noktası: gece modu + palet super.onCreate'ten önce (§6.3).
        ThemeHelper.applyNightMode(this);
        appliedPalette = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_player);

        String showId = getIntent().getStringExtra(EXTRA_SHOW_ID);
        String episodeId = getIntent().getStringExtra(EXTRA_EPISODE_ID);
        if (showId == null || episodeId == null) {
            finish();
            return;
        }

        // A8: üst çubuk status bar payını, alt kontrol paneli nav bar payını alır.
        final View appBar = findViewById(R.id.playerAppBar);
        final View controlsPanel = findViewById(R.id.podControls);
        final int panelBaseBottom = controlsPanel.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.playerRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            appBar.setPadding(0, bars.top, 0, 0);
            v.setPadding(bars.left, 0, bars.right, 0);
            controlsPanel.setPadding(controlsPanel.getPaddingLeft(), controlsPanel.getPaddingTop(),
                    controlsPanel.getPaddingRight(), panelBaseBottom + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        controller = new PodcastPlayerController(this, findViewById(R.id.podRoot), new PodcastPlayerController.Host() {
            @Override
            public void onEpisodeMissing() {
                Toast.makeText(PlayerActivity.this, R.string.episode_not_found, Toast.LENGTH_SHORT).show();
                finish();
            }

            @Override
            public boolean isPlayerVisible() {
                return true;
            }

            @Override
            public void onSelectionModeChanged(boolean active) {
                // Ayrı geri çağrısı yok: geri önce seçimi kapatır.
            }
        });
        // Kayıtlı durum yoksa intent'teki bölüm (autoplay yalnız yeni açılışta)
        controller.setEpisode(showId, episodeId,
                savedInstanceState == null && getIntent().getBooleanExtra(EXTRA_AUTOPLAY, false));

        MaterialToolbar toolbar = findViewById(R.id.playerToolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        MaterialButton toggle = findViewById(R.id.btnTranscriptToggle);
        controller.setTranscriptToggleButton(toggle);
        findViewById(R.id.btnMore).setOnClickListener(this::showMoreMenu);

        // T11: tek uygulama düzeyi alıcı; kredi Snackbar'ını yalnız host gösterir (A5-97).
        PlaybackStateStore.get(this).state().observe(this, this::onState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ThemeHelper.needsRecreate(this, appliedPalette)) {
            recreate();
            return;
        }
        PlaybackStateStore.get(this).requestRefresh(this);
    }

    private void onState(@NonNull PlaybackSnapshot snapshot) {
        if (!snapshot.hasServiceState()) return;
        controller.bind(snapshot);
        if (PlaybackLabels.takeNewCredit(this, snapshot)) {
            Snackbar bar = Snackbar.make(controller.snackbarAnchor(), getString(R.string.credit_added,
                    TimeFormatter.formatShort(snapshot.getLastCreditMs())), Snackbar.LENGTH_LONG);
            bar.setAnchorView(controller.snackbarAnchor());
            bar.show();
        }
    }

    private void showMoreMenu(@NonNull View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        controller.populateMenu(menu.getMenu());
        final int token = controller.menuToken();
        menu.setOnMenuItemClickListener(item -> controller.onMenuItem(item.getItemId(), token));
        menu.show();
    }
}
