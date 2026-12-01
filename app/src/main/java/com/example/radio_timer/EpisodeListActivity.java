package com.example.radio_timer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tur 4: bir dizinin bölüm listesi. "Yalnız metinli" (varsayılan açık) ve "İndirilenler" filtreleri,
 * indirme düğmeleri, çevrimdışı şeridi ve altta mini oynatıcı.
 */
public class EpisodeListActivity extends AppCompatActivity implements EpisodeAdapter.Listener {

    public static final String EXTRA_SHOW_ID = "episodes_show_id";

    private static final long DOWNLOAD_POLL_MS = 1000L;

    private PreferenceHelper preferenceHelper;
    private String showId;
    @Nullable private PodcastShow show;

    private EpisodeAdapter adapter;
    private RecyclerView recyclerView;
    private Chip chipTranscriptOnly;
    private Chip chipDownloaded;
    private TextView offlineBanner;
    private View stateContainer;
    private CircularProgressIndicator stateProgress;
    private TextView stateText;
    private MaterialButton stateRetry;

    private View miniPlayer;
    private TextView miniTitle;
    private TextView miniSubtitle;
    private ImageButton miniToggle;

    private List<Episode> episodes = new ArrayList<>();
    private Map<String, PodcastDownloads.Info> downloads = new HashMap<>();
    private boolean loading = false;
    private boolean loadFailed = false;
    /** Son yükleme hatasının kodu (PodcastRepository.ERROR_*); boş durum metnini seçer. */
    @Nullable private String loadError;
    private boolean offline = false;
    private boolean resumed = false;

    /** Kullanıcının bu oturumda Wi-Fi beklemeli başlattığı indirmeler (mobil veri diyaloğu bir kez). */
    private final Set<String> meteredWatch = new HashSet<>();

    // Mini oynatıcı için son durum
    @Nullable private String miniMediaType;
    @Nullable private String miniShowId;
    @Nullable private String miniEpisodeId;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable pollDownloads = this::refreshDownloads;

