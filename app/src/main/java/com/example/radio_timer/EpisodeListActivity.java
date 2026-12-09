package com.example.radio_timer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.MenuCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tur 4: bir dizinin bölüm listesi. v1.7.0: dinlenme özeti (halka), sağ alttaki seçenek menüsü (sıralama,
 * "Yalnız dinlenmemişler", "Yalnız metinli", "İndirilenler", kesilen feed'lerde "Geçmiş bölümleri getir"),
 * indirme düğmeleri, çevrimdışı şeridi ve altta mini oynatıcı.
 */
public class EpisodeListActivity extends AppCompatActivity implements EpisodeAdapter.Listener {

    public static final String EXTRA_SHOW_ID = "episodes_show_id";

    private static final long DOWNLOAD_POLL_MS = 1000L;
    private static final String STATE_FILTER_TRANSCRIPT = "filter_transcript";
    private static final String STATE_FILTER_DOWNLOADED = "filter_downloaded";
    private static final String STATE_FILTER_UNPLAYED = "filter_unplayed";

    private PreferenceHelper preferenceHelper;
    private String showId;
    @Nullable private PodcastShow show;

    private EpisodeAdapter adapter;
    private RecyclerView recyclerView;
    private FloatingActionButton optionsFab;
    private TextView viewNote;
    private View progressRow;
    private CircularProgressIndicator progressRing;
    private TextView progressPercent;
    private TextView progressTitle;
    private TextView progressSubtitle;
    private LinearProgressIndicator archiveProgress;
    private int fabBaseMargin;

    /** Filtreler oturum içinde (döndürmede) korunur; sıralama dizi başına kalıcıdır. */
    private boolean filterTranscript;
    private boolean filterDownloaded;
    private boolean filterUnplayed;
    private boolean sortOldest;
    private boolean archiveLoading = false;
    private Map<String, EpisodeState> states = Collections.emptyMap();
    private boolean statesLoaded = false;
    @Nullable private String currentEpisodeId;
    /** Ekran açıkken tamamlanan bölüm için durumlar bir kez yenilenir (✓ ve yüzde). */
    @Nullable private String completedRefreshedId;
    private TextView offlineBanner;
    private View stateContainer;
    private CircularProgressIndicator stateProgress;
    private TextView stateText;
    private MaterialButton stateRetry;

    /** Faz B1/B2: oynatıcı sayfası; boşta gizli, B2'den beri genişler (radyo + podcast; V5-80). */
    private PlayerSheetController sheet;
    /** Adım 1: ThemeHelper.apply'ın uyguladığı palet; onResume'da değiştiyse recreate. */
    @Nullable private String appliedPalette;
    private boolean receiversRegistered = false;
    private int navBarInset = 0;
    private int listBasePaddingBottom;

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

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable pollDownloads = this::refreshDownloads;

    /** PodcastDownloads.ACTION_CHANGED: indirme bitti / değişti; durumları hemen yenile. */
    private final BroadcastReceiver downloadsReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (PodcastDownloads.ACTION_CHANGED.equals(intent.getAction())) refreshDownloads();
        }
    };

    @NonNull
    public static Intent intent(@NonNull Context c, @NonNull String showId) {
        return new Intent(c, EpisodeListActivity.class).putExtra(EXTRA_SHOW_ID, showId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedPalette = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_episode_list);

        preferenceHelper = new PreferenceHelper(this);
        showId = getIntent().getStringExtra(EXTRA_SHOW_ID);
        show = showId != null ? PodcastCatalog.find(showId) : null;
        if (show == null) {
            finish();
            return;
        }

        // A9: üst çubuk — geri + dizi adı + Yenile
        MaterialToolbar toolbar = findViewById(R.id.episodeToolbar);
        toolbar.setTitle(show.title);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_refresh) {
                load(true);
                return true;
            }
            return false;
        });
        TextView info = findViewById(R.id.showInfo);
        info.setText(getString(R.string.two_lines, PodcastShowAdapter.metaLine(this, show), getString(show.descRes)));
        info.setContentDescription(getString(R.string.two_lines,
                PlaybackLabels.spoken(this, PodcastShowAdapter.metaLine(this, show)), getString(show.descRes)));

        // F12: bölümlerinin çoğu metinsiz dizilerde "Yalnız metinli" açık başlar; değişiklik oturum içinde korunur.
        filterTranscript = PodcastShow.ID_EASY.equals(show.id) || PodcastShow.ID_WORK.equals(show.id);
        if (savedInstanceState != null) {
            filterTranscript = savedInstanceState.getBoolean(STATE_FILTER_TRANSCRIPT, filterTranscript);
            filterDownloaded = savedInstanceState.getBoolean(STATE_FILTER_DOWNLOADED, false);
            filterUnplayed = savedInstanceState.getBoolean(STATE_FILTER_UNPLAYED, false);
        }
        sortOldest = preferenceHelper.isEpisodeSortOldest(show.id);

        optionsFab = findViewById(R.id.listOptionsFab);
        optionsFab.setImageTintList(null); // simge renkleri (etkin nokta dahil) çizimden gelir
        optionsFab.setOnClickListener(v -> showOptionsMenu());
        fabBaseMargin = ((ViewGroup.MarginLayoutParams) optionsFab.getLayoutParams()).bottomMargin;
        viewNote = findViewById(R.id.viewNote);
        progressRow = findViewById(R.id.progressRow);
        progressRing = findViewById(R.id.progressRing);
        progressPercent = findViewById(R.id.progressPercent);
        progressTitle = findViewById(R.id.progressTitle);
        progressSubtitle = findViewById(R.id.progressSubtitle);
        archiveProgress = findViewById(R.id.archiveProgress);

        offlineBanner = findViewById(R.id.offlineBanner);
        stateContainer = findViewById(R.id.stateContainer);
        stateProgress = findViewById(R.id.stateProgress);
        stateText = findViewById(R.id.stateText);
        stateRetry = findViewById(R.id.stateRetry);
        stateRetry.setOnClickListener(v -> load(true));

        recyclerView = findViewById(R.id.episodeRecyclerView);
        adapter = new EpisodeAdapter(this);
        // Liste önbellekten async gelir: kaydırma konumu ilk dolu listede geri yüklensin (döndürme).
        adapter.setStateRestorationPolicy(RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY);
        recyclerView.setAdapter(adapter);

        listBasePaddingBottom = recyclerView.getPaddingBottom();

        // A10: ana ekranla aynı mini oynatıcı; oturum yokken gizli. Faz B2 S17: sayfa burada da açılır.
        sheet = new PlayerSheetController(this, true, true);
        sheet.setHost(new PlayerSheetController.Host() {
            @Override
            public void onPlayLastStation() {
                // Bölüm listesinde boştaki mini gösterilmez.
            }

            @Override
            public void onOpenShow(@NonNull String id) {
                sheet.collapse();
                if (!id.equals(showId)) startActivity(intent(EpisodeListActivity.this, id));
            }
        });
        sheet.setLayoutListener(this::updateListBottomPadding);
        applyInsets();

        load(false);
        // Döndürmeden önce başlatılmış "Geçmiş bölümleri getir" sürüyorsa sonucuna katıl.
        if (PodcastRepository.get(this).isArchiveLoading(showId)) startArchive();
        // T11: tek uygulama düzeyi alıcı (PlaybackStateStore); STARTED değilken teslim yok.
        PlaybackStateStore.get(this).state().observe(this, this::onState);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_FILTER_TRANSCRIPT, filterTranscript);
        outState.putBoolean(STATE_FILTER_DOWNLOADED, filterDownloaded);
        outState.putBoolean(STATE_FILTER_UNPLAYED, filterUnplayed);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ThemeHelper.needsRecreate(this, appliedPalette)) {
            recreate();
            return;
        }
        resumed = true;
        receiversRegistered = true;
        ContextCompat.registerReceiver(this, downloadsReceiver,
                new IntentFilter(PodcastDownloads.ACTION_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED);
        PlaybackStateStore.get(this).requestRefresh(this);
        loadStates();
        refreshDownloads();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        if (receiversRegistered) {
            receiversRegistered = false;
            unregisterReceiver(downloadsReceiver);
        }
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
                episodes = new ArrayList<>(data); // sıralama applyFilter'da (menü seçimine göre)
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
            states = data;
            adapter.setStates(data);
            // D6: "Yalnız dinlenmemişler" açıkken yeni tamamlanan bölüm listeden hemen düşmez; yalnız ilk
            // durum yüklemesinde (filtre döndürmeden geri geldiyse) liste süzülür.
            if (!statesLoaded) {
                statesLoaded = true;
                if (filterUnplayed) applyFilter();
            }
            updateProgress();
        });
    }

    // ===== v1.7.0: seçenek menüsü, dinlenme özeti, geçmiş bölümler =====

    private void showOptionsMenu() {
        PopupMenu pm = new PopupMenu(this, optionsFab, Gravity.END);
        pm.inflate(R.menu.episode_list_options);
        Menu m = pm.getMenu();
        MenuCompat.setGroupDividerEnabled(m, true);
        m.findItem(sortOldest ? R.id.opt_sort_oldest : R.id.opt_sort_newest).setChecked(true);
        m.findItem(R.id.opt_unplayed).setChecked(filterUnplayed);
        m.findItem(R.id.opt_transcript).setChecked(filterTranscript);
        m.findItem(R.id.opt_downloaded).setChecked(filterDownloaded);
        MenuItem archive = m.findItem(R.id.opt_archive);
        archive.setVisible(!archiveLoading && PodcastRepository.get(this).hasOlderEpisodes(showId));
        archive.setTitle(getString(R.string.menu_fetch_archive, HttpFetcher.archiveSizeMbFor(showId)));
        pm.setOnMenuItemClickListener(this::onOptionSelected);
        pm.show();
    }

    private boolean onOptionSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.opt_sort_newest || id == R.id.opt_sort_oldest) {
            boolean oldest = id == R.id.opt_sort_oldest;
            if (oldest != sortOldest) {
                sortOldest = oldest;
                preferenceHelper.setEpisodeSortOldest(showId, oldest);
                applyFilter();
                recyclerView.scrollToPosition(0);
            }
            return true;
        }
        if (id == R.id.opt_unplayed) {
            filterUnplayed = !filterUnplayed;
        } else if (id == R.id.opt_transcript) {
            filterTranscript = !filterTranscript;
        } else if (id == R.id.opt_downloaded) {
            filterDownloaded = !filterDownloaded;
        } else if (id == R.id.opt_archive) {
            confirmArchive();
            return true;
        } else {
            return false;
        }
        applyFilter();
        recyclerView.scrollToPosition(0);
        return true;
    }

    /** Ölçülü ağda (mobil veri) boyutu söyleyip onay ister. */
    private void confirmArchive() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm != null && cm.isActiveNetworkMetered()) {
            new MaterialAlertDialogBuilder(this)
                    .setMessage(getString(R.string.archive_metered, HttpFetcher.archiveSizeMbFor(showId)))
                    .setPositiveButton(R.string.archive_metered_ok, (d, w) -> startArchive())
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .show();
        } else {
            startArchive();
        }
    }

    private void startArchive() {
        archiveLoading = true;
        // Döndürmeden sonra katılınca liste henüz boş olabilir: o zaman sayı yerine "Tüm bölümler yüklendi".
        final int before = episodes.size();
        updateProgress();
        PodcastRepository.get(this).loadArchive(showId, (data, fromCache, error) -> {
            if (isFinishing() || isDestroyed()) return;
            archiveLoading = false;
            String msg;
            if (data != null) {
                episodes = new ArrayList<>(data);
                refreshDownloads();
                applyFilter();
                int added = data.size() - before;
                msg = before <= 0 ? getString(R.string.episodes_all_loaded)
                        : added > 0 ? getString(R.string.archive_added, added)
                        : getString(R.string.archive_none_new);
            } else {
                msg = getString(R.string.archive_error);
            }
            updateProgress();
            Snackbar bar = Snackbar.make(recyclerView, msg, Snackbar.LENGTH_LONG);
            bar.setAnchorView(optionsFab.getVisibility() == View.VISIBLE ? optionsFab : sheet.snackbarAnchor());
            bar.show();
        });
    }

    /** Halka + "41 / 227 bölüm dinlendi" + geçmiş bölüm bilgisi. Pay/payda filtrelerden bağımsız. */
    private void updateProgress() {
        if (episodes.isEmpty()) {
            progressRow.setVisibility(View.GONE);
            return;
        }
        progressRow.setVisibility(View.VISIBLE);
        ShowProgress p = ShowProgress.compute(episodes, states);
        int pct = p.percent();
        boolean complete = p.isComplete();
        progressRing.setProgressCompat(pct, false);
        int color = ContextCompat.getColor(this, complete ? R.color.goal_reached : R.color.accent);
        progressRing.setIndicatorColor(color);
        progressPercent.setTextColor(color);
        progressPercent.setText(complete ? getString(R.string.progress_complete_mark) : getString(R.string.percent_value, pct));
        progressTitle.setText(getString(R.string.episodes_progress, p.done, p.total));

        PodcastRepository repo = PodcastRepository.get(this);
        String sub = null;
        if (archiveLoading) {
            sub = getString(R.string.episodes_archive_loading);
        } else if (repo.hasOlderEpisodes(showId)) {
            sub = getString(R.string.episodes_partial_hint, p.total);
        } else if (repo.hasArchive(showId)) {
            sub = getString(R.string.episodes_all_loaded);
        }
        ViewUpdates.setText(progressSubtitle, sub == null ? "" : sub);
        progressSubtitle.setVisibility(sub == null ? View.GONE : View.VISIBLE);
        archiveProgress.setVisibility(archiveLoading ? View.VISIBLE : View.GONE);
        String cd = getString(R.string.cd_episodes_progress, p.done, p.total, pct);
        progressRow.setContentDescription(PlaybackLabels.spoken(this,
                sub == null ? cd : PlaybackLabels.joinSentence(cd, sub)));
    }

    /** Etkin sıralama/filtreler: liste üstünde not + düğmede nokta. */
    private void updateViewState() {
        List<String> parts = new ArrayList<>();
        if (sortOldest) parts.add(getString(R.string.view_part_oldest));
        if (filterUnplayed) parts.add(getString(R.string.view_part_unplayed));
        if (filterTranscript) parts.add(getString(R.string.view_part_transcript));
        if (filterDownloaded) parts.add(getString(R.string.view_part_downloaded));
        boolean active = !parts.isEmpty();
        String joined = android.text.TextUtils.join(" · ", parts);
        viewNote.setVisibility(active ? View.VISIBLE : View.GONE);
        if (active) {
            viewNote.setText(getString(R.string.view_note, joined));
            viewNote.setContentDescription(PlaybackLabels.spoken(this, getString(R.string.view_note, joined)));
        }
        optionsFab.setImageResource(active ? R.drawable.ic_tune_active : R.drawable.ic_tune);
        optionsFab.setContentDescription(active
                ? PlaybackLabels.spoken(this, getString(R.string.cd_list_options_active, joined))
                : getString(R.string.cd_list_options));
        boolean showFab = !episodes.isEmpty();
        if ((optionsFab.getVisibility() == View.VISIBLE) != showFab) {
            optionsFab.setVisibility(showFab ? View.VISIBLE : View.GONE);
            updateListBottomPadding();
        }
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
        if (filterDownloaded) applyFilter();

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
            if (filterTranscript && !e.hasTranscript()) continue;
            if (filterDownloaded
                    && EpisodeAdapter.statusOf(downloads.get(e.id)) != PodcastDownloads.Status.DONE) continue;
            // Çalan bölüm "dinlenmemişler" süzgecinde gizlenmez.
            if (filterUnplayed && !ShowProgress.isUnplayed(states.get(e.id)) && !e.id.equals(currentEpisodeId)) {
                continue;
            }
            filtered.add(e);
        }
        Collections.sort(filtered, ShowProgress.order(sortOldest));
        adapter.setItems(filtered);
        renderState();
        if (filtered.isEmpty() && !episodes.isEmpty() && !loading) {
            showStateMessage(getString(filterUnplayed && !filterTranscript && !filterDownloaded
                    ? R.string.episodes_empty_unplayed : R.string.episodes_empty_filtered), false);
        }
        updateViewState();
        updateProgress();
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
        // S17: sayfada çalar + açılır; bölüm zaten etkinse yalnız açar (duraklatılmışsa devam ettirir).
        sheet.playEpisode(showId, episode.id);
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

    private void onState(@NonNull PlaybackSnapshot snapshot) {
        // T11: EMPTY = servisten henüz yayın yok (eski alıcı bu durumda hiçbir şey almazdı).
        if (!snapshot.hasServiceState()) return;
        currentEpisodeId = snapshot.isEpisode() ? snapshot.getEpisodeId() : null;
        adapter.setCurrentEpisode(currentEpisodeId);
        // D4: kredisiz tamamlanmada da ✓ ve yüzde güncellensin (yalnız bir kez).
        if (snapshot.isEpisode() && RadioService.STATE_COMPLETED.equals(snapshot.getPlayerState())
                && currentEpisodeId != null && !currentEpisodeId.equals(completedRefreshedId)) {
            completedRefreshedId = currentEpisodeId;
            loadStates();
        }
        sheet.bind(snapshot);
        // A5-114: radyo görünümünün hedef bloğu burada snapshot'tan (seri satırı gizli)
        String dayKey = snapshot.getDateKey() != null ? snapshot.getDateKey() : DateKeys.today();
        long goal = snapshot.getDailyGoal() > 0 ? snapshot.getDailyGoal() : preferenceHelper.getGoalFor(dayKey);
        sheet.showProgress(snapshot.getMillisPlayed(), goal, snapshot.isGoalReached(),
                preferenceHelper.isWeekendGoalEnabled() && DateKeys.isWeekend(dayKey));

        if (PlaybackLabels.takeNewCredit(this, snapshot)) {
            long ms = snapshot.getLastCreditMs();
            Snackbar bar = Snackbar.make(recyclerView, getString(R.string.credit_added, TimeFormatter.formatShort(ms)),
                    Snackbar.LENGTH_LONG);
            bar.setAnchorView(sheet.snackbarAnchor());
            bar.show();
            loadStates();
        }
    }

    // ===== Adım 1 A8: edge-to-edge =====

    /** Üst çubuk status bar payını, mini oynatıcı (görünürse) ya da liste nav bar payını alır. */
    private void applyInsets() {
        View appBar = findViewById(R.id.episodeAppBar);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.episodeListRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            appBar.setPadding(0, bars.top, 0, 0);
            v.setPadding(bars.left, 0, bars.right, 0);
            sheet.setSystemInsets(0, bars.top, 0, bars.bottom);
            navBarInset = bars.bottom;
            updateListBottomPadding();
            return WindowInsetsCompat.CONSUMED;
        });
    }

    /** Oynatıcı sayfası listenin üstüne biner: görünürken peek, gizliyken nav bar payı kadar alt boşluk. */
    private void updateListBottomPadding() {
        // Faz B1: sayfa listenin üstüne biner; görünürken dolgu = peek (mini + nav bar)
        int overlay = sheet.isShown() ? Math.max(sheet.collapsedHeight(), navBarInset) : navBarInset;
        // v1.7.0: seçenek düğmesi oynatıcının üstünde durur; son satır düğmenin altında kalmasın.
        boolean fab = optionsFab != null && optionsFab.getVisibility() == View.VISIBLE;
        if (optionsFab != null) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) optionsFab.getLayoutParams();
            if (lp.bottomMargin != fabBaseMargin + overlay) {
                lp.bottomMargin = fabBaseMargin + overlay;
                optionsFab.setLayoutParams(lp);
            }
        }
        int fabSpace = fab ? optionsFab.getHeight() > 0 ? optionsFab.getHeight() + fabBaseMargin
                : Math.round(getResources().getDisplayMetrics().density * 72) : 0;
        int target = listBasePaddingBottom + overlay + fabSpace;
        if (recyclerView.getPaddingBottom() == target) return;
        recyclerView.setPadding(recyclerView.getPaddingLeft(), recyclerView.getPaddingTop(),
                recyclerView.getPaddingRight(), target);
    }
}
