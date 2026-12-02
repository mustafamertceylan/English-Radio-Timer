package com.example.radio_timer;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final int PERMISSION_REQUEST_CODE = 100;
    private static final Locale LOCALE_TR = new Locale("tr", "TR");
    /** Uyku zamanlayıcı seçenekleri (dakika). */
    private static final int[] SLEEP_OPTIONS = {15, 30, 45, 60};

    private StationAdapter stationAdapter;
    private TextView stationNameTop;
    private TextView playerStatusText;
    private TextView percentageText;
    private TextView totalDailyTime;
    private TextView goalLabelText;
    private TextView goalRemainingText;
    private TextView currentDateText;
    private TextView streakText;
    private ImageView playIcon;
    private ImageView sleepIcon;
    private TextView sleepRemainingText;
    private TextView notifWarningText;
    private ProgressBar goalProgressBar;
    private PreferenceHelper preferenceHelper;

    // ===== Tur 4: sekmeler + bölüm modu =====
    private static final int TAB_RADIO = 0;
    private static final int TAB_PODCAST = 1;
    private RecyclerView stationRecyclerView;
    private PodcastShowAdapter podcastShowAdapter;
    private MaterialButton openPlayerButton;
    private boolean podcastLatestLoaded = false;

    // ===== Tur 4c: bölgeler, "şu an çalan", podcast kısayolları =====
    private static final long NEW_EPISODE_WINDOW_MS = 7L * 24 * 60 * 60 * 1000;
    /** F9: "Devam et" için en az dinlenmiş ve en az kalan süre. */
    private static final long RESUME_MIN_POSITION_MS = 30_000L;
    private static final long RESUME_MIN_REMAINING_MS = 60_000L;
    /** F5: NPR kısayolunda bölümün en az bu kadar eski olması (metin yayımlanmış olsun). */
    private static final long NPR_TRANSCRIPT_DELAY_MS = 24L * 60 * 60 * 1000;
    private View regionScroll;
    private ChipGroup regionChipGroup;
    private TextView nowPlayingText;
    /** "" = Tümü. */
    private String selectedRegion = "";
    /** Listede "Son çalınan" olarak gösterilen istasyon URL'si (değişince liste yenilenir). */
    @Nullable private String shownRecentUrl;
    /** Dizi id → bölümler (yeniden eskiye). */
    private final Map<String, List<Episode>> episodesByShow = new HashMap<>();
    @Nullable private Map<String, EpisodeState> podcastStates;
    @Nullable private String shownUserLevel;
    @Nullable private String shownNowPlaying;
    /** Son canlı yayındaki istasyon; liste yalnız bu değişince yenilenir (saniyelik yayında değil). */
    @Nullable private String lastLiveStationUrl;
    /** Son yayında bölüm modu mu; bölüm kimlikleri "Oynatıcı ve metin" düğmesi için. */
    private boolean episodeMode = false;
    private boolean lastIsPlaying = false;
    private long lastEpisodePositionMs = 0L;
    @Nullable private String currentShowId;
    @Nullable private String currentEpisodeId;

    /** Bu onResume döngüsünde servisten durum broadcast'i alındı mı (DB sonucunun üzerine yazmasını engeller). */
    private boolean hasServiceState = false;
    @Nullable private String shownDateKey;
    @Nullable private Boolean lastGoalReached;
    /** Son yüklenen seri değeri; -1 = henüz yüklenmedi. */
    private int lastStreak = -1;
    /** Bugün hedefe ulaşıldı mı (broadcast'ten, yoksa DB'den). K7 seri metni için. */
    private boolean todayReached = false;
    /** Son bilinen oynatma durumu (uyku zamanlayıcı yalnız idle değilken etkin). */
    private String currentPlayerState = RadioService.STATE_IDLE;
    /** Son bilinen uyku zamanlayıcı kalanı (ms); 0 = yok. */
    private long sleepRemainingMs = 0L;
    /** V2c: son broadcast'teki istasyon (auto-play'de çift başlatmayı önler). */
    @Nullable private String lastBroadcastStationUrl;

    /** Y8: Activity açıkken gece yarısında tarih kartını, ilerlemeyi ve seriyi yeniler. */
    private final Handler midnightHandler = new Handler(Looper.getMainLooper());
    private final Runnable midnightRunnable = new Runnable() {
        @Override
        public void run() {
            hasServiceState = false;
            lastGoalReached = null;
            todayReached = false;
            String today = DateKeys.today();
            showDate(today);
            loadTodayFromDb(preferenceHelper.getGoalFor(today));
            loadStreak();
            scheduleMidnightRefresh();
        }
    };

    /**
     * D5: saat / saat dilimi değişince gösterilen gün sıfırlanır; aksi halde geri alınan saatte
     * servisin (daha eski) date_key'li yayınları T5 filtresine takılıp ekranı dondurur.
     */
    private final BroadcastReceiver timeChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (!Intent.ACTION_TIME_CHANGED.equals(action)
                    && !Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
                return;
            }
            shownDateKey = null;
            midnightRunnable.run();
            requestServiceState();
        }
    };

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!RadioService.ACTION_STATE_UPDATE.equals(intent.getAction())) return;
            String dateKey = intent.getStringExtra(RadioService.EXTRA_DATE_KEY);
            // T5: gösterilen günden eski bir güne ait (geç gelmiş) broadcast yok sayılır.
            if (dateKey != null && shownDateKey != null && dateKey.compareTo(shownDateKey) < 0) return;
            hasServiceState = true;

            long millisPlayed = intent.getLongExtra(RadioService.EXTRA_MILLIS_PLAYED, 0L);
            final String dayKey = dateKey != null ? dateKey : DateKeys.today();
            long dailyGoal = intent.getLongExtra(RadioService.EXTRA_DAILY_GOAL, 0L);
            if (dailyGoal <= 0) dailyGoal = preferenceHelper.getGoalFor(dayKey);
            boolean goalReached = intent.getBooleanExtra(RadioService.EXTRA_GOAL_REACHED, false);
            boolean isPlaying = intent.getBooleanExtra(RadioService.EXTRA_IS_PLAYING, false);
            String playerState = intent.getStringExtra(RadioService.EXTRA_PLAYER_STATE);
            String errorCode = intent.getStringExtra(RadioService.EXTRA_ERROR_CODE);
            String stationUrl = intent.getStringExtra(RadioService.EXTRA_STATION_URL);
            String stationName = intent.getStringExtra(RadioService.EXTRA_STATION_NAME);
            long sleepRemaining = intent.getLongExtra(RadioService.EXTRA_SLEEP_REMAINING_MS, 0L);

            episodeMode = PlayerActivity.MEDIA_TYPE_EPISODE.equals(intent.getStringExtra(RadioService.EXTRA_MEDIA_TYPE));
            lastIsPlaying = isPlaying;
            showProgress(millisPlayed, dailyGoal, goalReached, dayKey);
            if (episodeMode) {
                // Tur 4: bölüm modu. Kart bölümü gösterir, sayaç tamamlanınca artar; istasyon satırı vurgulanmaz.
                showEpisodeCard(intent, playerState, errorCode, isPlaying);
                showNowPlaying(null);
                stationAdapter.setPlaybackState(stationUrl, false, RadioService.STATE_IDLE);
            } else {
                openPlayerButton.setVisibility(View.GONE);
                currentShowId = null;
                currentEpisodeId = null;
                if (stationName != null) stationNameTop.setText(stationName);
                showNowPlaying(intent.getStringExtra(RadioService.EXTRA_NOW_PLAYING));
                showPlayerState(playerState, errorCode, isPlaying);
                stationAdapter.setPlaybackState(stationUrl, isPlaying, playerState);
                // "Son çalınan" bölümü yeni istasyona geçer (servis son istasyonu kaydetmiştir).
                if (stationUrl != null && !stationUrl.equals(shownRecentUrl)
                        && !stationUrl.equals(lastLiveStationUrl)) {
                    lastLiveStationUrl = stationUrl;
                    refreshStationList();
                }
            }
            showSleepTimer(sleepRemaining);
            lastBroadcastStationUrl = stationUrl;

            if (PlayerActivity.takeNewCredit(MainActivity.this, intent)) {
                long creditMs = intent.getLongExtra(RadioService.EXTRA_LAST_CREDIT_MS, 0L);
                Snackbar.make(findViewById(android.R.id.content), getString(R.string.credit_added,
                        TimeFormatter.formatShort(creditMs)), Snackbar.LENGTH_LONG).show();
            }

            boolean refreshStreak = false;
            if (dateKey != null && !dateKey.equals(shownDateKey)) {
                showDate(dateKey);
                refreshStreak = true;
            }
            if (lastGoalReached == null || lastGoalReached != goalReached) {
                lastGoalReached = goalReached;
                todayReached = goalReached;
                refreshStreak = true;
            }
            if (refreshStreak) loadStreak();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        preferenceHelper = new PreferenceHelper(this);

        stationNameTop = findViewById(R.id.stationNameTop);
        nowPlayingText = findViewById(R.id.nowPlayingText);
        regionScroll = findViewById(R.id.regionScroll);
        regionChipGroup = findViewById(R.id.regionChipGroup);
        playerStatusText = findViewById(R.id.playerStatusText);
        percentageText = findViewById(R.id.percentageText);
        totalDailyTime = findViewById(R.id.totalDailyTime);
        goalLabelText = findViewById(R.id.goalLabelText);
        goalRemainingText = findViewById(R.id.goalRemainingText);
        currentDateText = findViewById(R.id.currentDateText);
        streakText = findViewById(R.id.streakText);
        playIcon = findViewById(R.id.playIcon);
        sleepIcon = findViewById(R.id.sleepIcon);
        sleepRemainingText = findViewById(R.id.sleepRemainingText);
        notifWarningText = findViewById(R.id.notifWarningText);
        goalProgressBar = findViewById(R.id.goalProgressBar);
        stationRecyclerView = findViewById(R.id.stationRecyclerView);
        openPlayerButton = findViewById(R.id.openPlayerButton);
        CardView nowPlayingCard = findViewById(R.id.nowPlayingCard);
        CardView dateCard = findViewById(R.id.dateCard);
        ImageView settingsIcon = findViewById(R.id.settingsIcon);

        // İstasyon listesi tek kaynaktan (H6)
        stationRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        stationAdapter = new StationAdapter(this::playStation);
        stationRecyclerView.setAdapter(stationAdapter);
        setupRegionChips();
        podcastShowAdapter = new PodcastShowAdapter(new PodcastShowAdapter.Listener() {
            @Override
            public void onOpenShow(@NonNull PodcastShow show) {
                startActivity(EpisodeListActivity.intent(MainActivity.this, show.id));
            }

            @Override
            public void onOpenEpisode(@NonNull PodcastShow show, @NonNull Episode episode) {
                startActivity(PlayerActivity.intent(MainActivity.this, show.id, episode.id, true));
            }
        });
        applyUserLevelOrder();
        setupTabs();
        openPlayerButton.setOnClickListener(v -> {
            if (currentShowId != null && currentEpisodeId != null) {
                startActivity(PlayerActivity.intent(this, currentShowId, currentEpisodeId, false));
            }
        });

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        settingsIcon.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, SettingsActivity.class)));

        dateCard.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, CalendarActivity.class)));

        // Üst karta tıklanınca mevcut/son istasyonu toggle et
        nowPlayingCard.setOnClickListener(v -> {
            Intent serviceIntent = new Intent(this, RadioService.class);
            serviceIntent.setAction(RadioService.ACTION_TOGGLE);
            startForegroundServiceCompat(serviceIntent);
        });

        sleepIcon.setOnClickListener(v -> showSleepTimerDialog());
        notifWarningText.setOnClickListener(v -> openNotificationSettings());

        maybeRequestNotificationPermission();

        // §3.3: force-stop sonrası silinen hatırlatma alarmını yeniden kurar (kapalıysa iptal eder).
        // V5: kanallar servis çalışmadan da oluşsun (ayarlar ekranı kanal önemini okuyabilsin).
        NotificationChannels.ensure(this);
        ReminderScheduler.sync(this);

        // §1.2: hatırlatma bildiriminin "Dinlemeye başla" eylemi. Döndürme / süreç geri yüklemesinde tekrar çalmaz.
        if (savedInstanceState == null) {
            handleAutoPlay(getIntent());
        } else {
            consumeAutoPlay(getIntent());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleAutoPlay(intent);
    }

    private void playStation(@NonNull Station station) {
        if (episodeMode && lastIsPlaying) {
            // Tur 4: radyo ve podcast birbirini dışlar; servis bölüm konumunu kaydeder.
            Snackbar.make(findViewById(android.R.id.content), getString(R.string.podcast_paused_at,
                    TimeFormatter.formatMinSec(lastEpisodePositionMs)), Snackbar.LENGTH_SHORT).show();
        }
        Intent serviceIntent = new Intent(MainActivity.this, RadioService.class);
        serviceIntent.setAction(RadioService.ACTION_PLAY_STATION);
        serviceIntent.putExtra(RadioService.EXTRA_STATION_URL, station.getUrl());
        serviceIntent.putExtra(RadioService.EXTRA_STATION_NAME, station.getName());
        startForegroundServiceCompat(serviceIntent);
    }

    /** EXTRA_AUTO_PLAY varsa intent'ten siler; oynatılmalıysa true döner. */
    private static boolean consumeAutoPlay(@Nullable Intent intent) {
        if (intent == null || !intent.getBooleanExtra(ReminderScheduler.EXTRA_AUTO_PLAY, false)) {
            return false;
        }
        intent.removeExtra(ReminderScheduler.EXTRA_AUTO_PLAY);
        // Son uygulamalardan yeniden açılış: eski bildirim eylemi tekrar oynatmamalı.
        return (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0;
    }

    /** Son istasyonu (listede yoksa varsayılanı) ön planda ACTION_PLAY_STATION ile başlatır. */
    private void handleAutoPlay(@Nullable Intent intent) {
        if (!consumeAutoPlay(intent)) return;
        // V2a: hatırlatma bildirimi işini yaptı.
        NotificationManagerCompat.from(this).cancel(ReminderReceiver.NOTIFICATION_ID);
        Station station = StationRepository.findByUrl(preferenceHelper.getLastStationUrl());
        if (station == null) station = StationRepository.getDefault();
        // V2c: aynı istasyon zaten çalıyorsa yeniden bağlanma; yalnız durumu iste.
        // sessionActive canlı süreç durumudur (playWhenReady); Activity duraklatılmışken kaçan
        // broadcast'ler yüzünden bayat kalabilecek son broadcast yalnız istasyon eşleşmesi için kullanılır.
        boolean alreadyPlaying = RadioService.sessionActive
                && (lastBroadcastStationUrl == null || station.getUrl().equals(lastBroadcastStationUrl));
        if (alreadyPlaying) {
            requestServiceState();
        } else {
            playStation(station);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ContextCompat.registerReceiver(this, stateReceiver,
                new IntentFilter(RadioService.ACTION_STATE_UPDATE),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        // D5: korumalı sistem yayınları (yalnız sistem gönderebilir).
        IntentFilter timeFilter = new IntentFilter(Intent.ACTION_TIME_CHANGED);
        timeFilter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        ContextCompat.registerReceiver(this, timeChangeReceiver, timeFilter,
                ContextCompat.RECEIVER_EXPORTED);

        shownDateKey = null;
        hasServiceState = false;
        lastGoalReached = null;
        refreshStationList();
        applyUserLevelOrder();
        if (stationRecyclerView.getAdapter() == podcastShowAdapter) loadPodcastStates();
        showInitialState();
        requestServiceState();
        loadStreak();
        scheduleMidnightRefresh();
        updateNotificationWarning();
    }

    @Override
    protected void onPause() {
        super.onPause();
        unregisterReceiver(stateReceiver);
        unregisterReceiver(timeChangeReceiver);
        midnightHandler.removeCallbacks(midnightRunnable);
    }

    private void scheduleMidnightRefresh() {
        midnightHandler.removeCallbacks(midnightRunnable);
        Calendar next = Calendar.getInstance();
        next.add(Calendar.DAY_OF_MONTH, 1);
        next.set(Calendar.HOUR_OF_DAY, 0);
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 1);
        next.set(Calendar.MILLISECOND, 0);
        long delay = Math.max(1000L, next.getTimeInMillis() - System.currentTimeMillis());
        midnightHandler.postDelayed(midnightRunnable, delay);
    }

    /** Broadcast gelmeden önce: son istasyon adı, prefs'teki hedef ve DB'deki bugünkü ilerleme (H10, U6). */
    private void showInitialState() {
        // K9: servisle aynı kural — listede olmayan kayıtlı URL ⇒ varsayılan istasyon.
        Station last = StationRepository.findByUrl(preferenceHelper.getLastStationUrl());
        if (last == null) last = StationRepository.getDefault();
        stationNameTop.setText(last.getName());
        showNowPlaying(null);

        final String today = DateKeys.today();
        showDate(today);

        final long dailyGoal = preferenceHelper.getGoalFor(today);
        showProgress(0L, dailyGoal, false, today);
        showPlayerState(RadioService.STATE_IDLE, null, false);
        stationAdapter.setPlaybackState(last.getUrl(), false, RadioService.STATE_IDLE);
        showSleepTimer(0L);
        openPlayerButton.setVisibility(View.GONE);
        episodeMode = false;
        loadTodayFromDb(dailyGoal);
    }

    // ===== Tur 4: sekmeler =====

    private void setupTabs() {
        TabLayout tabs = findViewById(R.id.mainTabs);
        int saved = preferenceHelper.getMainTab();
        int initial = saved == TAB_PODCAST ? TAB_PODCAST : TAB_RADIO;
        TabLayout.Tab tab = tabs.getTabAt(initial);
        if (tab != null) tab.select();
        showTab(initial);
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab t) {
                preferenceHelper.setMainTab(t.getPosition());
                showTab(t.getPosition());
            }

            @Override
            public void onTabUnselected(TabLayout.Tab t) {
                // Yok
            }

            @Override
            public void onTabReselected(TabLayout.Tab t) {
                stationRecyclerView.smoothScrollToPosition(0);
            }
        });
    }

    private void showTab(int position) {
        if (position == TAB_PODCAST) {
            regionScroll.setVisibility(View.GONE);
            stationRecyclerView.setAdapter(podcastShowAdapter);
            loadLatestEpisodes();
            loadPodcastStates();
        } else {
            regionScroll.setVisibility(View.VISIBLE);
            stationRecyclerView.setAdapter(stationAdapter);
            scrollToSelectedChip();
        }
    }

    // ===== Tur 4c: bölge chip'leri ve istasyon listesi =====

    /**
     * "Tümü" + StationRepository.filterGroups() sırasıyla tek seçimli chip'ler; seçim prefs'te.
     * Tur 4d K13: Afrika ve Asya tek chip ("afas"); eski "af"/"as" tercihi PreferenceHelper'da göç eder.
     */
    private void setupRegionChips() {
        String saved = preferenceHelper.getStationRegion();
        List<String> groups = StationRepository.filterGroups();
        selectedRegion = saved != null && groups.contains(saved) ? saved : "";
        regionChipGroup.removeAllViews();
        addRegionChip("", R.string.region_all);
        for (String group : groups) addRegionChip(group, StationAdapter.regionLabel(group));
        regionChipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            View chip = group.findViewById(checkedIds.get(0));
            Object tag = chip != null ? chip.getTag() : null;
            String region = tag instanceof String ? (String) tag : "";
            if (region.equals(selectedRegion)) return;
            selectedRegion = region;
            preferenceHelper.setStationRegion(region);
            refreshStationList();
            stationRecyclerView.scrollToPosition(0);
        });
        scrollToSelectedChip();
    }

    private void addRegionChip(@NonNull String region, int labelRes) {
        Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_region_chip, regionChipGroup, false);
        chip.setId(View.generateViewId());
        chip.setTag(region);
        chip.setText(labelRes);
        regionChipGroup.addView(chip);
        if (region.equals(selectedRegion)) chip.setChecked(true);
    }

    /** G8: seçili bölge chip'i (ör. sondaki "Afrika ve Asya") açılışta ve sekmeye dönüşte görünür alana kaydırılır. */
    private void scrollToSelectedChip() {
        regionScroll.post(() -> {
            View chip = regionChipGroup.findViewById(regionChipGroup.getCheckedChipId());
            if (chip == null) return;
            int margin = Math.round(16 * getResources().getDisplayMetrics().density);
            int left = chip.getLeft() + regionChipGroup.getLeft();
            int right = chip.getRight() + regionChipGroup.getLeft();
            int x = regionScroll.getScrollX();
            int width = regionScroll.getWidth();
            if (left - margin < x) {
                regionScroll.scrollTo(Math.max(0, left - margin), 0);
            } else if (right + margin > x + width) {
                regionScroll.scrollTo(right + margin - width, 0);
            }
        });
    }

    /** Seçili bölgeye göre listeyi kurar; "Tümü"de bölge başlıkları ve en üstte "Son çalınan". */
    private void refreshStationList() {
        boolean all = selectedRegion.isEmpty();
        String lastUrl = preferenceHelper.getLastStationUrl();
        Station recent = all ? StationRepository.findByUrl(lastUrl) : null;
        // findByUrl eski CBC adresini yeni istasyona eşler; karşılaştırma gösterilen URL ile yapılır.
        shownRecentUrl = recent != null ? recent.getUrl() : lastUrl;
        stationAdapter.setStations(all ? StationRepository.byRegion(null)
                : StationRepository.byFilter(selectedRegion), all, recent);
    }

    /** §2.2: canlı yayında ICY/ID3 başlığı; boşsa satır gizlenir. */
    private void showNowPlaying(@Nullable String title) {
        String t = title != null ? title.trim() : "";
        if (t.isEmpty()) {
            shownNowPlaying = null;
            nowPlayingText.setVisibility(View.GONE);
            return;
        }
        if (!t.equals(shownNowPlaying)) {
            shownNowPlaying = t;
            nowPlayingText.setText(getString(R.string.now_playing_line, t));
            nowPlayingText.setContentDescription(getString(R.string.cd_now_playing, t));
        }
        nowPlayingText.setVisibility(View.VISIBLE);
    }

    // ===== Tur 4c: podcast sekmesi =====

    /** Seviye tercihi değiştiyse (Ayarlar) grup sırasını yeniden kurar. */
    private void applyUserLevelOrder() {
        String level = preferenceHelper.getUserLevel();
        if (level == null) level = "";
        if (level.equals(shownUserLevel)) return;
        shownUserLevel = level;
        podcastShowAdapter.setShows(PodcastCatalog.all(), PodcastCatalog.groupOrder(level),
                PodcastShowAdapter.userGroupFor(level));
    }

    /**
     * Her dizinin bölümlerini yükler: önce önbellek, eskiyse ağ (PodcastRepository networkIO'da,
     * aynı anda en çok 2 istek). Callback iki kez gelebilir (önbellek, ardından ağ).
     */
    private void loadLatestEpisodes() {
        if (podcastLatestLoaded) return;
        podcastLatestLoaded = true;
        PodcastRepository repo = PodcastRepository.get(this);
        for (PodcastShow show : PodcastCatalog.all()) {
            final String id = show.id;
            repo.loadEpisodes(id, false, (data, fromCache, error) -> {
                if (isFinishing()) return;
                if (data == null || data.isEmpty()) {
                    if (error != null) {
                        podcastShowAdapter.setFailed(id);
                        podcastLatestLoaded = false; // bir sonraki gösterimde tekrar dene
                    }
                    return;
                }
                List<Episode> sorted = new ArrayList<>(data);
                Collections.sort(sorted, (a, b) -> Long.compare(b.pubDateMillis, a.pubDateMillis));
                episodesByShow.put(id, sorted);
                updateShowInfo(id);
            });
        }
    }

    /** "Devam et" ve "Yeni" rozeti bölüm durumlarına bağlı; oynatıcıdan dönünce yenilenir. */
    private void loadPodcastStates() {
        PodcastRepository.get(this).loadStates((data, fromCache, error) -> {
            if (isFinishing() || data == null) return;
            podcastStates = data;
            for (String id : episodesByShow.keySet()) updateShowInfo(id);
        });
    }

    private void updateShowInfo(@NonNull String showId) {
        List<Episode> sorted = episodesByShow.get(showId);
        if (sorted == null || sorted.isEmpty()) return;
        long now = System.currentTimeMillis();
        // F5: NPR metni yayından birkaç saat sonra çıkar; kısayol 24 saatten eski en yeni bölümü seçer.
        PodcastShow show = PodcastCatalog.find(showId);
        boolean npr = show != null && PodcastShow.SOURCE_NPR.equals(show.source);
        Episode latest = null;
        for (Episode e : sorted) {
            if (!e.hasTranscript()) continue;
            if (npr && e.pubDateMillis > 0 && now - e.pubDateMillis < NPR_TRANSCRIPT_DELAY_MS) continue;
            latest = e;
            break;
        }
        if (latest == null) latest = sorted.get(0);

        Episode resume = null;
        boolean isNew = false;
        Map<String, EpisodeState> states = podcastStates;
        if (states != null) {
            // F9: aday = konum ≥ 30 sn VE kalan ≥ 60 sn (süre bilinmiyorsa yalnız konum) VE hiç tamamlanmamış.
            // En son dinlenen (lastPlayedAt) seçilir; eşitlikte (ör. eski kayıtlarda 0) yayın tarihi yeni olan.
            // Liste yeniden eskiye sıralı olduğundan yalnız daha büyük lastPlayedAt seçimi değiştirir.
            long bestPlayedAt = -1L;
            for (Episode e : sorted) {
                EpisodeState st = states.get(e.id);
                if (st == null || st.everCompleted || st.positionMs < RESUME_MIN_POSITION_MS) continue;
                long dur = e.durationMs > 0 ? e.durationMs : st.durationMs;
                if (dur > 0 && dur - st.positionMs < RESUME_MIN_REMAINING_MS) continue;
                if (st.lastPlayedAt > bestPlayedAt) {
                    bestPlayedAt = st.lastPlayedAt;
                    resume = e;
                }
            }
            Episode newest = sorted.get(0);
            long age = now - newest.pubDateMillis;
            isNew = newest.pubDateMillis > 0 && age >= 0 && age <= NEW_EPISODE_WINDOW_MS
                    && states.get(newest.id) == null;
        }
        podcastShowAdapter.setInfo(showId, new PodcastShowAdapter.ShowInfo(latest, resume, isNew));
    }

    // ===== Tur 4: bölüm modunda üst kart =====

    private void showEpisodeCard(@NonNull Intent intent, @Nullable String state, @Nullable String errorCode,
                                 boolean isPlaying) {
        currentShowId = intent.getStringExtra(RadioService.EXTRA_SHOW_ID);
        currentEpisodeId = intent.getStringExtra(RadioService.EXTRA_EPISODE_ID);
        lastEpisodePositionMs = intent.getLongExtra(RadioService.EXTRA_POSITION_MS, 0L);
        String title = intent.getStringExtra(RadioService.EXTRA_EPISODE_TITLE);
        if (title != null) stationNameTop.setText(title);
        openPlayerButton.setVisibility(currentShowId != null && currentEpisodeId != null ? View.VISIBLE : View.GONE);

        // Oynat/duraklat ikonu, hata arka planı ve uyku zamanlayıcı radyodaki gibi
        showPlayerState(state, errorCode, isPlaying);
        if (RadioService.STATE_ERROR.equals(state)) {
            playerStatusText.setText(getString(R.string.error_with_hint,
                    getString(R.string.error_episode), getString(R.string.error_episode_hint)));
        } else {
            float speed = intent.getFloatExtra(RadioService.EXTRA_SPEED, 1f);
            playerStatusText.setText(getString(R.string.card_episode_status,
                    getString(PlayerActivity.stateLabel(state)), TimeFormatter.formatSpeed(speed)));
        }

        // Kalan süre satırı yerine kredi bilgisi: "Bitince +6 dk eklenecek" ya da günlük sınır
        String credit = null;
        long pending = intent.getLongExtra(RadioService.EXTRA_PENDING_CREDIT_MS, 0L);
        if (PlayerActivity.CREDIT_BLOCKED_LIMIT.equals(intent.getStringExtra(RadioService.EXTRA_CREDIT_BLOCKED))) {
            credit = getString(R.string.credit_limit);
        } else if (pending > 0 && RadioService.STATE_COMPLETED.equals(state)) {
            credit = getString(R.string.credit_not_enough, TimeFormatter.formatShort(pending)); // Q1
        } else if (pending > 0) {
            credit = getString(R.string.credit_pending, TimeFormatter.formatShort(pending));
        }
        if (credit != null) {
            goalRemainingText.setText(credit);
            goalRemainingText.setVisibility(View.VISIBLE);
        }
    }

    /** Bugünkü ilerlemeyi DB'den yükler; bu arada servisten broadcast geldiyse sonuç yok sayılır. */
    private void loadTodayFromDb(final long dailyGoal) {
        final String today = DateKeys.today();
        final Context appContext = getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            ListeningLog log = AppDatabase.getInstance(appContext).listeningDao().getLogByDate(today);
            final long played = log != null ? log.durationMillis : 0L;
            final boolean reached = log != null && (log.isGoalReached || played >= dailyGoal);
            runOnUiThread(() -> {
                if (hasServiceState || isFinishing()) return;
                showProgress(played, dailyGoal, reached, today);
                todayReached = reached;
                renderStreak();
            });
        });
    }

    private void requestServiceState() {
        Intent intent = new Intent(this, RadioService.class);
        intent.setAction(RadioService.ACTION_REQUEST_STATE);
        try {
            startService(intent);
        } catch (IllegalStateException e) {
            // Arka plan kısıtı: DB'den yüklenen değerler gösterilmeye devam eder.
        }
    }

    private void startForegroundServiceCompat(Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    /** @param dayKey ilerlemenin ait olduğu gün (hafta sonu etiketi için). */
    private void showProgress(long played, long goal, boolean goalReached, @NonNull String dayKey) {
        totalDailyTime.setText(getString(R.string.time_played_of_goal,
                TimeFormatter.formatShort(played), TimeFormatter.formatGoal(goal)));
        int percent = StatsHelper.progressPercent(played, goal);
        goalProgressBar.setProgress(percent);
        percentageText.setText(goalReached
                ? getString(R.string.goal_reached_label)
                : getString(R.string.percent_done, percent));

        // C4: hedefe kalan süre (dakikaya yukarı yuvarlanır; son saniyelerde "0 dk" demez).
        if (goalReached || played >= goal) {
            goalRemainingText.setVisibility(View.GONE);
        } else {
            goalRemainingText.setText(getString(R.string.goal_remaining,
                    TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(goal - played))));
            goalRemainingText.setVisibility(View.VISIBLE);
        }

        boolean weekend = preferenceHelper.isWeekendGoalEnabled() && DateKeys.isWeekend(dayKey);
        goalLabelText.setText(getString(weekend ? R.string.goal_label_weekend : R.string.goal_label,
                TimeFormatter.formatGoal(goal)));
    }

    private void showPlayerState(@Nullable String state, @Nullable String errorCode, boolean isPlaying) {
        currentPlayerState = state != null ? state : RadioService.STATE_IDLE;
        boolean sleepEnabled = !RadioService.STATE_IDLE.equals(currentPlayerState);
        sleepIcon.setEnabled(sleepEnabled);
        sleepIcon.setAlpha(sleepEnabled ? 1f : 0.4f);

        playIcon.setImageResource(isPlaying
                ? android.R.drawable.ic_media_pause
                : android.R.drawable.ic_media_play);
        playIcon.setContentDescription(getString(isPlaying ? R.string.cd_pause : R.string.cd_play));

        if (RadioService.STATE_ERROR.equals(state)) {
            int msg;
            if (RadioService.ERROR_NETWORK.equals(errorCode)) {
                msg = R.string.error_network;
            } else if (RadioService.ERROR_SOURCE.equals(errorCode)) {
                msg = R.string.error_source;
            } else {
                msg = R.string.error_unknown;
            }
            // K2: hata metni + tekrar deneme ipucu (karta dokunmak TOGGLE ⇒ yeniden prepare)
            playerStatusText.setText(getString(R.string.error_with_hint,
                    getString(msg), getString(R.string.error_retry_hint)));
            playerStatusText.setTextColor(ContextCompat.getColor(this, R.color.on_accent));
            playerStatusText.setBackgroundResource(R.drawable.bg_status_error);
            return;
        }

        int msg;
        if (RadioService.STATE_CONNECTING.equals(state)) {
            msg = R.string.state_connecting;
        } else if (RadioService.STATE_BUFFERING.equals(state)) {
            msg = R.string.state_buffering;
        } else if (RadioService.STATE_PLAYING.equals(state)) {
            msg = R.string.state_playing;
        } else if (RadioService.STATE_PAUSED.equals(state)) {
            msg = R.string.state_paused;
        } else if (RadioService.STATE_INTERRUPTED.equals(state)) {
            msg = R.string.state_interrupted;
        } else {
            // IDLE ve bilinmeyen değerler (ileriye dönük güvenlik)
            msg = R.string.state_idle;
        }
        playerStatusText.setText(msg);
        playerStatusText.setTextColor(ContextCompat.getColor(this, R.color.on_accent_secondary));
        playerStatusText.setBackground(null);
        playerStatusText.setPadding(0, 0, 0, 0);
    }

    private void showDate(String dateKey) {
        shownDateKey = dateKey;
        int[] ymd = DateKeys.parse(dateKey);
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(ymd[0], ymd[1] - 1, ymd[2]);
        currentDateText.setText(new SimpleDateFormat("EEEE, d MMMM yyyy", LOCALE_TR).format(cal.getTime()));
    }

    private void loadStreak() {
        final Context appContext = getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            final int streak = StatsHelper.loadStreak(appContext);
            runOnUiThread(() -> {
                lastStreak = streak;
                renderStreak();
            });
        });
    }

    /** K7: 0 ⇒ streak_none; >0 ve bugün ulaşılmadı ⇒ streak_at_risk; ulaşıldı ⇒ streak_label. */
    private void renderStreak() {
        if (lastStreak < 0) return;
        if (lastStreak == 0) {
            streakText.setText(R.string.streak_none);
        } else if (todayReached) {
            streakText.setText(getString(R.string.streak_label, lastStreak));
        } else {
            streakText.setText(getString(R.string.streak_at_risk, lastStreak));
        }
    }

    // ===== Uyku zamanlayıcı (B3) =====

    private void showSleepTimer(long remainingMs) {
        sleepRemainingMs = Math.max(0L, remainingMs);
        if (sleepRemainingMs > 0) {
            // C5: yalnız süre ("14 dk"); ekran okuyucu için tam cümle.
            String remaining = TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(sleepRemainingMs));
            sleepRemainingText.setText(remaining);
            sleepRemainingText.setContentDescription(getString(R.string.cd_sleep_remaining, remaining));
            sleepRemainingText.setVisibility(View.VISIBLE);
        } else {
            sleepRemainingText.setVisibility(View.GONE);
        }
    }

    private void showSleepTimerDialog() {
        if (RadioService.STATE_IDLE.equals(currentPlayerState)) return;
        final boolean active = sleepRemainingMs > 0;
        String[] items = new String[SLEEP_OPTIONS.length + (active ? 1 : 0)];
        for (int i = 0; i < SLEEP_OPTIONS.length; i++) {
            items[i] = getString(R.string.sleep_option_minutes, SLEEP_OPTIONS[i]);
        }
        if (active) items[SLEEP_OPTIONS.length] = getString(R.string.sleep_cancel);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.sleep_dialog_title)
                .setSingleChoiceItems(items, -1, (dialog, which) -> {
                    dialog.dismiss();
                    int minutes = which < SLEEP_OPTIONS.length ? SLEEP_OPTIONS[which] : 0;
                    sendSleepTimer(minutes);
                })
                .show();
    }

    /** @param minutes 15/30/45/60; 0 = iptal. */
    private void sendSleepTimer(int minutes) {
        if (RadioService.STATE_IDLE.equals(currentPlayerState)) return;
        Intent intent = new Intent(this, RadioService.class);
        intent.setAction(RadioService.ACTION_SLEEP_TIMER);
        intent.putExtra(RadioService.EXTRA_SLEEP_MINUTES, minutes);
        try {
            startService(intent);
        } catch (IllegalStateException e) {
            return;
        }
        if (minutes > 0) {
            Toast.makeText(this, getString(episodeMode ? R.string.sleep_set_toast_episode : R.string.sleep_set_toast,
                    minutes), Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, R.string.sleep_cancelled_toast, Toast.LENGTH_SHORT).show();
        }
    }

    // ===== Bildirim izni (T1, T10) =====

    /** API 33+: izin yoksa ve daha önce sorulmadıysa gerekçe diyaloğu olmadan bir kez sorar. */
    private void maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        if (preferenceHelper.wasNotificationPermissionAsked()) return;
        preferenceHelper.setNotificationPermissionAsked();
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, PERMISSION_REQUEST_CODE);
    }

    /** Bildirimler kapalıysa (tüm API'lerde) kalıcı uyarı satırı gösterilir. */
    private void updateNotificationWarning() {
        boolean enabled = NotificationManagerCompat.from(this).areNotificationsEnabled();
        notifWarningText.setVisibility(enabled ? View.GONE : View.VISIBLE);
    }

    private void openNotificationSettings() {
        Uri packageUri = Uri.fromParts("package", getPackageName(), null);
        Intent intent;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        } else {
            intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri);
        }
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri));
            } catch (ActivityNotFoundException ignored) {
                // Ayarlar ekranı açılamıyor; satır görünür kalır.
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            updateNotificationWarning();
        }
    }
}