    /** PodcastDownloads.ACTION_CHANGED: indirme bitti / değişti; durumları hemen yenile. */
    private final BroadcastReceiver downloadsReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (PodcastDownloads.ACTION_CHANGED.equals(intent.getAction())) refreshDownloads();
        }
    };

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (RadioService.ACTION_STATE_UPDATE.equals(intent.getAction())) onState(intent);
        }
    };

    @NonNull
    public static Intent intent(@NonNull Context c, @NonNull String showId) {
        return new Intent(c, EpisodeListActivity.class).putExtra(EXTRA_SHOW_ID, showId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_episode_list);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.episodeListRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        preferenceHelper = new PreferenceHelper(this);
        showId = getIntent().getStringExtra(EXTRA_SHOW_ID);
        show = showId != null ? PodcastCatalog.find(showId) : null;
        if (show == null) {
            finish();
            return;
        }

        TextView title = findViewById(R.id.showTitleBar);
        title.setText(show.title);
        ViewCompat.setAccessibilityHeading(title, true);
        TextView info = findViewById(R.id.showInfo);
        info.setText(getString(R.string.two_lines, PodcastShowAdapter.metaLine(this, show), getString(show.descRes)));
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnRefresh).setOnClickListener(v -> load(true));

        chipTranscriptOnly = findViewById(R.id.chipTranscriptOnly);
        chipDownloaded = findViewById(R.id.chipDownloaded);
        // F12: bölümlerinin çoğu metinsiz dizilerde filtre açık başlar. Kullanıcının değişikliği oturum
        // içinde korunur (Chip işaret durumunu döndürmede kendisi geri yükler; bu satırdan sonra).
        chipTranscriptOnly.setChecked(PodcastShow.ID_EASY.equals(show.id) || PodcastShow.ID_WORK.equals(show.id));
        chipTranscriptOnly.setOnCheckedChangeListener((b, checked) -> applyFilter());
        chipDownloaded.setOnCheckedChangeListener((b, checked) -> applyFilter());

        offlineBanner = findViewById(R.id.offlineBanner);
        stateContainer = findViewById(R.id.stateContainer);
        stateProgress = findViewById(R.id.stateProgress);
        stateText = findViewById(R.id.stateText);
        stateRetry = findViewById(R.id.stateRetry);
        stateRetry.setOnClickListener(v -> load(true));

        recyclerView = findViewById(R.id.episodeRecyclerView);
        adapter = new EpisodeAdapter(this);
        recyclerView.setAdapter(adapter);

        miniPlayer = findViewById(R.id.miniPlayer);
        miniTitle = findViewById(R.id.miniPlayerTitle);
        miniSubtitle = findViewById(R.id.miniPlayerSubtitle);
        miniToggle = findViewById(R.id.miniPlayerToggle);
        miniToggle.setOnClickListener(v -> PlayerActivity.toggle(this));
        findViewById(R.id.miniPlayerBody).setOnClickListener(v -> openFromMiniPlayer());

        load(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        ContextCompat.registerReceiver(this, stateReceiver,
                new IntentFilter(RadioService.ACTION_STATE_UPDATE),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        ContextCompat.registerReceiver(this, downloadsReceiver,
                new IntentFilter(PodcastDownloads.ACTION_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED);
        PlayerActivity.startServiceSafe(this,
                new Intent(this, RadioService.class).setAction(RadioService.ACTION_REQUEST_STATE));
        loadStates();
        refreshDownloads();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        unregisterReceiver(stateReceiver);
        unregisterReceiver(downloadsReceiver);
        handler.removeCallbacks(pollDownloads);
    }

    // ===== Veri =====

    private void load(boolean force) {
        loading = true;
        renderState();
        PodcastRepository.get(this).loadEpisodes(showId, force, (data, fromCache, error) -> {
            if (isFinishing()) return;
            loading = false;
            if (data != null) {
                List<Episode> sorted = new ArrayList<>(data);
                Collections.sort(sorted, (a, b) -> Long.compare(b.pubDateMillis, a.pubDateMillis));
                episodes = sorted;
                loadFailed = false;
                loadError = error;
                // Yalnız ağ hatası "çevrimdışı" sayılır; ayrıştırma hatasında şerit gösterilmez.
                offline = PodcastRepository.ERROR_NETWORK.equals(error);
                refreshDownloads();
            } else if (error != null) {
                loadFailed = true;
                loadError = error;
                offline = PodcastRepository.ERROR_NETWORK.equals(error);
            }
            offlineBanner.setVisibility(offline && !episodes.isEmpty() ? View.VISIBLE : View.GONE);
            adapter.setOffline(offline);
            applyFilter();
        });
    }

    private void loadStates() {
        PodcastRepository.get(this).loadStates((data, fromCache, error) -> {
            if (isFinishing() || data == null) return;
            adapter.setStates(data);
        });
    }

    /** İndirme durumlarını arka planda sorgular; etkin indirme varsa saniyede bir yeniler. */
    private void refreshDownloads() {
        handler.removeCallbacks(pollDownloads);
        if (episodes.isEmpty()) return;
        final List<Episode> snapshot = new ArrayList<>(episodes);
        final Context app = getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            // F15: tek toplu sorgu; yalnız bu dizinin bölümleri tutulur (başka dizinin indirmesi yoklamayı sürdürmesin).
            final Map<String, PodcastDownloads.Info> all = PodcastDownloads.queryAll(app);
            final Map<String, PodcastDownloads.Info> result = new HashMap<>();
            for (Episode e : snapshot) {
                PodcastDownloads.Info info = all.get(e.id);
                if (info != null) result.put(e.id, info);
            }
            runOnUiThread(() -> onDownloads(result));
        });
    }

    private void onDownloads(@NonNull Map<String, PodcastDownloads.Info> result) {
        if (isFinishing()) return;
        downloads = result;
        adapter.setDownloads(result);
        if (chipDownloaded.isChecked()) applyFilter();

        boolean active = false;
        for (Map.Entry<String, PodcastDownloads.Info> en : result.entrySet()) {
            PodcastDownloads.Status s = EpisodeAdapter.statusOf(en.getValue());
            if (s == PodcastDownloads.Status.QUEUED || s == PodcastDownloads.Status.RUNNING
                    || s == PodcastDownloads.Status.WAITING_WIFI || s == PodcastDownloads.Status.WAITING_NETWORK) {
                active = true;
            }
            // Wi-Fi beklenen yeni indirme: mobil veri diyaloğu bir kez gösterilir (§1 #7).
            if (s == PodcastDownloads.Status.WAITING_WIFI && meteredWatch.remove(en.getKey())) {
                Episode e = findEpisode(en.getKey());
                if (e != null) showMeteredDialog(e);
            }
        }
        if (active && resumed) handler.postDelayed(pollDownloads, DOWNLOAD_POLL_MS);
    }

    @Nullable
    private Episode findEpisode(@NonNull String id) {
        for (Episode e : episodes) if (id.equals(e.id)) return e;
        return null;
    }

    private void applyFilter() {
        List<Episode> filtered = new ArrayList<>();
        for (Episode e : episodes) {
            if (chipTranscriptOnly.isChecked() && !e.hasTranscript()) continue;
            if (chipDownloaded.isChecked()
                    && EpisodeAdapter.statusOf(downloads.get(e.id)) != PodcastDownloads.Status.DONE) continue;
            filtered.add(e);
        }
        adapter.setItems(filtered);
        renderState();
        if (filtered.isEmpty() && !episodes.isEmpty() && !loading) {
            showStateMessage(getString(R.string.episodes_empty_filtered), false);
        }
    }

    private void renderState() {
        if (!episodes.isEmpty()) {
            stateContainer.setVisibility(View.GONE);
            return;
        }
        if (loading) {
            stateContainer.setVisibility(View.VISIBLE);
            stateProgress.setVisibility(View.VISIBLE);
            stateText.setText(R.string.episodes_loading);
            stateRetry.setVisibility(View.GONE);
        } else if (loadFailed) {
            String msg = PodcastRepository.ERROR_NETWORK.equals(loadError)
                    ? getString(R.string.feed_error) + "\n" + getString(R.string.offline_empty)
                    : getString(R.string.feed_parse_error);
            showStateMessage(msg, true);
        } else {
            showStateMessage(getString(R.string.episodes_empty), false);
        }
    }

    private void showStateMessage(@NonNull String message, boolean retry) {
        stateContainer.setVisibility(View.VISIBLE);
        stateProgress.setVisibility(View.GONE);
        stateText.setText(message);
        stateRetry.setVisibility(retry ? View.VISIBLE : View.GONE);
    }

    // ===== Satır olayları =====

    @Override
    public void onOpen(@NonNull Episode episode) {
        // R1: oynatıcı açılır ve bölüm başlar; bölüm zaten etkinse PlayerActivity yalnız açar.
        startActivity(PlayerActivity.intent(this, showId, episode.id, true));
    }

    @Override
    public void onDownloadClick(@NonNull Episode episode, @NonNull PodcastDownloads.Status status) {
        switch (status) {
            case NONE:
            case FAILED:
                startDownload(episode);
                break;
            case QUEUED:
            case WAITING_WIFI:
                showMeteredDialog(episode);
                break;
            case WAITING_NETWORK:
            case RUNNING:
                cancelOrDelete(episode);
                break;
            case DONE:
                new MaterialAlertDialogBuilder(this)
                        .setMessage(R.string.dl_delete_confirm)
                        .setPositiveButton(R.string.dl_delete_action, (d, w) -> cancelOrDelete(episode))
                        .setNegativeButton(R.string.dialog_cancel, null)
                        .show();
                break;
        }
    }

    private void startDownload(@NonNull Episode episode) {
        final boolean wifiOnly = preferenceHelper.isDownloadWifiOnly();
        if (wifiOnly) meteredWatch.add(episode.id);
        final Context app = getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            PodcastDownloads.start(app, episode, !wifiOnly);
            runOnUiThread(this::refreshDownloads);
        });
    }

    private void cancelOrDelete(@NonNull Episode episode) {
        meteredWatch.remove(episode.id);
        final Context app = getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            PodcastDownloads.cancelOrDelete(app, episode.id);
            runOnUiThread(this::refreshDownloads);
        });
    }

    /** "Wi-Fi bekleniyor. Mobil veriyle şimdi indirilsin mi? (~5 MB)" [Wi-Fi'yi bekle] [Şimdi indir]. */
    private void showMeteredDialog(@NonNull Episode episode) {
        if (isFinishing()) return;
        long dur = episode.durationMs > 0 ? episode.durationMs : 6 * 60_000L;
        int mb = (int) Math.max(1, Math.round(dur / 60_000.0)); // ~128 kbit/s ≈ 1 MB/dk
        new MaterialAlertDialogBuilder(this)
                .setMessage(getString(R.string.dl_metered_dialog, mb))
                .setNegativeButton(R.string.dl_metered_wait, null)
                .setNeutralButton(R.string.dl_cancel, (d, w) -> cancelOrDelete(episode))
                .setPositiveButton(R.string.dl_metered_now, (d, w) -> {
                    final Context app = getApplicationContext();
                    AppExecutors.diskIO().execute(() -> {
                        PodcastDownloads.cancelOrDelete(app, episode.id);
                        PodcastDownloads.start(app, episode, true);
                        runOnUiThread(this::refreshDownloads);
                    });
                })
                .show();
    }

    // ===== Mini oynatıcı =====

    private void onState(@NonNull Intent intent) {
        String state = intent.getStringExtra(RadioService.EXTRA_PLAYER_STATE);
        boolean playing = intent.getBooleanExtra(RadioService.EXTRA_IS_PLAYING, false);
        miniMediaType = intent.getStringExtra(RadioService.EXTRA_MEDIA_TYPE);
        boolean episodeMode = PlayerActivity.MEDIA_TYPE_EPISODE.equals(miniMediaType);
        miniShowId = intent.getStringExtra(RadioService.EXTRA_SHOW_ID);
        miniEpisodeId = intent.getStringExtra(RadioService.EXTRA_EPISODE_ID);

        adapter.setCurrentEpisode(episodeMode ? miniEpisodeId : null);

        if (state == null || RadioService.STATE_IDLE.equals(state)) {
            miniPlayer.setVisibility(View.GONE);
        } else {
            miniPlayer.setVisibility(View.VISIBLE);
            String stateText = getString(PlayerActivity.stateLabel(state));
            if (episodeMode) {
                miniTitle.setText(intent.getStringExtra(RadioService.EXTRA_EPISODE_TITLE));
                float speed = intent.getFloatExtra(RadioService.EXTRA_SPEED, 1f);
                miniSubtitle.setText(getString(R.string.card_episode_status, stateText, TimeFormatter.formatSpeed(speed)));
            } else {
                miniTitle.setText(intent.getStringExtra(RadioService.EXTRA_STATION_NAME));
                if (RadioService.STATE_ERROR.equals(state)) {
                    String code = intent.getStringExtra(RadioService.EXTRA_ERROR_CODE);
                    int msg = RadioService.ERROR_NETWORK.equals(code) ? R.string.error_network
                            : RadioService.ERROR_SOURCE.equals(code) ? R.string.error_source : R.string.error_unknown;
                    miniSubtitle.setText(msg);
                } else {
                    miniSubtitle.setText(stateText);
                }
            }
            miniToggle.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
            miniToggle.setContentDescription(getString(playing ? R.string.cd_pause : R.string.cd_play));
        }

        if (PlayerActivity.takeNewCredit(this, intent)) {
            long ms = intent.getLongExtra(RadioService.EXTRA_LAST_CREDIT_MS, 0L);
            Snackbar.make(recyclerView, getString(R.string.credit_added, TimeFormatter.formatShort(ms)),
                    Snackbar.LENGTH_LONG).show();
            loadStates();
        }
    }

    private void openFromMiniPlayer() {
        if (PlayerActivity.MEDIA_TYPE_EPISODE.equals(miniMediaType) && miniShowId != null && miniEpisodeId != null) {
            startActivity(PlayerActivity.intent(this, miniShowId, miniEpisodeId, false));
        } else {
            startActivity(new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
    }
}
